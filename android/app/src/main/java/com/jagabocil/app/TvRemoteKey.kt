package com.jagabocil.app

import android.view.KeyEvent

/** Controls for a TV that is already on. Power uses the separate reading permit flow. */
enum class TvRemoteKey(
    val label: String,
    val androidCode: Int,
    val samsungKey: String,
    val samsungIr: Long,
    val lgIr: Long,
    val lgUri: String,
) {
    VolumeDown("Volume −", KeyEvent.KEYCODE_VOLUME_DOWN, "KEY_VOLDOWN", 0xE0E0D02F, 0x20DFC03F, "audio/volumeDown"),
    VolumeUp("Volume +", KeyEvent.KEYCODE_VOLUME_UP, "KEY_VOLUP", 0xE0E0E01F, 0x20DF40BF, "audio/volumeUp"),
    Mute("Bisukan / bunyikan", KeyEvent.KEYCODE_VOLUME_MUTE, "KEY_MUTE", 0xE0E0F00F, 0x20DF906F, "audio/setMute"),
    ChannelDown("Saluran −", KeyEvent.KEYCODE_CHANNEL_DOWN, "KEY_CHDOWN", 0xE0E008F7, 0x20DF807F, "tv/channelDown"),
    ChannelUp("Saluran +", KeyEvent.KEYCODE_CHANNEL_UP, "KEY_CHUP", 0xE0E048B7, 0x20DF00FF, "tv/channelUp"),
}
