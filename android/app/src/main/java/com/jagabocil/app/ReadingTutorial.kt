package com.jagabocil.app

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlin.math.sin

private enum class Demo(val page: Int, val title: String, val hint: String, val action: String) {
    Pair(1, "Hubungkan TV dulu", "Saat pertama masuk sebagai anak, pilih TV di Wi-Fi yang sama dan ikuti petunjuk di layar TV. Yuk, latihan dengan TV contoh.", "Hubungkan TV contoh"),
    Book(2, "TV contoh terhubung", "Sekarang kamu bisa ngaji atau membaca cerita. Yuk, coba satu bacaan pendek.", "Buka buku contoh"),
    Open(2, "Baca satu kalimat", "“Kelinci kecil itu berteduh di bawah pohon.”", "Sudah baca"),
    Mic(3, "Coba rekam bacaanmu", "Di aplikasi, kamu membaca sambil merekam. Di latihan ini, mikrofon HP tetap mati.", "Coba rekam"),
    Recording(3, "Sedang merekam", "Kalau bacaanmu sudah selesai, ketuk tombol di bawah.", "Selesai merekam"),
    Draft(3, "Rekaman siap dikirim", "Kirim contoh ini supaya orang tua bisa memeriksanya.", "Kirim contoh bacaan"),
    Sent(3, "Bacaan terkirim", "Sekarang giliran orang tua mendengarkan bacaan.", "Lihat dari sisi orang tua"),
    Review(4, "Giliran orang tua", "Di HP orang tua, dengarkan rekaman sebelum menyetujui. Anggap ini tugas terakhir anak.", "Setujui tugas terakhir"),
    Permit(4, "Izin TV siap", "Semua tugas sudah disetujui. Coba gunakan satu izin untuk menyalakan TV contoh.", "Nyalakan TV contoh"),
    On(4, "TV contoh menyala!", "Satu izin sudah dipakai. Untuk menonton lagi, selesaikan bacaan berikutnya.", "Selesai"),
}

@Composable internal fun ReadingTutorial(onClose: () -> Unit) {
    var stage by rememberSaveable { mutableStateOf(Demo.Pair) }
    val back = {
        if (stage == Demo.Pair) onClose() else stage = Demo.entries[stage.ordinal - 1]
    }
    BackHandler(onBack = back)
    val scroll = rememberScrollState()
    LaunchedEffect(stage.page) { scroll.scrollTo(0) }
    Column(Modifier.widthIn(max = 520.dp).fillMaxSize().verticalScroll(scroll).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = back) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Kembali") }
            Text("Latihan bersama", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            TextButton(onClick = onClose) { Text("Lewati") }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for (page in 1..Demo.On.page) Spacer(Modifier.weight(1f).height(5.dp)
                .background(if (page <= stage.page) Forest else Soft, CircleShape))
        }
        val accent = when (stage.page) { 2 -> Peach; 3 -> Sky; else -> Mint }
        Box(Modifier.fillMaxWidth().height(188.dp).clip(RoundedCornerShape(28.dp))
            .background(Brush.verticalGradient(listOf(accent.copy(alpha = 0.55f), accent))),
            contentAlignment = Alignment.Center) {
            when (stage.page) {
                2 -> BookScene(stage == Demo.Open)
                3 -> RecordingScene(stage)
                else -> TvScene(stage)
            }
        }
        Text("Langkah ${stage.page} dari ${Demo.On.page}", color = Forest, style = MaterialTheme.typography.labelLarge)
        Column(Modifier.semantics { liveRegion = LiveRegionMode.Polite }, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stage.title, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineMedium,
                color = Ink, fontWeight = FontWeight.Bold)
            Text(stage.hint, style = MaterialTheme.typography.bodyLarge, color = Muted)
        }
        Button(onClick = {
            if (stage == Demo.On) onClose() else stage = Demo.entries[stage.ordinal + 1]
        }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text(stage.action) }
    }
}

@Composable private fun BookScene(open: Boolean) {
    val angle by animateFloatAsState(if (open) -162f else -7f, tween(550), label = "Sampul buku")
    Box(Modifier.size(214.dp, 130.dp).graphicsLayer {
        translationX = -53.dp.toPx() * ((angle + 162f) / 155f)
    }, contentAlignment = Alignment.CenterEnd) {
        Box(Modifier.size(106.dp, 126.dp).background(Forest, RoundedCornerShape(8.dp)).padding(4.dp)
            .background(Cream, RoundedCornerShape(5.dp)).padding(12.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Outlined.WbSunny, null, tint = Forest)
                repeat(4) { line ->
                    Spacer(Modifier.fillMaxWidth(if (line == 3) .6f else 1f).height(4.dp).background(Mint, CircleShape))
                }
            }
        }
        Box(Modifier.size(106.dp, 126.dp).graphicsLayer {
            rotationY = angle
            transformOrigin = TransformOrigin(0f, .5f)
            cameraDistance = 12f * density
            shadowElevation = 3.dp.toPx()
            shape = RoundedCornerShape(8.dp)
        }.background(if (angle < -90f) Cream else Forest, RoundedCornerShape(8.dp)),
            contentAlignment = Alignment.Center) {
            Icon(Icons.AutoMirrored.Outlined.MenuBook, null, Modifier.size(36.dp),
                tint = if (angle < -90f) Mint else Cream)
        }
    }
}

@Composable private fun RecordingScene(stage: Demo) {
    val sent = stage == Demo.Sent
    val flight by animateFloatAsState(if (sent) 1f else 0f, tween(480), label = "Kirim bacaan")
    val phase = if (stage == Demo.Recording) {
        rememberInfiniteTransition(label = "Contoh gelombang suara").animateFloat(
            0f, 6.2832f, infiniteRepeatable(tween(950, easing = LinearEasing)), label = "Gelombang")
    } else null
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.size(74.dp).background(Color.White, CircleShape), contentAlignment = Alignment.Center) {
            Icon(when (stage) {
                Demo.Draft, Demo.Sent -> Icons.AutoMirrored.Outlined.Send
                else -> Icons.Outlined.Mic
            }, null, Modifier.size(40.dp).graphicsLayer {
                translationX = 46.dp.toPx() * flight
                translationY = -12.dp.toPx() * flight
                rotationZ = -10f * flight
            }, tint = Forest)
        }
        Canvas(Modifier.size(168.dp, 34.dp)) {
            val count = 19
            for (i in 0 until count) {
                val x = (i + .5f) * size.width / count
                val wave = if (phase == null) .16f else .18f + .76f * kotlin.math.abs(sin(phase.value + i * .65f))
                val half = size.height * wave / 2f
                drawLine(Forest, Offset(x, center.y - half), Offset(x, center.y + half),
                    strokeWidth = 3.dp.toPx(), cap = StrokeCap.Round)
            }
        }
    }
}

@Composable private fun TvScene(stage: Demo) {
    val light by animateFloatAsState(if (stage == Demo.On) 1f else 0f, tween(480), label = "Layar TV")
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(182.dp, 106.dp).background(Ink, RoundedCornerShape(14.dp)).padding(7.dp)
            .clip(RoundedCornerShape(8.dp)).background(Forest), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize().graphicsLayer { alpha = light }) {
                drawRect(Brush.verticalGradient(listOf(Sky, Butter)))
                drawCircle(Peach, size.height * .19f, Offset(size.width * .72f, size.height * .36f))
                val hills = Path().apply {
                    moveTo(0f, size.height * .82f)
                    quadraticTo(size.width * .27f, size.height * .28f, size.width * .53f, size.height * .81f)
                    quadraticTo(size.width * .74f, size.height * .48f, size.width, size.height * .78f)
                    lineTo(size.width, size.height); lineTo(0f, size.height); close()
                }
                drawPath(hills, Forest)
            }
            val symbol = when (stage) {
                Demo.Pair -> Icons.Outlined.Wifi
                Demo.Review -> Icons.Outlined.Lock
                else -> Icons.Outlined.PowerSettingsNew
            }
            Icon(symbol,
                null, Modifier.size(32.dp).graphicsLayer { alpha = 1f - light }, tint = Cream)
        }
        Spacer(Modifier.size(12.dp, 10.dp).background(Ink))
        Spacer(Modifier.size(72.dp, 5.dp).background(Ink, CircleShape))
    }
}
