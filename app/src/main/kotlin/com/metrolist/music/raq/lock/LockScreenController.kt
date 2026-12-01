package com.metrolist.music.raq.lock

import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import com.metrolist.music.raq.island.DynamicIslandService

/**
 * Pemicu layar kunci Berst: saat layar menyala dalam keadaan terkunci dan lagu sedang diputar, buka [LockScreenActivity].
 *
 * Android 15 hanya mengizinkan app dengan izin "tampil di atas app lain" membuka activity dari latar belakang kalau
 * app punya jendela overlay yang TERLIHAT. Karena itu dipasang "jangkar" overlay 1x1 piksel nyaris transparan.
 */
internal class LockScreenController(private val ctx: Context) {
    private val kg = ctx.getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
    private val wm = ctx.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val handler = Handler(Looper.getMainLooper())
    private var anchor: View? = null

    // Status keyguard sering baru benar beberapa ratus ms setelah layar menyala, jadi dicek beberapa kali.
    private val tries = listOf(0L, 350L, 900L, 1800L)

    init { addAnchor() }

    private fun addAnchor() {
        if (anchor != null || !Settings.canDrawOverlays(ctx)) return
        val v = View(ctx).apply { setBackgroundColor(0x01000000) }
        val lp = WindowManager.LayoutParams(
            1, 1, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT,
        ).apply { gravity = Gravity.TOP or Gravity.START; title = "BerstLockAnchor" }
        anchor = if (runCatching { wm.addView(v, lp) }.isSuccess) v else null
    }

    fun onScreenOn() {
        handler.removeCallbacksAndMessages(null)
        addAnchor()
        for (d in tries) handler.postDelayed({ if (kg.isKeyguardLocked) show() }, d)
    }

    fun onUnlocked() { handler.removeCallbacksAndMessages(null); LockScreenActivity.finishOpen() }
    fun onScreenOff() { handler.removeCallbacksAndMessages(null); LockScreenActivity.finishOpen() }

    fun show() {
        if (LockScreenActivity.isOpen) return
        val b = DynamicIslandService.bridge ?: return
        val st = b.player.value
        // Hanya saat lagu benar-benar diputar, supaya layar kunci biasa tidak terhalang tiap kali layar menyala.
        if (st.track == null || !st.isPlaying) return
        runCatching {
            ctx.startActivity(
                Intent(ctx, LockScreenActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION or Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS),
            )
        }
    }

    fun destroy() {
        handler.removeCallbacksAndMessages(null)
        LockScreenActivity.finishOpen()
        anchor?.let { runCatching { wm.removeView(it) } }
        anchor = null
    }
}
