package com.jagabocil.app

import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

object TvMessages {
    fun samsungPowerOn() = samsungClick("KEY_POWERON")
    fun samsungPress(key: TvRemoteKey) = samsungClick(key.samsungKey)
    private fun samsungClick(code: String) = buildJsonObject {
        put("method", "ms.remote.control")
        putJsonObject("params") { put("Cmd", "Click"); put("DataOfCmd", code); put("Option", "false"); put("TypeOfRemote", "SendRemoteKey") }
    }.toString()
    fun lgScreenOn() = lgRequest("power", "com.webos.service.tvpower/power/turnOnScreen")
    fun lgAudioStatus() = lgRequest("audio-status", "audio/getStatus")
    fun lgPress(key: TvRemoteKey, currentlyMuted: Boolean? = null): String {
        val mute = if (key == TvRemoteKey.Mute) !requireNotNull(currentlyMuted) else null
        return lgRequest("remote", key.lgUri, mute)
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
                })
            }
            if (!token.isNullOrEmpty()) put("client-key", token)
        }
    }.toString()
}
