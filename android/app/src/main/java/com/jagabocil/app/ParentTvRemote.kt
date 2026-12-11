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
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

@Composable internal fun ParentTvRemote(vm: AppViewModel, child: Child) {
    val infrared = child.tvTransport == "infrared"
    val wakeOnly = child.tvTransport == "wifi" && child.tvPlatform == "wol"
    val linked = !child.awaitsTv && if (infrared) vm.infrared.available else vm.tvRemote.paired(child)
    Column(
        Modifier.widthIn(max = 480.dp).fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        LibraryHeader("Remote TV · ${child.name}", {
            if (!vm.busy) { vm.cancelTvPair(); vm.screen = "child-profile:${child.id}" }
        })
        TvWatchStatus(vm, child)
        when {
            child.awaitsTv -> Text("Pilih TV di pengaturan profil ${child.name} untuk memakai remote.")
            infrared && !linked -> Text("HP ini perlu IR blaster untuk profil infrared. Kamu juga bisa memilih koneksi Wi-Fi.")
            !linked -> {
                Text("Nyalakan TV dan sambungkan HP ini ke Wi-Fi yang sama, lalu ikuti petunjuk di layar TV.")
                Button(onClick = { vm.pairTv(child) }, enabled = !vm.busy) { Text("Hubungkan TV") }
            }
            else -> {
                if (infrared) Text("Arahkan IR blaster HP ke TV.", color = Muted)
                val needsAlarm = child.tvWatchMinutes != null && !vm.tvAlarmAllowed
                if (needsAlarm) TvAlarmAccess(vm)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { vm.parentPower(child.id, on = true) }, enabled = !vm.busy && !needsAlarm,
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                        Text(if (infrared) "Power" else "Nyalakan TV")
                    }
                    if (!infrared && !wakeOnly) {
                        OutlinedButton(onClick = { vm.parentPower(child.id, on = false) }, enabled = !vm.busy,
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp)) { Text("Matikan TV") }
                    }
                }
                if (wakeOnly) Text("Wake-on-LAN mendukung fungsi nyalakan TV.", color = Muted)
                else ParentRemoteButtons(vm, child)
                if (!infrared && !wakeOnly) {
                    TextButton(onClick = { vm.pairTv(child) }, enabled = !vm.busy) { Text("Hubungkan ulang TV") }
                }
            }
        }
        TextButton(onClick = { vm.screen = "settings:${child.id}" }, enabled = !vm.busy) { Text("Pengaturan TV") }
    }
}

@Composable private fun ParentRemoteButtons(vm: AppViewModel, child: Child) {
    SectionTitle("Navigasi")
    RemoteRow(vm, child, null, TvRemoteKey.Up, null)
    RemoteRow(vm, child, TvRemoteKey.Left, TvRemoteKey.Ok, TvRemoteKey.Right)
    RemoteRow(vm, child, null, TvRemoteKey.Down, null)
    RemoteRow(vm, child, TvRemoteKey.Back, TvRemoteKey.Home, TvRemoteKey.Menu)
    RemoteRow(vm, child, TvRemoteKey.Input, TvRemoteKey.Info, TvRemoteKey.Captions)

    SectionTitle("Suara dan saluran")
    RemoteRow(vm, child, TvRemoteKey.VolumeDown, TvRemoteKey.VolumeUp)
    RemoteRow(vm, child, TvRemoteKey.Mute)
    RemoteRow(vm, child, TvRemoteKey.ChannelDown, TvRemoteKey.ChannelUp)
    RemoteRow(vm, child, TvRemoteKey.One, TvRemoteKey.Two, TvRemoteKey.Three)
    RemoteRow(vm, child, TvRemoteKey.Four, TvRemoteKey.Five, TvRemoteKey.Six)
    RemoteRow(vm, child, TvRemoteKey.Seven, TvRemoteKey.Eight, TvRemoteKey.Nine)
    RemoteRow(vm, child, null, TvRemoteKey.Zero, null)

    SectionTitle("Pemutaran")
    RemoteRow(vm, child, TvRemoteKey.Play, TvRemoteKey.Pause, TvRemoteKey.Stop)
    RemoteRow(vm, child, TvRemoteKey.Rewind, TvRemoteKey.FastForward)

    SectionTitle("Tombol warna")
    RemoteRow(vm, child, TvRemoteKey.Red, TvRemoteKey.Green)
    RemoteRow(vm, child, TvRemoteKey.Yellow, TvRemoteKey.Blue)
}

@Composable private fun RemoteRow(vm: AppViewModel, child: Child, vararg keys: TvRemoteKey?) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        keys.forEach { key ->
            if (key == null || !key.availableFor(child)) Spacer(Modifier.weight(1f))
            else OutlinedButton(onClick = { vm.pressParentTvKey(child.id, key) }, enabled = !vm.busy,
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
