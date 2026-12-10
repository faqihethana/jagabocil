package com.jagabocil.app

import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

class TvMessagesTest {
    @Test fun samsungSendsDiscretePowerOnRatherThanToggle() {
        val message = Json.parseToJsonElement(TvMessages.samsungPowerOn()).jsonObject
        assertEquals("ms.remote.control", message.getValue("method").jsonPrimitive.content)
        val params = message.getValue("params").jsonObject
        assertEquals("KEY_POWERON", params.getValue("DataOfCmd").jsonPrimitive.content)
        assertEquals("Click", params.getValue("Cmd").jsonPrimitive.content)
        assertEquals("SendRemoteKey", params.getValue("TypeOfRemote").jsonPrimitive.content)
    }
    @Test fun lgRequestsScreenOnAndChecksPairingThroughRegistration() {
        val command = Json.parseToJsonElement(TvMessages.lgScreenOn()).jsonObject
        assertEquals("request", command.getValue("type").jsonPrimitive.content)
        assertEquals("ssap://com.webos.service.tvpower/power/turnOnScreen", command.getValue("uri").jsonPrimitive.content)
        val fresh = Json.parseToJsonElement(TvMessages.lgRegister(null)).jsonObject.getValue("payload").jsonObject
        assertFalse(fresh.containsKey("client-key"))
        assertEquals("PROMPT", fresh.getValue("pairingType").jsonPrimitive.content)
        val saved = Json.parseToJsonElement(TvMessages.lgRegister("test-local-key")).jsonObject.getValue("payload").jsonObject
        assertEquals("test-local-key", saved.getValue("client-key").jsonPrimitive.content)
        assertEquals(setOf("CONTROL_POWER", "CONTROL_TV_SCREEN", "CONTROL_AUDIO", "CONTROL_INPUT_TV"), saved.getValue("manifest").jsonObject.getValue("permissions").jsonArray.map { it.jsonPrimitive.content }.toSet())
    }

    @Test fun everydayKeysEncodeDistinctCommandsAcrossTransports() {
        fun decodeIr(pattern: IntArray) = (0 until 32).fold(0L) { code, bit ->
            (code shl 1) or (if (pattern[3 + bit * 2] == 1690) 1L else 0L)
        }
        fun verify(key: TvRemoteKey, android: Int, samsung: String, lgPath: String, samsungIr: Long, lgIr: Long) {
            val frame = RemoteWire.fields(RemoteWire.fields(RemoteWire.press(key)).getValue(10))
            assertEquals(android, RemoteWire.int(frame, 1))
            assertEquals(3, RemoteWire.int(frame, 2))
            val click = Json.parseToJsonElement(TvMessages.samsungPress(key)).jsonObject
            assertEquals(samsung, click.getValue("params").jsonObject.getValue("DataOfCmd").jsonPrimitive.content)
            val lg = Json.parseToJsonElement(TvMessages.lgPress(key, false)).jsonObject
            assertEquals("ssap://$lgPath", lg.getValue("uri").jsonPrimitive.content)
            assertEquals(key == TvRemoteKey.Mute, "payload" in lg)
            assertEquals(samsungIr, decodeIr(IrCodes.pattern("samsung", key)))
            assertEquals(lgIr, decodeIr(IrCodes.pattern("lg", key)))
        }
        verify(TvRemoteKey.VolumeDown, 25, "KEY_VOLDOWN", "audio/volumeDown", 0xE0E0D02F, 0x20DFC03F)
        verify(TvRemoteKey.VolumeUp, 24, "KEY_VOLUP", "audio/volumeUp", 0xE0E0E01F, 0x20DF40BF)
        verify(TvRemoteKey.Mute, 164, "KEY_MUTE", "audio/setMute", 0xE0E0F00F, 0x20DF906F)
        verify(TvRemoteKey.ChannelDown, 167, "KEY_CHDOWN", "tv/channelDown", 0xE0E008F7, 0x20DF807F)
        verify(TvRemoteKey.ChannelUp, 166, "KEY_CHUP", "tv/channelUp", 0xE0E048B7, 0x20DF00FF)
    }

    @Test fun lgMuteTogglesOnlyFromKnownState() {
        for (muted in listOf(false, true)) {
            val message = Json.parseToJsonElement(TvMessages.lgPress(TvRemoteKey.Mute, muted)).jsonObject
            assertEquals(!muted, message.getValue("payload").jsonObject.getValue("mute").jsonPrimitive.boolean)
        }
        assertTrue(runCatching { TvMessages.lgPress(TvRemoteKey.Mute) }.isFailure)
    }
}
