package com.metrolist.music.raq.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.metrolist.music.R
import com.metrolist.music.raq.perf.LocalFx

/**
 * Pratinjau langsung: mengikuti pengaturan efek yang sedang aktif (partikel, gaya, intensitas, kaca refraktif).
 * Irama di sini simulasi, jadi tidak butuh izin mikrofon dan tidak memutar apa pun.
 */
@Composable
fun EffectPreview(modifier: Modifier = Modifier) {
    val fx = LocalFx.current
    val t = rememberInfiniteTransition(label = "fxPreview")
    val phase = t.animateFloat(0f, 1f, infiniteRepeatable(tween(1800, easing = LinearEasing), RepeatMode.Reverse), label = "lvl")
    val level: State<Float> = remember(phase) { derivedStateOf { 0.25f + 0.6f * phase.value } }
    val gb = rememberGlassBackdrop()
    val shape = RoundedCornerShape(26.dp)
    Box(modifier.fillMaxWidth().height(150.dp).clip(shape)) {
        Box(Modifier.fillMaxSize().then(if (fx.refraction) Modifier.glassSource(gb) else Modifier)) {
            Box(
                Modifier.fillMaxSize().background(
                    Brush.linearGradient(listOf(Color(0xFFB0185E), Color(0xFF3B1E8F), Color(0xFF0E7490))),
                ),
            )
            if (fx.particleCount > 0) ParticleVisualizer(
                level, Color.White, true, fx.particleCount, fx.particleStyle, fx.intensity, Modifier.fillMaxSize(),
            )
        }
        CompositionLocalProvider(LocalGlassBackdrop provides (if (fx.refraction) gb else null)) {
            Box(
                Modifier.align(Alignment.Center).fillMaxWidth(0.7f).height(56.dp).padding(horizontal = 0.dp).liquidGlass(RoundedCornerShape(28.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Text(stringResource(R.string.fx_preview), color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}
