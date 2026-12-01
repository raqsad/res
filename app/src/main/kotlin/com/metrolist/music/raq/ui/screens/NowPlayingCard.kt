package com.metrolist.music.raq.ui.screens

import com.metrolist.music.R
import androidx.compose.ui.res.stringResource
import android.content.Context
import android.media.AudioManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.metrolist.music.raq.perf.LocalEffectProfile
import com.metrolist.music.raq.ui.MusicBridge
import com.metrolist.music.raq.ui.components.*
import kotlin.math.roundToInt

private fun clock(ms: Long): String { val s = ms / 1000; return "%d:%02d".format(s / 60, s % 60) }

/**
 * Kartu "sedang diputar" ala Control Center iPhone. Muncul saat mini player di-tap; layar di belakangnya
 * di-blur oleh AppRoot. Tap di luar kartu / geser ke bawah / tombol back = tutup. Tap cover = buka player penuh.
 */
@Composable
fun NowPlayingCard(bridge: MusicBridge, onDismiss: () -> Unit, onOpenFull: () -> Unit, onQueue: () -> Unit) {
    val st by bridge.player.collectAsState()
    val t = st.track
    val profile = LocalEffectProfile.current
    val ctx = LocalContext.current
    val am = remember { ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    val maxVol = remember { am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1) }
    var volume by remember { mutableStateOf(am.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / maxVol) }
    var drag by remember { mutableStateOf<Float?>(null) }
    var shown by remember { mutableStateOf(false) }
    var sleep by remember { mutableStateOf(false) }
    if (sleep) com.metrolist.music.raq.SleepTimerDialog(bridge) { sleep = false }
    LaunchedEffect(Unit) { shown = true }
    val sc by animateFloatAsState(if (shown) 1f else 0.9f, spring(dampingRatio = 0.78f, stiffness = 420f), label = "cardScale")
    val al by animateFloatAsState(if (shown) 1f else 0f, tween(200), label = "cardAlpha")
    val swipe = remember { floatArrayOf(0f) }
    val shape = RoundedCornerShape(38.dp)

    BackHandler(onBack = onDismiss)

    Box(
        Modifier.fillMaxSize()
            .background(Color.Black.copy(alpha = .38f * al)) // tetap gelap walau blur tidak didukung (Android < 12)
            .pointerInput(Unit) { detectTapGestures { onDismiss() } },
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier
                .graphicsLayer { scaleX = sc; scaleY = sc; alpha = al }
                .padding(horizontal = 22.dp).fillMaxWidth().widthIn(max = 420.dp)
                .liquidGlass(shape)
                .background(Color(0xFF48484A).copy(alpha = .45f))
                .pointerInput(Unit) { detectTapGestures { } } // tap di dalam kartu tidak menutup
                .pointerInput(Unit) {
                    detectVerticalDragGestures(
                        onDragStart = { swipe[0] = 0f },
                        onDragEnd = { if (swipe[0] > 90f) onDismiss() },
                        onDragCancel = { swipe[0] = 0f },
                        onVerticalDrag = { c, dy -> c.consume(); swipe[0] += dy },
                    )
                }
                .padding(16.dp),
        ) {
            // Cover besar, kualitas penuh. Tap = buka player penuh.
            val coverShape = RoundedCornerShape(26.dp)
            Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(coverShape).background(Brush.linearGradient(listOf(Color(0xFF3A3A3C), Color(0xFF1C1C1E)))).press(0.98f) { onOpenFull() }) {
                val url = t?.coverUrl
                if (url != null) CoverImage(url, profile, Modifier.fillMaxSize(), null, true)
                else Icon(Icons.Filled.MusicNote, null, tint = Color.White.copy(.5f), modifier = Modifier.align(Alignment.Center).size(72.dp))
            }
            Spacer(Modifier.height(18.dp))
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 4.dp)) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.ui_now_playing), color = Color.White.copy(.5f), fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    Text(t?.title ?: "-", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(t?.artist ?: "", color = Color.White.copy(.6f), fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Box(Modifier.padding(start = 10.dp).press { sleep = true }) {
                    Icon(Icons.Filled.Bedtime, null, tint = Color.White.copy(.85f), modifier = Modifier.size(26.dp))
                    if (com.metrolist.music.raq.SleepTimer.endAtMs > 0L) Box(Modifier.align(Alignment.TopEnd).size(8.dp).clip(androidx.compose.foundation.shape.CircleShape).background(Color(0xFF30D5C8)))
                }
                Icon(
                    if (st.liked) Icons.Filled.Star else Icons.Outlined.StarBorder, null,
                    tint = if (st.liked) Color(0xFFFFD54F) else Color.White.copy(.85f),
                    modifier = Modifier.padding(start = 10.dp).size(28.dp).press { bridge.toggleLike() },
                )
            }
            Spacer(Modifier.height(10.dp))
            val frac = (st.positionMs.toFloat() / st.durationMs.coerceAtLeast(1)).coerceIn(0f, 1f)
            SlimBar(
                value = drag ?: frac,
                onChange = { drag = it },
                onFinish = { drag?.let { bridge.seekTo((it * st.durationMs).toLong()) }; drag = null },
                activeAlpha = .9f,
            )
            val shownMs = ((drag ?: frac) * st.durationMs).toLong()
            Row(Modifier.fillMaxWidth().padding(horizontal = 2.dp)) {
                Text(clock(shownMs), color = Color.White.copy(.6f), fontSize = 12.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                Text("-" + clock((st.durationMs - shownMs).coerceAtLeast(0)), color = Color.White.copy(.6f), fontSize = 12.sp, fontWeight = FontWeight.Medium)
            }
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.FastRewind, null, tint = Color.White, modifier = Modifier.size(44.dp).press { bridge.previous() })
                Icon(
                    if (st.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow, null, tint = Color.White,
                    modifier = Modifier.size(62.dp).press { bridge.togglePlay() },
                )
                Icon(Icons.Filled.FastForward, null, tint = Color.White, modifier = Modifier.size(44.dp).press { bridge.next() })
                Icon(Icons.Filled.QueueMusic, null, tint = Color.White.copy(.8f), modifier = Modifier.size(26.dp).press { onQueue() })
            }
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.VolumeMute, null, tint = Color.White.copy(.6f), modifier = Modifier.size(16.dp))
                SlimBar(
                    value = volume,
                    onChange = {
                        volume = it
                        am.setStreamVolume(AudioManager.STREAM_MUSIC, (it * maxVol).roundToInt(), 0)
                    },
                    onFinish = {},
                    modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
                    activeAlpha = .6f,
                )
                Icon(Icons.Filled.VolumeUp, null, tint = Color.White.copy(.6f), modifier = Modifier.size(16.dp))
            }
            Spacer(Modifier.height(4.dp))
        }
    }
}
