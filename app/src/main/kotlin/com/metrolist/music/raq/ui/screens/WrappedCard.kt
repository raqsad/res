package com.metrolist.music.raq.ui.screens

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Build
import android.provider.MediaStore
import android.text.TextPaint
import android.text.TextUtils
import android.widget.Toast
import androidx.core.content.FileProvider
import java.io.File

/** Kartu Wrapped 1080x1920 (rasio Stories) yang digambar langsung ke Bitmap, siap dibagikan. */
object WrappedCard {
    class Palette(val a: Int, val b: Int, val c: Int)
    class Texts(val title: String, val minutes: String, val summary: String, val artists: String, val songs: String, val footer: String)

    val palettes = listOf(
        Palette(0xFFB0185E.toInt(), 0xFF3B1E8F.toInt(), 0xFF0E7490.toInt()), // Pink Aurora
        Palette(0xFF0F2027.toInt(), 0xFF2C5364.toInt(), 0xFF22D3EE.toInt()), // Samudra
        Palette(0xFFFF512F.toInt(), 0xFFDD2476.toInt(), 0xFF5B2A86.toInt()), // Senja
        Palette(0xFF0B0B10.toInt(), 0xFF2A1B5E.toInt(), 0xFFEC3B73.toInt()), // Malam
    )

    private const val W = 1080
    private const val H = 1920

    fun render(t: Texts, p: Palette, minutes: Long, artists: List<String>, songs: List<Pair<String, String>>): Bitmap {
        val bmp = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.shader = LinearGradient(0f, 0f, W.toFloat(), H.toFloat(), intArrayOf(p.a, p.b, p.c), null, Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, W.toFloat(), H.toFloat(), paint)
        fun orb(x: Float, y: Float, r: Float, color: Int, alpha: Int) {
            paint.shader = RadialGradient(x, y, r, (color and 0xFFFFFF) or (alpha shl 24), color and 0xFFFFFF, Shader.TileMode.CLAMP)
            c.drawCircle(x, y, r, paint)
        }
        orb(W * 0.9f, 220f, 620f, 0xFFFFFFFF.toInt(), 0x30)
        orb(120f, 1100f, 700f, p.c, 0x55)
        orb(W * 0.7f, 1800f, 600f, p.a, 0x55)
        paint.shader = null

        val tp = TextPaint(Paint.ANTI_ALIAS_FLAG)
        fun text(s: String, x: Float, y: Float, size: Float, bold: Boolean, alpha: Int = 255, maxW: Float = W - 160f, center: Boolean = false, spacing: Float = 0f) {
            tp.reset(); tp.isAntiAlias = true
            tp.typeface = Typeface.create("sans-serif", if (bold) Typeface.BOLD else Typeface.NORMAL)
            tp.textSize = size; tp.color = (alpha shl 24) or 0xFFFFFF; tp.letterSpacing = spacing
            val out = TextUtils.ellipsize(s, tp, maxW, TextUtils.TruncateAt.END).toString()
            c.drawText(out, if (center) x - tp.measureText(out) / 2f else x, y, tp)
        }
        fun glass(top: Float, bottom: Float) {
            val r = RectF(60f, top, W - 60f, bottom)
            paint.style = Paint.Style.FILL; paint.color = 0x26FFFFFF
            c.drawRoundRect(r, 56f, 56f, paint)
            paint.style = Paint.Style.STROKE; paint.strokeWidth = 2.5f; paint.color = 0x66FFFFFF
            c.drawRoundRect(r, 56f, 56f, paint)
            paint.style = Paint.Style.FILL
        }

        text(t.title.uppercase(), 80f, 170f, 44f, true, 230, spacing = 0.18f)
        text(minutes.toString(), 80f, 470f, 230f, true)
        text(t.minutes, 80f, 548f, 48f, false, 215)
        text(t.summary, 80f, 618f, 36f, false, 170)

        glass(700f, 1220f)
        text(t.artists, 120f, 785f, 44f, true)
        artists.take(5).forEachIndexed { i, a ->
            val y = 880f + i * resolveStep()
            text("${i + 1}", 120f, y, 46f, true, if (i == 0) 255 else 170)
            text(a, 200f, y, 46f, i == 0, 255, maxW = W - 330f)
        }
        glass(1260f, 1780f)
        text(t.songs, 120f, 1345f, 44f, true)
        songs.take(5).forEachIndexed { i, (title, artist) ->
            val y = 1440f + i * resolveStep()
            text("${i + 1}", 120f, y, 46f, true, if (i == 0) 255 else 170)
            text(title, 200f, y - 8f, 42f, i == 0, 255, maxW = W - 330f)
            text(artist, 200f, y + 32f, 30f, false, 160, maxW = W - 330f)
        }
        text(t.footer, W / 2f, 1858f, 34f, false, 190, center = true, spacing = 0.08f)
        return bmp
    }

    private fun resolveStep() = 84f

    /** Simpan ke galeri (Android 10+ tanpa izin) lalu buka menu bagikan (Instagram, TikTok, WhatsApp, dll). */
    fun share(ctx: Context, bmp: Bitmap, chooserTitle: String, failMsg: String) {
        val uri = runCatching {
            if (Build.VERSION.SDK_INT >= 29) {
                val v = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, "berst-wrapped-${System.currentTimeMillis()}.png")
                    put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                    put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/Berst")
                }
                val u = ctx.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v)!!
                ctx.contentResolver.openOutputStream(u)!!.use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
                u
            } else {
                val f = File(ctx.cacheDir, "berst-wrapped.png")
                f.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
                FileProvider.getUriForFile(ctx, ctx.packageName + ".FileProvider", f)
            }
        }.getOrNull()
        if (uri == null) { Toast.makeText(ctx, failMsg, Toast.LENGTH_SHORT).show(); return }
        val send = Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        runCatching { ctx.startActivity(Intent.createChooser(send, chooserTitle).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }
}
