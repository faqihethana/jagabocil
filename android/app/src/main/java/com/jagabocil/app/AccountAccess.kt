package com.jagabocil.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Fingerprint
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.People
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable internal fun AccountPicker(vm: AppViewModel, onBiometricLogin: (SavedAccount) -> Unit) {
    Column(
        Modifier.widthIn(max = 480.dp).fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        LibraryHeader(if (vm.loggedIn) "Ganti akun" else "Pilih akun", vm::closeAccountPicker)
        vm.savedAccounts.forEach { account ->
            key(account.id) {
                val current = account.id == vm.activeAccount?.id
                val parent = account.role == "parent"
                val usesBiometric = account.biometricSession != null
                val role = if (parent) "Orang tua" else "Anak"
                val detail = "@${account.username} · $role" + if (current) " · Sedang dipakai" else ""
                Column {
                    TaskLink(
                        account.name, detail, if (parent) Icons.Outlined.People else Icons.Outlined.Mic,
                        if (parent) Mint else Sky, enabled = !current && !vm.busy,
                        trailing = if (usesBiometric && !current) ({
                            Icon(Icons.Outlined.Fingerprint, "Login biometrik")
                        }) else null,
                    ) {
                        if (usesBiometric) onBiometricLogin(account) else vm.openPasswordLogin(account)
                    }
                    if (usesBiometric && !current) {
                        TextButton(onClick = { vm.openPasswordLogin(account) }, enabled = !vm.busy) { Text("Masuk dengan kata sandi") }
                    }
                }
            }
        }
        OutlinedButton(onClick = { vm.openPasswordLogin() }, enabled = !vm.busy, modifier = Modifier.fillMaxWidth()) {
            Text("Tambah akun")
        }
    }
}

@Composable internal fun BiometricSettings(vm: AppViewModel, onEnable: (SavedAccount) -> Unit) {
    val account = vm.activeAccount ?: return
    val enabled = account.biometricSession != null
    Column(
        Modifier.widthIn(max = 480.dp).fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        LibraryHeader("Login biometrik", vm::closeAccountSettings)
        SectionTitle("${account.name} · @${account.username}")
        if (enabled) {
            Text("Login biometrik aktif untuk akun ini di HP ini.")
            OutlinedButton(onClick = vm::disableBiometric, enabled = !vm.busy, modifier = Modifier.fillMaxWidth()) {
                Text("Nonaktifkan login biometrik")
            }
        } else {
            Text("Gunakan sidik jari atau pengenalan wajah yang didukung Android untuk masuk ke akun ini.")
            Text("Siapa pun yang biometriknya terdaftar di HP ini bisa membuka akun ini.", color = Muted)
            Button(onClick = { onEnable(account) }, enabled = !vm.busy, modifier = Modifier.fillMaxWidth()) {
                Text("Aktifkan login biometrik")
            }
        }
    }
}
