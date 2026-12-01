package com.metrolist.music.raq.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.random.Random

/**
 * Bentuk gelombang STILISASI per lagu (dibangkitkan dari ID lagu, jadi selalu sama untuk lagu yang sama).
 * Bukan gelombang audio asli: lagu datang dari streaming, jadi datanya tidak bisa dibaca sebelum diputar.
 */
private fun pseudoWaveform(seed: String, count: Int): FloatArray {
    val r = Random(seed.hashCode().toLong())
    val raw = FloatArray(count)
    var v = 0.5f
    for (i in 0 until count) {
        v = (v + (r.nextFloat() - 0.5f) * 0.6f).coerceIn(0.08f, 1f)
        val edge = minOf(1f, (i + 3) / 14f, (count - i + 2) / 20f) // intro & outro lebih landai
        raw[i] = v * (0.45f + 0.55f * edge)
    }
    val out = FloatArray(count)
    for (i in 0 until count) {
        val a = raw[(i - 1).coerceAtLeast(0)]; val b = raw[i]; val c = raw[(i + 1).coerceAtMost(count - 1)]
        out[i] = (a + 2 * b + c) / 4f
    }
    val mx = out.max().coerceAtLeast(0.01f)
    for (i in out.indices) out[i] /= mx
    return out
}

/**
 * Seekbar bentuk gelombang. [progress] dibaca di fase draw (kirim posisi dari [rememberSmoothPosition] supaya
 * mulus). Batang di sekitar posisi putar berdenyut mengikuti [analyzer] bila [pulse]. Ketuk / geser = seek.
 */
@Composable
fun WaveformSeekBar(
    trackId: String?, progress: () -> Float, onChange: (Float) -> Unit, onFinish: () -> Unit,
    analyzer: AudioAnalyzer?, intensity: Float, pulse: Boolean, modifier: Modifier = Modifier,
) {
    val change by rememberUpdatedState(onChange)
    val finish by rememberUpdatedState(onFinish)
    val samples = remember(trackId) { pseudoWaveform(trackId ?: "", 180) }
    var dragging by remember { mutableStateOf(false) }
    val lift by animateFloatAsState(if (dragging) 1.12f else 1f, spring(dampingRatio = 0.7f, stiffness = 500f), label = "wfLift")

    Box(
        modifier.fillMaxWidth().height(44.dp)
            .pointerInput(Unit) { detectTapGestures { off -> change((off.x / size.width).coerceIn(0f, 1f)); finish() } }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { off -> dragging = true; change((off.x / size.width).coerceIn(0f, 1f)) },
                    onDragEnd = { dragging = false; finish() },
                    onDragCancel = { dragging = false; finish() },
                    onHorizontalDrag = { c, _ -> c.consume(); change((c.position.x / size.width).coerceIn(0f, 1f)) },
                )
            },
    ) {
        Canvas(Modifier.fillMaxSize()) {
            analyzer?.frame?.longValue
            val lv = if (pulse) analyzer?.level?.floatValue ?: 0f else 0f
            val n = (size.width / (4.5f * density)).toInt().coerceIn(24, 90)
            val slot = size.width / n
            val bw = slot * 0.56f
            val p = progress().coerceIn(0f, 1f)
            for (i in 0 until n) {
                val f = (i + 0.5f) / n
                var amp = 0.16f + 0.84f * samples[(f * (samples.size - 1)).toInt()]
                val d = abs(f - p)
                if (d < 0.06f) amp = (amp * (1f + lv * intensity * 0.9f * (1f - d / 0.06f))).coerceAtMost(1f)
                val hh = size.height * amp * lift
                drawRoundRect(
                    Color.White.copy(alpha = if (f <= p) 0.95f else 0.30f),
                    Offset(i * slot + (slot - bw) / 2f, (size.height - hh) / 2f), Size(bw, hh), CornerRadius(bw / 2f),
                )
            }
        }
    }
}
