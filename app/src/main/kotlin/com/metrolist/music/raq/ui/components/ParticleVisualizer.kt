package com.metrolist.music.raq.ui.components

import android.Manifest
import android.content.pm.PackageManager
import android.media.audiofx.Visualizer
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.CornerRadius
import com.metrolist.music.raq.perf.ParticleStyle
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random

private class Particle(
    var x: Float, var y: Float, val size: Float, val speed: Float,
    val sway: Float, val phase: Float, val alpha: Float,
)

/**
 * Partikel cahaya yang naik pelan dan "membal" mengikuti [level]. Digambar di fase draw; loop frame berhenti
 * sendiri begitu semua partikel sudah memudar setelah musik dijeda.
 * [count] 0 = tidak menggambar apa pun.
 */
@Composable
fun ParticleVisualizer(
    level: State<Float>, color: Color, playing: Boolean, count: Int,
    style: ParticleStyle = ParticleStyle.BUBBLES, intensity: Float = 0.7f, modifier: Modifier = Modifier,
) {
    if (count <= 0) return
    val particles = remember(count) {
        val r = Random(7)
        List(count) {
            Particle(
                x = r.nextFloat(), y = r.nextFloat(), size = 1.5f + r.nextFloat() * 3.5f,
                speed = 0.015f + r.nextFloat() * 0.035f, sway = 0.01f + r.nextFloat() * 0.03f,
                phase = r.nextFloat() * 6.28f, alpha = 0.25f + r.nextFloat() * 0.5f,
            )
        }
    }
    val tick = remember { mutableLongStateOf(0L) }
    var energy by remember { mutableFloatStateOf(0f) }
    val playingNow by rememberUpdatedState(playing)
    var time by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(playing) {
        var last = 0L
        while (playingNow || energy > 0.01f) {
            val now = androidx.compose.runtime.withFrameNanos { it }
            val dt = if (last == 0L) 0.016f else ((now - last) / 1e9f).coerceAtMost(0.1f)
            last = now
            time += dt
            energy += ((if (playingNow) 1f else 0f) - energy) * (dt * 2.5f).coerceAtMost(1f)
            val boost = 1f + level.value * 4f * intensity
            for (p in particles) {
                p.y -= p.speed * boost * dt
                if (p.y < -0.05f) { p.y = 1.05f; p.x = Random.nextFloat() }
            }
            tick.longValue = now // memicu gambar ulang (hanya fase draw)
        }
    }

    Box(
        modifier.fillMaxSize().drawBehind {
            tick.longValue // baca supaya draw ter-invalidate tiap frame
            val e = energy
            if (e <= 0.01f) return@drawBehind
            val lv = level.value
            if (style == ParticleStyle.BARS) {
                // Equalizer: batang tipis di dasar layar, tinggi mengikuti level + variasi per batang.
                val n = 32
                val gap = size.width / n
                val barW = gap * 0.45f
                for (i in 0 until n) {
                    val v = 0.35f + 0.65f * abs(sin(time * 2.6f + i * 0.7f))
                    val h = size.height * 0.16f * (0.12f + lv) * v * e
                    drawRoundRect(
                        color.copy(alpha = 0.42f * e), Offset(gap * i + (gap - barW) / 2f, size.height - h),
                        Size(barW, h), CornerRadius(barW / 2f),
                    )
                }
                return@drawBehind
            }
            for (p in particles) {
                val cx = (p.x + sin(time * 0.6f + p.phase) * p.sway) * size.width
                val cy = p.y * size.height
                val fade = (1f - abs(p.y - 0.5f) * 1.1f).coerceIn(0f, 1f) // memudar di tepi atas/bawah
                val a = p.alpha * e * fade * (0.5f + lv * 0.7f) * (0.45f + 0.55f * intensity)
                val r = p.size * density * (1f + lv * 0.9f)
                when (style) {
                    ParticleStyle.BUBBLES -> {
                        drawCircle(color.copy(alpha = (a * 0.25f).coerceIn(0f, 1f)), r * 2.2f, Offset(cx, cy)) // halo
                        drawCircle(color.copy(alpha = a.coerceIn(0f, 1f)), r, Offset(cx, cy))
                    }
                    ParticleStyle.DOTS -> drawCircle(color.copy(alpha = (a * 0.9f).coerceIn(0f, 1f)), r * 0.45f, Offset(cx, cy))
                    else -> { // SPARKLES: kilau bintang 4 titik yang berkedip
                        val tw = 0.55f + 0.45f * sin(time * 2.2f + p.phase * 3f)
                        val arm = r * 2.4f * tw
                        val c = color.copy(alpha = (a * 1.1f * tw).coerceIn(0f, 1f))
                        val sw = (1.2f * density).coerceAtLeast(1f)
                        drawLine(c, Offset(cx - arm, cy), Offset(cx + arm, cy), sw, StrokeCap.Round)
                        drawLine(c, Offset(cx, cy - arm), Offset(cx, cy + arm), sw, StrokeCap.Round)
                        drawCircle(c, r * 0.35f, Offset(cx, cy))
                    }
                }
            }
        },
    )
}
