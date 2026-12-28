package com.orbit.app

import java.net.URI
import java.net.URLDecoder

/** What the QR code holds (see protocol/PROTOCOL.md). */
class PairingInfo(
    val hosts: List<String>, val port: Int, val udpPort: Int,
    val fingerprint: String, val code: String, val pcId: String, val pcName: String,
) {
    override fun toString() = "PairingInfo($pcName)" // never expose the code

    companion object {
        fun parse(text: String): PairingInfo? = runCatching {
            val uri = URI(text.trim())
            require(uri.scheme == "orbit" && uri.host == "pair")
            val q = uri.rawQuery.split('&').associate {
                it.substringBefore('=') to URLDecoder.decode(it.substringAfter('='), "UTF-8")
            }
            require(q["v"] == "1")
            val hosts = q.getValue("h").split(',').filter { it.matches(Regex("""\d{1,3}(\.\d{1,3}){3}""")) }
            val fingerprint = q.getValue("fp").lowercase()
            require(hosts.isNotEmpty() && fingerprint.matches(Regex("[0-9a-f]{64}")))
            PairingInfo(hosts, q.getValue("p").toInt(), q.getValue("u").toInt(),
                fingerprint, q.getValue("c"), q.getValue("id"), q["n"] ?: "PC")
        }.getOrNull()
    }
}
