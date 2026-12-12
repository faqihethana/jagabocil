package com.jagabocil.app

import android.content.Context
import android.net.Network
import android.os.SystemClock
import android.util.Base64
import java.io.Closeable
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Proxy
import java.security.MessageDigest
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.security.interfaces.RSAPublicKey
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import javax.net.ssl.X509TrustManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.json.JSONObject

interface TvCommand : Closeable { suspend fun send() }

/** Direct LAN clients. Credentials never leave this phone. Pairing never sends a power key. */
internal class TvWifiRemote(context: Context, private val wifi: WifiTv) {
    private val credentials = TvCredentials(context)
    private var pending: GooglePair? = null
    fun paired(target: TvTarget) = target.settings.wakeOnly || credentials.get(target) != null
    fun forget(target: TvTarget) { cancelPair(); credentials.forget(target) }
    fun cancelPair() {
        val previous = pending; pending = null
        if (previous != null) kotlin.concurrent.thread(isDaemon = true, name = "tv-pair-close") { runCatching { previous.socket.close() } }
    }

    suspend fun pair(target: TvTarget): Boolean = withContext(Dispatchers.IO) {
        cancelPair()
        val tv = target.settings
        val endpoint = wifi.endpoint(tv.tvHost)
        when (tv.tvPlatform) {
            "androidtv" -> { pending = startGoogle(target, endpoint); false }
            "samsung", "lg" -> {
                val pin = LocalTvTrust(null)
                connectWs(tv.tvHost, tv.tvPlatform, endpoint.first, pin, null, true).use { session ->
                    val token = session.second
                    credentials.save(target, JSONObject().put("pin", pin.fingerprint()).put("token", token))
                }
                true
            }
            else -> error("Pilih platform TV yang mendukung pairing.")
        }
    }
    suspend fun finishPair(code: String) = withContext(Dispatchers.IO) {
        val pair = pending ?: error("Sesi pairing habis. Hubungkan TV lagi.")
        try {
            check(SystemClock.elapsedRealtime() < pair.expires) { "Kode pairing kedaluwarsa. Hubungkan TV lagi." }
            val secret = RemoteWire.secret(pair.client, pair.server, code)
            RemoteWire.writeFrame(pair.socket.outputStream, RemoteWire.pairing(40, RemoteWire.bytes(1, secret)))
            val response = RemoteWire.fields(RemoteWire.readFrame(pair.socket.inputStream))
            check(RemoteWire.int(response, 2) == 200 && response.containsKey(41)) { "TV menolak kode pairing. Coba hubungkan ulang." }
            credentials.save(pair.target, JSONObject().put("pin", pair.pin).put("token", "").put("tlsIdentityVersion", 2))
        } catch (error: IOException) {
            throw IllegalStateException("Koneksi terputus saat memeriksa kode. Tekan Hubungkan TV untuk meminta kode baru.", error)
        } finally { cancelPair() }
    }

    suspend fun checkConnection(target: TvTarget) = withContext(Dispatchers.IO) {
        // Open the same paired session used for power and close it without sending the command.
        try {
            prepareConnected(target).use { }
        } catch (error: IOException) {
            throw IllegalStateException("TV belum bisa dihubungi. Pastikan TV menyala dan periksa IP, Wi-Fi, serta pairing.", error)
        }
    }
    suspend fun prepareRemoteKey(target: TvTarget, key: TvRemoteKey): TvCommand {
        require(target.settings.tvTransport == "wifi" && !target.settings.wakeOnly) { "Wake-on-LAN hanya mendukung tombol power." }
        try {
            return prepareConnected(target, key)
        } catch (error: IOException) {
            throw IllegalStateException("TV belum bisa dihubungi. Pastikan TV menyala dan HP terhubung ke Wi-Fi TV.", error)
        }
    }
    suspend fun prepare(target: TvTarget): TvCommand {
        val tv = target.settings
        try { return prepareConnected(target) }
        catch (error: Exception) {
            // Wake only on an unreachable service, never after a failed identity or pairing check.
            val causes = generateSequence<Throwable>(error) { it.cause }.take(8).toList()
            val unavailable = causes.any { it is java.net.ConnectException || it is java.net.SocketTimeoutException || it is java.net.NoRouteToHostException }
            val identityFailure = causes.any { it is java.security.cert.CertificateException || it is javax.net.ssl.SSLException }
            if (!unavailable || identityFailure || tv.wakeOnly || tv.tvMac.isBlank() || !paired(target)) {
                if (error is java.io.IOException) throw IllegalStateException("TV belum bisa dihubungi. Periksa Wi-Fi, IP, dan pairing. Untuk TV standby, isi MAC dan aktifkan wake melalui jaringan jika didukung.", error)
                throw error
            }
            val wake = wifi.prepare(tv.tvMac)
            return object : TvCommand {
                override suspend fun send() = wifi.send(wake)
                override fun close() {}
            }
        }
    }
    fun pairedCredential(target: TvTarget): JSONObject = credentials.get(target) ?: error("Hubungkan TV di HP ini dulu.")

    internal suspend fun turnOff(platform: String, host: String, saved: JSONObject) {
        require(supportsTvWatchTimer("wifi", platform)) { "TV ini belum mendukung mati otomatis." }
        withContext(Dispatchers.IO) {
            connectPaired(host, platform, saved, turnOff = true).use { it.send() }
        }
    }

    suspend fun prepareToggle(target: TvTarget): TvCommand {
        val tv = target.settings
        require(tv.tvPlatform == "samsung" || tv.tvPlatform == "androidtv") { "Pakai tombol Nyalakan TV atau Matikan TV." }
        return connectPaired(tv.tvHost, tv.tvPlatform, pairedCredential(target), togglePower = true)
    }

    private suspend fun prepareConnected(target: TvTarget, key: TvRemoteKey? = null): TvCommand {
        val tv = target.settings
        if (tv.wakeOnly) {
            val wake = wifi.prepare(tv.tvMac)
            return object : TvCommand {
                override suspend fun send() = wifi.send(wake)
                override fun close() {}
            }
        }
        val saved = pairedCredential(target)
        return connectPaired(tv.tvHost, tv.tvPlatform, saved, key) { credentials.save(target, it) }
    }

    private suspend fun connectPaired(
        host: String, platform: String, saved: JSONObject, key: TvRemoteKey? = null,
        turnOff: Boolean = false, togglePower: Boolean = false, saveUpdated: ((JSONObject) -> Unit)? = null,
    ): TvCommand = withContext(Dispatchers.IO) {
        val endpoint = wifi.endpoint(host)
        val trust = LocalTvTrust(saved.getString("pin"))
        when (platform) {
            "androidtv" -> {
                val identity = if (saved.optInt("tlsIdentityVersion") == 2) GoogleTvIdentity.Current else GoogleTvIdentity.Legacy
                val socket = connectTls(endpoint, 6466, trust, identity)
                try {
                    var features = 35; var ready = false
                    val deadline = SystemClock.elapsedRealtime() + 15_000
                    for (i in 0 until 32) {
                        check(SystemClock.elapsedRealtime() < deadline) { "Android TV belum siap. Coba lagi." }
                        val response = RemoteWire.fields(RemoteWire.readFrame(socket.inputStream))
                        when {
                            response.containsKey(1) -> {
                                features = RemoteWire.int(RemoteWire.fields(response.getValue(1)), 1) and 35
                                check(features and 2 != 0) { "TV tidak menerima tombol remote." }
                                val device = RemoteWire.number(3, 1) + RemoteWire.text(4, "1") + RemoteWire.text(5, BuildConfig.APPLICATION_ID) + RemoteWire.text(6, BuildConfig.VERSION_NAME)
                                RemoteWire.writeFrame(socket.outputStream, RemoteWire.bytes(1, RemoteWire.number(1, features) + RemoteWire.bytes(2, device)))
                            }
                            response.containsKey(2) -> RemoteWire.writeFrame(socket.outputStream, RemoteWire.bytes(2, RemoteWire.number(1, features)))
                            response.containsKey(8) -> RemoteWire.writeFrame(socket.outputStream, RemoteWire.bytes(9, RemoteWire.number(1, RemoteWire.int(RemoteWire.fields(response.getValue(8)), 1))))
                            response.containsKey(40) -> { ready = true; break }
                            response.containsKey(3) -> error("Android TV menolak koneksi remote.")
                        }
                    }
                    check(ready) { "Android TV belum siap menerima tombol." }
                    object : TvCommand {
                        override suspend fun send() = withContext(Dispatchers.IO) {
                            val frame = when {
                                turnOff -> RemoteWire.powerOff()
                                togglePower -> RemoteWire.powerToggle()
                                key != null -> RemoteWire.press(key)
                                else -> RemoteWire.powerOn()
                            }
                            RemoteWire.writeFrame(socket.outputStream, frame)
                        }
                        override fun close() = socket.close()
                    }
                } catch (error: Exception) { socket.close(); throw error }
            }
            "samsung", "lg" -> {
                val token = saved.optString("token")
                val session = connectWs(host, platform, endpoint.first, trust, token, false)
                if (session.second != token && saveUpdated != null) {
                    try {
                        saveUpdated(JSONObject().put("pin", trust.fingerprint()).put("token", session.second))
                    } catch (error: Exception) {
                        session.first.close()
                        throw error
                    }
                }
                object : TvCommand {
                    override suspend fun send() = withContext(Dispatchers.IO) {
                        session.first.resetReadTimeout()
                        if (platform == "samsung") {
                            val payload = when {
                                turnOff -> TvMessages.samsungPowerOff()
                                togglePower -> TvMessages.samsungPowerToggle()
                                key != null -> TvMessages.samsungPress(key)
                                else -> TvMessages.samsungPowerOn()
                            }
                            session.first.send(JSONObject(payload))
                        } else if (turnOff) {
                            // webOS can disconnect before replying when it enters standby.
                            session.first.send(JSONObject(TvMessages.lgPowerOff()))
                        } else if (key == null) {
                            session.first.lgRequest(TvMessages.lgScreenOn())
                        } else if (key.lgButton != null) {
                            val response = session.first.lgRequest(TvMessages.lgGetButtonSocket())
                            val url = TvMessages.lgSecureButtonUrl(host, response.getString("socketPath"))
                            val client = localWsClient(host, endpoint.first, trust)
                            LocalWs(client, Request.Builder().url(url).build(), 8000).use { pointer ->
                                pointer.awaitOpen()
                                pointer.sendText(TvMessages.lgButton(key))
                                pointer.drain()
                            }
                        } else {
                            val muted = if (key == TvRemoteKey.Mute) {
                                val status = session.first.lgRequest(TvMessages.lgAudioStatus())
                                status.opt("mute") as? Boolean ?: error("TV belum memberi status suara.")
                            } else null
                            session.first.lgRequest(TvMessages.lgPress(key, muted))
                        }
                        session.first.drain()
                    }
                    override fun close() = session.first.close()
                }
            }
            else -> error("Platform TV belum didukung.")
        }
    }

    private data class GooglePair(
        val target: TvTarget,
        val socket: SSLSocket,
        val client: RSAPublicKey,
        val server: RSAPublicKey,
        val pin: String,
        val expires: Long,
    )
    private fun startGoogle(target: TvTarget, endpoint: Pair<Network, InetAddress>): GooglePair {
        val trust = LocalTvTrust(null)
        val host = target.settings.tvHost
        val socket = try {
            connectTls(endpoint, 6467, trust, GoogleTvIdentity.Current)
        } catch (e: javax.net.ssl.SSLException) {
            throw IllegalStateException("Sambungan aman ke Android TV ($host) gagal. Perbarui Android TV Remote Service di TV, lalu hubungkan ulang.", e)
        } catch (e: IOException) {
            throw IllegalStateException("Layanan pairing di $host (port 6467) belum bisa dijangkau. Pastikan Android TV Remote Service aktif dan jaringan mengizinkan koneksi antarperangkat.", e)
        }
        try {
            RemoteWire.requestPairingCode(socket.inputStream, socket.outputStream)
            val session = socket.session
            val client = session.localCertificates?.firstOrNull()?.publicKey as? RSAPublicKey
            val server = session.peerCertificates.firstOrNull()?.publicKey as? RSAPublicKey
            check(client != null && server != null) { "TV belum bertukar identitas RSA dengan HP. Periksa Android TV Remote Service." }
            return GooglePair(target, socket, client, server, trust.fingerprint(), SystemClock.elapsedRealtime() + 90_000)
        } catch (e: IOException) {
            socket.close()
            throw IllegalStateException("Android TV ($host) belum menyelesaikan permintaan kode. Mulai ulang TV, lalu tekan Hubungkan TV.", e)
        } catch (error: Exception) { socket.close(); throw error }
    }
    private fun ssl(trust: LocalTvTrust, identity: GoogleTvIdentity? = null): SSLContext {
        val managers = identity?.let { arrayOf(GoogleTvIdentity.load(it)) }
        return SSLContext.getInstance("TLS").apply { init(managers, arrayOf(trust), null) }
    }
    private fun connectTls(endpoint: Pair<Network, InetAddress>, port: Int, trust: LocalTvTrust, identity: GoogleTvIdentity): SSLSocket {
        val factory = try {
            ssl(trust, identity).socketFactory
        } catch (error: java.security.GeneralSecurityException) {
            throw IllegalStateException("HP gagal menyiapkan kunci untuk Android TV. Mulai ulang HP lalu coba lagi.", error)
        } catch (error: java.security.ProviderException) {
            throw IllegalStateException("HP gagal membuat kunci untuk Android TV. Mulai ulang HP lalu coba lagi.", error)
        }
        val plain = endpoint.first.socketFactory.createSocket()
        val socket = try {
            plain.connect(InetSocketAddress(endpoint.second, port), 5000)
            factory.createSocket(plain, endpoint.second.hostAddress, port, true) as SSLSocket
        } catch (error: Exception) {
            plain.close()
            throw error
        }
        try {
            socket.soTimeout = 8000
            socket.startHandshake()
            return socket
        } catch (error: Exception) {
            socket.close()
            if (port == 6467 && error is IOException) {
                throw javax.net.ssl.SSLHandshakeException("Pairing handshake failed").apply { initCause(error) }
            }
            throw error
        }
    }
    private fun localWsClient(host: String, network: Network, trust: LocalTvTrust) =
        OkHttpClient.Builder().socketFactory(network.socketFactory).sslSocketFactory(ssl(trust).socketFactory, trust)
            .hostnameVerifier { name, _ -> name == host }.proxy(Proxy.NO_PROXY).followRedirects(false).followSslRedirects(false)
            .connectTimeout(5, TimeUnit.SECONDS).readTimeout(10, TimeUnit.SECONDS).build()

    private fun connectWs(host: String, platform: String, network: Network, trust: LocalTvTrust, token: String?, pairing: Boolean): Pair<LocalWs, String> {
        val samsung = platform == "samsung"
        val url = (if (samsung) "https://$host:8002/api/v2/channels/samsung.remote.control" else "https://$host:3001/").toHttpUrl().newBuilder()
        if (samsung) {
            url.addQueryParameter("name", Base64.encodeToString("JagaBocil".toByteArray(), Base64.NO_WRAP))
            if (!token.isNullOrEmpty()) url.addQueryParameter("token", token)
        }
        val ws = LocalWs(localWsClient(host, network, trust), Request.Builder().url(url.build()).build(), if (pairing) 45_000 else 8000)
        try {
            if (!samsung) {
                ws.send(JSONObject(TvMessages.lgRegister(token)))
            }
            val response = ws.await { if (samsung) it.optString("event") in listOf("ms.channel.connect", "ms.channel.unauthorized", "ms.channel.timeOut", "ms.error") else it.optString("type") in listOf("registered", "error") }
            val granted = if (samsung) response.optString("event") == "ms.channel.connect" else response.optString("type") == "registered"
            check(granted) { "TV menolak pairing. Setujui JagaBocil pada layar TV, lalu hubungkan ulang." }
            val key = if (samsung) response.optJSONObject("data")?.optString("token").orEmpty() else response.optJSONObject("payload")?.optString("client-key").orEmpty()
            check(key.isNotEmpty() || !token.isNullOrEmpty()) { "TV belum mengirim kunci pairing. Coba hubungkan ulang." }
            return ws to key.ifEmpty { token.orEmpty() }
        } catch (error: Exception) { ws.close(); throw error }
    }
}

/** A TV's self-signed identity is enrolled only after on-screen pairing, then pinned on every connection. */
internal class LocalTvTrust(private val expected: String?) : X509TrustManager {
    @Volatile private var observed: String? = null
    override fun checkServerTrusted(chain: Array<out X509Certificate>, authType: String) {
        if (chain.isEmpty()) throw CertificateException("TV tidak mengirim sertifikat.")
        val pin = MessageDigest.getInstance("SHA-256").digest(chain[0].publicKey.encoded).joinToString("") { "%02x".format(it) }
        val previous = expected ?: observed
        if (previous != null && previous != pin) throw CertificateException("Identitas TV berubah. Hapus pairing lalu hubungkan ulang melalui layar TV.")
        observed = pin
    }
    override fun checkClientTrusted(chain: Array<out X509Certificate>, authType: String) { throw CertificateException("Client identity validation is not supported here") }
    override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
    fun fingerprint() = observed ?: error("Identitas TV belum diterima.")
}

private class LocalWs(private val client: OkHttpClient, request: Request, timeout: Long) : Closeable {
    private val messages = ArrayBlockingQueue<Result<JSONObject>>(32)
    private val closed = CountDownLatch(1)
    private val opened = CountDownLatch(1)
    @Volatile private var connectionReady = false
    private var deadline = SystemClock.elapsedRealtime() + timeout
    private val socket = client.newWebSocket(request, object : WebSocketListener() {
        override fun onOpen(webSocket: WebSocket, response: Response) { connectionReady = true; opened.countDown() }
        override fun onMessage(webSocket: WebSocket, text: String) {
            if (text.length > 65536 || !messages.offer(runCatching { JSONObject(text) })) {
                webSocket.cancel(); messages.offer(Result.failure(IllegalStateException("Pesan TV terlalu besar.")))
            }
        }
        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) { messages.offer(Result.failure(IllegalStateException("TV belum dapat dihubungi. Pastikan TV menyala, IP benar, dan satu jaringan Wi-Fi.", t))); opened.countDown(); closed.countDown() }
        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) { webSocket.close(code, null) }
        override fun onClosed(webSocket: WebSocket, code: Int, reason: String) { messages.offer(Result.failure(IllegalStateException("Koneksi TV ditutup."))); closed.countDown() }
    })
    fun awaitOpen() {
        check(opened.await((deadline - SystemClock.elapsedRealtime()).coerceAtLeast(0), TimeUnit.MILLISECONDS) && connectionReady) {
            "Koneksi tombol LG belum berhasil. Periksa Wi-Fi atau hubungkan ulang TV."
        }
    }
    fun sendText(payload: String) { check(socket.send(payload)) { "Koneksi TV sudah ditutup." } }
    fun send(payload: JSONObject) = sendText(payload.toString())
    fun resetReadTimeout() { deadline = SystemClock.elapsedRealtime() + 8000 }
    fun await(predicate: (JSONObject) -> Boolean): JSONObject {
        repeat(64) {
            val remaining = deadline - SystemClock.elapsedRealtime()
            check(remaining > 0) { "TV belum menjawab. Setujui permintaan di layar TV lalu coba lagi." }
            val message = messages.poll(remaining, TimeUnit.MILLISECONDS)?.getOrThrow() ?: error("TV belum menjawab. Coba hubungkan ulang.")
            if (predicate(message)) return message
        }
        error("TV mengirim terlalu banyak pesan.")
    }
    fun lgRequest(message: String): JSONObject {
        val request = JSONObject(message)
        resetReadTimeout()
        send(request)
        val response = await { it.optString("id") == request.getString("id") }
        val payload = response.optJSONObject("payload")
        check(response.optString("type") == "response" && payload != null && payload.optBoolean("returnValue")) {
            "LG TV menolak perintah. Periksa sumber TV atau pilih Hubungkan ulang TV untuk memperbarui izin."
        }
        return payload
    }
    fun drain() { socket.close(1000, "done"); closed.await(2, TimeUnit.SECONDS); check(socket.queueSize() == 0L) { "Perintah TV belum berhasil terkirim." } }
    override fun close() { socket.cancel(); client.connectionPool.evictAll(); client.dispatcher.executorService.shutdown() }
}

private inline fun <R> Pair<LocalWs, String>.use(block: (Pair<LocalWs, String>) -> R): R = try { block(this) } finally { first.close() }
