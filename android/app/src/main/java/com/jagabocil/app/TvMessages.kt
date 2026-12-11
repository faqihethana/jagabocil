package com.jagabocil.app

import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl

object TvMessages {
    fun samsungPowerOn() = samsungClick("KEY_POWERON")
    fun samsungPowerOff() = samsungClick("KEY_POWEROFF")
    fun samsungPowerToggle() = samsungClick("KEY_POWER")
    fun samsungPress(key: TvRemoteKey) = samsungClick(key.samsungKey)
    private fun samsungClick(code: String) = buildJsonObject {
        put("method", "ms.remote.control")
        putJsonObject("params") { put("Cmd", "Click"); put("DataOfCmd", code); put("Option", "false"); put("TypeOfRemote", "SendRemoteKey") }
    }.toString()
    fun lgScreenOn() = lgRequest("power", "com.webos.service.tvpower/power/turnOnScreen")
    fun lgPowerOff() = lgRequest("power", "system/turnOff")
    fun lgGetButtonSocket() = lgRequest("button-socket", "com.webos.service.networkinput/getPointerInputSocket")
    fun lgButton(key: TvRemoteKey) = "type:button\nname:${requireNotNull(key.lgButton)}\n\n"
    internal fun lgSecureButtonUrl(host: String, socketPath: String): HttpUrl {
        val advertised = when {
            socketPath.startsWith("wss://") -> "https://${socketPath.removePrefix("wss://")}".toHttpUrl()
            socketPath.startsWith("ws://") -> "http://${socketPath.removePrefix("ws://")}".toHttpUrl()
            else -> error("Alamat tombol LG tidak valid.")
        }
        require(advertised.host == host && advertised.port in setOf(3000, 3001) &&
            advertised.username.isEmpty() && advertised.password.isEmpty() && advertised.fragment == null &&
            advertised.encodedPath.startsWith("/resources/")) { "Alamat tombol LG berbeda dari TV yang dipasangkan." }
        return "https://$host:3001/".toHttpUrl().newBuilder()
            .encodedPath(advertised.encodedPath).encodedQuery(advertised.encodedQuery).build()
    }
    fun lgAudioStatus() = lgRequest("audio-status", "audio/getStatus")
    fun lgPress(key: TvRemoteKey, currentlyMuted: Boolean? = null): String {
        val mute = if (key == TvRemoteKey.Mute) !requireNotNull(currentlyMuted) else null
        return lgRequest("remote", requireNotNull(key.lgUri), mute)
    }
    private fun lgRequest(id: String, uri: String, mute: Boolean? = null) = buildJsonObject {
        put("id", id)
        put("type", "request")
        put("uri", "ssap://$uri")
        if (mute != null) putJsonObject("payload") { put("mute", mute) }
    }.toString()
    fun lgRegister(token: String?) = buildJsonObject {
        put("id", "register"); put("type", "register")
        putJsonObject("payload") {
            put("pairingType", "PROMPT"); put("forcePairing", false)
            putJsonObject("manifest") {
                put("manifestVersion", 1); put("appVersion", "0.2.0")
                put("permissions", buildJsonArray {
                    add("CONTROL_POWER")
                    add("CONTROL_TV_SCREEN")
                    add("CONTROL_AUDIO")
                    add("CONTROL_INPUT_TV")
                    add("CONTROL_INPUT_JOYSTICK")
                    add("CONTROL_MOUSE_AND_KEYBOARD")
                })
            }
            if (!token.isNullOrEmpty()) put("client-key", token)
        }
    }.toString()
}
