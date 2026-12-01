package com.metrolist.music.raq.ui.components

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sign
import kotlin.math.sin

/**
 * Circular Spectrum: batang spektrum melingkari cover. [circle] true = lingkaran (piringan hitam);
 * false = "squircle" yang mengikuti sudut cover kotak. Digambar di belakang cover, simetris kiri-kanan
 * (bass di puncak, treble di bawah). Dibaca di fase draw -> tanpa recomposition.
 */
fun Modifier.circularSpectrum(analyzer: AudioAnalyzer, color: Color, intensity: Float, circle: Boolean): Modifier = drawBehind {
    analyzer.frame.longValue // ikut gambar ulang tiap frame
    val half = min(size.width, size.height) / 2f
    val cx = size.width / 2f
    val cy = size.height / 2f
    val n = SPECTRUM_BANDS * 2
    val gap = half * 0.05f
    val maxLen = half * 0.17f * (0.35f + 0.65f * intensity)
    val sw = (half * 0.022f).coerceAtLeast(2f)
    val e = if (circle) 1f else 0.4f // eksponen: 1 = lingkaran, 0.4 ~ squircle
    for (i in 0 until n) {
        val band = if (i < SPECTRUM_BANDS) i else n - 1 - i
        val theta = i.toFloat() / n * 2f * PI.toFloat() - PI.toFloat() / 2f
        val c = cos(theta)
        val s = sin(theta)
        val b = analyzer.bands[band]
        val len = (0.04f + b) * maxLen
        val sx = cx + sign(c) * abs(c).pow(e) * half + c * gap
        val sy = cy + sign(s) * abs(s).pow(e) * half + s * gap
        drawLine(
            color.copy(alpha = (0.30f + 0.65f * b).coerceIn(0f, 1f)),
            Offset(sx, sy), Offset(sx + c * len, sy + s * len), sw, StrokeCap.Round,
        )
    }
}

/**
 * Ambient Album Glow: cahaya lembut warna album di belakang cover; makin kuat & membesar mengikuti [analyzer]
 * (kalau ada). [strength] 0..1 = "napas" cover (pelan saat jeda). [intensity] = pengaturan pengguna.
 */
fun Modifier.ambientAlbumGlow(color: Color, strength: () -> Float, analyzer: AudioAnalyzer?, intensity: Float): Modifier = drawBehind {
    analyzer?.frame?.longValue
    val lv = analyzer?.level?.floatValue ?: 0f
    val a = strength().coerceIn(0f, 1f)
    val k = 0.4f + 0.6f * intensity
    val center = Offset(size.width / 2f, size.height * 0.52f)
    val r = size.width * (0.80f + 0.12f * lv * intensity)
    drawCircle(
        Brush.radialGradient(listOf(color.copy(alpha = ((0.20f + 0.26f * a + 0.30f * lv * intensity) * k).coerceIn(0f, 1f)), Color.Transparent), center, r),
        r, center,
    )
    val r2 = r * 1.45f
    drawCircle(
        Brush.radialGradient(listOf(color.copy(alpha = ((0.10f + 0.12f * lv * intensity) * k).coerceIn(0f, 1f)), Color.Transparent), center, r2),
        r2, center,
    )
}
