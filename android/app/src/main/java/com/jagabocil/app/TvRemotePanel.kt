package com.jagabocil.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Input
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jagabocil.app.TvRemoteKey.*

internal enum class TvPower { Toggle, On, Off }

private val Shell = Color(0xFF162726)
private val KeyFace = Color(0xFF344644)
private val KeyText = Color(0xFFF4FAF6)
private val Accent = Color(0xFF9DEAD0)

@Composable internal fun TvRemotePanel(
    tv: TvSettings?,
    enabled: Boolean,
    timed: Boolean,
    canPowerOn: Boolean,
    onPower: (TvPower) -> Unit,
    onKey: (TvRemoteKey) -> Unit,
) {
    var numbers by rememberSaveable(tv?.tvHost, tv?.tvPlatform, tv?.tvBrand) { mutableStateOf(false) }
    val shape = RoundedCornerShape(40.dp)
    Column(
        Modifier.widthIn(max = 340.dp).fillMaxWidth().shadow(7.dp, shape)
            .background(Brush.verticalGradient(listOf(Color(0xFF253A38), Shell)), shape)
            .border(1.dp, Color(0xFF465956), shape).padding(horizontal = 16.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        RemotePower(tv, enabled, timed, canPowerOn, onPower, onKey)
        if (tv?.wakeOnly == true) return@Column

        if (numbers) NumberPad(enabled, onKey)
        else DirectionPad(enabled, onKey)

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            RemoteKey(Back, Icons.AutoMirrored.Rounded.ArrowBack, enabled, onKey)
            RemoteKey(Home, Icons.Rounded.Home, enabled, onKey, Modifier.width(80.dp), face = Forest)
            RemoteKey(Menu, Icons.Rounded.Menu, enabled, onKey)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceAround, verticalAlignment = Alignment.CenterVertically) {
            Rocker("VOL", VolumeUp, VolumeDown, enabled, onKey)
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    RemoteKey(Info, Icons.Rounded.Info, enabled, onKey)
                    if (tv == null || Captions.availableFor(tv)) {
                        RemoteKey(Captions, Icons.Rounded.ClosedCaption, enabled, onKey)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    RemoteKey(Mute, Icons.AutoMirrored.Rounded.VolumeOff, enabled, onKey)
                    KeyCap(if (numbers) "Tombol arah" else "Tombol angka", true, { numbers = !numbers }, face = if (numbers) Forest else KeyFace) {
                        if (numbers) Icon(Icons.Rounded.Gamepad, null, tint = Accent)
                        else Text("123", color = Accent, fontWeight = FontWeight.Bold)
                    }
                }
            }
            Rocker("CH", ChannelUp, ChannelDown, enabled, onKey)
        }
        Row(
            Modifier.fillMaxWidth().background(Color.Black.copy(alpha = 0.22f), CircleShape),
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            RemoteKey(Rewind, Icons.Rounded.FastRewind, enabled, onKey, face = Color.Transparent)
            RemoteKey(Play, Icons.Rounded.PlayArrow, enabled, onKey, face = Color.Transparent)
            RemoteKey(Pause, Icons.Rounded.Pause, enabled, onKey, face = Color.Transparent)
            RemoteKey(Stop, Icons.Rounded.Stop, enabled, onKey, face = Color.Transparent)
            RemoteKey(FastForward, Icons.Rounded.FastForward, enabled, onKey, face = Color.Transparent)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            ColorKey(Red, Color(0xFFFF726D), enabled, onKey)
            ColorKey(Green, Color(0xFF57D798), enabled, onKey)
            ColorKey(Yellow, Color(0xFFFFD661), enabled, onKey)
            ColorKey(Blue, Color(0xFF69B4FF), enabled, onKey)
        }
    }
}

@Composable private fun RemotePower(
    tv: TvSettings?, enabled: Boolean, timed: Boolean, canPowerOn: Boolean,
    onPower: (TvPower) -> Unit, onKey: (TvRemoteKey) -> Unit,
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = if (tv?.wakeOnly == true) Arrangement.Center else Arrangement.SpaceBetween) {
        if (tv == null || tv.supportsToggle && !timed) {
            KeyCap("Power", enabled && canPowerOn, { onPower(TvPower.Toggle) }, face = Color(0xFFC54448)) {
                Icon(Icons.Rounded.PowerSettingsNew, null, tint = Color.White)
            }
        }
        if (tv != null && !tv.infrared) {
            Row(Modifier.background(KeyFace, CircleShape), verticalAlignment = Alignment.CenterVertically) {
                KeyCap("Nyalakan TV", enabled && canPowerOn, { onPower(TvPower.On) }, face = Color.Transparent) {
                    Text(if (tv.wakeOnly) "Nyalakan TV" else "Nyala", Modifier.padding(horizontal = 10.dp),
                        color = Accent, style = MaterialTheme.typography.labelLarge)
                }
                if (!tv.wakeOnly) {
                    VerticalDivider(Modifier.height(20.dp), color = Color.White.copy(alpha = 0.25f))
                    KeyCap("Matikan TV", enabled, { onPower(TvPower.Off) }, face = Color.Transparent) {
                        Text("Mati", Modifier.padding(horizontal = 10.dp), color = Color(0xFFFFB0A8),
                            style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }
        if (tv?.wakeOnly != true) RemoteKey(TvRemoteKey.Input, Icons.AutoMirrored.Rounded.Input, enabled, onKey)
    }
}

@Composable private fun DirectionPad(enabled: Boolean, onKey: (TvRemoteKey) -> Unit) {
    Box(
        Modifier.size(192.dp).shadow(5.dp, CircleShape)
            .background(Brush.verticalGradient(listOf(Color(0xFF435855), KeyFace)), CircleShape)
            .border(1.dp, Color(0xFF506562), CircleShape),
    ) {
        RemoteKey(Up, Icons.Rounded.KeyboardArrowUp, enabled, onKey, Modifier.align(Alignment.TopCenter).size(60.dp), Color.Transparent)
        RemoteKey(Down, Icons.Rounded.KeyboardArrowDown, enabled, onKey, Modifier.align(Alignment.BottomCenter).size(60.dp), Color.Transparent)
        RemoteKey(Left, Icons.AutoMirrored.Rounded.KeyboardArrowLeft, enabled, onKey, Modifier.align(Alignment.CenterStart).size(60.dp), Color.Transparent)
        RemoteKey(Right, Icons.AutoMirrored.Rounded.KeyboardArrowRight, enabled, onKey, Modifier.align(Alignment.CenterEnd).size(60.dp), Color.Transparent)
        KeyCap(Ok.label, enabled, { onKey(Ok) }, Modifier.align(Alignment.Center).size(72.dp).border(5.dp, Shell, CircleShape), Accent) {
            Text("OK", style = MaterialTheme.typography.titleMedium, color = Shell)
        }
    }
}

private val digits = listOf(listOf(One, Two, Three), listOf(Four, Five, Six), listOf(Seven, Eight, Nine), listOf(Zero))

@Composable private fun NumberPad(enabled: Boolean, onKey: (TvRemoteKey) -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        digits.forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                row.forEach { key ->
                    KeyCap(key.label, enabled, { onKey(key) }, Modifier.width(60.dp), Color.Transparent) {
                        Text(key.label, color = KeyText, style = MaterialTheme.typography.titleLarge)
                    }
                }
            }
        }
    }
}

@Composable private fun Rocker(label: String, up: TvRemoteKey, down: TvRemoteKey, enabled: Boolean, onKey: (TvRemoteKey) -> Unit) {
    Column(Modifier.background(KeyFace, CircleShape), horizontalAlignment = Alignment.CenterHorizontally) {
        RemoteKey(up, Icons.Rounded.Add, enabled, onKey, Modifier.width(58.dp), Color.Transparent)
        Text(label, color = Accent, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
        RemoteKey(down, Icons.Rounded.Remove, enabled, onKey, Modifier.width(58.dp), Color.Transparent)
    }
}

@Composable private fun ColorKey(key: TvRemoteKey, color: Color, enabled: Boolean, onKey: (TvRemoteKey) -> Unit) {
    KeyCap(key.label, enabled, { onKey(key) }, face = Color.Transparent) {
        Box(Modifier.size(36.dp, 12.dp).background(color, CircleShape))
    }
}

@Composable private fun RemoteKey(
    key: TvRemoteKey, icon: ImageVector, enabled: Boolean, onKey: (TvRemoteKey) -> Unit,
    modifier: Modifier = Modifier, face: Color = KeyFace,
) {
    KeyCap(key.label, enabled, { onKey(key) }, modifier, face) {
        Icon(icon, null, tint = KeyText)
    }
}

@Composable private fun KeyCap(
    label: String, enabled: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier,
    face: Color = KeyFace, content: @Composable () -> Unit,
) {
    Box(
        modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)
            .alpha(if (enabled) 1f else 0.4f).clip(CircleShape).background(face)
            .semantics { contentDescription = label }
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { content() }
}
