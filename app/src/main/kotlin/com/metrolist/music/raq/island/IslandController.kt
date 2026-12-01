package com.metrolist.music.raq.island

import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.graphics.Rect
import android.hardware.display.DisplayManager
import android.os.Build
import android.provider.Settings
import android.view.Choreographer
import android.view.Display
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.WindowInsets
import android.view.WindowManager
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.*
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.metrolist.music.raq.RaqPrefs
import com.metrolist.music.raq.ui.MusicBridge
import com.metrolist.music.raq.ui.Track
import com.metrolist.music.raq.ui.components.Cover
import com.metrolist.music.raq.ui.theme.Mint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/** Tiga state island: MINIMAL (pill di kamera), COMPACT (live activity), EXPANDED (kartu besar). */
internal enum class IslandMode { MINIMAL, COMPACT, EXPANDED }

/** Pill hilang sekian ms setelah musik berhenti (ubah ke Long.MAX_VALUE kalau mau pill minimal selalu tampil). */
internal const val IDLE_HIDE_MS = 30_000L

/** Kartu expanded menutup sendiri setelah sekian ms tanpa interaksi. */
internal const val AUTO_CLOSE_MS = 6000L

private const val EXPANDED_RADIUS_DP = 40f   // sudut kartu expanded (36-44dp)
private const val EXPANDED_MARGIN_DP = 8f      // margin kiri-kanan kartu expanded (8-12dp)
private const val TAP_STRIP_DP = 10f        // jalur cadangan: bagian pil di BAWAH status bar yang benar-benar menerima sentuhan
private const val SWIPE_DP = 22f            // jarak geser untuk buka/tutup ala iPhone
private const val HIT_SLOP_DP = 12f         // area tap tambahan di sekeliling pil
private const val EXPANDED_BODY_DP = 164f    // tinggi isi kartu di bawah area kamera

/**
 * Clock frame berbasis Choreographer supaya Animatable bisa jalan di luar composition
 * (controller menggerakkan lebar/tinggi/radius, sekaligus mengatur ukuran jendela).
 */
private object ChoreographerClock : MonotonicFrameClock {
    override suspend fun <R> withFrameNanos(onFrame: (Long) -> R): R =
        suspendCancellableCoroutine { cont ->
            val ch = Choreographer.getInstance()
            val cb = Choreographer.FrameCallback { t -> cont.resumeWith(runCatching { onFrame(t) }) }
            ch.postFrameCallback(cb)
            cont.invokeOnCancellation { ch.removeFrameCallback(cb) }
        }
}

/** Pemilik lifecycle + saved state untuk ComposeView yang ditempel lewat WindowManager (bukan Activity). */
private class IslandOwner : LifecycleOwner, SavedStateRegistryOwner {
    private val registry = LifecycleRegistry(this)
    private val controller = SavedStateRegistryController.create(this)
    override val lifecycle: Lifecycle get() = registry
    override val savedStateRegistry: SavedStateRegistry get() = controller.savedStateRegistry

    init {
        controller.performAttach()
        controller.performRestore(null)
        registry.currentState = Lifecycle.State.STARTED
    }

    fun destroy() { registry.currentState = Lifecycle.State.DESTROYED }
}

/** Posisi kamera di layar (px). [real] = false berarti cutout virtual (HP tanpa cutout). */
private data class Geo(val cx: Float, val screenW: Int, val cutTop: Float, val cutBottom: Float, val cutW: Float, val real: Boolean)

/** Semua ukuran dalam dp, diturunkan dari [Geo]. */
private data class Sizes(
    val minW: Float, val compW: Float, val baseH: Float, val expW: Float, val expH: Float,
    val cutTop: Float, val cutH: Float, val cutW: Float, val topPad: Float,
    val pillTop: Float, // jarak atas pil dari tepi layar (dp): pil hanya membungkus kamera, tidak menjulur sampai ujung atas
)

/** Kotak jendela dalam px (koordinat layar). */
private data class Win(val left: Int, val top: Int, val w: Int, val h: Int)

private fun union(a: Win, b: Win): Win {
    if (a.w == 0 || a.h == 0) return b
    val l = minOf(a.left, b.left); val t = minOf(a.top, b.top)
    val r = maxOf(a.left + a.w, b.left + b.w); val bt = maxOf(a.top + a.h, b.top + b.h)
    return Win(l, t, r - l, bt - t)
}

/**
 * Otak + UI Dynamic Island. Dipakai bersama oleh:
 *  - DynamicIslandAccessibilityService (TYPE_ACCESSIBILITY_OVERLAY, di atas status bar, bisa dipencet), dan
 *  - DynamicIslandService (fallback TYPE_APPLICATION_OVERLAY, di bawah status bar).
 *
 * SATU jendela saja. Ukuran jendela hanya berubah di dua saat: dibesarkan SEBELUM animasi buka,
 * dan dikecilkan SESUDAH animasi selesai. Isi (lebar, tinggi, radius) dianimasikan di dalam Compose.
 */
internal class IslandController(
    private val ctx: Context,
    private val windowType: Int,
    /** true = jalur lama: pill ditaruh tepat di bawah status bar (overlay biasa tidak menerima sentuhan di status bar). */
    private val belowStatusBar: Boolean,
) {
    private val wm = ctx.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val owner = IslandOwner()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate + ChoreographerClock)
    private val scale: Float get() = ctx.resources.displayMetrics.density

    // Preferensi (dibaca saat start): ISLAND_LONG = lebar compact, ISLAND_POS = offset vertikal kecil (0 = mentok atas).
    private var long = false
    private var posOffsetDp = 0

    // Geometri & state yang dibaca Compose.
    private var legacyRects: List<Rect>? = null // API 28-30: cutout dari WindowInsets jendela sendiri
    private var geo by mutableStateOf(Geo(0f, 0, 0f, 0f, 0f, false))
    private var sizes by mutableStateOf(Sizes(60f, 100f, 32f, 340f, 200f, 0f, 30f, 16f, 14f, 0f))
    private var mode by mutableStateOf(IslandMode.MINIMAL)
    private val winLeft = mutableStateOf(0)

    private val aw = Animatable(0f)         // lebar pill (dp)
    private val ah = Animatable(0f)         // tinggi pill (dp)
    private val ar = Animatable(0f)         // radius sudut (dp)
    private val aCompact = Animatable(0f)   // alpha isi compact
    private val aExpanded = Animatable(0f)  // alpha isi expanded
    private val openSpec = spring<Float>(dampingRatio = 0.74f, stiffness = 340f)  // membal halus saat melebar
    private val closeSpec = spring<Float>(dampingRatio = 0.9f, stiffness = 520f)  // cepat & rapat saat menciut

    private var view: ComposeView? = null
    private var curWin = Win(0, 0, 0, 0)
    private var transitionJob: Job? = null
    private var autoCloseJob: Job? = null
    private var idleJob: Job? = null
    private var playing = false
    private var lastId: String? = null
    private var lockedOut = false

    /** Island TIDAK tampil di layar kunci (digantikan pemutar layar kunci Berst). Dipanggil saat kunci layar berubah. */
    fun setLockedOut(v: Boolean) {
        if (v == lockedOut) return
        lockedOut = v
        if (v) hide() else lastId?.let { onPlayer(it, playing) }
    }

    // ------------------------------------------------------------------ siklus hidup

    fun start() {
        val p = RaqPrefs.of(ctx)
        long = p.getBoolean(RaqPrefs.ISLAND_LONG, false)
        posOffsetDp = p.getInt(RaqPrefs.ISLAND_POS, 0).coerceIn(0, 3) * 4
        geo = readGeo(); sizes = computeSizes(geo)
        lockedOut = (ctx.getSystemService(Context.KEYGUARD_SERVICE) as android.app.KeyguardManager).isKeyguardLocked
        val b = DynamicIslandService.bridge ?: return
        scope.launch {
            b.player.map { it.track?.id to it.isPlaying }.distinctUntilChanged()
                .collect { (id, isPlaying) -> onPlayer(id, isPlaying) }
        }
    }

    fun destroy() {
        scope.cancel()
        detach()
        owner.destroy()
    }

    /** Layar berputar / ukuran tampilan berubah. */
    fun onConfigChanged() { scope.launch { reconfigure() } }

    private suspend fun reconfigure() {
        geo = readGeo(); sizes = computeSizes(geo)
        if (view == null) return
        transitionJob?.cancel()
        snapTo(mode, sizes)
        applyWindow(winFor(mode, sizes))
    }

    // ------------------------------------------------------------------ logika state

    private fun idleTarget() = if (playing) IslandMode.COMPACT else IslandMode.MINIMAL

    private fun onPlayer(id: String?, isPlaying: Boolean) {
        playing = isPlaying
        if (id == null) { lastId = null; hide(); return }
        val changed = lastId != null && lastId != id
        lastId = id
        if (lockedOut) return
        idleJob?.cancel()
        when {
            changed -> expand()                          // ganti lagu -> kartu melebar sebentar
            mode == IslandMode.EXPANDED && view != null -> restartAutoClose()
            else -> applyIdle()
        }
    }

    /** Kembali ke state 2 (musik jalan) atau state 1 (pause). Pause terlalu lama -> pill hilang. */
    private fun applyIdle() {
        idleJob?.cancel()
        val t = idleTarget()
        if (view == null || mode != t) transitionTo(t)
        if (!playing) idleJob = scope.launch { delay(IDLE_HIDE_MS); if (mode != IslandMode.EXPANDED) hide() }
    }

    fun expand() {
        idleJob?.cancel()
        val stuck = mode == IslandMode.EXPANDED && transitionJob?.isActive != true && ah.value < sizes.expH - 1f
        if (mode != IslandMode.EXPANDED || view == null || stuck) transitionTo(IslandMode.EXPANDED)
        restartAutoClose()
    }

    fun collapse() {
        autoCloseJob?.cancel()
        if (mode == IslandMode.EXPANDED) applyIdle()
    }

    private fun restartAutoClose() {
        autoCloseJob?.cancel()
        autoCloseJob = scope.launch { delay(AUTO_CLOSE_MS); collapse() }
    }

    private fun hide() {
        idleJob?.cancel(); autoCloseJob?.cancel(); transitionJob?.cancel()
        detach()
        mode = IslandMode.MINIMAL
    }

    // ------------------------------------------------------------------ transisi

    private fun targetsOf(m: IslandMode, s: Sizes): Triple<Float, Float, Float> = when (m) {
        IslandMode.MINIMAL -> Triple(s.minW, s.baseH, s.baseH / 2f)
        IslandMode.COMPACT -> Triple(s.compW, s.baseH, s.baseH / 2f)
        IslandMode.EXPANDED -> Triple(s.expW, s.expH, EXPANDED_RADIUS_DP)
    }

    private suspend fun snapTo(m: IslandMode, s: Sizes) {
        val (w, h, r) = targetsOf(m, s)
        aw.snapTo(w); ah.snapTo(h); ar.snapTo(r)
        aCompact.snapTo(if (m == IslandMode.COMPACT) 1f else 0f)
        aExpanded.snapTo(if (m == IslandMode.EXPANDED) 1f else 0f)
    }

    private suspend fun awaitFrames(n: Int) { repeat(n) { withFrameNanos { } } }

    /**
     * Urutan: (1) besarkan jendela kalau perlu, (2) tunggu 2 frame supaya WindowManager selesai,
     * (3) animasikan lebar/tinggi/radius + cross-fade isi, (4) kecilkan jendela sesuai state akhir.
     */
    private fun transitionTo(target: IslandMode) {
        mode = target
        transitionJob?.cancel()
        transitionJob = scope.launch {
            val s = sizes
            val need = winFor(target, s)
            if (view == null) {
                // Muncul pertama kali: langsung di ukuran state tenang (tanpa animasi dari nol).
                val base = if (target == IslandMode.EXPANDED) idleTarget() else target
                snapTo(base, s)
                if (!attach(union(winFor(base, s), need))) return@launch
                awaitFrames(2)
            } else {
                val big = union(curWin, need)
                if (big != curWin) { applyWindow(big); awaitFrames(2) }
            }
            if (target == IslandMode.EXPANDED) view?.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            val (tw, th, tr) = targetsOf(target, s)
            val expanding = target == IslandMode.EXPANDED
            coroutineScope {
                val spec = if (expanding) openSpec else closeSpec
                launch { aw.animateTo(tw, spec) }
                launch { ah.animateTo(th, spec) }
                launch { ar.animateTo(tr, spec) }
                launch { aCompact.animateTo(if (target == IslandMode.COMPACT) 1f else 0f, tween(200)) }
                launch { aExpanded.animateTo(if (expanding) 1f else 0f, tween(if (expanding) 260 else 140, delayMillis = if (expanding) 90 else 0)) }
            }
            applyWindow(need) // animasi selesai -> kecilkan jendela supaya area transparan tidak memblokir app di bawah
        }
    }

    // ------------------------------------------------------------------ geometri

    private fun screenWidthPx(): Int =
        if (Build.VERSION.SDK_INT >= 30) wm.currentWindowMetrics.bounds.width() else ctx.resources.displayMetrics.widthPixels

    /** Cutout kamera di tepi atas. API 31+: Display.cutout; API 28-30: dari WindowInsets jendela island sendiri. */
    private fun findTopCutout(sw: Int): Rect? {
        var rects: List<Rect>? = null
        if (Build.VERSION.SDK_INT >= 31) {
            val dm = ctx.getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
            rects = dm.getDisplay(Display.DEFAULT_DISPLAY)?.cutout?.boundingRects
        }
        if (rects.isNullOrEmpty()) rects = legacyRects
        val maxTop = 100 * scale
        return rects?.filter { it.top < maxTop && it.width() < sw / 2 }?.minByOrNull { abs(it.exactCenterX() - sw / 2f) }
    }

    private fun readGeo(): Geo {
        val sw = screenWidthPx()
        val r = findTopCutout(sw)
        return if (r != null) Geo(r.exactCenterX(), sw, max(r.top, 0).toFloat(), r.bottom.toFloat(), r.width().toFloat(), true)
        else Geo(sw / 2f, sw, 0f, 30f * scale, 16f * scale, false) // HP tanpa cutout: pill virtual di tengah atas
    }

    private fun computeSizes(g: Geo): Sizes {
        val sc = scale
        val real = g.real // cutout asli dipakai di semua mode supaya pil menempel ke kamera
        val screenWdp = g.screenW / sc
        val cutW = if (real) g.cutW / sc else 16f
        val cutTop = if (real) g.cutTop / sc else 0f
        val cutBottom = if (real) g.cutBottom / sc else 30f
        val pad = 3f                                            // jarak pil ke tepi kamera (atas & bawah)
        val pillTop = if (real) (cutTop - pad).coerceAtLeast(0f) else 0f
        // Overlay biasa tidak menerima sentuhan di area status bar -> di jalur cadangan pil dibuat sedikit lebih tinggi
        // sampai melewati status bar, supaya selalu ada bagian yang bisa dipencet. Jalur aksesibilitas tidak perlu ini.
        val bottom = if (belowStatusBar && real) maxOf(cutBottom + pad, statusBarDp() + TAP_STRIP_DP) else cutBottom + pad
        val baseH = if (real) bottom - pillTop else 32f
        val minW = if (real) cutW + 10f else 60f                 // lebar minimal = cutout + padding kecil
        val side = if (long) 70f else 44f                       // ISLAND_LONG: lebar sisi kiri/kanan compact
        val compW = (cutW + 2 * side).coerceAtMost(screenWdp - 24f).coerceAtLeast(minW)
        val expW = (screenWdp - 2 * EXPANDED_MARGIN_DP).coerceAtLeast(compW)
        val topPad = if (real) baseH + 6f else 14f              // konten expanded mulai di BAWAH kamera
        return Sizes(minW, compW, baseH, expW, topPad + EXPANDED_BODY_DP, cutTop - pillTop, cutBottom - cutTop, cutW, topPad, pillTop)
    }

    private fun statusBarDp(): Float {
        val id = ctx.resources.getIdentifier("status_bar_height", "dimen", "android")
        val px = if (id > 0) ctx.resources.getDimensionPixelSize(id) else (24 * scale).toInt()
        return px / scale
    }

    private fun topPx(s: Sizes): Int {
        val off = (posOffsetDp + s.pillTop) * scale
        if (!belowStatusBar || geo.real) return off.roundToInt() // ada kamera asli -> mentok atas, tidak diturunkan
        val id = ctx.resources.getIdentifier("status_bar_height", "dimen", "android")
        val sb = if (id > 0) ctx.resources.getDimensionPixelSize(id) else (24 * scale).toInt()
        return (sb - 3 * scale + off).roundToInt()
    }

    private fun winFor(m: IslandMode, s: Sizes): Win {
        val g = geo; val sc = scale
        val top = topPx(s)
        if (m == IslandMode.EXPANDED) return Win(0, top, g.screenW, ((s.expH + 8f) * sc).roundToInt())
        val wdp = (if (m == IslandMode.COMPACT) s.compW else s.minW) + 28f // +slack: overshoot pegas + area tap ekstra di kiri/kanan
        val wPx = (wdp * sc).roundToInt().coerceAtMost(g.screenW)
        val left = (g.cx - wPx / 2f).roundToInt().coerceIn(0, max(0, g.screenW - wPx))
        return Win(left, top, wPx, ((s.baseH + 14f) * sc).roundToInt()) // +14dp: area tap ekstra di bawah pil
    }

    // ------------------------------------------------------------------ jendela

    private fun layoutParams(win: Win): WindowManager.LayoutParams {
        val flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
            WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
            WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED
        return WindowManager.LayoutParams(win.w, win.h, windowType, flags, PixelFormat.TRANSLUCENT).apply {
            gravity = Gravity.TOP or Gravity.LEFT // absolut (bukan START) supaya x tidak terbalik di layout RTL
            x = win.left; y = win.top
            title = "BerstIsland"
            if (Build.VERSION.SDK_INT >= 30) {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                fitInsetsTypes = 0
            } else if (Build.VERSION.SDK_INT >= 28) {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
    }

    private fun attach(win: Win): Boolean {
        val v = ComposeView(ctx).apply {
            setViewTreeLifecycleOwner(owner)
            setViewTreeSavedStateRegistryOwner(owner)
            setContent { IslandRoot() }
            // Sentuhan di luar jendela (kartu expanded) -> tutup.
            setOnTouchListener { _, e ->
                if (e.actionMasked == MotionEvent.ACTION_OUTSIDE) { if (mode == IslandMode.EXPANDED) collapse(); true } else false
            }
            if (Build.VERSION.SDK_INT >= 28) setOnApplyWindowInsetsListener { _, ins -> onInsets(ins); ins }
        }
        winLeft.value = win.left
        // Posisi jendela di layar dibaca langsung dari sistem tiap frame. Sebelumnya winLeft diubah duluan
        // saat jendela diubah, padahal WindowManager baru menerapkannya 1-3 frame kemudian (lebih lambat di
        // HP berat / ColorOS / MIUI) -> pill sempat tergambar geser ke kiri/kanan.
        val loc = IntArray(2)
        v.viewTreeObserver.addOnPreDrawListener {
            v.getLocationOnScreen(loc)
            if (v.width > 0 && winLeft.value != loc[0]) winLeft.value = loc[0]
            true
        }
        return try {
            wm.addView(v, layoutParams(win))
            view = v; curWin = win
            true
        } catch (e: Throwable) { false } // mis. izin overlay belum diberikan / service aksesibilitas baru mati
    }

    private fun detach() {
        view?.let { runCatching { wm.removeView(it) } }
        view = null
        curWin = Win(0, 0, 0, 0)
    }

    private fun applyWindow(win: Win) {
        curWin = win
        val v = view ?: return
        val lp = v.layoutParams as? WindowManager.LayoutParams ?: return
        lp.x = win.left; lp.y = win.top; lp.width = win.w; lp.height = win.h
        runCatching { wm.updateViewLayout(v, lp) }
    }

    /** Cutout dari insets jendela (koordinat jendela -> layar). Dipakai API 28-30 yang tidak punya Display.cutout. */
    private fun onInsets(ins: WindowInsets) {
        if (Build.VERSION.SDK_INT < 28) return
        val rects = ins.displayCutout?.boundingRects?.map { Rect(it).apply { offset(curWin.left, curWin.top) } }
        if (rects != legacyRects) {
            legacyRects = rects
            if (Build.VERSION.SDK_INT < 31) scope.launch { reconfigure() }
        }
    }

    private fun openOutputPicker() {
        val i = if (Build.VERSION.SDK_INT >= 29) Intent(Settings.Panel.ACTION_VOLUME) else Intent(Settings.ACTION_BLUETOOTH_SETTINGS)
        runCatching { ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        collapse()
    }

    private fun act(block: () -> Unit) { restartAutoClose(); block() }

    private fun openApp() {
        runCatching { ctx.packageManager.getLaunchIntentForPackage(ctx.packageName)?.let { ctx.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
        collapse()
    }

    private fun tick() { view?.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY) }

    private fun relX(wPx: Float, winW: Int): Float =
        ((geo.cx - winLeft.value) - wPx / 2f).coerceIn(0f, max(0f, winW - wPx))

    private fun onRootTap(off: Offset, scale: Float) {
        val wPx = aw.value * scale; val hPx = ah.value * scale
        val l = relX(wPx, curWin.w)
        if (mode != IslandMode.EXPANDED) {
            // Tap sedikit di luar pil (area tap diperluas) tetap dianggap menekan island.
            val slop = HIT_SLOP_DP * scale
            if (off.x in (l - slop)..(l + wPx + slop) && off.y in 0f..(hPx + slop)) expand()
            return
        }
        val inside = off.x in l..(l + wPx) && off.y in 0f..hPx
        if (!inside) collapse()
    }

    // ------------------------------------------------------------------ UI

    /** Sudut membulat yang ikut animasi (dibaca di fase gambar, tanpa recompose). */
    private inner class IslandShape : Shape {
        override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
            val r = ar.value * density.density
            return Outline.Rounded(RoundRect(0f, 0f, size.width, size.height, CornerRadius(r, r)))
        }
    }

    /** Classic (hitam solid) atau Liquid Glass. Sama persis dengan versi lama. */
    private fun Modifier.islandSurface(shape: Shape, glass: Boolean): Modifier {
        val clipped = graphicsLayer {
            this.shape = RoundedCornerShape(ar.value * density) // dibaca di sini supaya clip ikut animasi radius
            clip = true
        }
        return if (!glass) clipped.background(Color.Black)
        else clipped
            .background(Color.Black.copy(.42f))
            .background(Brush.verticalGradient(listOf(Color.White.copy(.30f), Color.White.copy(.08f), Color.White.copy(.16f))))
            .border(1.dp, Brush.linearGradient(listOf(Color.White.copy(.80f), Color.White.copy(.08f), Color.White.copy(.45f))), shape)
    }

    private fun fmt(ms: Long): String { val s = ms / 1000; return "%d:%02d".format(s / 60, s % 60) }

    @Composable
    private fun IslandRoot() {
        val b = DynamicIslandService.bridge ?: return
        val track by remember(b) { b.player.map { it.track }.distinctUntilChanged() }.collectAsState(initial = null)
        val isPlaying by remember(b) { b.player.map { it.isPlaying }.distinctUntilChanged() }.collectAsState(initial = false)
        val t = track ?: return
        val s = sizes
        val dens = LocalDensity.current.density
        val glass = DynamicIslandService.glass
        val shape = remember { IslandShape() }
        val compactVisible by remember { derivedStateOf { aCompact.value > 0.01f } }
        val expandedVisible by remember { derivedStateOf { aExpanded.value > 0.01f } }
        val cs = (s.cutH - 6f).coerceIn(16f, 24f)

        val src = remember { MutableInteractionSource() }
        val pressed by src.collectIsPressedAsState()
        val pressScale by animateFloatAsState(if (pressed && mode != IslandMode.EXPANDED) 0.93f else 1f, spring(dampingRatio = 0.55f, stiffness = 700f), label = "press")
        val swipePx = SWIPE_DP * dens
        val drag = remember { floatArrayOf(0f) }

        Box(
            Modifier.fillMaxSize()
                .pointerInput(Unit) { detectTapGestures { off -> onRootTap(off, dens) } }
                // Geser ke bawah = buka, geser ke atas = tutup (seperti iPhone).
                .pointerInput(Unit) {
                    detectVerticalDragGestures(
                        onDragStart = { drag[0] = 0f },
                        onDragEnd = {
                            if (drag[0] > swipePx && mode != IslandMode.EXPANDED) { tick(); expand() }
                            else if (drag[0] < -swipePx && mode == IslandMode.EXPANDED) collapse()
                        },
                        onDragCancel = { drag[0] = 0f },
                        onVerticalDrag = { change, dy -> change.consume(); drag[0] += dy },
                    )
                },
        ) {
            Box(
                Modifier
                    .layout { m, c ->
                        val wPx = (aw.value * dens).roundToInt().coerceIn(0, c.maxWidth)
                        val hPx = (ah.value * dens).roundToInt().coerceIn(0, c.maxHeight)
                        val p = m.measure(Constraints.fixed(wPx, hPx))
                        val x = relX(wPx.toFloat(), c.maxWidth).roundToInt()
                        layout(c.maxWidth, hPx) { p.place(x, 0) }
                    }
                    .graphicsLayer { scaleX = pressScale; scaleY = pressScale; transformOrigin = TransformOrigin(0.5f, 0f) }
                    .islandSurface(shape, glass)
                    .clickable(interactionSource = src, indication = null) { tick(); expand() },
            ) {
                if (compactVisible) {
                    // State 2: cover bulat di kiri, equalizer di kanan, tengah kosong (ditempati kamera).
                    Row(
                        Modifier.align(Alignment.TopCenter).offset(y = (if (belowStatusBar) 0f else s.cutTop).dp)
                            .requiredSize(s.compW.dp, (if (belowStatusBar) s.baseH else s.cutH).dp)
                            .graphicsLayer { alpha = aCompact.value },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { Cover(t.coverUrl, cs.dp, (cs / 2f).dp, fullRes = true) }
                        Spacer(Modifier.width(s.cutW.dp))
                        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { Bars(isPlaying, (s.cutH - 10f).coerceIn(10f, 18f).dp) }
                    }
                }
                if (expandedVisible) {
                    ExpandedContent(
                        Modifier.align(Alignment.TopCenter).requiredSize(s.expW.dp, s.expH.dp)
                            .graphicsLayer { alpha = aExpanded.value; val k = .94f + .06f * aExpanded.value; scaleX = k; scaleY = k; transformOrigin = TransformOrigin(0.5f, 0f) }
                            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { tick(); openApp() },
                        t, isPlaying, b, s.topPad,
                    )
                }
            }
        }
    }

    @Composable
    private fun Bars(playing: Boolean, height: Dp = 18.dp) {
        val tr = rememberInfiniteTransition(label = "bars")
        val a = tr.animateFloat(.35f, 1f, infiniteRepeatable(tween(420), RepeatMode.Reverse), label = "a")
        val b = tr.animateFloat(1f, .3f, infiniteRepeatable(tween(520), RepeatMode.Reverse), label = "b")
        val c = tr.animateFloat(.5f, .9f, infiniteRepeatable(tween(360), RepeatMode.Reverse), label = "c")
        Row(Modifier.height(height), horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.Bottom) {
            listOf(a, b, c, a).forEach { s ->
                Box(
                    Modifier.width(3.dp).fillMaxHeight()
                        .graphicsLayer {
                            scaleY = if (playing) s.value else .2f
                            transformOrigin = TransformOrigin(0.5f, 1f)
                        }
                        .clip(RoundedCornerShape(2.dp)).background(Mint)
                )
            }
        }
    }

    /** State 3: konten mulai di bawah area kamera ([topPad]). */
    @Composable
    private fun ExpandedContent(modifier: Modifier, t: Track, playing: Boolean, b: MusicBridge, topPad: Float) {
        Column(modifier.padding(start = 20.dp, end = 20.dp, top = topPad.dp, bottom = 16.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                Cover(t.coverUrl, 58.dp, 16.dp, fullRes = true)
                Column(Modifier.padding(horizontal = 14.dp).weight(1f).padding(top = 6.dp)) {
                    Text(t.title, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(t.artist, color = Color.White.copy(.6f), fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Box(Modifier.padding(top = 4.dp)) { Bars(playing, 16.dp) } // waveform kecil di kanan atas
            }
            Spacer(Modifier.height(12.dp))
            ExpandedProgress(b)
            Box(Modifier.fillMaxWidth().weight(1f)) {
                Row(Modifier.align(Alignment.Center), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.SkipPrevious, null, tint = Color.White, modifier = Modifier.size(36.dp).clickable { act { b.previous() } })
                    Icon(
                        if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, null, tint = Color.White,
                        modifier = Modifier.padding(horizontal = 26.dp).size(48.dp).clickable { act { b.togglePlay() } },
                    )
                    Icon(Icons.Filled.SkipNext, null, tint = Color.White, modifier = Modifier.size(36.dp).clickable { act { b.next() } })
                }
                Icon(
                    Icons.Filled.Cast, null, tint = Color.White.copy(.75f),
                    modifier = Modifier.align(Alignment.CenterEnd).size(24.dp).clickable { openOutputPicker() },
                )
            }
        }
    }

    @Composable
    private fun ExpandedProgress(b: MusicBridge) {
        val st by b.player.collectAsState()
        val frac = (st.positionMs.toFloat() / st.durationMs.coerceAtLeast(1)).coerceIn(0f, 1f)
        Column {
            Box(Modifier.fillMaxWidth().height(3.dp).clip(RoundedCornerShape(2.dp)).background(Color.White.copy(.22f))) {
                Box(Modifier.fillMaxWidth(frac).fillMaxHeight().background(Color.White))
            }
            Row(Modifier.fillMaxWidth().padding(top = 5.dp)) {
                Text(fmt(st.positionMs), color = Color.White.copy(.6f), fontSize = 11.sp, modifier = Modifier.weight(1f))
                Text("-" + fmt((st.durationMs - st.positionMs).coerceAtLeast(0)), color = Color.White.copy(.6f), fontSize = 11.sp)
            }
        }
    }
}
