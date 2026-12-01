package com.metrolist.music.raq.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.RadialGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.media.AudioManager
import android.view.KeyEvent
import android.widget.RemoteViews
import coil3.imageLoader
import coil3.request.allowHardware
import coil3.toBitmap
import com.metrolist.music.R
import com.metrolist.music.raq.ui.PlayerUi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.URL

/**
 * Widget layar utama ala iPhone: cover bulat-sudut, judul, artis, tombol play/pause (+ prev/next di versi lebar).
 * Warna latar diambil dari warna cover. Data disimpan di SharedPreferences supaya widget tetap menampilkan
 * lagu terakhir walau app ditutup. Tombol memakai media key, jadi jalan tanpa membuka UI.
 */
object NowPlayingWidget {
    const val ACTION_PLAY_PAUSE = "com.metrolist.music.raq.widget.PLAY_PAUSE"
    const val ACTION_NEXT = "com.metrolist.music.raq.widget.NEXT"
    const val ACTION_PREV = "com.metrolist.music.raq.widget.PREV"
    const val ACTION_LIKE = "com.metrolist.music.raq.widget.LIKE"

    private const val PREFS = "raq_widget"
    private const val COVER_PX = 360

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private fun coverFile(ctx: Context) = File(ctx.cacheDir, "widget_cover.png")
    private fun bgFile(ctx: Context, kind: String) = File(ctx.cacheDir, "widget_glass_$kind.png")
    private fun roundFile(ctx: Context) = File(ctx.cacheDir, "widget_round.png")

    /** Dipanggil dari AppRoot tiap lagu / status play berubah. */
    suspend fun sync(ctx: Context, st: PlayerUi) {
        val p = prefs(ctx)
        val t = st.track
        if (t == null) {
            p.edit().putBoolean("playing", false).apply()
        } else {
            val coverChanged = p.getString("cover_url", null) != t.coverUrl
            // Teks & status play ditulis DULU. Dulu ini menunggu unduhan cover (bisa 14 detik saat sinyal jelek/offline),
            // sehingga judul dan tombol widget terlihat macet.
            p.edit()
                .putString("title", t.title).putString("artist", t.artist)
                .putBoolean("playing", st.isPlaying).putBoolean("liked", st.liked)
                .putLong("pos", st.positionMs).putLong("dur", st.durationMs).apply()
            if (coverChanged) updateAll(ctx)
            if (coverChanged || !coverFile(ctx).exists() || !bgFile(ctx, "lyric").exists() || !bgFile(ctx, "bar").exists() || !roundFile(ctx).exists()) {
                val bmp = t.coverUrl?.let { withContext(Dispatchers.IO) { loadCover(it) ?: loadCoverFromCache(ctx, it) } }
                if (bmp != null) {
                    withContext(Dispatchers.IO) {
                        runCatching { coverFile(ctx).outputStream().use { rounded(bmp).compress(Bitmap.CompressFormat.PNG, 100, it) } }
                        // Latar Liquid Glass digambar sekali per lagu: blur cover + kilau + tepi bercahaya.
                        runCatching { bgFile(ctx, "small").outputStream().use { glassBg(bmp, 440, 440).compress(Bitmap.CompressFormat.PNG, 100, it) } }
                        runCatching { bgFile(ctx, "lyric").outputStream().use { glassBg(bmp, 880, 660).compress(Bitmap.CompressFormat.PNG, 100, it) } }
                        runCatching { bgFile(ctx, "medium").outputStream().use { glassBg(bmp, 880, 440).compress(Bitmap.CompressFormat.PNG, 100, it) } }
                        runCatching { bgFile(ctx, "bar").outputStream().use { glassBg(bmp, 880, 190).compress(Bitmap.CompressFormat.PNG, 100, it) } }
                        runCatching { roundFile(ctx).outputStream().use { circle(bmp).compress(Bitmap.CompressFormat.PNG, 100, it) } }
                    }
                    p.edit().putInt("tint", tintOf(bmp)).putString("cover_url", t.coverUrl).apply()
                } else if (coverChanged) {
                    // Cover lagu baru tidak bisa diambil (offline & belum ada di cache): jangan tampilkan cover lagu lama.
                    coverFile(ctx).delete()
                    bgFile(ctx, "small").delete(); bgFile(ctx, "medium").delete(); bgFile(ctx, "lyric").delete(); bgFile(ctx, "bar").delete(); roundFile(ctx).delete()
                    p.edit().putInt("tint", 0xFF2C2C2E.toInt()).putString("cover_url", null).apply()
                }
            }
        }
        updateAll(ctx)
    }

    fun updateAll(ctx: Context) {
        val mgr = AppWidgetManager.getInstance(ctx)
        val targets = listOf(
            NowPlayingSmallWidget::class.java to R.layout.raq_w_layout_small,
            NowPlayingMediumWidget::class.java to R.layout.raq_w_layout_medium,
            NowPlayingSquareWidget::class.java to R.layout.raq_w_layout_square,
            NowPlayingLyricWidget::class.java to R.layout.raq_w_layout_lyric,
            NowPlayingBarWidget::class.java to R.layout.raq_w_layout_bar,
            NowPlayingRoundWidget::class.java to R.layout.raq_w_layout_round,
        )
        for ((cls, layout) in targets) {
            val ids = mgr.getAppWidgetIds(ComponentName(ctx, cls))
            if (ids.isNotEmpty()) mgr.updateAppWidget(ids, build(ctx, layout))
        }
    }

    private fun build(ctx: Context, layout: Int): RemoteViews {
        val p = prefs(ctx)
        val rv = RemoteViews(ctx.packageName, layout)
        rv.setTextViewText(R.id.w_title, p.getString("title", null) ?: ctx.getString(R.string.raq_w_idle_title))
        rv.setTextViewText(R.id.w_artist, p.getString("artist", null) ?: ctx.getString(R.string.raq_w_idle_sub))

        val coverSrc = if (layout == R.layout.raq_w_layout_round) roundFile(ctx) else coverFile(ctx)
        val bmp = coverSrc.takeIf { it.exists() }?.let { runCatching { BitmapFactory.decodeFile(it.path) }.getOrNull() }
        if (bmp != null) rv.setImageViewBitmap(R.id.w_cover, bmp) else rv.setImageViewResource(R.id.w_cover, R.drawable.raq_w_cover_placeholder)
        val glass = bgFile(ctx, when (layout) { R.layout.raq_w_layout_medium -> "medium"; R.layout.raq_w_layout_lyric -> "lyric"; R.layout.raq_w_layout_bar -> "bar"; else -> "small" })
            .takeIf { it.exists() }?.let { runCatching { BitmapFactory.decodeFile(it.path) }.getOrNull() }
        if (glass != null) {
            rv.setImageViewBitmap(R.id.w_tint, glass)
            rv.setInt(R.id.w_tint, "setColorFilter", Color.TRANSPARENT)
            rv.setViewVisibility(R.id.w_glass, android.view.View.GONE)
        } else {
            rv.setInt(R.id.w_tint, "setColorFilter", p.getInt("tint", 0xFF2C2C2E.toInt()))
            rv.setViewVisibility(R.id.w_glass, android.view.View.VISIBLE)
        }
        rv.setImageViewResource(R.id.w_play, if (p.getBoolean("playing", false)) R.drawable.raq_w_pause else R.drawable.raq_w_play)

        rv.setOnClickPendingIntent(R.id.w_play, action(ctx, ACTION_PLAY_PAUSE, 1))
        // Suka (hati) + progress lagu. Posisi disegarkan tiap beberapa detik oleh runProgressTicker selama app hidup.
        rv.setImageViewResource(R.id.w_like, if (p.getBoolean("liked", false)) R.drawable.raq_w_liked else R.drawable.raq_w_like)
        rv.setOnClickPendingIntent(R.id.w_like, action(ctx, ACTION_LIKE, 4))
        rv.setProgressBar(R.id.w_progress, 1000, progressValue(p), false)
        if (layout == R.layout.raq_w_layout_lyric) {
            val cur = p.getString("lyric_cur", "").orEmpty()
            rv.setTextViewText(R.id.w_lyric, cur.ifBlank { if (p.getString("title", null) == null) ctx.getString(R.string.raq_w_lyric_idle) else "\u266A" })
            rv.setTextViewText(R.id.w_lyric_next, p.getString("lyric_next", "").orEmpty())
        }
        if (layout != R.layout.raq_w_layout_small && layout != R.layout.raq_w_layout_round) {
            rv.setOnClickPendingIntent(R.id.w_next, action(ctx, ACTION_NEXT, 2))
            rv.setOnClickPendingIntent(R.id.w_prev, action(ctx, ACTION_PREV, 3))
        }
        // Tap di bagian lain widget = buka app.
        ctx.packageManager.getLaunchIntentForPackage(ctx.packageName)?.let {
            rv.setOnClickPendingIntent(R.id.w_root, PendingIntent.getActivity(ctx, 0, it, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
        }
        return rv
    }

    private fun progressValue(p: android.content.SharedPreferences): Int {
        val dur = p.getLong("dur", 0L); val pos = p.getLong("pos", 0L)
        return if (dur > 0) (pos * 1000 / dur).toInt().coerceIn(0, 1000) else 0
    }

    /** Update ringan (hanya progress bar) supaya hemat baterai; tidak menggambar ulang cover/kaca. */
    fun updateProgress(ctx: Context) {
        val mgr = AppWidgetManager.getInstance(ctx)
        val v = progressValue(prefs(ctx))
        val targets = listOf(
            NowPlayingMediumWidget::class.java to R.layout.raq_w_layout_medium,
            NowPlayingSquareWidget::class.java to R.layout.raq_w_layout_square,
            NowPlayingLyricWidget::class.java to R.layout.raq_w_layout_lyric,
        )
        for ((cls, layout) in targets) {
            val ids = mgr.getAppWidgetIds(ComponentName(ctx, cls))
            if (ids.isNotEmpty()) mgr.partiallyUpdateAppWidget(ids, RemoteViews(ctx.packageName, layout).apply { setProgressBar(R.id.w_progress, 1000, v, false) })
        }
    }

    private fun hasProgressWidget(ctx: Context): Boolean {
        val mgr = AppWidgetManager.getInstance(ctx)
        return listOf(NowPlayingMediumWidget::class.java, NowPlayingSquareWidget::class.java, NowPlayingLyricWidget::class.java)
            .any { mgr.getAppWidgetIds(ComponentName(ctx, it)).isNotEmpty() }
    }

    /** Menggerakkan progress bar tiap 3 detik selama lagu diputar dan ada widget yang memakainya. */
    suspend fun runProgressTicker(ctx: Context, bridge: com.metrolist.music.raq.ui.MusicBridge) {
        while (true) {
            val st = bridge.player.value
            if (st.track != null && st.isPlaying && hasProgressWidget(ctx)) {
                prefs(ctx).edit().putLong("pos", st.positionMs).putLong("dur", st.durationMs).apply()
                updateProgress(ctx)
            }
            kotlinx.coroutines.delay(3000)
        }
    }

    internal fun toggleLikedFlag(ctx: Context) {
        val p = prefs(ctx)
        p.edit().putBoolean("liked", !p.getBoolean("liked", false)).apply()
        updateAll(ctx)
    }

    private fun action(ctx: Context, act: String, code: Int): PendingIntent =
        PendingIntent.getBroadcast(
            ctx, code, Intent(ctx, WidgetActionReceiver::class.java).setAction(act),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

    // ---- gambar ---------------------------------------------------------------------------------------------

    private fun loadCover(url: String): Bitmap? = runCatching {
        val conn = URL(url).openConnection().apply { connectTimeout = 3000; readTimeout = 5000 }
        val src = conn.getInputStream().use { BitmapFactory.decodeStream(it) } ?: return null
        val side = minOf(src.width, src.height)
        val sq = Bitmap.createBitmap(src, (src.width - side) / 2, (src.height - side) / 2, side, side)
        Bitmap.createScaledBitmap(sq, COVER_PX, COVER_PX, true)
    }.getOrNull()

    /** Cadangan saat offline: ambil cover dari cache Coil (cover yang pernah tampil di app tetap ada di disk). */
    private suspend fun loadCoverFromCache(ctx: Context, url: String): Bitmap? = runCatching {
        val req = coil3.request.ImageRequest.Builder(ctx).data(url).size(COVER_PX, COVER_PX)
            .networkCachePolicy(coil3.request.CachePolicy.DISABLED)
            .allowHardware(false).build()
        val res = ctx.imageLoader.execute(req) as? coil3.request.SuccessResult ?: return null
        val src = res.image.toBitmap()
        val side = minOf(src.width, src.height)
        val sq = Bitmap.createBitmap(src, (src.width - side) / 2, (src.height - side) / 2, side, side)
        Bitmap.createScaledBitmap(sq, COVER_PX, COVER_PX, true)
    }.getOrNull()

    private fun rounded(src: Bitmap): Bitmap {
        val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = BitmapShader(src, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP) }
        val r = src.width * 0.18f
        Canvas(out).drawRoundRect(RectF(0f, 0f, src.width.toFloat(), src.height.toFloat()), r, r, paint)
        return out
    }

    /**
     * Latar kaca ala iOS "Liquid Glass": cover di-blur halus + warna lebih hidup, kilau diagonal, sorot cahaya di sudut,
     * garis kilau di tepi atas dan tepi bercahaya. Widget tidak bisa memakai shader, jadi semuanya digambar ke bitmap.
     */
    private fun glassBg(src: Bitmap, w: Int, h: Int): Bitmap {
        val wf = w.toFloat(); val hf = h.toFloat()
        val rect = RectF(0f, 0f, wf, hf)
        val r = hf * 0.17f
        val base = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(base)
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val soft = Bitmap.createScaledBitmap(Bitmap.createScaledBitmap(src, 20, 20, true), 160, 160, true)
        p.colorFilter = ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(1.5f) })
        c.drawBitmap(soft, null, rect, p)
        p.colorFilter = null
        p.color = 0x66000000; c.drawRect(rect, p)
        p.shader = RadialGradient(wf * 0.15f, 0f, wf * 0.75f, 0x55FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP)
        c.drawRect(rect, p)
        p.shader = LinearGradient(0f, 0f, wf, hf, intArrayOf(0x40FFFFFF, 0x0AFFFFFF, 0x00FFFFFF, 0x1CFFFFFF), floatArrayOf(0f, .35f, .6f, 1f), Shader.TileMode.CLAMP)
        c.drawRect(rect, p)
        p.shader = LinearGradient(0f, hf * 0.55f, 0f, hf, 0x00000000, 0x40000000, Shader.TileMode.CLAMP)
        c.drawRect(rect, p)
        p.shader = null

        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val oc = Canvas(out)
        p.shader = BitmapShader(base, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        oc.drawRoundRect(rect, r, r, p)
        p.shader = null
        p.style = Paint.Style.STROKE
        p.strokeWidth = 2f; p.color = 0x28000000
        oc.drawRoundRect(RectF(5f, 5f, wf - 5f, hf - 5f), r - 5f, r - 5f, p)
        p.strokeWidth = 3.5f
        p.shader = LinearGradient(0f, 0f, wf, hf, intArrayOf(0xDDFFFFFF.toInt(), 0x33FFFFFF, 0x14FFFFFF, 0x88FFFFFF.toInt()), floatArrayOf(0f, .35f, .65f, 1f), Shader.TileMode.CLAMP)
        oc.drawRoundRect(RectF(1.75f, 1.75f, wf - 1.75f, hf - 1.75f), r, r, p)
        p.strokeWidth = 2f
        p.shader = LinearGradient(r, 0f, wf - r, 0f, intArrayOf(0x00FFFFFF, 0xB0FFFFFF.toInt(), 0x00FFFFFF), null, Shader.TileMode.CLAMP)
        oc.drawLine(r, 7f, wf - r, 7f, p)
        return out
    }

    /** Cover berbentuk lingkaran dengan cincin kaca tipis (widget bulat). */
    private fun circle(src: Bitmap): Bitmap {
        val n = src.width
        val out = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val r = n / 2f
        p.shader = BitmapShader(src, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        c.drawCircle(r, r, r - 4f, p)
        p.shader = RadialGradient(r, r, r, intArrayOf(0x00000000, 0x00000000, 0x33000000), floatArrayOf(0f, .8f, 1f), Shader.TileMode.CLAMP)
        c.drawCircle(r, r, r - 4f, p)
        p.shader = null; p.style = Paint.Style.STROKE; p.strokeWidth = 5f; p.color = 0xB0FFFFFF.toInt()
        c.drawCircle(r, r, r - 3f, p)
        return out
    }

    /** Warna rata-rata cover, digelapkan supaya teks putih tetap terbaca. */
    private fun tintOf(src: Bitmap): Int {
        val px = Bitmap.createScaledBitmap(src, 1, 1, true).getPixel(0, 0)
        val hsv = FloatArray(3)
        Color.colorToHSV(px, hsv)
        hsv[1] = (hsv[1] * 1.1f).coerceAtMost(1f)
        hsv[2] = (hsv[2] * 0.6f).coerceIn(0.16f, 0.5f)
        return Color.HSVToColor(hsv)
    }

    // ---- lirik di widget ------------------------------------------------------------------------------------

    private val StampRe = Regex("\\[(\\d+):(\\d+)(?:[.:](\\d+))?]")
    private val WordRe = Regex("<\\d+:\\d+(?:[.:]\\d+)?>")

    private fun parseLrc(raw: String?): List<Pair<Long, String>> {
        if (raw.isNullOrBlank()) return emptyList()
        val out = ArrayList<Pair<Long, String>>()
        for (line in raw.lines()) {
            val stamps = StampRe.findAll(line).toList()
            if (stamps.isEmpty()) continue
            val text = line.substring(stamps.last().range.last + 1).replace(WordRe, "").trim()
            for (m in stamps) {
                val (mm, ss, fr) = m.destructured
                val ms = mm.toLong() * 60_000 + ss.toLong() * 1000 + (fr.padEnd(3, '0').take(3).toLongOrNull() ?: 0L)
                out += ms to text
            }
        }
        return out.sortedBy { it.first }
    }

    private fun hasLyricWidget(ctx: Context) =
        AppWidgetManager.getInstance(ctx).getAppWidgetIds(ComponentName(ctx, NowPlayingLyricWidget::class.java)).isNotEmpty()

    /**
     * Mengisi baris lirik aktif ke widget lirik. Hanya bekerja kalau widget lirik terpasang, dan hanya saat app
     * masih hidup di memori (sumber waktu dan lirik datang dari pemutar).
     */
    suspend fun runLyricFeeder(ctx: Context, bridge: com.metrolist.music.raq.ui.MusicBridge) {
        var lastId: String? = null
        var lines: List<Pair<Long, String>> = emptyList()
        var lastIdx = -2
        var lastTry = 0L
        fun push(cur: String, next: String) {
            prefs(ctx).edit().putString("lyric_cur", cur).putString("lyric_next", next).apply()
            updateAll(ctx)
        }
        while (true) {
            if (!hasLyricWidget(ctx)) { kotlinx.coroutines.delay(5000); continue }
            val st = bridge.player.value
            val id = st.track?.id
            if (id != lastId) {
                lastId = id; lastIdx = -2; lastTry = System.currentTimeMillis()
                lines = if (id == null) emptyList() else withContext(Dispatchers.IO) { parseLrc(runCatching { bridge.lyricsRaw() }.getOrNull()) }
                push("", "")
            }
            // Lirik kosong (mis. tadi offline): coba lagi tiap 20 detik selama lagu yang sama masih jalan.
            if (id != null && lines.isEmpty() && st.isPlaying && System.currentTimeMillis() - lastTry > 20_000) {
                lastTry = System.currentTimeMillis()
                val again = withContext(Dispatchers.IO) { parseLrc(runCatching { bridge.lyricsRaw() }.getOrNull()) }
                if (again.isNotEmpty()) { lines = again; lastIdx = -2 }
            }
            if (lines.isNotEmpty() && st.isPlaying) {
                val pos = st.positionMs + 150
                val idx = lines.indexOfLast { it.first <= pos }
                if (idx != lastIdx) {
                    lastIdx = idx
                    push(lines.getOrNull(idx)?.second.orEmpty(), lines.getOrNull(idx + 1)?.second.orEmpty())
                }
            }
            kotlinx.coroutines.delay(400)
        }
    }

    /** Dipanggil receiver saat tombol ditekan: kirim media key ke sesi musik yang aktif. */
    internal fun dispatchKey(ctx: Context, key: Int) {
        val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, key))
        am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, key))
    }

    internal fun togglePlayingFlag(ctx: Context) {
        val p = prefs(ctx)
        p.edit().putBoolean("playing", !p.getBoolean("playing", false)).apply()
        updateAll(ctx)
    }
}

class WidgetActionReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        when (intent.action) {
            NowPlayingWidget.ACTION_PLAY_PAUSE -> {
                NowPlayingWidget.dispatchKey(ctx, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
                NowPlayingWidget.togglePlayingFlag(ctx) // tampilan langsung berubah; status asli menyusul dari app
            }
            NowPlayingWidget.ACTION_LIKE -> {
                // Butuh app hidup di memori (bridge). Kalau app sudah mati, tombol suka tidak melakukan apa-apa.
                val b = com.metrolist.music.raq.island.DynamicIslandService.bridge
                if (b != null) { b.toggleLike(); NowPlayingWidget.toggleLikedFlag(ctx) }
            }
            NowPlayingWidget.ACTION_NEXT -> NowPlayingWidget.dispatchKey(ctx, KeyEvent.KEYCODE_MEDIA_NEXT)
            NowPlayingWidget.ACTION_PREV -> NowPlayingWidget.dispatchKey(ctx, KeyEvent.KEYCODE_MEDIA_PREVIOUS)
        }
    }
}

class NowPlayingSmallWidget : AppWidgetProvider() {
    override fun onUpdate(ctx: Context, mgr: AppWidgetManager, ids: IntArray) = NowPlayingWidget.updateAll(ctx)
    override fun onEnabled(ctx: Context) = NowPlayingWidget.updateAll(ctx)
}

class NowPlayingMediumWidget : AppWidgetProvider() {
    override fun onUpdate(ctx: Context, mgr: AppWidgetManager, ids: IntArray) = NowPlayingWidget.updateAll(ctx)
    override fun onEnabled(ctx: Context) = NowPlayingWidget.updateAll(ctx)
}

class NowPlayingSquareWidget : AppWidgetProvider() {
    override fun onUpdate(ctx: Context, mgr: AppWidgetManager, ids: IntArray) = NowPlayingWidget.updateAll(ctx)
    override fun onEnabled(ctx: Context) = NowPlayingWidget.updateAll(ctx)
}

class NowPlayingLyricWidget : AppWidgetProvider() {
    override fun onUpdate(ctx: Context, mgr: AppWidgetManager, ids: IntArray) = NowPlayingWidget.updateAll(ctx)
    override fun onEnabled(ctx: Context) = NowPlayingWidget.updateAll(ctx)
}

class NowPlayingBarWidget : AppWidgetProvider() {
    override fun onUpdate(ctx: Context, mgr: AppWidgetManager, ids: IntArray) = NowPlayingWidget.updateAll(ctx)
    override fun onEnabled(ctx: Context) = NowPlayingWidget.updateAll(ctx)
}

class NowPlayingRoundWidget : AppWidgetProvider() {
    override fun onUpdate(ctx: Context, mgr: AppWidgetManager, ids: IntArray) = NowPlayingWidget.updateAll(ctx)
    override fun onEnabled(ctx: Context) = NowPlayingWidget.updateAll(ctx)
}
