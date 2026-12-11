package com.jagabocil.app

import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.core.content.edit
import java.security.KeyStore
import java.security.MessageDigest
import java.util.Locale
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable internal data class EncryptedSession(val token: String, val iv: String)

@Serializable internal data class SavedAccount(
    val role: String,
    val username: String,
    val name: String,
    val biometricSession: EncryptedSession? = null,
) {
    val id get() = "$role:${username.lowercase(Locale.ROOT)}"
}

internal class SessionStore(context: Context) {
    private val prefs = context.getSharedPreferences("session", Context.MODE_PRIVATE)
    private val accountsKey = "accounts:$SERVER_URL"

    fun accounts(): List<SavedAccount> = runCatching {
        Json.decodeFromString<List<SavedAccount>>(prefs.getString(accountsKey, null) ?: "[]")
    }.getOrDefault(emptyList())

    fun activeAccountId(): String? = unlocked?.accountId ?: prefs.getString("active_account", null)
        ?.takeIf { prefs.getString("server", null) == SERVER_URL }

    private fun updatedAccounts(account: SavedAccount): String {
        val entries = accounts().toMutableList()
        val index = entries.indexOfFirst { it.id == account.id }
        if (index >= 0) entries[index] = account else entries.add(account)
        return Json.encodeToString(entries)
    }

    fun remember(account: SavedAccount) {
        prefs.edit { putString(accountsKey, updatedAccounts(account)) }
    }

    fun forget(account: SavedAccount) {
        val wasActive = account.id == activeAccountId()
        val entries = accounts().filterNot { it.id == account.id }
        prefs.edit {
            putString(accountsKey, Json.encodeToString(entries))
            if (wasActive) removeActiveSession()
        }
        if (wasActive) unlocked = null
        removeBiometricKey(account)
    }

    fun save(token: String, account: SavedAccount) {
        val encrypted = encrypt(token, cipher(Cipher.ENCRYPT_MODE, key(SESSION_KEY)))
        prefs.edit {
            putString(accountsKey, updatedAccounts(account))
            putString("token", encrypted.token)
            putString("iv", encrypted.iv)
            putString("server", SERVER_URL)
            putString("active_account", account.id)
        }
        unlocked = null
    }

    fun token(): String = unlocked?.token ?: runCatching {
        // Keep existing sessions bound to the server that issued them.
        if (prefs.getString("server", SERVER_URL)?.trimEnd('/') != SERVER_URL) return@runCatching ""
        val encrypted = prefs.getString("token", null) ?: return@runCatching ""
        val iv = prefs.getString("iv", null) ?: return@runCatching ""
        val secret = keyStore().getKey(SESSION_KEY, null) as? SecretKey ?: return@runCatching ""
        decrypt(encrypted, cipher(Cipher.DECRYPT_MODE, secret, iv))
    }.getOrDefault("")

    fun clear() {
        prefs.edit { removeActiveSession() }
        unlocked = null
    }

    private fun SharedPreferences.Editor.removeActiveSession() {
        remove("token")
        remove("iv")
        remove("server")
        remove("active_account")
    }

    fun biometricCipher(account: SavedAccount, enable: Boolean): Cipher {
        val alias = biometricAlias(account)
        if (enable) return cipher(Cipher.ENCRYPT_MODE, key(alias, biometric = true))
        val saved = checkNotNull(account.biometricSession)
        val secret = keyStore().getKey(alias, null) as? SecretKey ?: error("Kunci biometrik perlu disiapkan ulang.")
        return cipher(Cipher.DECRYPT_MODE, secret, saved.iv)
    }

    fun protect(token: String, account: SavedAccount, cipher: Cipher) {
        val updated = account.copy(biometricSession = encrypt(token, cipher))
        prefs.edit {
            putString(accountsKey, updatedAccounts(updated))
            removeActiveSession()
        }
        unlocked = UnlockedSession(updated.id, token)
    }

    fun authenticate(account: SavedAccount, cipher: Cipher): String = decrypt(checkNotNull(account.biometricSession).token, cipher)

    fun activateUnlocked(token: String, account: SavedAccount) {
        // Keep the decrypted token only for the active process, so a restart requires another prompt.
        clear()
        unlocked = UnlockedSession(account.id, token)
    }

    fun removeBiometricKey(account: SavedAccount) {
        runCatching { keyStore().deleteEntry(biometricAlias(account)) }
    }

    private fun keyStore() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    private fun key(alias: String, biometric: Boolean = false): SecretKey {
        (keyStore().getKey(alias, null) as? SecretKey)?.let { return it }
        val spec = KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
        if (biometric) {
            spec.setUserAuthenticationRequired(true).setInvalidatedByBiometricEnrollment(true)
            if (Build.VERSION.SDK_INT >= 30) spec.setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG)
        }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(spec.build())
        }.generateKey()
    }

    private fun biometricAlias(account: SavedAccount): String {
        val hash = MessageDigest.getInstance("SHA-256").digest("$SERVER_URL\n${account.id}".toByteArray())
        return "jagabocil_biometric_${Base64.encodeToString(hash, Base64.NO_WRAP or Base64.URL_SAFE)}"
    }

    private fun cipher(mode: Int, key: SecretKey, iv: String? = null): Cipher =
        Cipher.getInstance("AES/GCM/NoPadding").apply {
            if (iv == null) init(mode, key) else init(mode, key, GCMParameterSpec(128, Base64.decode(iv, Base64.NO_WRAP)))
        }

    private fun encrypt(token: String, cipher: Cipher) = EncryptedSession(
        Base64.encodeToString(cipher.doFinal(token.toByteArray()), Base64.NO_WRAP),
        Base64.encodeToString(cipher.iv, Base64.NO_WRAP),
    )

    private fun decrypt(token: String, cipher: Cipher) =
        cipher.doFinal(Base64.decode(token, Base64.NO_WRAP)).decodeToString()

    private data class UnlockedSession(val accountId: String, val token: String)

    private companion object {
        const val SESSION_KEY = "jagabocil_session"
        @Volatile var unlocked: UnlockedSession? = null
    }
}
