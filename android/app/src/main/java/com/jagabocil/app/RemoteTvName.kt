package com.jagabocil.app

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Tv
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException

@Composable internal fun RemoteTvName(vm: AppViewModel, target: TvTarget, paired: Boolean) {
    val tv = target.settings
    val platform = when {
        tv.infrared -> "Infrared ${tv.tvBrand.uppercase()}"
        tv.wakeOnly -> "Wake-on-LAN"
        else -> DiscoveryPlatform.entries.firstOrNull { it.id == tv.tvPlatform }?.label ?: "TV"
    }
    val name = vm.tvName(target)
    var editing by remember(target) { mutableStateOf(false) }
    LaunchedEffect(target, paired, name) {
        if (!paired || name != null || tv.tvHost.isBlank()) return@LaunchedEffect
        val devices = try {
            vm.discoverTvs()
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            return@LaunchedEffect
        }
        val match = devices.firstOrNull { it.host == tv.tvHost && it.platform.id == tv.tvPlatform }
        if (match != null && vm.tvName(target) == null) vm.saveTvName(target, match.name)
    }

    if (editing) {
        var input by remember(target) { mutableStateOf(name.orEmpty()) }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(input, { input = it.take(64) }, singleLine = true,
                modifier = Modifier.weight(1f), label = { Text("Nama TV di HP ini") })
            TextButton(onClick = {
                vm.saveTvName(target, input)
                editing = false
            }, enabled = input.isNotBlank()) { Text("Simpan") }
            IconButton(onClick = { editing = false }) { Icon(Icons.Outlined.Close, "Batal") }
        }
        return
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically) {
        IconTile(Icons.Outlined.Tv, if (paired) Mint else Sky, Modifier.size(44.dp))
        Column(Modifier.weight(1f)) {
            Text(name ?: platform, style = MaterialTheme.typography.titleMedium,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
            val detail = listOfNotNull(
                platform.takeIf { name != null && name != platform },
                tv.tvHost.ifBlank { null },
            ).joinToString(" · ")
            if (detail.isNotEmpty()) Text(detail, color = Muted, style = MaterialTheme.typography.bodySmall)
        }
        IconButton(onClick = { editing = true }, enabled = !vm.busy) {
            Icon(Icons.Outlined.Edit, "Ubah nama TV", tint = Forest)
        }
    }
}
