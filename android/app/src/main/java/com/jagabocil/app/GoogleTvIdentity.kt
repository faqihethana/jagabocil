package com.jagabocil.app

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.math.BigInteger
import java.net.Socket
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.Principal
import java.security.PrivateKey
import java.security.cert.X509Certificate
import java.util.Date
import javax.net.ssl.SSLEngine
import javax.net.ssl.X509ExtendedKeyManager
import javax.security.auth.x500.X500Principal

internal enum class GoogleTvIdentity(val keyAlias: String) {
    Legacy("jagabocil_google_tv"),
    Current("jagabocil_google_tv_v2");

    companion object {
        @Synchronized
        fun load(identity: GoogleTvIdentity): GoogleTvKeyManager {
            val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            if (!store.containsAlias(identity.keyAlias)) {
                check(identity == Current) { "Kunci HP untuk TV ini sudah hilang. Pilih Hubungkan ulang TV." }
                KeyPairGenerator.getInstance("RSA", "AndroidKeyStore").apply {
                    initialize(keySpec())
                }.generateKeyPair()
            }
            return GoogleTvKeyManager(identity.keyAlias, store)
        }

        internal fun keySpec() = KeyGenParameterSpec.Builder(Current.keyAlias, KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_VERIFY)
            .setKeySize(2048)
            // Conscrypt signs a precomputed TLS digest with the non-exportable RSA key.
            .setDigests(KeyProperties.DIGEST_NONE, KeyProperties.DIGEST_SHA256, KeyProperties.DIGEST_SHA384, KeyProperties.DIGEST_SHA512)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setSignaturePaddings(KeyProperties.SIGNATURE_PADDING_RSA_PKCS1, KeyProperties.SIGNATURE_PADDING_RSA_PSS)
            .setCertificateSubject(X500Principal("CN=JagaBocil"))
            .setCertificateSerialNumber(BigInteger.ONE)
            .setCertificateNotBefore(Date(System.currentTimeMillis() - 86_400_000))
            .setCertificateNotAfter(Date(System.currentTimeMillis() + 10L * 365 * 86_400_000))
            .build()
    }
}

/** The TV enrolls this self-signed identity by PIN. Its list of CA names need not contain it. */
internal class GoogleTvKeyManager(private val alias: String, private val store: KeyStore) : X509ExtendedKeyManager() {
    override fun getClientAliases(keyType: String?, issuers: Array<out Principal>?) =
        if (keyType == "RSA") arrayOf(alias) else null

    override fun chooseClientAlias(keyTypes: Array<out String>?, issuers: Array<out Principal>?, socket: Socket?) =
        alias.takeIf { keyTypes?.contains("RSA") == true }

    override fun chooseEngineClientAlias(keyTypes: Array<out String>?, issuers: Array<out Principal>?, engine: SSLEngine?) =
        chooseClientAlias(keyTypes, issuers, null)

    override fun getCertificateChain(requested: String?): Array<X509Certificate>? =
        if (requested == alias) store.getCertificateChain(alias)?.map { it as X509Certificate }?.toTypedArray() else null

    override fun getPrivateKey(requested: String?): PrivateKey? =
        if (requested == alias) store.getKey(alias, null) as? PrivateKey else null

    override fun getServerAliases(keyType: String?, issuers: Array<out Principal>?): Array<String>? = null
    override fun chooseServerAlias(keyType: String?, issuers: Array<out Principal>?, socket: Socket?): String? = null
}
