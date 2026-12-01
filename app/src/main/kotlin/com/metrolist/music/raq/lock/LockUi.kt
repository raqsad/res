package com.metrolist.music.raq.lock

import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.metrolist.music.raq.perf.LocalEffectProfile
import com.metrolist.music.raq.ui.MusicBridge
import com.metrolist.music.raq.ui.components.CoverImage
import com.metrolist.music.raq.ui.components.liquidGlass
import com.metrolist.music.raq.ui.components.press
import com.metrolist.music.raq.ui.components.rememberCoverColors
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private data class LyricLine(val ms: Long, val text: String)

private val StampRe = Regex("\\[(\\d+):(\\d+)(?:[.:](\\d+))?]")
private val WordRe = Regex("<\\d+:\\d+(?:[.:]\\d+)?>")

private fun parseLrc(raw: String?): List<LyricLine> {
    if (raw.isNullOrBlank()) return emptyList()
    val out = ArrayList<LyricLine>()
    for (line in raw.lines()) {
        val st = StampRe.findAll(line).toList()
        if (st.isEmpty()) continue
        val text = line.substring(st.last().range.last + 1).replace(WordRe, "").trim()
        for (m in st) {
            val (mm, ss, fr) = m.destructured
            out += LyricLine(mm.toLong() * 60_000 + ss.toLong() * 1000 + (fr.padEnd(3, '0').take(3).toLongOrNull() ?: 0L), text)
        }
    }
    return out.sortedBy { it.ms }
}

private fun clock(ms: Long): String { val s = ms / 1000; return "%d:%02d".format(s / 60, s % 60) }

/**
 * Layar kunci penuh ala iPhone (iOS 26): jam besar, cover besar di tengah dengan latar warna cover, kartu pemutar kaca
 * (judul, artis, titik tiga -> Mode lirik / Favorit, progress, prev/play/next), serta senter dan kamera di bawah.
 * Geser ke atas = buka kunci (meminta PIN / sidik jari seperti biasa).
 */
@Composable
internal fun LockScreenContent(b: MusicBridge, onUnlock: () -> Unit, onTorch: () -> Unit, onCamera: () -> Unit) {
    val st by b.player.collectAsState()
    val t = st.track ?: return
    val profile = LocalEffectProfile.current
    val cc = rememberCoverColors(t.coverUrl, profile, Color(0xFF2C2C2E))
    val tint by animateColorAsState(cc.base, tween(600), label = "lockTint")
    val lyricsMode = remember { mutableStateOf(false) }
    var lines by remember(t.id) { mutableStateOf<List<LyricLine>>(emptyList()) }
    // Lirik dari DB (offline OK); kosong -> coba lagi tiap 15 detik.
    LaunchedEffect(t.id) {
        lines = parseLrc(runCatching { b.lyricsRaw() }.getOrNull())
        while (lines.isEmpty()) { delay(15_000); lines = parseLrc(runCatching { b.lyricsRaw() }.getOrNull()) }
    }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { now = System.currentTimeMillis(); delay(10_000) } }
    var drag by remember { mutableFloatStateOf(0f) }
    val scale by animateFloatAsState(if (st.isPlaying) 1f else .86f, spring(dampingRatio = .65f, stiffness = Spring.StiffnessLow), label = "artScale")
    val id = Locale("id", "ID")

    Box(
        Modifier.fillMaxSize()
            .background(Brush.verticalGradient(listOf(lerp(tint, Color.White, .14f), lerp(tint, Color.Black, .55f))))
            .pointerInput(Unit) {
                detectVerticalDragGestures(onDragEnd = { if (drag < -200f) onUnlock(); drag = 0f }, onDragCancel = { drag = 0f }) { _, dy -> drag += dy }
            },
    ) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
            Spacer(Modifier.height(28.dp))
            Text(SimpleDateFormat("EEEE, d MMMM", id).format(Date(now)), color = Color.White.copy(.85f), fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            Text(SimpleDateFormat("HH:mm", id).format(Date(now)), color = Color.White.copy(.95f), fontSize = 84.sp, fontWeight = FontWeight.Bold)
            Box(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 34.dp, vertical = 8.dp), contentAlignment = Alignment.Center) {
                Crossfade(lyricsMode.value, label = "lockArt") { lyr ->
                    if (lyr) LyricsPane(lines, st.positionMs)
                    else Box(
                        Modifier.fillMaxWidth(.94f).aspectRatio(1f)
                            .graphicsLayer { scaleX = scale; scaleY = scale }
                            .shadow(28.dp, RoundedCornerShape(26.dp)).clip(RoundedCornerShape(26.dp))
                            .background(Color.White.copy(.08f)),
                    ) { t.coverUrl?.let { CoverImage(it, profile, Modifier.fillMaxSize(), null, true) } }
                }
            }
            Controls(b, lyricsMode)
            Row(Modifier.fillMaxWidth().padding(horizontal = 40.dp, vertical = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                RoundIcon(Icons.Filled.FlashlightOn) { onTorch() }
                Text("Geser ke atas untuk membuka", color = Color.White.copy(.55f), fontSize = 12.sp, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
                RoundIcon(Icons.Filled.CameraAlt) { onCamera() }
            }
        }
    }
}

@Composable
private fun RoundIcon(icon: ImageVector, onClick: () -> Unit) {
    Box(Modifier.size(50.dp).clip(CircleShape).background(Color.Black.copy(.35f)).press { onClick() }, contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = Color.White, modifier = Modifier.size(24.dp))
    }
}

@Composable
private fun LyricsPane(lines: List<LyricLine>, posMs: Long) {
    val cur = remember(lines, posMs) { lines.indexOfLast { it.ms <= posMs + 150 }.coerceAtLeast(0) }
    val list = rememberLazyListState()
    LaunchedEffect(cur) { if (lines.isNotEmpty()) list.animateScrollToItem((cur - 1).coerceAtLeast(0)) }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        if (lines.isEmpty()) {
            Text("Lirik tidak tersedia", color = Color.White.copy(.65f), fontSize = 16.sp)
        } else LazyColumn(state = list, userScrollEnabled = false, modifier = Modifier.fillMaxSize()) {
            itemsIndexed(lines) { i, l ->
                Text(
                    l.text.ifBlank { "\u2022 \u2022 \u2022" },
                    color = Color.White.copy(if (i == cur) 1f else .38f),
                    fontSize = if (i == cur) 26.sp else 22.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Start,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                )
            }
        }
    }
}

@Composable
private fun Controls(b: MusicBridge, lyricsMode: MutableState<Boolean>) {
    val st by b.player.collectAsState()
    val t = st.track ?: return
    var menu by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(34.dp)
    Column(
        Modifier.padding(horizontal = 14.dp).fillMaxWidth().liquidGlass(shape)
            .background(Color(0xFF48484A).copy(alpha = .35f)).padding(horizontal = 20.dp, vertical = 16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(t.title, color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(t.artist, color = Color.White.copy(.65f), fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Box(
                Modifier.size(34.dp).clip(CircleShape).background(Color.White.copy(if (menu) .35f else .18f)).press { menu = !menu },
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Filled.MoreHoriz, null, tint = Color.White, modifier = Modifier.size(22.dp)) }
        }
        if (menu) {
            Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                MenuChip(
                    if (lyricsMode.value) Icons.Filled.MusicNote else Icons.Filled.Lyrics,
                    if (lyricsMode.value) "Mode pemutar" else "Mode lirik", Modifier.weight(1f),
                ) { lyricsMode.value = !lyricsMode.value; menu = false }
                MenuChip(Icons.Filled.Star, if (st.liked) "Favorit \u2713" else "Favorit", Modifier.weight(1f)) { b.toggleLike(); menu = false }
            }
        }
        Spacer(Modifier.height(12.dp))
        val frac = (st.positionMs.toFloat() / st.durationMs.coerceAtLeast(1)).coerceIn(0f, 1f)
        Box(Modifier.fillMaxWidth().height(5.dp).clip(CircleShape).background(Color.White.copy(.25f))) {
            Box(Modifier.fillMaxWidth(frac).fillMaxHeight().background(Color.White.copy(.9f)))
        }
        Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
            Text(clock(st.positionMs), color = Color.White.copy(.6f), fontSize = 11.sp, modifier = Modifier.weight(1f))
            Text("-" + clock((st.durationMs - st.positionMs).coerceAtLeast(0)), color = Color.White.copy(.6f), fontSize = 11.sp)
        }
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.FastRewind, null, tint = Color.White, modifier = Modifier.size(40.dp).press { b.previous() })
            Icon(if (st.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow, null, tint = Color.White, modifier = Modifier.size(54.dp).press { b.togglePlay() })
            Icon(Icons.Filled.FastForward, null, tint = Color.White, modifier = Modifier.size(40.dp).press { b.next() })
        }
    }
}

@Composable
private fun MenuChip(icon: ImageVector, text: String, modifier: Modifier, onClick: () -> Unit) {
    Row(
        modifier.clip(RoundedCornerShape(16.dp)).background(Color.White.copy(.16f)).press { onClick() }.padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center,
    ) {
        Icon(icon, null, tint = Color.White, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text(text, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}
