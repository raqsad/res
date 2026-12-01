package com.metrolist.music.raq.ui.screens

import android.os.Build
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.res.stringResource
import com.metrolist.music.R
import com.metrolist.music.raq.RaqPrefs
import com.metrolist.music.raq.perf.EffectLevel
import com.metrolist.music.raq.perf.LocalEffectProfile
import com.metrolist.music.raq.perf.LocalFx
import com.metrolist.music.raq.rememberRaqBool
import com.metrolist.music.raq.rememberRaqString
import com.metrolist.music.raq.ui.*
import com.metrolist.music.raq.ui.components.*
import com.metrolist.music.raq.ui.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.min

/** Satu kata bercap waktu (format LRC "enhanced": <mm:ss.xx>kata). [text] sudah termasuk spasi di belakangnya. */
private data class LrcWord(val ms: Long, val text: String)

/** Satu baris lirik. ms < 0 berarti lirik tanpa cap waktu (tidak tersinkron). [words] terisi bila ada cap waktu per kata. */
private data class LrcLine(val ms: Long, val text: String, val words: List<LrcWord>? = null)

private val TsRe = Regex("\\[(\\d+):(\\d+)(?:[.:](\\d+))?]")
private val WordTagRe = Regex("<(\\d+):(\\d+)(?:[.:](\\d+))?>")
private val MetaRe = Regex("^\\[[a-zA-Z]+:.*]$")

private fun tsMs(mm: String, ss: String, frac: String): Long {
    val f = if (frac.isEmpty()) 0L else frac.padEnd(3, '0').take(3).toLong()
    return mm.toLong() * 60_000 + ss.toLong() * 1000 + f
}

/** Ambil kata-kata berwaktu dari isi baris. null bila baris tidak punya cap waktu per kata. */
private fun parseWords(body: String, offset: Long): List<LrcWord>? {
    val tags = WordTagRe.findAll(body).toList()
    if (tags.size < 2) return null
    val out = ArrayList<LrcWord>()
    for ((k, m) in tags.withIndex()) {
        val end = if (k + 1 < tags.size) tags[k + 1].range.first else body.length
        val t = body.substring(m.range.last + 1, end)
        if (t.isEmpty()) continue
        val (mm, ss, frac) = m.destructured
        out += LrcWord(tsMs(mm, ss, frac) - offset, t)
    }
    return out.takeIf { it.size >= 2 }
}

/** Parse format LRC (banyak cap waktu per baris, [offset:], dan cap waktu per kata <mm:ss.xx>). */
private fun parseLrc(raw: String): List<LrcLine> {
    val offset = Regex("\\[offset:\\s*([+-]?\\d+)]", RegexOption.IGNORE_CASE).find(raw)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
    val out = ArrayList<LrcLine>()
    for (line in raw.lines()) {
        val stamps = TsRe.findAll(line).toList()
        if (stamps.isEmpty()) continue
        val body = line.substring(stamps.last().range.last + 1)
        val words = if (stamps.size == 1) parseWords(body, offset) else null
        val text = (words?.joinToString("") { it.text } ?: body.replace(WordTagRe, "")).trim()
        for (m in stamps) {
            val (mm, ss, frac) = m.destructured
            out += LrcLine(tsMs(mm, ss, frac) - offset, text, words)
        }
    }
    val sorted = out.sortedBy { it.ms }
    // Jeda panjang sebelum lirik pertama: tampilkan titik-titik interlude.
    return if (sorted.isNotEmpty() && sorted.first().ms > 4000 && sorted.first().text.isNotEmpty()) listOf(LrcLine(0, "")) + sorted else sorted
}

/** Lirik polos: buang cap waktu dan baris metadata. */
private fun parsePlain(raw: String): List<LrcLine> =
    raw.lines().map { it.replace(TsRe, "").replace(WordTagRe, "").trim() }
        .filterNot { MetaRe.matches(it) }
        .map { LrcLine(-1, it) }

/** Terjemahan via endpoint publik Google Translate. null = gagal. */
private suspend fun translateAll(texts: List<String>, target: String): Map<Int, String>? = withContext(Dispatchers.IO) {
    runCatching {
        val result = HashMap<Int, String>()
        val idx = texts.indices.filter { texts[it].isNotBlank() }
        var i = 0
        while (i < idx.size) {
            val chunk = ArrayList<Int>(); var len = 0
            while (i < idx.size && (chunk.isEmpty() || len + texts[idx[i]].length < 700)) { chunk += idx[i]; len += texts[idx[i]].length + 1; i++ }
            val q = java.net.URLEncoder.encode(chunk.joinToString("\n") { texts[it].replace("\n", " ") }, "UTF-8")
            val conn = java.net.URL("https://translate.googleapis.com/translate_a/single?client=gtx&sl=auto&tl=$target&dt=t&q=$q")
                .openConnection() as java.net.HttpURLConnection
            conn.connectTimeout = 8000; conn.readTimeout = 8000
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            val arr = org.json.JSONArray(body).getJSONArray(0)
            val sb = StringBuilder()
            for (k in 0 until arr.length()) sb.append(arr.getJSONArray(k).getString(0))
            val parts = sb.toString().split("\n")
            if (parts.size == chunk.size) chunk.forEachIndexed { k, li -> result[li] = parts[k].trim() }
        }
        result.takeIf { it.isNotEmpty() }
    }.getOrNull()
}

private val SizeSp = intArrayOf(24, 30, 36)
private val SizeName = arrayOf("Kecil", "Sedang", "Besar")

private fun fmt(ms: Long): String {
    val t = (ms / 1000).coerceAtLeast(0)
    return "%d:%02d".format(t / 60, t % 60)
}

/** Seberapa jauh baris sudah "dinyanyikan" (0..1). Pakai cap waktu per kata bila ada, kalau tidak linear menurut waktu baris. */
private fun lineProgress(line: LrcLine, endMs: Long, now: Long): Float {
    val text = line.text
    val words = line.words
    if (words != null) {
        val idx = words.indexOfLast { it.ms <= now }
        if (idx < 0) return 0f
        val w = words[idx]
        val wEnd = words.getOrNull(idx + 1)?.ms ?: endMs
        val f = if (wEnd > w.ms) ((now - w.ms).toFloat() / (wEnd - w.ms)).coerceIn(0f, 1f) else 1f
        var before = 0
        for (k in 0 until idx) before += words[k].text.length
        return ((before + f * w.text.length) / text.length.coerceAtLeast(1)).coerceIn(0f, 1f)
    }
    // Baris panjang tidak boleh "merayap" sampai baris berikutnya: batasi durasi isian sesuai panjang teks.
    val dur = (endMs - line.ms).coerceAtMost(text.length * 90L + 600L).coerceAtLeast(1L)
    return ((now - line.ms).toFloat() / dur).coerceIn(0f, 1f)
}

@Composable
fun LyricsScreen(bridge: MusicBridge, onBack: () -> Unit) {
    val gb = rememberGlassBackdrop()
    val on = LocalFx.current.refraction
    CompositionLocalProvider(LocalGlassBackdrop provides (if (on) gb else null)) {
        LyricsScreenBody(bridge, onBack, gb, on)
    }
}

@Composable
private fun LyricsScreenBody(bridge: MusicBridge, onBack: () -> Unit, gb: GlassBackdrop, refract: Boolean) {
    val ctx = LocalContext.current
    // Hanya lagu yang berubah yang memicu recomposition layar ini (bukan posisi tiap 500 ms -> itu penyebab lirik tersendat).
    val track by remember(bridge) { bridge.player.map { it.track }.distinctUntilChanged() }.collectAsState(bridge.player.value.track)
    val profile = LocalEffectProfile.current
    val coverColors = rememberCoverColors(track?.coverUrl, profile, Accent)
    var lines by remember { mutableStateOf<List<LrcLine>>(emptyList()) }
    var failed by remember { mutableStateOf(false) }
    val auto by rememberRaqBool(RaqPrefs.AUTO_LYRICS, true)
    var requested by remember(track?.id) { mutableStateOf(false) }

    var sizeIdx by rememberRaqString("lyrics_size", "1")
    val size = sizeIdx.toIntOrNull()?.coerceIn(0, 2) ?: 1
    var sweep by rememberRaqBool("lyrics_sweep", true)
    var translateOn by rememberRaqBool("lyrics_translate", false)
    var trans by remember { mutableStateOf<Map<Int, String>>(emptyMap()) }
    var translating by remember { mutableStateOf(false) }

    LaunchedEffect(track?.id, auto, requested) {
        lines = emptyList(); failed = false; trans = emptyMap()
        if (!auto && !requested) return@LaunchedEffect
        val raw = runCatching { bridge.lyricsRaw() }.getOrNull()
        val parsed = if (raw != null) parseLrc(raw) else emptyList()
        lines = when {
            parsed.size >= 3 -> parsed
            raw != null -> parsePlain(raw)
            else -> runCatching { bridge.lyrics() }.getOrNull()?.takeIf { it.isNotBlank() }?.let { parsePlain(it) } ?: emptyList()
        }
        if (lines.none { it.text.isNotBlank() }) { lines = emptyList(); failed = true }
    }

    LaunchedEffect(translateOn, lines) {
        if (!translateOn || lines.isEmpty() || trans.isNotEmpty()) return@LaunchedEffect
        translating = true
        val lang = java.util.Locale.getDefault().language.let { if (it == "in") "id" else it }
        val r = translateAll(lines.map { it.text }, lang)
        translating = false
        if (r == null) { Toast.makeText(ctx, "Terjemahan gagal. Cek koneksi internet.", Toast.LENGTH_SHORT).show(); translateOn = false }
        else trans = r
    }

    // Posisi halus: jam sistem + koreksi lembut (lihat SmoothClock), bukan dilempar ke nilai player tiap 500 ms.
    val pos = rememberSmoothPosition(bridge)
    // Waktu yang dipakai lirik = posisi + lead (default 350 ms): sorotan kata & pindah baris tidak lagi terasa telat.
    val manualSync by rememberRaqBool("lyric_manual", false)
    val sync = rememberLyricSync(track?.id)
    val leadState by sync.total
    val posFn = remember(pos, leadState) { { pos.value + leadState } }

    val synced = lines.isNotEmpty() && lines.first().ms >= 0
    val lead = leadState
    val active by remember(lines, lead) { derivedStateOf { if (synced) lines.indexOfLast { it.ms <= pos.value + lead } else -1 } }
    val listState = rememberLazyListState()
    val dragging by listState.interactionSource.collectIsDraggedAsState()
    // Pengguna sedang menggulir sendiri: auto-scroll berhenti, efek blur dimatikan, lanjut otomatis 3,5 detik setelah dilepas.
    var browsing by remember { mutableStateOf(false) }
    LaunchedEffect(dragging) {
        if (dragging) browsing = true
        else if (browsing) { delay(3500); browsing = false }
    }
    val blurOk = Build.VERSION.SDK_INT >= 31 && profile.level == EffectLevel.HIGH

    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().then(if (refract) Modifier.glassSource(gb) else Modifier)) { PlayerBackdrop(track?.coverUrl, coverColors, profile) }

        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            // Header kaca
            Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                CircleBtn(Icons.Filled.KeyboardArrowDown, 42.dp) { onBack() }
                Cover(track?.coverUrl, 44.dp, 10.dp, Modifier.padding(start = 12.dp))
                Column(Modifier.padding(horizontal = 12.dp).weight(1f)) {
                    Text(track?.title ?: "-", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(track?.artist ?: "", color = Color.White.copy(.65f), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (lines.isNotEmpty()) {
                    Row(
                        Modifier.liquidGlass(RoundedCornerShape(50)).padding(horizontal = 14.dp, vertical = 9.dp),
                        horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            Icons.Filled.TextFields, null, tint = Color.White.copy(.9f),
                            modifier = Modifier.size(24.dp).press {
                                val n = (size + 1) % 3; sizeIdx = n.toString()
                                Toast.makeText(ctx, "Ukuran teks: ${SizeName[n]}", Toast.LENGTH_SHORT).show()
                            },
                        )
                        Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) {
                            if (translating) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = Color.White)
                            else Icon(
                                Icons.Filled.Translate, null, tint = if (translateOn) Accent else Color.White.copy(.9f),
                                modifier = Modifier.size(24.dp).press { translateOn = !translateOn },
                            )
                        }
                        if (synced) Icon(
                            Icons.Filled.AutoAwesome, null, tint = if (sweep) Accent else Color.White.copy(.9f),
                            modifier = Modifier.size(24.dp).press {
                                sweep = !sweep
                                Toast.makeText(ctx, if (sweep) "Sorotan kata: nyala" else "Sorotan kata: mati", Toast.LENGTH_SHORT).show()
                            },
                        )
                    }
                }
            }

            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                val vp = maxHeight
                val topPad = vp * 0.20f
                val topPadPx = with(LocalDensity.current) { topPad.toPx() }

                // Auto-scroll halus: baris aktif ditempatkan di ~20% tinggi layar (bukan lompat per item).
                LaunchedEffect(active, lines, browsing) {
                    if (!synced || active < 0 || browsing) return@LaunchedEffect
                    val info = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == active }
                    if (info != null) {
                        val delta = info.offset - topPadPx
                        if (abs(delta) > 1f) listState.animateScrollBy(delta, spring(dampingRatio = 1f, stiffness = 240f))
                    } else listState.scrollToItem(active)
                }

                when {
                    !auto && !requested -> Box(
                        Modifier.align(Alignment.TopCenter).padding(top = 60.dp).press { requested = true }.liquidGlass(RoundedCornerShape(50)).padding(horizontal = 22.dp, vertical = 14.dp),
                    ) { Text(stringResource(R.string.ui_auto_lyrics_is_off_tap_to_load_lyrics), color = Color.White, fontSize = 15.sp) }

                    lines.isNotEmpty() -> LazyColumn(
                        state = listState,
                        contentPadding = PaddingValues(start = 24.dp, end = 24.dp, top = topPad, bottom = vp * 0.6f),
                        modifier = Modifier.fillMaxSize()
                            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                            .drawWithContent {
                                drawContent()
                                // Tepi atas & bawah memudar.
                                drawRect(
                                    Brush.verticalGradient(0f to Color.Transparent, .05f to Color.Black, .88f to Color.Black, .985f to Color.Transparent),
                                    blendMode = BlendMode.DstIn,
                                )
                            },
                    ) {
                        itemsIndexed(lines) { i, line ->
                            LyricLineItem(
                                line = line,
                                dist = if (synced) abs(i - active) else 0,
                                isActive = synced && i == active,
                                fontSp = SizeSp[size], sweep = sweep && synced, synced = synced, browsing = browsing, blurOk = blurOk,
                                endMs = lines.getOrNull(i + 1)?.ms ?: (line.ms + 4000),
                                pos = posFn,
                                luxe = profile.luxe, glow = androidx.compose.ui.graphics.lerp(Color.White, coverColors.base, .35f),
                                translation = trans[i]?.takeIf { translateOn && !it.equals(line.text, true) },
                                onClick = { if (synced) { bridge.seekTo(line.ms.coerceAtLeast(0)); pos.seek(line.ms.coerceAtLeast(0)); browsing = false } },
                            )
                        }
                    }

                    failed -> Box(Modifier.align(Alignment.TopCenter).padding(top = 60.dp).liquidGlass(RoundedCornerShape(24.dp)).padding(horizontal = 24.dp, vertical = 18.dp)) {
                        Text(stringResource(R.string.ui_no_lyrics_found_for_this_song), color = Color.White.copy(.8f), fontSize = 15.sp)
                    }

                    else -> CircularProgressIndicator(Modifier.align(Alignment.TopCenter).padding(top = 60.dp), color = Color.White)
                }
            }
        }

        // Kontrol kaca melayang di bawah: lirik tetap bisa dikendalikan tanpa kembali ke pemutar.
        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                .background(Brush.verticalGradient(0f to Color.Transparent, .45f to Color.Black.copy(.40f), 1f to Color.Black.copy(.62f)))
                .navigationBarsPadding().padding(start = 8.dp, end = 8.dp, top = 28.dp, bottom = 6.dp),
        ) {
            AnimatedVisibility(
                visible = browsing && synced,
                enter = fadeIn() + slideInVertically { it / 2 }, exit = fadeOut() + slideOutVertically { it / 2 },
                modifier = Modifier.align(Alignment.CenterHorizontally),
            ) {
                Row(
                    Modifier.padding(bottom = 10.dp).press(0.95f) { browsing = false }.liquidGlass(RoundedCornerShape(50), tint = Accent.copy(.35f)).padding(horizontal = 18.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Filled.MyLocation, null, tint = Color.White, modifier = Modifier.size(18.dp))
                    Text(stringResource(R.string.ui_jump_to_current_line), color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(start = 8.dp))
                }
            }
            LyricsControls(bridge, pos, sync, showSync = synced && manualSync)
        }
    }
}

@Composable
private fun LyricsControls(bridge: MusicBridge, pos: SmoothPosition, sync: LyricSync, showSync: Boolean) {
    val st by bridge.player.collectAsState()
    var seeking by remember { mutableStateOf<Float?>(null) }
    val dur = st.durationMs.coerceAtLeast(1)
    // Slider & waktu cukup diperbarui 5x/detik; membacanya per frame akan menggambar ulang kontrol 60x/detik.
    val shown by remember(pos) { derivedStateOf { pos.value / 200 * 200 } }
    val frac = seeking ?: (shown.toFloat() / dur).coerceIn(0f, 1f)
    // Kontrol ringkas TANPA kotak kaca besar (dulu menutupi bagian bawah lirik); keterbacaan dijaga gradasi tipis di belakangnya.
    Column(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 0.dp, bottom = 2.dp)) {
        Slider(
            value = frac, onValueChange = { seeking = it },
            onValueChangeFinished = { seeking?.let { bridge.seekTo((it * dur).toLong()); pos.seek((it * dur).toLong()) }; seeking = null },
            colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = Color.White, inactiveTrackColor = Color.White.copy(.25f)),
        )
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(fmt((frac * dur).toLong()), color = Color.White.copy(.65f), fontSize = 12.sp)
            Text("-" + fmt(dur - (frac * dur).toLong()), color = Color.White.copy(.65f), fontSize = 12.sp)
        }
        if (showSync) {
            // Koreksi sinkron untuk lagu ini (disimpan). Lirik telat -> +, lirik kecepatan -> -.
            val off by sync.trackOffset
            val total by sync.total
            Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                Text("−50", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.press(0.9f) { sync.nudge(-50) }.liquidGlass(RoundedCornerShape(14.dp)).padding(horizontal = 14.dp, vertical = 7.dp))
                Text(
                    stringResource(R.string.lyric_sync_song) + (if (off == 0) "" else "  ${if (off > 0) "+" else ""}$off") + "  ·  ${total} ms",
                    color = Color.White.copy(.75f), fontSize = 12.sp,
                    modifier = Modifier.padding(horizontal = 10.dp).press(0.96f) { sync.reset() },
                )
                Text("+50", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.press(0.9f) { sync.nudge(50) }.liquidGlass(RoundedCornerShape(14.dp)).padding(horizontal = 14.dp, vertical = 7.dp))
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 0.dp), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.SkipPrevious, null, tint = Color.White, modifier = Modifier.size(34.dp).press(0.88f) { bridge.previous() })
            Box(Modifier.size(48.dp).press(0.92f) { bridge.togglePlay() }.clip(CircleShape).background(Color.White.copy(.16f)), contentAlignment = Alignment.Center) {
                Icon(if (st.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow, null, tint = Color.White, modifier = Modifier.size(30.dp))
            }
            Icon(Icons.Filled.SkipNext, null, tint = Color.White, modifier = Modifier.size(34.dp).press(0.88f) { bridge.next() })
        }
    }
}

/** Tiga titik interlude: membesar & terang satu per satu selama jeda instrumental. */
@Composable
private fun InterludeDots(progress: () -> Float) {
    Row(Modifier.padding(vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(9.dp)) {
        repeat(3) { i ->
            Box(
                Modifier.size(13.dp)
                    .graphicsLayer {
                        val p = (progress() * 3f - i).coerceIn(0f, 1f)
                        alpha = 0.3f + 0.7f * p
                        val sc = 0.85f + 0.3f * p
                        scaleX = sc; scaleY = sc
                    }
                    .background(Color.White, CircleShape),
            )
        }
    }
}

/**
 * Baris aktif: teks redup di bawah + teks terang di atasnya yang dipotong sesuai kemajuan lagu (kiri ke kanan,
 * per baris tampilan bila teks membungkus). Posisi dibaca di fase gambar, jadi tidak ada recomposition per frame.
 */
@Composable
private fun SweepText(line: LrcLine, endMs: Long, pos: () -> Long, style: TextStyle, luxe: Boolean = false, glow: Color = Color.White) {
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    // Baris yang baru aktif mulai dari putih penuh (sama dengan saat belum aktif) lalu meredup ke dasar sorotan,
    // supaya tidak ada "kedip" redup di frame pertama.
    val baseAlpha = remember { Animatable(1f) }
    LaunchedEffect(Unit) { baseAlpha.animateTo(.38f, tween(320)) }
    Box(Modifier.fillMaxWidth()) {
        Text(line.text, color = Color.White, style = style, onTextLayout = { layout = it }, modifier = Modifier.fillMaxWidth().graphicsLayer { alpha = baseAlpha.value })
        Text(
            line.text, color = Color.White,
            style = style.copy(shadow = Shadow(if (luxe) glow.copy(.9f) else Color.White.copy(.5f), Offset.Zero, if (luxe) 36f else 24f)),
            modifier = Modifier.fillMaxWidth().drawWithContent {
                val l = layout ?: return@drawWithContent
                if (line.text.isEmpty()) return@drawWithContent
                val cur = lineProgress(line, endMs, pos()) * line.text.length
                val curOffset = cur.toInt().coerceIn(0, line.text.length - 1)
                val curLine = l.getLineForOffset(curOffset)
                for (i in 0 until l.lineCount) {
                    val left = l.getLineLeft(i)
                    val right = l.getLineRight(i)
                    val x = when {
                        i < curLine -> right
                        i > curLine -> left
                        else -> {
                            val s = l.getLineStart(i)
                            val e = l.getLineEnd(i)
                            left + (right - left) * ((cur - s) / (e - s).coerceAtLeast(1)).coerceIn(0f, 1f)
                        }
                    }
                    if (x > left) clipRect(left - 24f, l.getLineTop(i) - 8f, x, l.getLineBottom(i) + 8f) { this@drawWithContent.drawContent() }
                }
            },
        )
    }
}

@Composable
private fun LyricLineItem(
    line: LrcLine, dist: Int, isActive: Boolean, fontSp: Int, sweep: Boolean, synced: Boolean, browsing: Boolean, blurOk: Boolean,
    endMs: Long, pos: () -> Long, translation: String?, onClick: () -> Unit, luxe: Boolean = false, glow: Color = Color.White,
) {
    val targetAlpha = when {
        !synced || isActive -> 1f
        browsing -> 0.7f
        else -> (0.55f - 0.1f * (dist - 1).coerceAtLeast(0)).coerceAtLeast(0.22f)
    }
    val alpha by animateFloatAsState(targetAlpha, tween(240), label = "lyricAlpha")
    val scale by animateFloatAsState(
        if (synced && !isActive) 0.92f else if (luxe && synced) 1.03f else 1f,
        spring(dampingRatio = 0.8f, stiffness = 420f), label = "lyricScale",
    )
    val density = LocalDensity.current.density
    val fxIntensity = LocalFx.current.intensity
    // Gaya Apple Music: makin jauh dari baris aktif, makin buram (hanya HP kelas atas, Android 12+).
    val blurTarget = if (blurOk && synced && !isActive && !browsing) min(dist, 3) * 1.6f * density * (fxIntensity / 0.7f) else 0f
    val blur by animateFloatAsState(blurTarget, tween(400), label = "lyricBlur")

    val style = TextStyle(fontSize = fontSp.sp, lineHeight = (fontSp * 1.28f).sp, fontWeight = FontWeight.Bold)
    Column(
        Modifier.fillMaxWidth()
            .graphicsLayer {
                this.alpha = alpha; scaleX = scale; scaleY = scale
                transformOrigin = TransformOrigin(0f, .5f)
                if (blur > 0.5f) renderEffect = BlurEffect(blur, blur, TileMode.Decal)
            }
            // HIGH: cahaya lembut warna album di belakang baris aktif.
            .then(
                if (luxe && isActive && synced) Modifier.drawBehind {
                    val c = Offset(size.width * .30f, size.height / 2f)
                    drawCircle(Brush.radialGradient(listOf(glow.copy(.26f), Color.Transparent), center = c, radius = size.width * .75f), size.width * .75f, c)
                } else Modifier,
            )
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, enabled = synced) { onClick() }
            .padding(vertical = 11.dp),
    ) {
        when {
            line.text.isEmpty() -> {
                // Interlude: hanya tampil kalau jedanya cukup panjang.
                if (synced && endMs - line.ms >= 2500) {
                    InterludeDots { if (isActive) ((pos() - line.ms).toFloat() / (endMs - line.ms).coerceAtLeast(1)).coerceIn(0f, 1f) else 0f }
                } else Spacer(Modifier.height(8.dp))
            }
            isActive && sweep -> SweepText(line, endMs, pos, style, luxe, glow)
            else -> Text(line.text, color = Color.White, style = if (isActive) style.copy(shadow = Shadow(if (luxe) glow.copy(.8f) else Color.White.copy(.4f), Offset.Zero, if (luxe) 30f else 20f)) else style, modifier = Modifier.fillMaxWidth())
        }
        if (translation != null) {
            Text(translation, color = Color.White.copy(.7f), fontSize = (fontSp * 0.6f).sp, lineHeight = (fontSp * 0.78f).sp, modifier = Modifier.fillMaxWidth().padding(top = 4.dp))
        }
    }
}
