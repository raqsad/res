package com.metrolist.music.raq.ui.components

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.metrolist.music.raq.RaqPrefs
import com.metrolist.music.raq.perf.rememberLyricLead

/**
 * Sinkron lirik otomatis, 3 lapis (dijumlahkan):
 *  1. [base]: otomatis menurut jalur suara. Speaker / kabel 120 ms (jeda gambar + animasi); Bluetooth 300 ms
 *     (jeda kodek Bluetooth yang tidak ikut terhitung di posisi pemutar).
 *  2. penyesuaian global (Settings > Lyrics), default 0.
 *  3. [trackOffset]: penyesuaian PER LAGU, disimpan. Karena lirik dari tiap sumber punya selisih waktu sendiri,
 *     ini yang bikin pas: sekali dikoreksi, lagu itu selalu pas.
 * [total] dalam ms = seberapa lebih awal lirik ditampilkan dari posisi pemutar.
 */
@Stable
class LyricSync internal constructor(
    val base: Int,
    val trackOffset: State<Int>,
    val total: State<Int>,
    private val save: (Int) -> Unit,
) {
    fun nudge(deltaMs: Int) = save((trackOffset.value + deltaMs).coerceIn(-2000, 2000))
    fun reset() = save(0)
}

private fun routeBaseMs(ctx: Context): Int {
    val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    val bt = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any {
        it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP || it.type == AudioDeviceInfo.TYPE_HEARING_AID ||
            (Build.VERSION.SDK_INT >= 31 && (it.type == AudioDeviceInfo.TYPE_BLE_HEADSET || it.type == AudioDeviceInfo.TYPE_BLE_SPEAKER))
    }
    return if (bt) 300 else 120
}

@Composable
fun rememberLyricSync(trackId: String?): LyricSync {
    val ctx = LocalContext.current
    val prefs = remember(ctx) { RaqPrefs.of(ctx) }
    val tweak by rememberLyricLead()
    val key = "lyric_off_" + (trackId ?: "")
    // Otomatis: lagu yang belum pernah dikoreksi memakai rata-rata koreksi lagu-lagu lain (belajar dari kebiasaan pengguna).
    val bias = remember(trackId) { prefs.getInt("lyric_auto_bias", 0) }
    val offset = remember(trackId) { mutableIntStateOf(if (trackId == null) 0 else prefs.getInt(key, bias)) }
    val base = remember(trackId) { runCatching { routeBaseMs(ctx) }.getOrDefault(120) }
    val total = remember(trackId) { derivedStateOf { base + tweak + offset.intValue } }
    return remember(trackId) {
        LyricSync(base, offset, total) { v ->
            offset.intValue = v
            if (trackId != null) prefs.edit().apply {
                if (v == 0) putInt(key, 0) else putInt(key, v)
                // geser bias otomatis pelan-pelan ke arah koreksi terbaru
                putInt("lyric_auto_bias", ((bias * 4 + v) / 5).coerceIn(-400, 400))
            }.apply()
        }
    }
}
