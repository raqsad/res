package com.metrolist.music.raq.ui.screens

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.TextPaint
import android.text.TextUtils
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Satu lagu untuk kartu pemutar melayang di latar. [cover] boleh null (dipakai placeholder warna). */
class CardSong(val title: String, val artist: String, val cover: Bitmap?)

/**
 * Kartu Music DNA 1080x1920 (rasio Stories). Latar: cover teratas yang diburamkan + gradasi warna, lalu kolase
 * kartu pemutar lagu melayang (miring, bercover) dari lagu top pengguna, lalu heliks DNA 5 simpul di depannya.
 * Berat (banyak operasi bitmap): panggil dari thread latar, jangan dari UI thread.
 */
object DnaCard {
    private const val W = 1080
    private const val H = 1920

    // x, y, lebar, rotasi: kartu melayang di kiri/kanan heliks (tengah dibiarkan lapang untuk heliks).
    private val slots = listOf(
        floatArrayOf(40f, 430f, 330f, -9f),
        floatArrayOf(712f, 520f, 330f, 8f),
        floatArrayOf(20f, 930f, 300f, 6f),
        floatArrayOf(742f, 1000f, 310f, -7f),
    )

    fun render(dna: Dna, p: WrappedCard.Palette, songs: List<CardSong>): Bitmap {
        val bmp = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.isFilterBitmap = true

        // --- latar: cover teratas diburamkan (kecilkan lalu besarkan dengan filter), ditimpa gradasi warna
        val bgCover = songs.firstOrNull { it.cover != null }?.cover
        if (bgCover != null) {
            val tiny = Bitmap.createScaledBitmap(bgCover, 24, 42, true)
            c.drawBitmap(tiny, null, Rect(0, 0, W, H), paint)
            tiny.recycle()
        }
        paint.shader = LinearGradient(0f, 0f, W.toFloat(), H.toFloat(), intArrayOf(p.a, p.b, p.c), null, Shader.TileMode.CLAMP)
        paint.alpha = if (bgCover != null) 190 else 255
        c.drawRect(0f, 0f, W.toFloat(), H.toFloat(), paint)
        paint.alpha = 255
        fun orb(x: Float, y: Float, r: Float, color: Int, alpha: Int) {
            paint.shader = RadialGradient(x, y, r, (color and 0xFFFFFF) or (alpha shl 24), color and 0xFFFFFF, Shader.TileMode.CLAMP)
            c.drawCircle(x, y, r, paint)
        }
        orb(W * 0.85f, 260f, 640f, 0xFFFFFFFF.toInt(), 0x30)
        orb(100f, 1000f, 720f, p.c, 0x44)
        orb(W * 0.7f, 1750f, 620f, p.a, 0x44)
        paint.shader = null

        val tp = TextPaint(Paint.ANTI_ALIAS_FLAG)
        fun text(s: String, x: Float, y: Float, size: Float, bold: Boolean, alpha: Int = 255, maxW: Float = W - 160f, center: Boolean = false, spacing: Float = 0f, rgb: Int = 0xFFFFFF) {
            tp.reset(); tp.isAntiAlias = true
            tp.typeface = Typeface.create("sans-serif", if (bold) Typeface.BOLD else Typeface.NORMAL)
            tp.textSize = size; tp.color = (alpha shl 24) or rgb; tp.letterSpacing = spacing
            val out = TextUtils.ellipsize(s, tp, maxW, TextUtils.TruncateAt.END).toString()
            c.drawText(out, if (center) x - tp.measureText(out) / 2f else x, y, tp)
        }

        // --- kolase kartu pemutar melayang
        songs.take(slots.size).forEachIndexed { i, s ->
            val (x, y, w, rot) = slots[i].let { listOf(it[0], it[1], it[2], it[3]) }
            playerCard(c, paint, ::text, x, y, w, rot, s, i)
        }

        text("MUSIC DNA", W / 2f, 190f, 46f, true, 230, center = true, spacing = 0.35f)
        text(dna.archetype, W / 2f, 300f, 64f, true, 255, maxW = W - 120f, center = true)
        text(dna.code, W / 2f, 372f, 40f, false, 200, center = true, spacing = 0.25f)

        // --- heliks: dua untai sinus, 5 anak tangga = 5 sifat; ukuran simpul = nilai sifat; angka = urutan bilah di bawah
        val cx = 540f; val top = 470f; val bottom = 1290f; val amp = 175f
        val n = 70
        fun xA(t: Float) = cx + amp * sin(t)
        fun xB(t: Float) = cx + amp * sin(t + PI.toFloat())
        fun yAt(i: Int) = top + (bottom - top) * i / n
        val phase = 0.9f
        val turns = 2.6f * 2f * PI.toFloat()
        for (i in 0..n) {
            val t = phase + turns * i / n
            val y = yAt(i)
            val depthA = (cos(t) + 1f) / 2f
            for ((x, d) in listOf(xA(t) to depthA, xB(t) to (1f - depthA))) {
                paint.color = (((110 + 145 * d).toInt()) shl 24) or 0xFFFFFF
                c.drawCircle(x, y, 7f + 7f * d, paint)
            }
        }
        val rungs = dna.traits.size
        paint.strokeWidth = 5f
        dna.traits.forEachIndexed { k, tr ->
            val i = ((k + 0.5f) / rungs * n).toInt().coerceIn(0, n)
            val t = phase + turns * i / n
            val y = yAt(i)
            paint.color = 0x88FFFFFF.toInt()
            c.drawLine(xA(t), y, xB(t), y, paint)
            val r = 22f + tr.value / 100f * 24f
            paint.color = 0xFFFFFFFF.toInt()
            c.drawCircle(cx + (xA(t) - cx + xB(t) - cx) / 2f, y, r, paint)
            text("${k + 1}", cx, y + 12f, 34f, true, 255, center = true, rgb = p.b and 0xFFFFFF)
        }

        // --- bilah sifat di bawah
        val barTop = 1400f
        dna.traits.forEachIndexed { k, tr ->
            val y = barTop + k * 74f
            text("${k + 1}  ${tr.name}", 90f, y + 8f, 32f, false, 235, maxW = 300f)
            val l = 400f; val r = 960f
            paint.color = 0x33FFFFFF
            c.drawRoundRect(RectF(l, y - 14f, r, y + 14f), 14f, 14f, paint)
            paint.color = 0xFFFFFFFF.toInt()
            c.drawRoundRect(RectF(l, y - 14f, l + (r - l) * tr.value / 100f, y + 14f), 14f, 14f, paint)
        }
        text("Berst \u00B7 RaqMusic", W / 2f, H - 90f, 34f, false, 170, center = true, spacing = 0.15f)
        return bmp
    }

    /** Kartu pemutar bergaya ponsel: cover, judul, artis, progress, tombol. Dimiringkan [rot] derajat. */
    private fun playerCard(
        c: Canvas, paint: Paint,
        text: (String, Float, Float, Float, Boolean, Int, Float, Boolean, Float, Int) -> Unit,
        x: Float, y: Float, w: Float, rot: Float, s: CardSong, idx: Int,
    ) {
        val h = w * 1.38f
        val pad = w * 0.075f
        c.save()
        c.translate(x + w / 2f, y + h / 2f)
        c.rotate(rot)
        val l = -w / 2f; val t = -h / 2f
        val body = RectF(l, t, l + w, t + h)
        // bayangan + badan kartu kaca gelap
        paint.setShadowLayer(46f, 0f, 24f, 0x99000000.toInt())
        paint.color = 0xE61A1A22.toInt()
        c.drawRoundRect(body, 44f, 44f, paint)
        paint.clearShadowLayer()
        paint.style = Paint.Style.STROKE; paint.strokeWidth = 3f; paint.color = 0x40FFFFFF
        c.drawRoundRect(body, 44f, 44f, paint)
        paint.style = Paint.Style.FILL

        // cover
        val cs = w - 2 * pad
        val cr = RectF(l + pad, t + pad, l + pad + cs, t + pad + cs)
        val clip = Path().apply { addRoundRect(cr, 26f, 26f, Path.Direction.CW) }
        c.save(); c.clipPath(clip)
        if (s.cover != null) {
            val side = minOf(s.cover.width, s.cover.height)
            val src = Rect((s.cover.width - side) / 2, (s.cover.height - side) / 2, (s.cover.width + side) / 2, (s.cover.height + side) / 2)
            c.drawBitmap(s.cover, src, cr, paint)
        } else {
            val hue = floatArrayOf((idx * 70f + 200f) % 360f, 0.5f, 0.55f)
            paint.color = android.graphics.Color.HSVToColor(hue)
            c.drawRect(cr, paint)
        }
        c.restore()

        // judul, artis
        val ty = t + pad + cs + w * 0.13f
        text(s.title, l + pad, ty, w * 0.082f, true, 255, w - 2 * pad, false, 0f, 0xFFFFFF)
        text(s.artist, l + pad, ty + w * 0.105f, w * 0.068f, false, 170, w - 2 * pad, false, 0f, 0xFFFFFF)

        // progress
        val py = ty + w * 0.24f
        paint.color = 0x44FFFFFF
        c.drawRoundRect(RectF(l + pad, py - 4f, l + w - pad, py + 4f), 4f, 4f, paint)
        val pf = (0.28f + 0.17f * idx).coerceAtMost(0.85f)
        paint.color = 0xFFFFFFFF.toInt()
        c.drawRoundRect(RectF(l + pad, py - 4f, l + pad + (w - 2 * pad) * pf, py + 4f), 4f, 4f, paint)
        c.drawCircle(l + pad + (w - 2 * pad) * pf, py, 8f, paint)

        // tombol: prev, pause, next
        val by = py + w * 0.15f
        val mx = l + w / 2f
        val u = w * 0.035f
        paint.color = 0xFFFFFFFF.toInt()
        c.drawRect(mx - u * 1.1f, by - u * 1.6f, mx - u * 0.3f, by + u * 1.6f, paint)
        c.drawRect(mx + u * 0.3f, by - u * 1.6f, mx + u * 1.1f, by + u * 1.6f, paint)
        for (dir in listOf(-1f, 1f)) {
            val ox = mx + dir * w * 0.22f
            val tri = Path().apply {
                moveTo(ox - dir * u * 1.2f, by - u * 1.3f)
                lineTo(ox - dir * u * 1.2f, by + u * 1.3f)
                lineTo(ox + dir * u * 1.2f, by)
                close()
            }
            // segitiga menghadap ke arah tombol: kiri = prev (menghadap kiri), kanan = next
            c.drawPath(tri, paint)
        }
        c.restore()
    }
}
