package com.metrolist.music.raq.ui.screens

import com.metrolist.music.R
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.metrolist.music.raq.WrappedStore
import com.metrolist.music.raq.ui.components.*
import com.metrolist.music.raq.ui.theme.*

private fun fmtDur(sec: Long): String {
    val h = sec / 3600
    val m = (sec % 3600) / 60
    return when {
        h > 0 -> "$h jam $m mnt"
        m > 0 -> "$m mnt"
        else -> if (sec > 0) "<1 mnt" else "0 mnt"
    }
}

@Composable
fun WrappedScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    var version by remember { mutableStateOf(0) }
    val entries = remember(version) { WrappedStore.flush(ctx); WrappedStore.all(ctx) }
    val totalSec = entries.sumOf { it.sec }
    val topSongs = entries.sortedWith(compareByDescending<WrappedStore.Entry> { it.plays }.thenByDescending { it.sec }).take(5)
    val artists = entries.groupBy { it.artist.split(",").first().trim().ifEmpty { "-" } }
        .map { (a, l) -> Triple(a, l.sumOf { it.sec }, l.sumOf { it.plays }) }
        .sortedByDescending { it.second }
    val since = WrappedStore.since(ctx).takeIf { it > 0 }?.let { java.text.SimpleDateFormat("d MMM yyyy", java.util.Locale.getDefault()).format(java.util.Date(it)) }

    Column(Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 170.dp)) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Icon(Icons.Filled.ChevronLeft, null, tint = Color.White, modifier = Modifier.align(Alignment.CenterStart).size(30.dp).press { onBack() })
            Text(stringResource(R.string.ui_music_wrapped), color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
        }
        Spacer(Modifier.height(20.dp))

        // Kartu utama: total waktu dengar.
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp))
                .background(Brush.linearGradient(listOf(Accent, Color(0xFF5B5BD6))))
                .padding(22.dp),
        ) {
            Text(stringResource(R.string.ui_total_listening_time), color = Color.White.copy(.85f), fontSize = 14.sp)
            Text(fmtDur(totalSec), color = Color.White, fontSize = 36.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 6.dp))
            Text(since?.let { "Dihitung sejak $it" } ?: "Mulai putar lagu untuk melihat statistikmu", color = Color.White.copy(.75f), fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
        }

        if (entries.isEmpty()) return@Column

        // Kartu bagikan (rasio Stories): pilih warna, lihat pratinjau, lalu bagikan ke Instagram / TikTok / WhatsApp.
        var paletteIdx by remember { mutableStateOf(0) }
        val texts = WrappedCard.Texts(
            stringResource(R.string.wrapped_card_title), stringResource(R.string.wrapped_minutes),
            stringResource(R.string.wrapped_summary, entries.sumOf { it.plays }, artists.size),
            stringResource(R.string.wrapped_top_artists), stringResource(R.string.wrapped_top_songs), stringResource(R.string.wrapped_footer),
        )
        val card = remember(entries, paletteIdx, texts.title, texts.minutes) {
            WrappedCard.render(texts, WrappedCard.palettes[paletteIdx], totalSec / 60, artists.map { it.first }, topSongs.map { it.title to it.artist })
        }
        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            WrappedCard.palettes.forEachIndexed { i, p ->
                Box(
                    Modifier.size(if (i == paletteIdx) 38.dp else 30.dp).clip(androidx.compose.foundation.shape.CircleShape)
                        .background(Brush.linearGradient(listOf(Color(p.a), Color(p.c))))
                        .press { paletteIdx = i },
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        androidx.compose.foundation.Image(
            bitmap = card.asImageBitmap(), contentDescription = null,
            modifier = Modifier.fillMaxWidth(0.72f).align(Alignment.CenterHorizontally).aspectRatio(9f / 16f).clip(RoundedCornerShape(24.dp)),
        )
        Spacer(Modifier.height(14.dp))
        val shareTitle = stringResource(R.string.wrapped_share)
        val shareFail = stringResource(R.string.wrapped_share_fail)
        Glass(Modifier.fillMaxWidth(), radius = 26.dp, onClick = { WrappedCard.share(ctx, card, shareTitle, shareFail) }) {
            Text(shareTitle, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, modifier = Modifier.align(Alignment.Center).padding(vertical = 16.dp))
        }

        Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            StatCard("Lagu diputar", entries.sumOf { it.plays }.toString(), Modifier.weight(1f))
            StatCard("Artis berbeda", artists.size.toString(), Modifier.weight(1f))
        }

        Text(stringResource(R.string.ui_favorite_artists), color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 26.dp, bottom = 8.dp))
        artists.take(5).forEachIndexed { i, (name, sec, plays) ->
            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("${i + 1}", color = if (i == 0) Accent else Color.White.copy(.6f), fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(30.dp))
                Column(Modifier.weight(1f)) {
                    Text(name, color = Color.White, fontSize = 16.sp, fontWeight = if (i == 0) FontWeight.Bold else FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${fmtDur(sec)} \u00B7 $plays putaran", color = Color.White.copy(.6f), fontSize = 13.sp)
                }
            }
        }

        Text(stringResource(R.string.ui_favorite_songs), color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 26.dp, bottom = 8.dp))
        topSongs.forEachIndexed { i, e ->
            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("${i + 1}", color = if (i == 0) Accent else Color.White.copy(.6f), fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(30.dp))
                Cover(e.cover, 52.dp, 4.dp)
                Column(Modifier.padding(start = 12.dp).weight(1f)) {
                    Text(e.title, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${e.artist} \u00B7 ${e.plays}x \u00B7 ${fmtDur(e.sec)}", color = Color.White.copy(.6f), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }

        Text(
            "Reset statistik", color = Color.White.copy(.5f), fontSize = 13.sp,
            modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 30.dp).press { WrappedStore.reset(ctx); version++ }.padding(8.dp),
        )
    }
}

@Composable
private fun StatCard(label: String, value: String, modifier: Modifier) {
    Column(modifier.clip(RoundedCornerShape(12.dp)).background(Color.White.copy(.08f)).padding(16.dp)) {
        Text(value, color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold)
        Text(label, color = Color.White.copy(.65f), fontSize = 13.sp)
    }
}
