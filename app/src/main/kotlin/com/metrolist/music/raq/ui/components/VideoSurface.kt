package com.metrolist.music.raq.ui.components

import android.view.TextureView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import com.metrolist.music.raq.perf.EffectProfile
import com.metrolist.music.raq.ui.MusicBridge
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs

enum class VideoClosed { ERROR, BACKGROUND }

/**
 * Mode Video. Audio TIDAK disentuh: tetap diputar player utama Metrolist. Di sini ExoPlayer kedua memutar
 * stream video-saja (tanpa audio, volume 0) dan "mengikuti" player utama:
 *  - play/pause, kecepatan, dan posisi disalin dari player utama (koreksi bila selisih > 400 ms);
 *  - ExoPlayer video mulai tepat di posisi player utama, jadi pindah Lagu <-> Video tidak mengulang lagu;
 *  - saat app ke background / layar mati, ExoPlayer video langsung dilepas (hemat baterai & kuota), audio lanjut.
 * Gagal memuat / error -> [onClosed] (ERROR) supaya layar pemutar menampilkan pesan dan kembali ke mode lagu.
 */
@androidx.annotation.OptIn(UnstableApi::class)
@Composable
fun VideoSurface(
    bridge: MusicBridge,
    videoId: String,
    maxHeight: Int,
    profile: EffectProfile,
    posterUrl: String?,
    onClosed: (VideoClosed) -> Unit,
    modifier: Modifier = Modifier,
) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val closed by rememberUpdatedState(onClosed)
    var firstFrame by remember(videoId, maxHeight) { mutableStateOf(false) }
    var stopped by remember(videoId, maxHeight) { mutableStateOf(false) }

    val exo = remember(videoId, maxHeight) {
        ExoPlayer.Builder(ctx).setHandleAudioBecomingNoisy(false).build().apply {
            volume = 0f
            trackSelectionParameters = trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true).build()
            playWhenReady = false
        }
    }

    // Lepas segera saat app ke background. Compose tidak menggambar ulang saat layar mati, jadi ini tidak
    // boleh menunggu recomposition.
    DisposableEffect(exo) {
        val lifecycle = ProcessLifecycleOwner.get().lifecycle
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP && !stopped) {
                stopped = true
                exo.release()
                closed(VideoClosed.BACKGROUND)
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            stopped = true
            exo.release()
        }
    }

    LaunchedEffect(exo) {
        exo.addListener(object : Player.Listener {
            override fun onRenderedFirstFrame() { firstFrame = true }
            override fun onPlayerError(error: PlaybackException) {
                if (!stopped) { stopped = true; exo.release(); closed(VideoClosed.ERROR) }
            }
        })
        val stream = withTimeoutOrNull(12_000) { bridge.videoStream(videoId, maxHeight) }
        val main = bridge.mainPlayer()
        if (stream == null || main == null) {
            if (!stopped) { stopped = true; exo.release(); closed(VideoClosed.ERROR) }
            return@LaunchedEffect
        }
        val http = DefaultHttpDataSource.Factory().setAllowCrossProtocolRedirects(true).apply {
            stream.userAgent?.let { setUserAgent(it) }
        }
        // Mulai tepat di posisi player utama -> tidak ada lompatan / ulang dari awal.
        exo.setMediaSource(ProgressiveMediaSource.Factory(http).createMediaSource(MediaItem.fromUri(stream.url)), main.currentPosition)
        exo.prepare()

        // Jaga sinkron. Cek tiap 250 ms; seek koreksi paling sering sekali per detik supaya tidak "tersendat".
        var lastSeek = 0L
        var started = System.currentTimeMillis()
        while (isActive && !stopped) {
            val playing = main.isPlaying
            if (exo.playWhenReady != playing) exo.playWhenReady = playing
            val speed = main.playbackParameters.speed
            if (exo.playbackParameters.speed != speed) exo.setPlaybackSpeed(speed)
            val now = System.currentTimeMillis()
            val drift = abs(exo.currentPosition - main.currentPosition)
            if (now - lastSeek > 1000 && (drift > 400 || (!playing && drift > 80))) {
                exo.seekTo(main.currentPosition)
                lastSeek = now
            }
            // Tidak ada frame pertama dalam 15 detik -> anggap gagal.
            if (!firstFrame && now - started > 15_000 && !stopped) {
                stopped = true; exo.release(); closed(VideoClosed.ERROR)
            }
            delay(250)
        }
    }

    Box(modifier.background(Color.Black)) {
        // TextureView (bukan SurfaceView) supaya ikut terpotong sudut membulat dan transisi alpha.
        AndroidView(
            factory = { c -> TextureView(c) },
            update = { view -> if (!stopped) exo.setVideoTextureView(view) },
            modifier = Modifier.fillMaxSize(),
        )
        if (!firstFrame) {
            // Cover sebagai poster sampai frame video pertama muncul.
            if (posterUrl != null) CoverImage(posterUrl, profile, Modifier.fillMaxSize(), sizeDp = null, fullRes = true)
            CircularProgressIndicator(Modifier.align(Alignment.Center), color = Color.White, strokeWidth = 2.dp)
        }
    }
}
