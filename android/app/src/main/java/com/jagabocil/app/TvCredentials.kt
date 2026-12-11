package com.jagabocil.app

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.core.content.edit
import java.security.KeyStore
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import org.json.JSONObject

internal class TvCredentials(context: Context, preferences: String = "tv_credentials") {
    private val prefs = context.getSharedPreferences(preferences, Context.MODE_PRIVATE)
    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        return (store.getKey("jagabocil_tv", null) as? SecretKey) ?: KeyGenerator.getInstance("AES", "AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder("jagabocil_tv", KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
        }.generateKey()
    }
    private fun id(target: TvTarget): String {
        val tv = target.settings
        return MessageDigest.getInstance("SHA-256").digest("${target.credentialScope}|${tv.tvPlatform}|${tv.tvHost}".toByteArray()).joinToString("") { "%02x".format(it) }
    }
    fun get(target: TvTarget): JSONObject? = get(id(target))
    internal fun get(id: String): JSONObject? = runCatching {
        val data = prefs.getString(id, null) ?: return null
        val parts = data.split(':')
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, Base64.decode(parts[0], Base64.NO_WRAP))) }
        JSONObject(String(cipher.doFinal(Base64.decode(parts[1], Base64.NO_WRAP))))
    }.getOrNull()
    fun save(target: TvTarget, data: JSONObject) = save(id(target), data)
    internal fun save(id: String, data: JSONObject, synchronous: Boolean = false) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key()) }
        val encrypted = cipher.doFinal(data.toString().toByteArray())
        val editor = prefs.edit().putString(id, Base64.encodeToString(cipher.iv, Base64.NO_WRAP) + ":" + Base64.encodeToString(encrypted, Base64.NO_WRAP))
        if (synchronous) check(editor.commit()) { "Koneksi TV belum berhasil disimpan untuk timer." } else editor.apply()
    }
    fun forget(target: TvTarget) = forget(id(target))
    internal fun forget(id: String) { prefs.edit { remove(id) } }
}
