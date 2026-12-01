package com.metrolist.music.raq.ui.components

import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameMillis
import com.metrolist.music.raq.ui.MusicBridge
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlin.math.abs

/**
 * Jam lagu yang halus. Player melapor posisi tiap ~500 ms; di antaranya posisi diperkirakan dari jam sistem.
 * Saat laporan baru datang, jam TIDAK dilempar ke nilai laporan (itu yang bikin sorotan lirik mundur-maju):
 * selisih kecil dikoreksi pelan-pelan (25%), hanya selisih besar (> 700 ms = seek) yang langsung diikuti.
 */
class SmoothClock(private var base: Long, private var playing: Boolean) {
    private var t0 = SystemClock.elapsedRealtime()

    fun now(e: Long = SystemClock.elapsedRealtime()): Long = if (playing) base + (e - t0) else base

    fun sample(s: Long, isPlaying: Boolean, e: Long = SystemClock.elapsedRealtime()) {
        val predicted = now(e)
        when {
            !isPlaying -> { base = s; playing = false }
            !playing -> { base = s; playing = true; t0 = e } // mulai / lanjut main
            else -> {
                val err = s - predicted
                base = if (abs(err) > 700) s else predicted + (err * 0.25f).toLong()
                t0 = e
            }
        }
    }

    fun snap(ms: Long, e: Long = SystemClock.elapsedRealtime()) { base = ms; t0 = e }
}

/** State posisi (ms) yang diperbarui tiap frame saat lagu diputar. Dibaca di fase draw / derivedStateOf, jangan di body composable. */
@Stable
class SmoothPosition internal constructor(private val state: androidx.compose.runtime.MutableState<Long>, private val clock: SmoothClock) : State<Long> {
    override val value: Long get() = state.value

    /** Panggil setelah bridge.seekTo(ms) supaya tampilan langsung ikut, tidak menunggu laporan player berikutnya. */
    fun seek(ms: Long) { clock.snap(ms); state.value = ms }
}

@Composable
fun rememberSmoothPosition(bridge: MusicBridge): SmoothPosition {
    val state = remember(bridge) { mutableStateOf(bridge.player.value.positionMs) }
    val clock = remember(bridge) { SmoothClock(bridge.player.value.positionMs, bridge.player.value.isPlaying) }
    val playing by remember(bridge) { bridge.player.map { it.isPlaying }.distinctUntilChanged() }.collectAsState(bridge.player.value.isPlaying)

    LaunchedEffect(bridge) {
        bridge.player.collect {
            clock.sample(it.positionMs, it.isPlaying)
            if (!it.isPlaying) state.value = it.positionMs
        }
    }
    LaunchedEffect(bridge, playing) {
        if (!playing) return@LaunchedEffect
        while (true) {
            withFrameMillis {
                val n = clock.now()
                val cur = state.value
                // jangan mundur kecuali itu memang seek (koreksi kecil diabaikan)
                if (n >= cur || cur - n > 150) state.value = n
            }
        }
    }
    return remember(bridge) { SmoothPosition(state, clock) }
}
