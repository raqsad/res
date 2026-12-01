package com.metrolist.music.raq.ui.components

import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.palette.graphics.Palette
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.metrolist.music.raq.image.withThumbnailSize
import com.metrolist.music.raq.perf.EffectProfile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Warna dominan cover + versi 32x32 px-nya (dipakai latar blur "kecil-lalu-besar" di HP menengah / Android 11-). */
class CoverColors(val base: Color, val tiny: Bitmap?)

/**
 * Satu permintaan Coil kecil (32x32) menghasilkan warna dominan sekaligus bitmap mini.
 * Memakai URL yang sama dengan cover di layar (lewat cache Coil), jadi tidak ada unduhan tambahan.
 */
@Composable
fun rememberCoverColors(url: String?, profile: EffectProfile, fallback: Color): CoverColors {
    val ctx = LocalContext.current
    // Warna lama dipertahankan sampai warna baru siap, supaya latar tidak berkedip saat ganti lagu.
    var colors by remember { mutableStateOf(CoverColors(fallback, null)) }
    LaunchedEffect(url, profile.coverPx) {
        if (url == null) return@LaunchedEffect
        val request = ImageRequest.Builder(ctx)
            .data(url.withThumbnailSize(profile.coverPx))
            .size(32, 32)
            .allowHardware(false) // Palette & getPixel butuh bitmap software
            .build()
        val result = ctx.imageLoader.execute(request) as? SuccessResult ?: return@LaunchedEffect
        val bitmap = result.image.toBitmap()
        val base = withContext(Dispatchers.Default) {
            val p = Palette.from(bitmap).maximumColorCount(8).generate()
            Color(p.getVibrantColor(p.getDominantColor(fallback.toArgb())))
        }
        colors = CoverColors(base, bitmap)
    }
    return colors
}
