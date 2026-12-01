package com.metrolist.music.raq.ui.components

import android.media.audiofx.Visualizer
import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

const val SPECTRUM_BANDS = 32

/**
 * Energi musik untuk efek visual: [level] (bass, 0..1) dan [bands] (32 pita, rendah -> tinggi), sudah dihaluskan.
 * Semua dibaca di fase draw; [frame] berubah tiap frame untuk memicu gambar ulang tanpa recomposition.
 * [live] true = dari audio asli (Visualizer), false = irama simulasi.
 */
@Stable
class AudioAnalyzer {
    val level = mutableFloatStateOf(0f)
    val frame = mutableLongStateOf(0L)
    val bands = FloatArray(SPECTRUM_BANDS)
    var live by mutableStateOf(false)
        internal set
}

/**
 * Sumber data audio dengan fallback bertingkat, supaya efek TIDAK PERNAH diam karena Visualizer bermasalah:
 *  1. [wantReal] + izin mikrofon + sesi audio valid -> android.media.audiofx.Visualizer (FFT asli).
 *  2. Visualizer gagal dibuat / gagal dinyalakan / tidak mengirim data > 1,2 detik -> irama simulasi.
 *  3. Data asli datang lagi -> otomatis kembali ke asli.
 * Tidak ada audio yang direkam atau disimpan; hanya magnitudo spektrum keluaran musik.
 * [needed] false (tidak ada efek yang memakainya) -> tidak membuat Visualizer dan tidak menjalankan loop frame.
 */
@Composable
fun rememberAudioAnalyzer(sessionId: Int, active: Boolean, needed: Boolean, wantReal: Boolean): AudioAnalyzer {
    val analyzer = remember { AudioAnalyzer() }
    val mic = rememberMicPermission()
    val run = needed && active
    val tryReal = run && wantReal && mic.granted && sessionId != 0
    val raw = remember { FloatArray(SPECTRUM_BANDS) }
    val lastData = remember { AtomicLong(0L) }
    var failed by remember { mutableStateOf(false) }

    DisposableEffect(tryReal, sessionId) {
        failed = false
        lastData.set(0L)
        java.util.Arrays.fill(raw, 0f)
        val vis = if (tryReal) createVisualizer(sessionId, raw, lastData) else null
        if (tryReal && vis == null) failed = true
        onDispose {
            runCatching {
                vis?.setDataCaptureListener(null, 0, false, false)
                vis?.setEnabled(false)
                vis?.release()
            }
        }
    }

    LaunchedEffect(run, tryReal, failed) {
        if (!run) {
            java.util.Arrays.fill(analyzer.bands, 0f)
            analyzer.level.floatValue = 0f
            analyzer.live = false
            analyzer.frame.longValue = analyzer.frame.longValue + 1
            return@LaunchedEffect
        }
        var last = 0L
        var t = 0f
        while (true) {
            val now = withFrameNanos { it }
            val dt = if (last == 0L) 0.016f else ((now - last) / 1e9f).coerceAtMost(0.1f)
            last = now
            t += dt
            val ld = lastData.get()
            val live = tryReal && !failed && ld != 0L && SystemClock.elapsedRealtime() - ld < 1200L
            analyzer.live = live
            val b = analyzer.bands
            for (i in 0 until SPECTRUM_BANDS) {
                val target = if (live) raw[i] else synthBand(i, t)
                b[i] += (target - b[i]) * (if (target > b[i]) 0.5f else 0.12f)
            }
            analyzer.level.floatValue = ((b[0] + b[1] + b[2] + b[3] + b[4]) / 5f * 1.15f).coerceIn(0f, 1f)
            analyzer.frame.longValue = now
        }
    }
    return analyzer
}

/** Irama simulasi ~120 BPM: bass lebih kuat, pita tinggi bergoyang pelan. */
private fun synthBand(i: Int, t: Float): Float {
    val beat = abs(sin(t * PI.toFloat() * 2f)).let { it * it * it }
    val shape = 1f - i / (SPECTRUM_BANDS * 1.4f)
    val wob = 0.5f + 0.5f * sin(t * (1.7f + i * 0.23f) + i * 1.3f)
    return (0.12f + 0.55f * wob * shape + 0.35f * beat * shape * shape).coerceIn(0f, 1f)
}

private fun createVisualizer(session: Int, raw: FloatArray, last: AtomicLong): Visualizer? {
    val v = try { Visualizer(session) } catch (t: Throwable) { return null }
    return try {
        val size = Visualizer.getCaptureSizeRange()[1].coerceAtMost(512)
        v.setCaptureSize(size)
        val bins = size / 2
        // Pita berjarak logaritmik dari bin 1 sampai ~16 kHz (asumsi sample rate 44,1 kHz).
        val maxBin = (bins * 16000f / 22050f).coerceAtLeast(SPECTRUM_BANDS + 1f)
        val lo = IntArray(SPECTRUM_BANDS)
        val hi = IntArray(SPECTRUM_BANDS)
        for (i in 0 until SPECTRUM_BANDS) {
            val a = maxBin.pow(i / SPECTRUM_BANDS.toFloat()).toInt().coerceAtLeast(1)
            val b = maxBin.pow((i + 1) / SPECTRUM_BANDS.toFloat()).toInt()
            lo[i] = a
            hi[i] = b.coerceAtLeast(a + 1).coerceAtMost(bins - 1)
        }
        v.setDataCaptureListener(object : Visualizer.OnDataCaptureListener {
            override fun onWaveFormDataCapture(vis: Visualizer?, waveform: ByteArray?, samplingRate: Int) {}
            override fun onFftDataCapture(vis: Visualizer?, fft: ByteArray?, samplingRate: Int) {
                if (fft == null || fft.size < 2 * bins) return
                for (i in 0 until SPECTRUM_BANDS) {
                    var sum = 0f
                    var n = 0
                    for (k in lo[i]..hi[i]) {
                        if (2 * k + 1 >= fft.size) break
                        sum += hypot(fft[2 * k].toFloat(), fft[2 * k + 1].toFloat())
                        n++
                    }
                    val avg = if (n > 0) sum / n else 0f
                    raw[i] = (sqrt(avg / 48f) * (0.75f + 0.5f * i / SPECTRUM_BANDS)).coerceIn(0f, 1f)
                }
                last.set(SystemClock.elapsedRealtime())
            }
        }, Visualizer.getMaxCaptureRate() / 2, false, true)
        if (v.setEnabled(true) != Visualizer.SUCCESS) { v.release(); null } else v
    } catch (t: Throwable) {
        runCatching { v.release() }
        null
    }
}
