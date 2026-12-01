package com.metrolist.music.raq.ui.components

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.metrolist.music.raq.perf.EffectProfile
import com.metrolist.music.raq.ui.MusicBridge
import kotlinx.coroutines.delay

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

private fun clockText(ms: Long): String { val s = (ms / 1000).coerceAtLeast(0); return "%d:%02d".format(s / 60, s % 60) }

/**
 * Video layar penuh (landscape). Memakai [VideoSurface] yang sama (audio tetap dari player utama), dibuka di Dialog
 * tanpa tepi dengan bar sistem disembunyikan. Ketuk layar untuk menampilkan / menyembunyikan kontrol (otomatis hilang
 * setelah 3 detik). Keluar lewat tombol kecilkan atau tombol Kembali; orientasi dikembalikan seperti semula.
 * Video diberi rasio 16:9 dan diletakkan di tengah (letterbox) supaya tidak melar di layar yang lebih lebar.
 */
@Composable
fun VideoFullscreen(
    bridge: MusicBridge,
    videoId: String,
    title: String,
    artist: String,
    posterUrl: String?,
    maxHeight: Int,
    profile: EffectProfile,
    onExit: () -> Unit,
    onClosed: (VideoClosed) -> Unit,
) {
    val ctx = LocalContext.current
    DisposableEffect(Unit) {
        val act = ctx.findActivity()
        val old = act?.requestedOrientation ?: ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        act?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        onDispose { act?.requestedOrientation = old }
    }
    Dialog(
        onDismissRequest = onExit,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        val view = LocalView.current
        SideEffect {
            (view.parent as? DialogWindowProvider)?.window?.let { w ->
                WindowCompat.setDecorFitsSystemWindows(w, false)
                WindowInsetsControllerCompat(w, w.decorView).apply {
                    hide(WindowInsetsCompat.Type.systemBars())
                    systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                }
            }
        }
        val st by bridge.player.collectAsState()
        var showControls by remember { mutableStateOf(true) }
        var bump by remember { mutableIntStateOf(0) }
        LaunchedEffect(showControls, bump) { if (showControls) { delay(3000); showControls = false } }

        Box(
            Modifier.fillMaxSize().background(Color.Black)
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { showControls = !showControls },
            contentAlignment = Alignment.Center,
        ) {
            VideoSurface(
                bridge = bridge, videoId = videoId, maxHeight = maxHeight, profile = profile, posterUrl = posterUrl,
                onClosed = onClosed, modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f),
            )
            if (showControls) {
                // Gradasi atas & bawah agar teks dan tombol terbaca di atas video terang.
                Box(Modifier.fillMaxWidth().height(110.dp).align(Alignment.TopCenter).background(Brush.verticalGradient(listOf(Color.Black.copy(.7f), Color.Transparent))))
                Box(Modifier.fillMaxWidth().height(150.dp).align(Alignment.BottomCenter).background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(.75f)))))
                Row(Modifier.align(Alignment.TopStart).fillMaxWidth().statusBarsPadding().padding(horizontal = 18.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(42.dp).clip(CircleShape).background(Color.White.copy(.18f)).press { onExit() }, contentAlignment = Alignment.Center) {
                        Icon(Icons.Filled.FullscreenExit, null, tint = Color.White, modifier = Modifier.size(26.dp))
                    }
                    Column(Modifier.padding(start = 14.dp).weight(1f)) {
                        Text(title, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(artist, color = Color.White.copy(.75f), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding().padding(horizontal = 28.dp, vertical = 16.dp)) {
                    val frac = (st.positionMs.toFloat() / st.durationMs.coerceAtLeast(1)).coerceIn(0f, 1f)
                    Box(Modifier.fillMaxWidth().height(5.dp).clip(CircleShape).background(Color.White.copy(.28f))) {
                        Box(Modifier.fillMaxWidth(frac).fillMaxHeight().background(Color.White))
                    }
                    Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
                        Text(clockText(st.positionMs), color = Color.White.copy(.8f), fontSize = 12.sp, modifier = Modifier.weight(1f))
                        Text("-" + clockText(st.durationMs - st.positionMs), color = Color.White.copy(.8f), fontSize = 12.sp)
                    }
                    Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.SkipPrevious, null, tint = Color.White, modifier = Modifier.size(44.dp).press { bridge.previous(); bump++ }.padding(6.dp))
                        Spacer(Modifier.width(26.dp))
                        Icon(if (st.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow, null, tint = Color.White, modifier = Modifier.size(58.dp).press { bridge.togglePlay(); bump++ }.padding(4.dp))
                        Spacer(Modifier.width(26.dp))
                        Icon(Icons.Filled.SkipNext, null, tint = Color.White, modifier = Modifier.size(44.dp).press { bridge.next(); bump++ }.padding(6.dp))
                    }
                }
            }
        }
    }
}
