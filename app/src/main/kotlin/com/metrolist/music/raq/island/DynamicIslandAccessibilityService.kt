package com.metrolist.music.raq.island

import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import com.metrolist.music.raq.lock.LockScreenController
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Service aksesibilitas yang HANYA dipakai sebagai "pintu" untuk jendela TYPE_ACCESSIBILITY_OVERLAY.
 * Layer jendela ini berada di atas status bar, jadi island bisa dipencet tepat di area kamera.
 *
 * Service ini tidak membaca layar, tidak menerima event, dan tidak meminta canRetrieveWindowContent
 * (lihat res/xml/accessibility_service_config.xml). Island hanya tampil kalau [DynamicIslandService]
 * sedang hidup (artinya user menyalakan Dynamic Island di Settings dan app belum disapu dari recents).
 */
class DynamicIslandAccessibilityService : AccessibilityService() {

    companion object {
        @Volatile internal var instance: DynamicIslandAccessibilityService? = null

        /** true selama service aksesibilitas tersambung. Dibaca SettingsScreen (state Compose, otomatis refresh). */
        var connected by mutableStateOf(false)
            private set
    }

    private var controller: IslandController? = null
    private var lock: LockScreenController? = null
    private val lockRx = object : BroadcastReceiver() {
        override fun onReceive(c: Context?, i: Intent?) {
            when (i?.action) {
                Intent.ACTION_SCREEN_ON -> lock?.onScreenOn()
                Intent.ACTION_USER_PRESENT -> lock?.onUnlocked()
                Intent.ACTION_SCREEN_OFF -> lock?.onScreenOff()
            }
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        connected = true
        lock = LockScreenController(this)
        registerReceiver(lockRx, IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON); addAction(Intent.ACTION_USER_PRESENT); addAction(Intent.ACTION_SCREEN_OFF)
        })
        // Kalau island sudah aktif (jalur cadangan sedang jalan), ambil alih ke jalur aksesibilitas.
        DynamicIslandService.instance?.reevaluate()
    }

    /** Dipanggil [DynamicIslandService]. Aman dipanggil berulang. */
    internal fun showIsland() {
        if (controller != null || DynamicIslandService.instance == null) return
        controller = IslandController(this, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY, belowStatusBar = false)
            .also { it.start() }
    }

    internal fun setIslandLocked(v: Boolean) { controller?.setLockedOut(v) }

    internal fun hideIsland() {
        controller?.destroy()
        controller = null
    }

    private fun release() {
        if (instance === this) instance = null
        connected = false
        runCatching { unregisterReceiver(lockRx) }
        lock?.destroy(); lock = null
        hideIsland()
        // Aksesibilitas mati -> jalur cadangan (di bawah status bar) mengambil alih.
        DynamicIslandService.instance?.reevaluate()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        controller?.onConfigChanged()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) { /* sengaja kosong: tidak membaca apa pun */ }

    override fun onInterrupt() {}

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        release()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        release()
        super.onDestroy()
    }
}
