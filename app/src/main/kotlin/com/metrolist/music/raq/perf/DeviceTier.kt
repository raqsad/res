package com.metrolist.music.raq.perf

import android.app.ActivityManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.PowerManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import com.metrolist.music.constants.VideoQualityKey
import com.metrolist.music.constants.VisualEffectsModeKey
import com.metrolist.music.utils.rememberEnumPreference

enum class EffectLevel { HIGH, MEDIUM, LOW }

/** Pilihan di Pengaturan. AUTO memakai [DeviceTier]; yang lain menimpa deteksi (termasuk mode hemat daya). */
enum class VisualEffectsMode { AUTO, HIGH, MEDIUM, LOW }

/** Pilihan kualitas video. [height] null = ikuti batas tingkat HP. */
enum class VideoQuality(val height: Int?) { AUTO(null), P360(360), P720(720), P1080(1080) }

enum class BackdropStyle { NATIVE_BLUR, SMALL_BITMAP_BLUR, SOLID }

/** Semua nilai turunan dari [EffectLevel] ada di sini supaya UI tidak perlu mengecek level di banyak tempat. */
data class EffectProfile(
    val level: EffectLevel,
    val coverPx: Int,
    val maxVideoHeight: Int,
    val backdrop: BackdropStyle,
    val animatedGradient: Boolean,
    val animationsEnabled: Boolean,
    /** Liquid Glass penuh (kilau, bayangan dalam, tepi bercahaya). false = kaca sederhana (isi + garis tepi). */
    val fullGlass: Boolean = true,
    /** Jumlah partikel Particle Visualizer. 0 = efek tidak tersedia di tingkat ini. */
    val particleCount: Int = 0,
    /** Animasi piringan hitam (Vinyl) di layar pemutar. */
    val vinyl: Boolean = false,
    /** Blur halus saat Player dibuka. Hanya Android 12+ (RenderEffect). */
    val blurTransition: Boolean = false,
    /** Transisi geser antar tab & halaman. false = fade/langsung. */
    val fluidNav: Boolean = false,
    /** Circular Spectrum di sekeliling cover. */
    val spectrum: Boolean = false,
    /** Ambient Album Glow yang berdenyut di belakang cover. */
    val albumGlow: Boolean = false,
    /** Waveform Seekbar (di LOW tanpa denyut). */
    val waveform: Boolean = true,
    /** Lapisan "mewah" khusus tingkat HIGH: kaca berkilau, latar berlapis, piringan & cover bercahaya. */
    val luxe: Boolean = false,
) {
    /** Kualitas video akhir: pilihan pengguna, tapi tidak pernah melewati batas tingkat HP. */
    fun videoHeight(choice: VideoQuality): Int = minOf(choice.height ?: maxVideoHeight, maxVideoHeight)
}

object DeviceTier {
    private const val GIB = 1024L * 1024L * 1024L

    @Volatile private var cachedBase: EffectLevel? = null

    /**
     * Tingkat dasar HP (tanpa mode hemat daya), dihitung sekali lalu disimpan.
     * LOW   : isLowRamDevice, RAM < 3 GB, atau SDK < 26
     * HIGH  : SDK >= 31, RAM >= 6 GB, dan CPU core >= 8
     * MEDIUM: selain itu
     *
     * Catatan: MemoryInfo.totalMem selalu sedikit di bawah angka di kotak (HP "6 GB" melapor ~5,4-5,8 GiB),
     * jadi "RAM >= 6 GB" diuji sebagai totalMem > 5 GiB. HP "3 GB" melapor < 3 GiB, jadi tetap jatuh ke LOW.
     */
    fun baseLevel(context: Context): EffectLevel = cachedBase ?: computeBase(context).also { cachedBase = it }

    private fun computeBase(context: Context): EffectLevel {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val totalMem = ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }.totalMem
        val cores = Runtime.getRuntime().availableProcessors()
        return when {
            am.isLowRamDevice || totalMem < 3 * GIB || Build.VERSION.SDK_INT < 26 -> EffectLevel.LOW
            Build.VERSION.SDK_INT >= 31 && totalMem > 5 * GIB && cores >= 8 -> EffectLevel.HIGH
            else -> EffectLevel.MEDIUM
        }
    }

    fun isPowerSave(context: Context): Boolean =
        (context.getSystemService(Context.POWER_SERVICE) as PowerManager).isPowerSaveMode

    /** Mode manual menimpa semuanya. AUTO: tingkat dasar, turun satu level kalau hemat daya aktif. */
    fun resolve(context: Context, mode: VisualEffectsMode, powerSave: Boolean = isPowerSave(context)): EffectLevel =
        when (mode) {
            VisualEffectsMode.HIGH -> EffectLevel.HIGH
            VisualEffectsMode.MEDIUM -> EffectLevel.MEDIUM
            VisualEffectsMode.LOW -> EffectLevel.LOW
            VisualEffectsMode.AUTO -> {
                val base = baseLevel(context)
                if (!powerSave) base else when (base) {
                    EffectLevel.HIGH -> EffectLevel.MEDIUM
                    else -> EffectLevel.LOW
                }
            }
        }

    fun profile(level: EffectLevel): EffectProfile = when (level) {
        EffectLevel.HIGH -> EffectProfile(
            level = level, coverPx = 1200, maxVideoHeight = 1080,
            // Modifier.blur hanya bekerja di API 31+. HIGH yang dipilih manual di HP lama memakai versi kecil-lalu-besar.
            backdrop = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) BackdropStyle.NATIVE_BLUR else BackdropStyle.SMALL_BITMAP_BLUR,
            animatedGradient = true, animationsEnabled = true,
            fullGlass = true, particleCount = 40, vinyl = true,
            blurTransition = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S, fluidNav = true,
            spectrum = true, albumGlow = true, waveform = true, luxe = true,
        )
        EffectLevel.MEDIUM -> EffectProfile(
            level = level, coverPx = 800, maxVideoHeight = 720,
            backdrop = BackdropStyle.SMALL_BITMAP_BLUR, animatedGradient = false, animationsEnabled = true,
            fullGlass = true, particleCount = 0, vinyl = true, blurTransition = false, fluidNav = true,
            spectrum = true, albumGlow = true, waveform = true,
        )
        EffectLevel.LOW -> EffectProfile(
            level = level, coverPx = 300, maxVideoHeight = 360,
            backdrop = BackdropStyle.SOLID, animatedGradient = false, animationsEnabled = false,
            fullGlass = false, particleCount = 0, vinyl = false, blurTransition = false, fluidNav = false,
            spectrum = false, albumGlow = false, waveform = true,
        )
    }
}

/** Diisi sekali di AppRoot; default MEDIUM dipakai kalau komponen dipakai di luar AppRoot. */
val LocalEffectProfile = compositionLocalOf { DeviceTier.profile(EffectLevel.MEDIUM) }

/** Profil efek yang ikut berubah saat pengguna mengganti pilihan atau mode hemat daya dinyalakan/dimatikan. */
@Composable
fun rememberEffectProfile(): EffectProfile {
    val ctx = LocalContext.current.applicationContext
    val mode by rememberEnumPreference(VisualEffectsModeKey, VisualEffectsMode.AUTO)
    var powerSave by remember { mutableStateOf(DeviceTier.isPowerSave(ctx)) }
    DisposableEffect(ctx) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) { powerSave = DeviceTier.isPowerSave(c) }
        }
        ContextCompat.registerReceiver(
            ctx, receiver, IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED), ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        onDispose { ctx.unregisterReceiver(receiver) }
    }
    return remember(mode, powerSave) { DeviceTier.profile(DeviceTier.resolve(ctx, mode, powerSave)) }
}

/** Kualitas video pilihan pengguna (belum dibatasi tingkat HP; pakai [EffectProfile.videoHeight]). */
@Composable
fun rememberVideoQuality() = rememberEnumPreference(VideoQualityKey, VideoQuality.AUTO)
