package com.orbit.app

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import org.json.JSONObject
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Socket

/** Finds the paired PC again after its address changes. Everything found is only a hint; TLS decides. */
object Finder {
    /** Asks the local network who has this PC ID. */
    fun broadcast(p: Paired): String? {
        val targets = mutableSetOf(InetAddress.getByName("255.255.255.255"))
        NetworkInterface.getNetworkInterfaces()?.asSequence()
            ?.filter { it.isUp && !it.isLoopback }
            ?.flatMap { it.interfaceAddresses.asSequence() }
            ?.mapNotNull { it.broadcast }
            ?.forEach { targets.add(it) }
        val ask = JSONObject().put("v", 1).put("t", "find").put("pcId", p.pcId).toString().toByteArray()
        return runCatching {
            DatagramSocket().use { socket ->
                socket.broadcast = true
                socket.soTimeout = 700
                repeat(2) {
                    targets.forEach { runCatching { socket.send(DatagramPacket(ask, ask.size, it, p.udpPort)) } }
                    val reply = DatagramPacket(ByteArray(256), 256)
                    val found = runCatching {
                        socket.receive(reply)
                        val o = JSONObject(String(reply.data, 0, reply.length))
                        reply.address.hostAddress.takeIf { o.optString("t") == "here" && o.optString("pcId") == p.pcId }
                    }.getOrNull()
                    if (found != null) return@use found
                }
                null
            }
        }.getOrNull()
    }

    private fun ownAddresses(): List<String> = NetworkInterface.getNetworkInterfaces()?.asSequence()
        ?.filter { it.isUp && !it.isLoopback && (it.name.startsWith("wlan") || it.name.startsWith("eth")) }
        ?.flatMap { it.inetAddresses.asSequence() }
        ?.filterIsInstance<Inet4Address>()
        ?.mapNotNull { it.hostAddress }
        ?.toList().orEmpty()

    /** Addresses in the phone's /24 and the PC's last /24 that have the ORBIT port open. */
    suspend fun scan(p: Paired): List<String> = coroutineScope {
        val prefixes = (ownAddresses() + p.lastHost).filterNot { it.startsWith("127.") }
            .map { it.substringBeforeLast('.') }.distinct()
        val limit = Semaphore(48)
        prefixes.flatMap { prefix -> (1..254).map { "$prefix.$it" } }.map { host ->
            async {
                limit.withPermit {
                    host.takeIf {
                        runCatching { Socket().use { s -> s.connect(InetSocketAddress(host, p.port), 900) } }.isSuccess
                    }
                }
            }
        }.awaitAll().filterNotNull()
    }
}
