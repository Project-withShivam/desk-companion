package com.orbit.app

import org.json.JSONObject
import java.io.Closeable
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import java.security.MessageDigest
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import javax.net.ssl.X509TrustManager

/** One TLS connection to the PC, accepting only the pinned certificate. Blocking; call from Dispatchers.IO. */
class Wire private constructor(private val socket: SSLSocket) : Closeable {
    private val input = socket.inputStream.buffered()
    private val output = socket.outputStream

    fun send(type: String, vararg fields: Pair<String, Any>) {
        val json = JSONObject().put("v", 1).put("t", type)
        fields.forEach { json.put(it.first, it.second) }
        val bytes = (json.toString() + "\n").toByteArray()
        synchronized(output) { output.write(bytes); output.flush() }
    }

    fun read(): JSONObject {
        val line = java.io.ByteArrayOutputStream()
        while (true) {
            val b = input.read()
            if (b < 0) throw IOException("closed by PC")
            if (b == '\n'.code) break
            if (line.size() >= 262144) throw IOException("line too long")
            line.write(b)
        }
        return JSONObject(line.toString("UTF-8"))
    }

    fun readTimeout(ms: Int) { socket.soTimeout = ms }

    override fun close() { runCatching { socket.close() } }

    companion object {
        private fun context(fingerprint: String): SSLContext {
            val pin = object : X509TrustManager {
                override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) =
                    throw CertificateException("not used")

                override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) {
                    val hash = MessageDigest.getInstance("SHA-256").digest(chain[0].encoded)
                        .joinToString("") { "%02x".format(it) }
                    if (hash != fingerprint) throw CertificateException("not the paired PC")
                }

                override fun getAcceptedIssuers() = emptyArray<X509Certificate>()
            }
            return SSLContext.getInstance("TLS").apply { init(null, arrayOf(pin), null) }
        }

        fun open(host: String, port: Int, fingerprint: String, connectMs: Int): Wire {
            val raw = Socket()
            try {
                raw.tcpNoDelay = true
                raw.connect(InetSocketAddress(host, port), connectMs)
                raw.soTimeout = 4000
                val tls = context(fingerprint).socketFactory.createSocket(raw, host, port, true) as SSLSocket
                tls.startHandshake()
                return Wire(tls)
            } catch (e: Exception) {
                runCatching { raw.close() }
                throw e
            }
        }
    }
}
