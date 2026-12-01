package com.metrolist.music.raq.perf

import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import android.content.SharedPreferences
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.LocalContext
import com.metrolist.music.raq.RaqPrefs

/** Kunci pengaturan (SharedPreferences "raq_ui") untuk tiap efek. Default: nyala; yang menentukan tetap [EffectProfile]. */
object FxKeys {
    const val PARTICLES = "fx_particles"
    const val VINYL = "fx_vinyl"
    const val BLUR_TRANSITION = "fx_blur_transition"
    const val FLUID_NAV = "fx_fluid_nav"
    const val HAPTICS = "fx_haptics"
    const val PARTICLE_STYLE = "fx_particle_style"
    const val REAL_AUDIO = "fx_real_audio"       // opt-in: baca spektrum asli (butuh izin mikrofon)
    const val SPECTRUM = "fx_spectrum"
    const val ALBUM_GLOW = "fx_album_glow"
    const val WAVEFORM = "fx_waveform"
    const val REFRACTION = "fx_refraction"
    const val INTENSITY = "fx_intensity"
    const val LYRIC_LEAD = "lyric_tweak_ms" // penyesuaian global sinkron lirik (ms), di atas nilai otomatis
}

/** Gaya Particle Visualizer (pilihan pengguna di Pengaturan > Efek). */
const val DEFAULT_INTENSITY = 0.7f
const val DEFAULT_LYRIC_LEAD = 0
const val MIN_INTENSITY = 0.2f

enum class ParticleStyle { SPARKLES, DOTS, BUBBLES, BARS }

/**
 * Efek yang BENAR-BENAR aktif = diizinkan tingkat HP ([EffectProfile]) DAN tidak dimatikan pengguna.
 * Jadi HP kelas bawah tidak pernah menyalakan efek berat walau togglenya "on".
 */
data class Fx(
    val particleCount: Int = 0,
    val particleStyle: ParticleStyle = ParticleStyle.BUBBLES,
    val vinyl: Boolean = false,
    val blurTransition: Boolean = false,
    val fluidNav: Boolean = false,
    val haptics: Boolean = true,
    val spectrum: Boolean = false,
    val albumGlow: Boolean = false,
    val waveform: Boolean = false,
    /** Kaca refraktif (port Liquid Glass Studio), Android 13+ & HIGH. */
    val refraction: Boolean = false,
    /** Baca spektrum audio asli (Visualizer). false = irama simulasi. Izin mikrofon dicek terpisah. */
    val realAudio: Boolean = false,
    /** Kekuatan efek 0.2..1.0 (pengaturan pengguna). Dipakai semua efek. */
    val intensity: Float = DEFAULT_INTENSITY,
) {
    /** Ada efek yang butuh data audio (level/spektrum)? */
    val needsAudio: Boolean get() = particleCount > 0 || spectrum || albumGlow || waveform
}

/** Nilai pengaturan yang ikut berubah begitu ditulis dari mana pun (Settings, tombol di Player). */
@Composable
private fun <T> rememberPref(key: String, read: (SharedPreferences) -> T): State<T> {
    val p = RaqPrefs.of(LocalContext.current)
    val state = remember(key) { mutableStateOf(read(p)) }
    DisposableEffect(key) {
        val l = SharedPreferences.OnSharedPreferenceChangeListener { sp, k -> if (k == key) state.value = read(sp) }
        p.registerOnSharedPreferenceChangeListener(l)
        onDispose { p.unregisterOnSharedPreferenceChangeListener(l) }
    }
    return state
}

/** Penyesuaian global sinkron lirik (ms, bisa negatif); nilai otomatis & per-lagu ada di LyricSync. */
@Composable
fun rememberLyricLead(): State<Int> = rememberPref(FxKeys.LYRIC_LEAD) { it.getInt(FxKeys.LYRIC_LEAD, DEFAULT_LYRIC_LEAD) }

@Composable
fun rememberFx(profile: EffectProfile): Fx {
    val particles by rememberPref(FxKeys.PARTICLES) { it.getBoolean(FxKeys.PARTICLES, true) }
    val vinyl by rememberPref(FxKeys.VINYL) { it.getBoolean(FxKeys.VINYL, false) }
    val blur by rememberPref(FxKeys.BLUR_TRANSITION) { it.getBoolean(FxKeys.BLUR_TRANSITION, true) }
    val nav by rememberPref(FxKeys.FLUID_NAV) { it.getBoolean(FxKeys.FLUID_NAV, true) }
    val haptics by rememberPref(FxKeys.HAPTICS) { it.getBoolean(FxKeys.HAPTICS, true) }
    val spectrum by rememberPref(FxKeys.SPECTRUM) { it.getBoolean(FxKeys.SPECTRUM, false) }
    val glow by rememberPref(FxKeys.ALBUM_GLOW) { it.getBoolean(FxKeys.ALBUM_GLOW, true) }
    val waveform by rememberPref(FxKeys.WAVEFORM) { it.getBoolean(FxKeys.WAVEFORM, false) }
    val refraction by rememberPref(FxKeys.REFRACTION) { it.getBoolean(FxKeys.REFRACTION, true) }
    val realAudio by rememberPref(FxKeys.REAL_AUDIO) { it.getBoolean(FxKeys.REAL_AUDIO, false) }
    val intensity by rememberPref(FxKeys.INTENSITY) { it.getFloat(FxKeys.INTENSITY, DEFAULT_INTENSITY) }
    val styleName by rememberPref(FxKeys.PARTICLE_STYLE) { it.getString(FxKeys.PARTICLE_STYLE, ParticleStyle.BUBBLES.name) ?: ParticleStyle.BUBBLES.name }
    return remember(profile, particles, vinyl, blur, nav, haptics, styleName, spectrum, glow, waveform, realAudio, intensity, refraction) {
        val k = intensity.coerceIn(MIN_INTENSITY, 1f)
        Fx(
            particleCount = if (particles && profile.particleCount > 0) (profile.particleCount * (0.3f + 0.7f * k)).toInt().coerceAtLeast(6) else 0,
            particleStyle = ParticleStyle.values().firstOrNull { it.name == styleName } ?: ParticleStyle.BUBBLES,
            vinyl = vinyl && profile.vinyl,
            blurTransition = blur && profile.blurTransition,
            fluidNav = nav && profile.fluidNav,
            haptics = haptics,
            spectrum = spectrum && profile.spectrum,
            albumGlow = glow && profile.albumGlow,
            waveform = waveform && profile.waveform,
            refraction = refraction && profile.luxe && android.os.Build.VERSION.SDK_INT >= 33,
            realAudio = realAudio,
            intensity = k,
        )
    }
}

/** Diisi di AppRoot. Default = semua mati kecuali getar. */
val LocalFx = compositionLocalOf { Fx() }
