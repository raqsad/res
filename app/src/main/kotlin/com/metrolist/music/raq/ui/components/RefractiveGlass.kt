package com.metrolist.music.raq.ui.components

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize

/*
 * Refractive Liquid Glass.
 *
 * Shader dipelajari & diport dari "Liquid Glass Studio" oleh Charles Yin (iyinchao/liquid-glass-studio),
 * lisensi MIT, Copyright (c) 2024 Charles Yin. Yang dipakai: rumus refraksi tepi (Snell: thetaI/thetaT),
 * dispersi kromatik per kanal (N_R=0.98, N_G=1.0, N_B=1.02), fresnel dan glare di tepi.
 * Disederhanakan untuk AGSL (Android 13+): SDF rounded-rect, latar = layer backdrop yang sudah di-blur.
 */

/** Layer tempat isi layar direkam, supaya kaca bisa membiaskannya. Sumber harus SAUDARA (bukan induk) dari kaca. */
class GlassBackdrop(val layer: GraphicsLayer) {
    var origin by mutableStateOf(Offset.Zero)
}

val LocalGlassBackdrop = compositionLocalOf<GlassBackdrop?> { null }

@Composable
fun rememberGlassBackdrop(): GlassBackdrop {
    val layer = rememberGraphicsLayer()
    return remember(layer) { GlassBackdrop(layer) }
}

/** Tandai konten ini sebagai latar yang dibiaskan kaca. Isi tetap tampil normal. */
fun Modifier.glassSource(backdrop: GlassBackdrop): Modifier = this
    .onGloballyPositioned { backdrop.origin = it.positionInRoot() }
    .drawWithContent {
        backdrop.layer.record { this@drawWithContent.drawContent() }
        drawLayer(backdrop.layer)
    }

val refractionSupported: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

/** Kaca dengan refraksi nyata. Hanya dipanggil bila [refractionSupported]. */
fun Modifier.refractiveGlass(backdrop: GlassBackdrop, shape: Shape, tint: Color = Color.Transparent): Modifier = composed {
    if (refractionSupported) refractiveGlassApi33(backdrop, shape, tint) else Modifier
}

private const val PAD_DP = 28f

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
private fun refractiveGlassApi33(backdrop: GlassBackdrop, shape: Shape, tint: Color): Modifier {
    val density = LocalDensity.current
    val glassLayer = rememberGraphicsLayer()
    val shader = remember { RuntimeShader(GLASS_AGSL) }
    var pos by remember { mutableStateOf(Offset.Zero) }
    val d = density.density
    return Modifier
        .onGloballyPositioned { pos = it.positionInRoot() }
        .drawWithContent {
            val w = size.width.toInt()
            val h = size.height.toInt()
            if (w <= 0 || h <= 0) {
                drawContent()
                return@drawWithContent
            }
            val pad = (PAD_DP * d).toInt()
            val minDim = minOf(size.width, size.height)
            val radius = when (val o = shape.createOutline(size, layoutDirection, this)) {
                is Outline.Rounded -> o.roundRect.topLeftCornerRadius.x
                is Outline.Generic -> minDim / 2f
                else -> 0f
            }.coerceIn(0f, minDim / 2f)
            // Perkiraan awal (perlu disetel di perangkat): tebal tepi ~30% sisi pendek, dibatasi 6..22dp.
            val thick = (minDim * 0.30f).coerceIn(6f * d, 22f * d)
            shader.setFloatUniform("uSize", (w + 2 * pad).toFloat(), (h + 2 * pad).toFloat())
            shader.setFloatUniform("uPad", pad.toFloat())
            shader.setFloatUniform("uRadius", radius)
            shader.setFloatUniform("uThick", thick)
            shader.setFloatUniform("uDist", thick * 1.1f)
            shader.setFloatUniform("uFactor", 1.4f)
            shader.setFloatUniform("uDisp", 7f)
            shader.setFloatUniform("uFresnel", 0.28f)
            shader.setFloatUniform("uGlare", 0.75f)
            shader.setFloatUniform("uTint", tint.red, tint.green, tint.blue, tint.alpha)
            val blurPx = 8f * d
            glassLayer.renderEffect = RenderEffect.createChainEffect(
                RenderEffect.createRuntimeShaderEffect(shader, "uBg"),
                RenderEffect.createBlurEffect(blurPx, blurPx, Shader.TileMode.CLAMP),
            ).asComposeRenderEffect()
            glassLayer.topLeft = IntOffset(-pad, -pad)
            glassLayer.record(size = IntSize(w + 2 * pad, h + 2 * pad)) {
                translate(pad - (pos.x - backdrop.origin.x), pad - (pos.y - backdrop.origin.y)) {
                    drawLayer(backdrop.layer)
                }
            }
            drawLayer(glassLayer)
            drawContent()
        }
}

private const val GLASS_AGSL = """
uniform shader uBg;
uniform float2 uSize;
uniform float uPad;
uniform float uRadius;
uniform float uThick;
uniform float uDist;
uniform float uFactor;
uniform float uDisp;
uniform float uFresnel;
uniform float uGlare;
uniform float4 uTint;

float sdRoundBox(float2 p, float2 b, float r) {
    float2 q = abs(p) - b + r;
    return min(max(q.x, q.y), 0.0) + length(max(q, 0.0)) - r;
}

half4 main(float2 fc) {
    float2 c = uSize * 0.5;
    float2 p = fc - c;
    float2 b = c - uPad;
    float d = sdRoundBox(p, b, uRadius);
    float aa = 1.0 - smoothstep(-0.75, 0.75, d);
    if (aa <= 0.0) {
        // bayangan jatuh lembut di bawah kaca (memberi kesan melayang)
        float sd = sdRoundBox(p - float2(0.0, uPad * 0.30), b, uRadius);
        float sh = exp(-max(sd, 0.0) / (uPad * 0.32)) * 0.38;
        return half4(0.0, 0.0, 0.0, half(sh));
    }

    float depth = -d;
    float xr = clamp(1.0 - depth / uThick, 0.0, 1.0);

    float2 gx = float2(1.0, 0.0);
    float2 gy = float2(0.0, 1.0);
    float2 g = float2(
        sdRoundBox(p + gx, b, uRadius) - sdRoundBox(p - gx, b, uRadius),
        sdRoundBox(p + gy, b, uRadius) - sdRoundBox(p - gy, b, uRadius));
    float2 n = g / max(length(g), 0.0001);

    float thetaI = asin(clamp(xr * xr, 0.0, 0.999));
    float thetaT = asin(sin(thetaI) / uFactor);
    float edgeF = -tan(thetaT - thetaI);
    float2 off = -n * edgeF * uDist;

    float k = (uDisp / 7.0) * 0.14;
    float r = uBg.eval(fc + off * (1.0 + k)).r;
    float gg = uBg.eval(fc + off).g;
    float bb = uBg.eval(fc + off * (1.0 - k)).b;
    float3 col = float3(r, gg, bb);

    // warna lebih hidup (vibrancy) + sedikit gelap agar teks tetap terbaca
    float lum = dot(col, float3(0.299, 0.587, 0.114));
    col = mix(float3(lum), col, 1.35);
    col = col * 0.84 + 0.03;
    col = mix(col, uTint.rgb, uTint.a);

    // gradasi dalam: atas lebih terang, bawah lebih dalam
    float v = clamp((p.y + b.y) / max(2.0 * b.y, 1.0), 0.0, 1.0);
    col += (1.0 - v) * 0.06;
    col *= 1.0 - v * 0.10;

    float rim = xr * xr * xr * xr * xr;
    col += rim * uFresnel;

    float2 ld = normalize(float2(-0.6, -0.8));
    float l1 = max(dot(n, ld), 0.0);
    float l2 = max(dot(n, -ld), 0.0) * 0.8;
    float glare = xr * xr * xr * (l1 + l2);
    col += glare * uGlare * 0.5;

    // garis kilau tipis tepat di tepi (specular), hangat di atas, dingin di bawah
    float line = smoothstep(2.2, 0.0, depth);
    float3 warm = float3(1.0, 0.93, 0.80);
    float3 cool = float3(0.80, 0.90, 1.0);
    col += line * mix(cool, warm, 1.0 - v) * (0.22 + 0.5 * l1);

    col = clamp(col, 0.0, 1.0);
    return half4(half3(col * aa), half(aa));
}
"""
