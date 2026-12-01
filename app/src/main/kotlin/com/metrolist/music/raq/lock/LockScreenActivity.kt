package com.metrolist.music.raq.lock

import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.core.view.WindowCompat
import com.metrolist.music.raq.island.DynamicIslandService

/**
 * Layar kunci Berst. Activity biasa dengan showWhenLocked + turnScreenOn, jadi tampil DI ATAS keyguard tanpa
 * izin aksesibilitas. Menutup sendiri saat layar mati atau kunci dibuka.
 */
class LockScreenActivity : ComponentActivity() {
    companion object {
        @Volatile private var inst: LockScreenActivity? = null
        val isOpen: Boolean get() = inst != null
        fun finishOpen() { inst?.finish() }
    }

    private val closeRx = object : BroadcastReceiver() {
        override fun onReceive(c: Context?, i: Intent?) { finish() }
    }
    private var torchOn = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val b = DynamicIslandService.bridge
        if (b == null) { finish(); return }
        inst = this
        if (Build.VERSION.SDK_INT >= 27) { setShowWhenLocked(true); setTurnScreenOn(true) }
        else window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        registerReceiver(closeRx, IntentFilter(Intent.ACTION_USER_PRESENT).apply { addAction(Intent.ACTION_SCREEN_OFF) })
        setContent { LockScreenContent(b, onUnlock = ::unlock, onTorch = ::toggleTorch, onCamera = ::openCamera) }
    }

    private fun unlock() {
        val km = getSystemService(KeyguardManager::class.java)
        km.requestDismissKeyguard(this, object : KeyguardManager.KeyguardDismissCallback() {
            override fun onDismissSucceeded() { finish() }
        })
    }

    private fun toggleTorch() {
        runCatching {
            val cm = getSystemService(CameraManager::class.java)
            val id = cm.cameraIdList.firstOrNull { cm.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true } ?: return
            torchOn = !torchOn
            cm.setTorchMode(id, torchOn)
        }
    }

    private fun openCamera() {
        runCatching { startActivity(Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA_SECURE).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    override fun onDestroy() {
        if (inst === this) inst = null
        runCatching { unregisterReceiver(closeRx) }
        super.onDestroy()
    }
}
