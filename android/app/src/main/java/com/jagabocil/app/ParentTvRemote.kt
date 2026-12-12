package com.jagabocil.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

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
        if (target != null) RemoteTvName(vm, target, connected)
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
                    val name = vm.tvName(profile.tvTarget())
                    Text(if (name == null) "Pakai TV ${profile.name}" else "$name · ${profile.name}")
                }
            }
        }

        if (tv?.wakeOnly == true) Text("Wake-on-LAN mendukung fungsi nyalakan TV.", color = Muted)
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            TvRemotePanel(tv, connected && !busy, timed, !needsAlarm, vm::parentPower, vm::pressTvKey)
        }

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
        vm.saveParentTv(TvSettings("none", "wifi", found.platform.id, found.host, mac), found.name)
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
