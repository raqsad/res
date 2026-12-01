package com.metrolist.music.raq.island

import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.IntentFilter
import android.app.KeyguardManager
import android.os.Handler
import android.os.Looper
import com.metrolist.music.raq.lock.LockScreenController
import android.content.Intent
import android.content.res.Configuration
import android.os.IBinder
import android.provider.Settings
import android.view.WindowManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.metrolist.music.raq.ui.MusicBridge

/**
 * "Dynamic Island" di atas layar (menempel di kamera / y = 0).
 *
 * Service ini sekarang cuma "penanda aktif + jalur cadangan". UI dan logika ada di [IslandController].
 *
 *  - Kalau [DynamicIslandAccessibilityService] aktif -> island dipasang oleh service aksesibilitas
 *    (TYPE_ACCESSIBILITY_OVERLAY, berada di ATAS status bar sehingga bisa dipencet tepat di kamera).
 *  - Kalau belum aktif -> jalur lama: TYPE_APPLICATION_OVERLAY (butuh izin "Display over other apps"),
 *    dipasang tepat di BAWAH status bar, karena overlay biasa tidak menerima sentuhan di area status bar.
 *
 * Perpindahan antar dua jalur terjadi otomatis saat user menyalakan / mematikan aksesibilitas.
 */
class DynamicIslandService : Service() {

    companion object {
        var bridge: MusicBridge? = null
        /** true = Liquid Glass, false = Classic hitam. Diubah dari Settings, langsung berlaku. */
        var glass by mutableStateOf(false)
        /** Pulau hanya tampil saat app Berst sedang dipakai (layar depan). */
        var appVisible by mutableStateOf(false)
        /** Service yang sedang hidup. Dipakai service aksesibilitas untuk tahu island memang sedang diaktifkan user. */
        @Volatile internal var instance: DynamicIslandService? = null
    }

    private var fallback: IslandController? = null
    private var lock: LockScreenController? = null
    private val handler = Handler(Looper.getMainLooper())

    /** Island disembunyikan saat layar terkunci (layar kunci Berst yang tampil), muncul lagi setelah dibuka. */
    private fun setLocked(v: Boolean) {
        fallback?.setLockedOut(v)
        DynamicIslandAccessibilityService.instance?.setIslandLocked(v)
    }
    private val lockRx = object : BroadcastReceiver() {
        override fun onReceive(c: Context?, i: Intent?) {
            when (i?.action) {
                Intent.ACTION_SCREEN_ON -> {
                    lock?.onScreenOn()
                    // Status keyguard sering baru benar beberapa ratus ms setelah layar menyala.
                    val kg = getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
                    handler.removeCallbacksAndMessages(null)
                    for (d in listOf(0L, 350L, 900L, 1800L)) handler.postDelayed({ setLocked(kg.isKeyguardLocked) }, d)
                }
                Intent.ACTION_USER_PRESENT -> { handler.removeCallbacksAndMessages(null); lock?.onUnlocked(); setLocked(false) }
                Intent.ACTION_SCREEN_OFF -> { handler.removeCallbacksAndMessages(null); lock?.onScreenOff(); setLocked(true) }
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    /** Jangan dihidupkan lagi otomatis oleh sistem setelah app dibersihkan dari recents. */
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_NOT_STICKY

    override fun onTaskRemoved(rootIntent: Intent?) {
        stopSelf()
        super.onTaskRemoved(rootIntent)
    }

    override fun onCreate() {
        super.onCreate()
        instance = this
        reevaluate()
        // Layar kunci Berst (cover besar + pemutar). Tidak butuh aksesibilitas, cukup izin overlay yang sama dengan island.
        lock = LockScreenController(this)
        registerReceiver(lockRx, IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON); addAction(Intent.ACTION_USER_PRESENT); addAction(Intent.ACTION_SCREEN_OFF)
        })
    }

    /**
     * Pilih jalur pemasangan. Dipanggil saat service dibuat dan setiap kali service aksesibilitas
     * tersambung / terputus.
     */
    internal fun reevaluate() {
        val a11y = DynamicIslandAccessibilityService.instance
        if (a11y != null) {
            fallback?.destroy(); fallback = null
            a11y.showIsland()
        } else if (fallback == null && Settings.canDrawOverlays(this)) {
            fallback = IslandController(this, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, belowStatusBar = true)
                .also { it.start() }
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        fallback?.onConfigChanged()
    }

    override fun onDestroy() {
        if (instance === this) {
            instance = null
            DynamicIslandAccessibilityService.instance?.hideIsland()
        }
        runCatching { unregisterReceiver(lockRx) }
        handler.removeCallbacksAndMessages(null)
        lock?.destroy(); lock = null
        fallback?.destroy()
        fallback = null
        super.onDestroy()
    }
}
