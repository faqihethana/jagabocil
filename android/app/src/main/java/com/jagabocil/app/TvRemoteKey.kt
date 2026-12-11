package com.jagabocil.app

import android.view.KeyEvent

/** Buttons for a TV that is already on. Power uses the account-specific flow. */
enum class TvRemoteKey(
    val label: String,
    val androidCode: Int,
    val samsungKey: String,
    val samsungIr: Long?,
    val lgIr: Long?,
    val lgUri: String? = null,
    val lgButton: String? = null,
) {
    VolumeDown("Volume −", KeyEvent.KEYCODE_VOLUME_DOWN, "KEY_VOLDOWN", 0xE0E0D02F, 0x20DFC03F, "audio/volumeDown"),
    VolumeUp("Volume +", KeyEvent.KEYCODE_VOLUME_UP, "KEY_VOLUP", 0xE0E0E01F, 0x20DF40BF, "audio/volumeUp"),
    Mute("Bisukan / bunyikan", KeyEvent.KEYCODE_VOLUME_MUTE, "KEY_MUTE", 0xE0E0F00F, 0x20DF906F, "audio/setMute"),
    ChannelDown("Saluran −", KeyEvent.KEYCODE_CHANNEL_DOWN, "KEY_CHDOWN", 0xE0E008F7, 0x20DF807F, "tv/channelDown"),
    ChannelUp("Saluran +", KeyEvent.KEYCODE_CHANNEL_UP, "KEY_CHUP", 0xE0E048B7, 0x20DF00FF, "tv/channelUp"),
    Up("Atas", KeyEvent.KEYCODE_DPAD_UP, "KEY_UP", 0xE0E006F9, 0x20DF02FD, lgButton = "UP"),
    Down("Bawah", KeyEvent.KEYCODE_DPAD_DOWN, "KEY_DOWN", 0xE0E08679, 0x20DF827D, lgButton = "DOWN"),
    Left("Kiri", KeyEvent.KEYCODE_DPAD_LEFT, "KEY_LEFT", 0xE0E0A659, 0x20DFE01F, lgButton = "LEFT"),
    Right("Kanan", KeyEvent.KEYCODE_DPAD_RIGHT, "KEY_RIGHT", 0xE0E046B9, 0x20DF609F, lgButton = "RIGHT"),
    Ok("OK", KeyEvent.KEYCODE_DPAD_CENTER, "KEY_ENTER", 0xE0E016E9, 0x20DF22DD, lgButton = "ENTER"),
    Back("Kembali", KeyEvent.KEYCODE_BACK, "KEY_RETURN", 0xE0E01AE5, 0x20DF14EB, lgButton = "BACK"),
    Home("Home TV", KeyEvent.KEYCODE_HOME, "KEY_HOME", 0xE0E09E61, 0x20DF3EC1, lgButton = "HOME"),
    Menu("Menu", KeyEvent.KEYCODE_MENU, "KEY_MENU", 0xE0E058A7, 0x20DFC23D, lgButton = "MENU"),
    Input("Sumber", KeyEvent.KEYCODE_TV_INPUT, "KEY_SOURCE", 0xE0E0807F, 0x20DFD02F, lgButton = "INPUT"),
    Info("Info", KeyEvent.KEYCODE_INFO, "KEY_INFO", 0xE0E0F807, 0x20DF55AA, lgButton = "INFO"),
    Captions("Subtitle", KeyEvent.KEYCODE_CAPTIONS, "KEY_SUB_TITLE", 0xE0E0A45B, null, lgButton = "CC"),
    Play("Putar", KeyEvent.KEYCODE_MEDIA_PLAY, "KEY_PLAY", 0xE0E0E21D, 0x20DF0DF2, lgButton = "PLAY"),
    Pause("Jeda", KeyEvent.KEYCODE_MEDIA_PAUSE, "KEY_PAUSE", 0xE0E052AD, 0x20DF5DA2, lgButton = "PAUSE"),
    Stop("Stop", KeyEvent.KEYCODE_MEDIA_STOP, "KEY_STOP", 0xE0E0629D, 0x20DF8D72, lgButton = "STOP"),
    Rewind("Mundur", KeyEvent.KEYCODE_MEDIA_REWIND, "KEY_REWIND", 0xE0E0A25D, 0x20DFF10E, lgButton = "REWIND"),
    FastForward("Maju", KeyEvent.KEYCODE_MEDIA_FAST_FORWARD, "KEY_FF", 0xE0E012ED, 0x20DF718E, lgButton = "FASTFORWARD"),
    One("1", KeyEvent.KEYCODE_1, "KEY_1", 0xE0E020DF, 0x20DF8877, lgButton = "1"),
    Two("2", KeyEvent.KEYCODE_2, "KEY_2", 0xE0E0A05F, 0x20DF48B7, lgButton = "2"),
    Three("3", KeyEvent.KEYCODE_3, "KEY_3", 0xE0E0609F, 0x20DFC837, lgButton = "3"),
    Four("4", KeyEvent.KEYCODE_4, "KEY_4", 0xE0E010EF, 0x20DF28D7, lgButton = "4"),
    Five("5", KeyEvent.KEYCODE_5, "KEY_5", 0xE0E0906F, 0x20DFA857, lgButton = "5"),
    Six("6", KeyEvent.KEYCODE_6, "KEY_6", 0xE0E050AF, 0x20DF6897, lgButton = "6"),
    Seven("7", KeyEvent.KEYCODE_7, "KEY_7", 0xE0E030CF, 0x20DFE817, lgButton = "7"),
    Eight("8", KeyEvent.KEYCODE_8, "KEY_8", 0xE0E0B04F, 0x20DF18E7, lgButton = "8"),
    Nine("9", KeyEvent.KEYCODE_9, "KEY_9", 0xE0E0708F, 0x20DF9867, lgButton = "9"),
    Zero("0", KeyEvent.KEYCODE_0, "KEY_0", 0xE0E08877, 0x20DF08F7, lgButton = "0"),
    Red("Merah", KeyEvent.KEYCODE_PROG_RED, "KEY_RED", 0xE0E036C9, 0x20DF4EB1, lgButton = "RED"),
    Green("Hijau", KeyEvent.KEYCODE_PROG_GREEN, "KEY_GREEN", 0xE0E028D7, 0x20DF8E71, lgButton = "GREEN"),
    Yellow("Kuning", KeyEvent.KEYCODE_PROG_YELLOW, "KEY_YELLOW", 0xE0E0A857, 0x20DFC639, lgButton = "YELLOW"),
    Blue("Biru", KeyEvent.KEYCODE_PROG_BLUE, "KEY_BLUE", 0xE0E06897, 0x20DF8679, lgButton = "BLUE"),
    ;

    internal fun availableFor(child: Child) = when (child.tvTransport) {
        "infrared" -> when (child.tvBrand) {
            "samsung" -> samsungIr != null
            "lg" -> lgIr != null
            else -> false
        }
        "wifi" -> supportsTvWatchTimer(child.tvTransport, child.tvPlatform)
        else -> false
    }
}
