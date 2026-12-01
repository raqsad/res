package com.metrolist.music.raq.ui.components

import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import com.metrolist.music.raq.perf.BackdropStyle
import com.metrolist.music.raq.perf.EffectProfile

/**
 * Latar layar pemutar: cover diblur + gradien warna dominan + lapisan gelap (supaya teks tetap terbaca).
 *  - NATIVE_BLUR       (HIGH, API 31+): Modifier.blur asli pada cover beresolusi tinggi, gradien beranimasi 400 ms.
 *  - SMALL_BITMAP_BLUR (MEDIUM / Android 11-): bitmap 32x32 diperbesar memenuhi layar, gradien statis.
 *  - SOLID             (LOW): satu warna solid dari cover, tanpa animasi.
 */
@Composable
fun PlayerBackdrop(coverUrl: String?, colors: CoverColors, profile: EffectProfile, modifier: Modifier = Modifier) {
    val dark = Color(0xFF0A0A0A)
    val anim = profile.animatedGradient
    val top = colors.base.let { lerp(it, Color.Black, 0.10f) }.animated(anim)
    val mid = colors.base.let { lerp(it, Color.Black, 0.65f) }.animated(anim)

    Box(modifier.fillMaxSize()) {
        when (profile.backdrop) {
            BackdropStyle.SOLID -> Box(Modifier.fillMaxSize().background(lerp(colors.base, Color.Black, 0.55f)))
            BackdropStyle.NATIVE_BLUR -> {
                // Cover yang sama dengan yang tampil di depan (ukuran & URL sama -> kena cache memori Coil).
                Crossfade(coverUrl, animationSpec = tween(400), label = "backdrop") { url ->
                    if (url != null) CoverImage(
                        url, profile, Modifier.fillMaxSize().blur(48.dp, BlurredEdgeTreatment.Unbounded),
                        sizeDp = null, fullRes = true,
                    )
                }
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(top.copy(.55f), mid.copy(.80f), dark))))
            }
            BackdropStyle.SMALL_BITMAP_BLUR -> {
                colors.tiny?.let {
                    Image(
                        it.asImageBitmap(), null, Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop, filterQuality = FilterQuality.Low, // bilinear -> halus saat diperbesar
                    )
                }
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(top.copy(.60f), mid.copy(.85f), dark))))
            }
        }
        // Cahaya ambient: warna cover bergerak pelan (HIGH) / diam (MEDIUM) + vinyet bawah supaya tampil "mahal".
        if (profile.backdrop != BackdropStyle.SOLID) AmbientGlow(colors.base, profile.animatedGradient, profile.luxe)
        // Lapisan gelap tambahan agar teks putih selalu terbaca.
        if (profile.backdrop != BackdropStyle.SOLID) Box(Modifier.fillMaxSize().background(Color.Black.copy(.25f)))
    }
}

@Composable
private fun Color.animated(enabled: Boolean): Color =
    if (enabled) animateColorAsState(this, tween(400), label = "backdropColor").value else this

/** Dua noda cahaya lembut warna cover yang melayang pelan + vinyet gelap di bawah. Digambar di fase draw (tanpa recomposition). */
@Composable
private fun AmbientGlow(base: Color, drift: Boolean, luxe: Boolean) {
    val glow = lerp(base, Color.White, 0.22f).animated(drift)
    val phase = if (drift) {
        rememberInfiniteTransition(label = "ambient").animateFloat(
            0f, 1f, infiniteRepeatable(tween(14000, easing = LinearEasing), RepeatMode.Reverse), label = "drift",
        )
    } else null
    Box(
        Modifier.fillMaxSize().drawBehind {
            val p = phase?.value ?: 0.5f
            val w = size.width
            val h = size.height
            drawRect(Brush.radialGradient(listOf(glow.copy(.34f), Color.Transparent), center = Offset(w * (.25f + .5f * p), h * (.12f + .08f * p)), radius = w * .95f))
            drawRect(Brush.radialGradient(listOf(glow.copy(.20f), Color.Transparent), center = Offset(w * (.85f - .5f * p), h * (.62f - .10f * p)), radius = w * .85f))
            if (luxe) {
                // Lapisan mewah: dua noda cahaya hangat & dingin yang melayang berlawanan arah, pita cahaya miring, vinyet.
                val warm = lerp(base, Color(0xFFFFD9A8), 0.40f)
                val cool = lerp(base, Color(0xFF9CC2FF), 0.35f)
                drawRect(Brush.radialGradient(listOf(warm.copy(.17f), Color.Transparent), center = Offset(w * (.85f - .55f * p), h * (.30f + .12f * p)), radius = w * .75f))
                drawRect(Brush.radialGradient(listOf(cool.copy(.15f), Color.Transparent), center = Offset(w * (.12f + .40f * p), h * (.80f - .12f * p)), radius = w * .85f))
                rotate(-16f, pivot = Offset(w / 2f, h / 2f)) {
                    drawRect(
                        Brush.verticalGradient(listOf(Color.Transparent, Color.White.copy(.05f), Color.Transparent)),
                        topLeft = Offset(-w * .3f, h * (.16f + .22f * p)), size = androidx.compose.ui.geometry.Size(w * 1.6f, h * .20f),
                    )
                }
                drawRect(Brush.radialGradient(0.62f to Color.Transparent, 1f to Color.Black.copy(.45f), center = Offset(w / 2f, h * .45f), radius = maxOf(w, h) * .78f))
            }
            drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(.35f)), startY = h * .55f, endY = h))
        },
    )
}
