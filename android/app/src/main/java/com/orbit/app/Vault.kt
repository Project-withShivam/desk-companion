package com.orbit.app

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONObject
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** The PC this phone is paired with. */
data class Paired(
    val pcId: String, val pcName: String, val fingerprint: String, val port: Int, val udpPort: Int,
    val deviceId: String, val key: String, val lastHost: String,
) {
    override fun toString() = "Paired($pcName)" // never expose the key
}

/** Stores [Paired], encrypted with a key held by the Android Keystore. */
class Vault(context: Context) {
    private val prefs = context.getSharedPreferences("vault", Context.MODE_PRIVATE)

    private fun secretKey(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey("orbit", null) as SecretKey?)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(
                KeyGenParameterSpec.Builder("orbit", KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .build()
            )
        }.generateKey()
    }

    fun save(p: Paired) {
        val json = JSONObject()
            .put("pcId", p.pcId).put("pcName", p.pcName).put("fp", p.fingerprint).put("port", p.port)
            .put("udp", p.udpPort).put("deviceId", p.deviceId).put("key", p.key).put("host", p.lastHost)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, secretKey()) }
        val data = cipher.iv + cipher.doFinal(json.toString().toByteArray())
        prefs.edit().putString("paired", Base64.encodeToString(data, Base64.NO_WRAP)).apply()
    }

    fun load(): Paired? {
        val text = prefs.getString("paired", null) ?: return null
        return runCatching {
            val data = Base64.decode(text, Base64.NO_WRAP)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(128, data, 0, 12))
            val o = JSONObject(String(cipher.doFinal(data, 12, data.size - 12)))
            Paired(o.getString("pcId"), o.getString("pcName"), o.getString("fp"), o.getInt("port"),
                o.getInt("udp"), o.getString("deviceId"), o.getString("key"), o.getString("host"))
        }.onFailure { AppLog.add("Saved pairing could not be read: ${it.javaClass.simpleName}") }.getOrNull()
    }

    fun clear() = prefs.edit().remove("paired").apply()
}
