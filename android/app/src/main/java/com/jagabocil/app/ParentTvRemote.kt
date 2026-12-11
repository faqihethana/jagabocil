package com.jagabocil.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.PowerSettingsNew
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

internal enum class ParentTvPower { Toggle, On, Off }

@Composable internal fun ParentTvRemote(vm: AppViewModel, child: Child?, children: List<Child>) {
    val target = if (child == null) vm.parentTvTarget else child.takeUnless { it.awaitsTv }?.tvTarget()
    val tv = target?.settings
    val busy = vm.busy
    val connected = target != null && if (tv?.infrared == true) vm.infrared.available else vm.tvRemote.paired(target)
    val timed = child?.tvWatchMinutes != null
    val needsAlarm = timed && !vm.tvAlarmAllowed
    var choosing by rememberSaveable { mutableStateOf(false) }
    var searching by rememberSaveable { mutableStateOf(false) }
    var manual by rememberSaveable { mutableStateOf(false) }

    Column(
        Modifier.widthIn(max = 480.dp).fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        LibraryHeader(if (child == null) "Remote TV" else "Remote TV · ${child.name}", vm::leaveParentTvRemote)
        child?.let { TvWatchStatus(vm, it) }
        tv?.let {
            val name = if (it.infrared) "Infrared ${it.tvBrand.uppercase()}"
                else DiscoveryPlatform.entries.firstOrNull { platform -> platform.id == it.tvPlatform }?.label ?: "Wake-on-LAN"
            Text(name, color = Muted)
        }
        ParentRemotePower(tv, connected && !busy, timed, needsAlarm, vm::parentPower)
        if (needsAlarm && connected) TvAlarmAccess(vm)

        when {
            child != null && target == null -> {
                Button(onClick = vm::openParentTvRemote, enabled = !busy) { Text("Pilih TV di HP ini") }
                TextButton(onClick = { vm.screen = "settings:${child.id}" }, enabled = !busy) { Text("Pilih TV untuk profil ${child.name}") }
            }
            target?.settings?.infrared == true && !connected -> {
                Text("HP ini perlu IR blaster untuk mengirim sinyal infrared.", color = Muted)
                if (child != null) TextButton(onClick = vm::openParentTvRemote, enabled = !busy) { Text("Pilih TV lewat Wi-Fi") }
            }
            target != null && !connected -> {
                Text("Nyalakan TV dengan remote fisik dan sambungkan HP ke Wi-Fi yang sama.", color = Muted)
                Button(onClick = vm::pairParentTv, enabled = !busy) { Text("Hubungkan TV") }
            }
        }
        if (child == null && (target == null || choosing)) {
            OutlinedButton(onClick = { searching = true }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                Text("Cari TV di Wi-Fi")
            }
            TextButton(onClick = { manual = !manual }, enabled = !busy) {
                Text(if (manual) "Tutup pilihan manual" else "Masukkan IP atau pilih infrared")
            }
            if (manual) TvSettingsEditor(vm, tv) { settings ->
                choosing = false
                manual = false
                vm.saveParentTv(settings)
            }
            children.filterNot { it.awaitsTv }.forEach { profile ->
                TextButton(onClick = { vm.openProfileTvRemote(profile) }, enabled = !busy) {
                    Text("Pakai TV ${profile.name}")
                }
            }
        }

        if (tv?.wakeOnly == true) Text("Wake-on-LAN mendukung fungsi nyalakan TV.", color = Muted)
        else ParentRemoteButtons(tv, connected && !busy, vm::pressParentTvKey)

        if (target != null && tv?.infrared == false && !tv.wakeOnly && connected) {
            TextButton(onClick = vm::pairParentTv, enabled = !busy) { Text("Hubungkan ulang TV") }
        }
        if (child == null && target != null) {
            TextButton(onClick = { choosing = !choosing; manual = false }, enabled = !busy) {
                Text(if (choosing) "Tutup pilihan TV" else "Ganti TV")
            }
        }
    }
    if (searching) TvDiscoveryDialog(vm, onDismiss = { searching = false }) { found ->
        searching = false
        choosing = false
        val mac = tv?.takeIf { it.tvHost == found.host && it.tvPlatform == found.platform.id }?.tvMac.orEmpty()
        vm.saveParentTv(TvSettings("none", "wifi", found.platform.id, found.host, mac))
    }
}

@Composable internal fun ParentRemotePower(
    tv: TvSettings?, connected: Boolean, timed: Boolean, needsAlarm: Boolean,
    onPower: (ParentTvPower) -> Unit,
) {
    if (tv == null || tv.supportsToggle && !timed) {
        Button(onClick = { onPower(ParentTvPower.Toggle) }, enabled = connected, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            Icon(Icons.Outlined.PowerSettingsNew, contentDescription = null)
            Text("Power", modifier = Modifier.padding(start = 8.dp))
        }
    }
    if (tv != null && !tv.infrared) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { onPower(ParentTvPower.On) }, enabled = connected && !needsAlarm,
                modifier = Modifier.weight(1f).heightIn(min = 48.dp)) { Text("Nyalakan TV") }
            if (!tv.wakeOnly) {
                OutlinedButton(onClick = { onPower(ParentTvPower.Off) }, enabled = connected,
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp)) { Text("Matikan TV") }
            }
        }
    }
}

@Composable internal fun ParentRemoteButtons(tv: TvSettings?, enabled: Boolean, onKey: (TvRemoteKey) -> Unit) {
    RemoteRow(tv, enabled, onKey, null, TvRemoteKey.Up, null)
    RemoteRow(tv, enabled, onKey, TvRemoteKey.Left, TvRemoteKey.Ok, TvRemoteKey.Right)
    RemoteRow(tv, enabled, onKey, null, TvRemoteKey.Down, null)
    RemoteRow(tv, enabled, onKey, TvRemoteKey.Back, TvRemoteKey.Home, TvRemoteKey.Menu)
    RemoteRow(tv, enabled, onKey, TvRemoteKey.Input, TvRemoteKey.Info, TvRemoteKey.Captions)

    RemoteRow(tv, enabled, onKey, TvRemoteKey.VolumeDown, TvRemoteKey.VolumeUp)
    RemoteRow(tv, enabled, onKey, TvRemoteKey.Mute)
    RemoteRow(tv, enabled, onKey, TvRemoteKey.ChannelDown, TvRemoteKey.ChannelUp)
    RemoteRow(tv, enabled, onKey, TvRemoteKey.One, TvRemoteKey.Two, TvRemoteKey.Three)
    RemoteRow(tv, enabled, onKey, TvRemoteKey.Four, TvRemoteKey.Five, TvRemoteKey.Six)
    RemoteRow(tv, enabled, onKey, TvRemoteKey.Seven, TvRemoteKey.Eight, TvRemoteKey.Nine)
    RemoteRow(tv, enabled, onKey, null, TvRemoteKey.Zero, null)

    SectionTitle("Pemutaran")
    RemoteRow(tv, enabled, onKey, TvRemoteKey.Play, TvRemoteKey.Pause, TvRemoteKey.Stop)
    RemoteRow(tv, enabled, onKey, TvRemoteKey.Rewind, TvRemoteKey.FastForward)
    SectionTitle("Tombol warna")
    RemoteRow(tv, enabled, onKey, TvRemoteKey.Red, TvRemoteKey.Green)
    RemoteRow(tv, enabled, onKey, TvRemoteKey.Yellow, TvRemoteKey.Blue)
}

@Composable private fun RemoteRow(tv: TvSettings?, enabled: Boolean, onKey: (TvRemoteKey) -> Unit, vararg keys: TvRemoteKey?) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        keys.forEach { key ->
            if (key == null || tv != null && !key.availableFor(tv)) Spacer(Modifier.weight(1f))
            else OutlinedButton(onClick = { onKey(key) }, enabled = enabled,
                modifier = Modifier.weight(1f).heightIn(min = 48.dp)) { Text(key.label) }
        }
    }
}

@Composable internal fun TvAlarmAccess(vm: AppViewModel) {
    val context = LocalContext.current
    Text("Izinkan Alarm & pengingat supaya HP bisa mematikan TV pada waktunya.", color = Muted)
    OutlinedButton(onClick = {
        vm.tvAlarmPermissionIntent()?.let { intent ->
            runCatching { context.startActivity(intent) }.onFailure { vm.message = "Buka Alarm & pengingat di pengaturan Android dan izinkan JagaBocil." }
        }
    }, enabled = !vm.busy) { Text("Izinkan alarm") }
}

@Composable internal fun TvWatchStatus(vm: AppViewModel, child: Child) {
    vm.tvOffAt(child)?.let { Text("TV dijadwalkan mati ${time(it)}", color = Muted, style = MaterialTheme.typography.bodyMedium) }
}
