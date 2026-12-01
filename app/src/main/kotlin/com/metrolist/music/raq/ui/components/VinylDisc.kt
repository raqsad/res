package com.metrolist.music.raq.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer

/**
 * Piringan hitam: alur (groove) + label cover di tengah. Berputar saat [playing]; saat jeda berhenti di sudut
 * terakhir (tidak melompat). Sudut dibaca di graphicsLayer, jadi tidak ada recomposition tiap frame.
 * Kilau cahaya digambar di luar lapisan yang berputar supaya tetap diam seperti pantulan lampu sungguhan.
 */
@Composable
fun VinylDisc(coverUrl: String?, playing: Boolean, modifier: Modifier = Modifier, luxe: Boolean = false) {
    val angle = remember { Animatable(0f) }
    LaunchedEffect(playing) {
        if (!playing) return@LaunchedEffect
        while (true) {
            angle.animateTo(angle.value + 360f, tween(6000, easing = LinearEasing))
            angle.snapTo(angle.value % 360f)
        }
    }
    BoxWithConstraints(
        modifier.aspectRatio(1f).then(
            // HIGH: bayangan jatuh di bawah piringan supaya terlihat "melayang".
            if (luxe) Modifier.drawBehind {
                val r = size.minDimension / 2f
                val c = Offset(center.x, center.y + r * 0.05f)
                drawCircle(Brush.radialGradient(0.84f to Color.Black.copy(.55f), 1f to Color.Transparent, center = c, radius = r * 1.14f), r * 1.14f, c)
            } else Modifier,
        ),
        contentAlignment = Alignment.Center,
    ) {
        val label = maxWidth * 0.40f
        // Lapisan berputar: piringan + alur + label.
        Box(
            Modifier.matchParentSize()
                .graphicsLayer { rotationZ = angle.value }
                .drawBehind {
                    val c = center
                    val r = size.minDimension / 2f
                    drawCircle(Brush.radialGradient(listOf(Color(0xFF1B1B1D), Color(0xFF060607)), center = c, radius = r), r, c)
                    // alur: cincin tipis dari tepi luar sampai dekat label
                    val step = if (luxe) 0.020f else 0.028f
                    var rr = r * 0.97f
                    var i = 0
                    while (rr > r * 0.46f) {
                        drawCircle(Color.White.copy(alpha = if (i % 5 == 0) 0.07f else 0.03f), rr, c, style = Stroke(width = 1f))
                        rr -= r * step
                        i++
                    }
                    drawCircle(Color.White.copy(.10f), r, c, style = Stroke(width = 2f)) // tepi luar
                    if (luxe) { // cincin tipis terang di sekeliling label
                        drawCircle(Color.White.copy(.30f), r * 0.425f, c, style = Stroke(width = 2f))
                        drawCircle(Color.Black.copy(.6f), r * 0.445f, c, style = Stroke(width = 3f))
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            Cover(coverUrl, label, radius = label / 2, fullRes = false)
            // lubang tengah
            Box(Modifier.matchParentSize().drawBehind { drawCircle(Color(0xFF0A0A0A), size.minDimension * 0.022f, center) })
        }
        // Kilau diam di atas piringan (dua sapuan terang berlawanan arah).
        Canvas(Modifier.matchParentSize()) {
            val sheen = if (luxe) Brush.sweepGradient(
                0f to Color.Transparent, 0.06f to Color.White.copy(.26f), 0.12f to Color.Transparent,
                0.25f to Color.Transparent, 0.31f to Color.White.copy(.10f), 0.37f to Color.Transparent,
                0.50f to Color.Transparent, 0.56f to Color.White.copy(.20f), 0.62f to Color.Transparent,
                0.75f to Color.Transparent, 0.81f to Color.White.copy(.10f), 0.87f to Color.Transparent,
                1f to Color.Transparent, center = center,
            ) else Brush.sweepGradient(
                0f to Color.Transparent, 0.08f to Color.White.copy(.16f), 0.16f to Color.Transparent,
                0.5f to Color.Transparent, 0.58f to Color.White.copy(.12f), 0.66f to Color.Transparent,
                1f to Color.Transparent, center = center,
            )
            drawCircle(sheen, size.minDimension / 2f, center)
        }
    }
}
