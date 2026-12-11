package com.jagabocil.app

import java.math.BigInteger
import java.net.InetAddress
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.cert.X509Certificate
import java.util.Date
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLServerSocket
import javax.net.ssl.SSLSocket
import javax.net.ssl.X509TrustManager
import javax.security.auth.x500.X500Principal
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
@ConscryptMode(ConscryptMode.Mode.OFF)
class GoogleTvIdentityTest {
    private fun store(alias: String): KeyStore {
        val keys = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
        val name = X500Principal("CN=$alias")
        val cert = JcaX509CertificateConverter().getCertificate(JcaX509v3CertificateBuilder(
            name, BigInteger.ONE, Date(0), Date(System.currentTimeMillis() + 86400000), name, keys.public,
        ).build(JcaContentSignerBuilder("SHA256withRSA").build(keys.private)))
        return KeyStore.getInstance("PKCS12").apply {
            load(null)
            setKeyEntry(alias, keys.private, null, arrayOf(cert))
        }
    }

    @Test fun androidTvReceivesSelectedIdentityAndRequestsPinEvenWithAnUnrelatedIssuerHint() {
        val tv = store("tv")
        val phone = store(GoogleTvIdentity.Current.keyAlias)
        val expected = phone.getCertificate(GoogleTvIdentity.Current.keyAlias)
        val trust = object : X509TrustManager {
            override fun getAcceptedIssuers() = arrayOf(tv.getCertificate("tv") as X509Certificate)
            override fun checkClientTrusted(chain: Array<X509Certificate>, auth: String) = assertEquals(expected, chain.first())
            override fun checkServerTrusted(chain: Array<X509Certificate>, auth: String) = error("server only")
        }
        val serverKeys = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm()).apply { init(tv, null) }
        val server = SSLContext.getInstance("TLS").apply { init(serverKeys.keyManagers, arrayOf(trust), null) }
        val clientKey = GoogleTvKeyManager(GoogleTvIdentity.Current.keyAlias, phone)
        assertNull(clientKey.getPrivateKey(GoogleTvIdentity.Legacy.keyAlias))
        val client = SSLContext.getInstance("TLS").apply {
            init(arrayOf(clientKey), arrayOf(LocalTvTrust(null)), null)
        }

        val loopback = InetAddress.getLoopbackAddress()
        val worker = Executors.newSingleThreadExecutor()
        try {
            (server.serverSocketFactory.createServerSocket(0, 1, loopback) as SSLServerSocket).use { listener ->
                listener.soTimeout = 5000
                listener.needClientAuth = true
                val replies = worker.submit {
                    (listener.accept() as SSLSocket).use { peer ->
                        peer.soTimeout = 5000
                        peer.startHandshake()
                        assertEquals(expected, peer.session.peerCertificates.first())
                        for ((request, reply) in listOf(10 to 11, 20 to 20, 30 to 31)) {
                            val frame = RemoteWire.fields(RemoteWire.readFrame(peer.inputStream))
                            assertEquals(200, RemoteWire.int(frame, 2))
                            assertTrue(frame.containsKey(request))
                            RemoteWire.writeFrame(peer.outputStream, RemoteWire.pairing(reply, byteArrayOf()))
                        }
                    }
                }
                (client.socketFactory.createSocket(loopback, listener.localPort) as SSLSocket).use { socket ->
                    socket.soTimeout = 5000
                    socket.startHandshake()
                    RemoteWire.requestPairingCode(socket.inputStream, socket.outputStream)
                    assertEquals(expected, socket.session.localCertificates.first())
                }
                replies.get(5, TimeUnit.SECONDS)
            }
        } finally {
            worker.shutdownNow()
        }
    }
}
