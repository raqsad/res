package com.metrolist.music.raq.ui.screens

import android.content.ActivityNotFoundException
import android.content.Intent
import android.media.audiofx.AudioEffect
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.metrolist.music.constants.AudioNormalizationKey
import com.metrolist.music.constants.AudioQuality
import com.metrolist.music.constants.AudioQualityKey
import com.metrolist.music.constants.AutoLoadMoreKey
import com.metrolist.music.constants.CrossfadeEnabledKey
import com.metrolist.music.constants.CrossfadeGaplessKey
import com.metrolist.music.constants.PersistentQueueKey
import com.metrolist.music.constants.SkipSilenceKey
import androidx.compose.ui.res.stringResource
import com.metrolist.music.R
import com.metrolist.music.constants.VideoQualityKey
import com.metrolist.music.constants.VisualEffectsModeKey
import com.metrolist.music.raq.perf.DeviceTier
import com.metrolist.music.raq.perf.EffectLevel
import com.metrolist.music.raq.perf.FxKeys
import com.metrolist.music.raq.perf.DEFAULT_LYRIC_LEAD
import com.metrolist.music.raq.perf.DEFAULT_INTENSITY
import com.metrolist.music.raq.perf.MIN_INTENSITY
import com.metrolist.music.raq.perf.ParticleStyle
import com.metrolist.music.raq.perf.LocalEffectProfile
import com.metrolist.music.raq.perf.VideoQuality
import com.metrolist.music.raq.perf.VisualEffectsMode
import com.metrolist.music.raq.RaqPrefs
import com.metrolist.music.raq.island.DynamicIslandAccessibilityService
import com.metrolist.music.raq.island.DynamicIslandService
import com.metrolist.music.raq.rememberRaqBool
import com.metrolist.music.raq.rememberRaqString
import com.metrolist.music.raq.ui.*
import com.metrolist.music.raq.ui.components.*
import com.metrolist.music.raq.ui.theme.*
import com.metrolist.music.utils.rememberEnumPreference
import com.metrolist.music.utils.rememberPreference

/**
 * Pengaturan RaqMusic. Pengaturan Playback memakai kunci DataStore asli Metrolist, jadi langsung dibaca mesin
 * pemutar (dan tetap sinkron dengan layar pengaturan Metrolist). Pengaturan Lyrics / Startup disimpan di RaqPrefs.
 */
@Composable
fun SettingsScreen(
    bridge: MusicBridge,
    onBack: () -> Unit,
    onThemes: () -> Unit,
    islandEnabled: Boolean,
    onIsland: (Boolean) -> Unit,
    glassEnabled: Boolean = false,
    onGlass: (Boolean) -> Unit = {},
    onAbout: () -> Unit = {},
    onSupport: () -> Unit = {},
    onHomeLayout: () -> Unit = {},
) {
    val ctx = LocalContext.current

    // --- Playback (kunci Metrolist) ---
    var crossfade by rememberPreference(CrossfadeEnabledKey, false)
    var gapless by rememberPreference(CrossfadeGaplessKey, true)
    var normalize by rememberPreference(AudioNormalizationKey, true)
    var skipSilence by rememberPreference(SkipSilenceKey, false)
    var autoplay by rememberPreference(AutoLoadMoreKey, true)
    var rememberQueue by rememberPreference(PersistentQueueKey, true)
    var quality by rememberEnumPreference(AudioQualityKey, AudioQuality.AUTO)
    var effects by rememberEnumPreference(VisualEffectsModeKey, VisualEffectsMode.AUTO)
    var videoQuality by rememberEnumPreference(VideoQualityKey, VideoQuality.AUTO)
    val profile = LocalEffectProfile.current
    var fxParticles by rememberRaqBool(FxKeys.PARTICLES, true)
    var fxVinyl by rememberRaqBool(FxKeys.VINYL, false)
    var fxStyle by rememberRaqString(FxKeys.PARTICLE_STYLE, ParticleStyle.BUBBLES.name)
    var fxBlur by rememberRaqBool(FxKeys.BLUR_TRANSITION, true)
    var fxNav by rememberRaqBool(FxKeys.FLUID_NAV, true)
    var fxHaptics by rememberRaqBool(FxKeys.HAPTICS, true)
    val mic = rememberMicPermission()
    var fxRealAudio by rememberRaqBool(FxKeys.REAL_AUDIO, false)
    var fxSpectrum by rememberRaqBool(FxKeys.SPECTRUM, false)
    var fxGlow by rememberRaqBool(FxKeys.ALBUM_GLOW, true)
    var fxRefract by rememberRaqBool(FxKeys.REFRACTION, true)
    var lyricManual by rememberRaqBool("lyric_manual", false)
    var fxWave by rememberRaqBool(FxKeys.WAVEFORM, false)
    var lyricLead by remember { mutableStateOf(RaqPrefs.of(ctx).getInt(FxKeys.LYRIC_LEAD, DEFAULT_LYRIC_LEAD).toFloat()) }
    var fxIntensity by remember { mutableStateOf(RaqPrefs.of(ctx).getFloat(FxKeys.INTENSITY, DEFAULT_INTENSITY).coerceIn(MIN_INTENSITY, 1f)) }

    // --- Lyrics & General (kunci RaqPrefs) ---
    var autoLyrics by rememberRaqBool(RaqPrefs.AUTO_LYRICS, true)
    var shakeNext by rememberRaqBool("shake_next", false)
    var startup by rememberRaqString(RaqPrefs.STARTUP_TAB, "Home")
    var islandPos by remember { mutableStateOf(RaqPrefs.of(ctx).getInt(RaqPrefs.ISLAND_POS, 0)) }
    var islandLong by remember { mutableStateOf(RaqPrefs.of(ctx).getBoolean(RaqPrefs.ISLAND_LONG, false)) }
    val a11yOn = DynamicIslandAccessibilityService.connected // state Compose: otomatis refresh saat user kembali dari pengaturan

    val sleepEnd by bridge.sleepTimerEndsAt.collectAsState()
    var dialog by remember { mutableStateOf<String?>(null) }

    Column(
        Modifier.fillMaxSize()
            .drawBehind {
                drawRect(Brush.radialGradient(listOf(Accent.copy(.20f), Color.Transparent), center = androidx.compose.ui.geometry.Offset(size.width * 0.9f, 0f), radius = size.width))
                drawRect(Brush.radialGradient(listOf(Color(0xFF7C3AED).copy(.14f), Color.Transparent), center = androidx.compose.ui.geometry.Offset(0f, size.height * 0.45f), radius = size.width * 0.8f))
            }
            .statusBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp),
    ) {
        Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.set_title), color = Color.White, fontSize = 36.sp, fontWeight = FontWeight.Bold)
                Text(stringResource(R.string.set_subtitle), color = Color.White.copy(.7f), fontSize = 15.sp)
            }
            CircleBtn(Icons.Filled.Close, onClick = onBack)
        }
        Spacer(Modifier.height(20.dp))

        // Kartu profil
        Glass(Modifier.fillMaxWidth().border(1.dp, Color.White.copy(.14f), RoundedCornerShape(28.dp)), radius = 28.dp) {
            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(56.dp).clip(CircleShape).background(Brush.linearGradient(listOf(Accent, Color(0xFF3B1E8F)))),
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Filled.Person, null, tint = Color.White) }
                Column(Modifier.padding(start = 16.dp).weight(1f)) {
                    Text("Raq", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    Text(stringResource(R.string.set_music_lover), color = Color.White.copy(.65f), fontSize = 14.sp)
                }
            }
        }

        Section(stringResource(R.string.set_appearance), Icons.Filled.Palette) {
            SettingRow(stringResource(R.string.set_theme), stringResource(R.string.set_theme_desc), Icons.Filled.Palette, onClick = onThemes)
            SettingRow(stringResource(R.string.home_layout), stringResource(R.string.home_layout_desc), Icons.Filled.Dashboard, onClick = onHomeLayout)
            SettingRow(
                stringResource(R.string.visual_effects),
                if (effects == VisualEffectsMode.AUTO)
                    stringResource(R.string.visual_effects_auto_detected, effectLabel(profile.level))
                else effectModeLabel(effects),
                Icons.Filled.BlurOn,
                onClick = { dialog = "effects" },
            )
        }

        Section(stringResource(R.string.fx_section), Icons.Filled.AutoAwesome) {
            com.metrolist.music.raq.ui.components.EffectPreview(Modifier.padding(horizontal = 16.dp, vertical = 12.dp))
            SettingRow(
                stringResource(R.string.fx_particles),
                stringResource(if (profile.particleCount > 0) R.string.fx_particles_desc2 else R.string.fx_needs_high),
                Icons.Filled.Grain,
                toggle = fxParticles && profile.particleCount > 0,
                onToggle = { if (profile.particleCount > 0) fxParticles = it },
            )
            if (profile.particleCount > 0) SettingRow(
                stringResource(R.string.fx_style), particleStyleLabel(ParticleStyle.values().firstOrNull { it.name == fxStyle } ?: ParticleStyle.BUBBLES),
                Icons.Filled.Tune, onClick = { dialog = "pstyle" },
            )
            SettingRow(
                stringResource(R.string.fx_vinyl),
                stringResource(if (profile.vinyl) R.string.fx_vinyl_desc else R.string.fx_needs_medium),
                Icons.Filled.Album,
                toggle = fxVinyl && profile.vinyl,
                onToggle = { if (profile.vinyl) fxVinyl = it },
            )
            SettingRow(
                stringResource(R.string.fx_blur),
                stringResource(if (profile.blurTransition) R.string.fx_blur_desc else R.string.fx_needs_high_android12),
                Icons.Filled.BlurOn,
                toggle = fxBlur && profile.blurTransition,
                onToggle = { if (profile.blurTransition) fxBlur = it },
            )
            SettingRow(
                stringResource(R.string.fx_nav),
                stringResource(if (profile.fluidNav) R.string.fx_nav_desc else R.string.fx_needs_medium),
                Icons.Filled.SwapHoriz,
                toggle = fxNav && profile.fluidNav,
                onToggle = { if (profile.fluidNav) fxNav = it },
            )
            SettingRow(
                stringResource(R.string.fx_haptics), stringResource(R.string.fx_haptics_desc), Icons.Filled.Vibration,
                toggle = fxHaptics, onToggle = { fxHaptics = it },
            )
            SettingRow(
                stringResource(R.string.fx_spectrum),
                stringResource(if (profile.spectrum) R.string.fx_spectrum_desc else R.string.fx_needs_medium),
                Icons.Filled.GraphicEq,
                toggle = fxSpectrum && profile.spectrum, onToggle = { if (profile.spectrum) fxSpectrum = it },
            )
            SettingRow(
                stringResource(R.string.fx_glow),
                stringResource(if (profile.albumGlow) R.string.fx_glow_desc else R.string.fx_needs_medium),
                Icons.Filled.WbSunny,
                toggle = fxGlow && profile.albumGlow, onToggle = { if (profile.albumGlow) fxGlow = it },
            )
            SettingRow(
                stringResource(R.string.fx_refraction),
                stringResource(if (profile.luxe && android.os.Build.VERSION.SDK_INT >= 33) R.string.fx_refraction_desc else R.string.fx_needs_high),
                Icons.Filled.WbSunny,
                toggle = fxRefract && profile.luxe && android.os.Build.VERSION.SDK_INT >= 33,
                onToggle = { if (profile.luxe && android.os.Build.VERSION.SDK_INT >= 33) fxRefract = it },
            )
            SettingRow(
                stringResource(R.string.fx_waveform), stringResource(R.string.fx_waveform_desc), Icons.Filled.Waves,
                toggle = fxWave, onToggle = { fxWave = it },
            )
            // Visualizer asli: opt-in. Izin mikrofon diminta HANYA di sini, saat pengguna menyalakannya.
            SettingRow(
                stringResource(R.string.fx_real_audio),
                stringResource(
                    when {
                        fxRealAudio && mic.granted -> R.string.fx_real_audio_on
                        mic.permanentlyDenied -> R.string.fx_real_audio_blocked
                        else -> R.string.fx_real_audio_desc
                    },
                ),
                Icons.Filled.Mic,
                toggle = fxRealAudio && mic.granted,
                onToggle = { on ->
                    if (!on) fxRealAudio = false
                    else mic.request { ok -> fxRealAudio = ok } // ditolak -> tetap mati, efek memakai irama simulasi
                },
            )
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Tune, null, tint = Accent, modifier = Modifier.size(30.dp))
                    Column(Modifier.padding(horizontal = 16.dp).weight(1f)) {
                        Text(stringResource(R.string.fx_intensity), color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Medium)
                        Text(stringResource(R.string.fx_intensity_desc), color = Color.White.copy(.6f), fontSize = 13.sp)
                    }
                    Text("${(fxIntensity * 100).toInt()}%", color = Color.White.copy(.85f), fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                }
                Slider(
                    value = fxIntensity, onValueChange = { fxIntensity = it },
                    onValueChangeFinished = { RaqPrefs.of(ctx).edit().putFloat(FxKeys.INTENSITY, fxIntensity).apply() },
                    valueRange = MIN_INTENSITY..1f,
                    colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = Accent, inactiveTrackColor = Color.White.copy(.25f)),
                )
            }
        }

        Section(stringResource(R.string.set_playback), Icons.Filled.PlayArrow) {
            SettingRow("Equalizer", stringResource(R.string.set_eq_desc), Icons.Filled.Tune, onClick = { openEqualizer(ctx, bridge.audioSessionId()) })
            SettingRow("Crossfade", stringResource(R.string.set_crossfade_desc), Icons.Filled.SwapHoriz, toggle = crossfade, onToggle = { crossfade = it })
            SettingRow(stringResource(R.string.set_gapless), stringResource(R.string.set_gapless_desc), Icons.Filled.GraphicEq, toggle = gapless, onToggle = { gapless = it })
            SettingRow(stringResource(R.string.set_normalize), stringResource(R.string.set_normalize_desc), Icons.Filled.VolumeUp, toggle = normalize, onToggle = { normalize = it })
            SettingRow(stringResource(R.string.set_skip), stringResource(R.string.set_skip_desc), Icons.Filled.FastForward, toggle = skipSilence, onToggle = { skipSilence = it })
            SettingRow(stringResource(R.string.set_autoplay), stringResource(R.string.set_autoplay_desc), Icons.Filled.PlaylistPlay, toggle = autoplay, onToggle = { autoplay = it })
            SettingRow(stringResource(R.string.set_shake), stringResource(R.string.set_shake_desc), Icons.Filled.Vibration, toggle = shakeNext, onToggle = { shakeNext = it })
            SettingRow(stringResource(R.string.set_remember_q), stringResource(R.string.set_remember_q_desc), Icons.Filled.QueueMusic, toggle = rememberQueue, onToggle = { rememberQueue = it })
            SettingRow(
                stringResource(R.string.set_sleep),
                sleepEnd?.let { stringResource(R.string.set_sleep_until, java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(java.util.Date(it))) } ?: stringResource(R.string.set_off),
                Icons.Filled.Timer,
                onClick = { dialog = "sleep" },
            )
            SettingRow(stringResource(R.string.set_audio_q), qualityLabel(quality), Icons.Filled.HighQuality, onClick = { dialog = "quality" })
            SettingRow(
                stringResource(R.string.video_quality),
                videoQualityLabel(videoQuality, profile.maxVideoHeight),
                Icons.Filled.Videocam,
                onClick = { dialog = "videoquality" },
            )
        }

        Section(stringResource(R.string.set_lyrics), Icons.Filled.MusicNote) {
            SettingRow(stringResource(R.string.set_auto_lyrics), stringResource(R.string.set_auto_lyrics_desc), Icons.Filled.Subject, toggle = autoLyrics, onToggle = { autoLyrics = it })
            SettingRow(stringResource(R.string.lyric_manual), stringResource(R.string.lyric_manual_desc), Icons.Filled.Timer, toggle = lyricManual, onToggle = { lyricManual = it })
            if (lyricManual) Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Timer, null, tint = Accent, modifier = Modifier.size(30.dp))
                    Column(Modifier.padding(horizontal = 16.dp).weight(1f)) {
                        Text(stringResource(R.string.lyric_sync), color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Medium)
                        Text(stringResource(R.string.lyric_sync_desc), color = Color.White.copy(.6f), fontSize = 13.sp)
                    }
                    Text((if (lyricLead > 0) "+" else "") + "${lyricLead.toInt()} ms", color = Color.White.copy(.85f), fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                }
                Slider(
                    value = lyricLead, onValueChange = { lyricLead = it },
                    onValueChangeFinished = { RaqPrefs.of(ctx).edit().putInt(FxKeys.LYRIC_LEAD, lyricLead.toInt()).apply() },
                    valueRange = -300f..300f, steps = 23,
                    colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = Accent, inactiveTrackColor = Color.White.copy(.25f)),
                )
            }
        }

        Section(stringResource(R.string.set_general), Icons.Filled.Settings) {
            SettingRow(stringResource(R.string.set_startup), stringResource(when (startup) { "Search" -> R.string.tab_search; "Library" -> R.string.tab_library; else -> R.string.tab_home }), Icons.Filled.Home, onClick = { dialog = "startup" })
            SettingRow("Dynamic Island", stringResource(R.string.set_island_desc), Icons.Filled.PhoneAndroid, toggle = islandEnabled, onToggle = { onIsland(it) })
            SettingRow(stringResource(R.string.set_island_size), stringResource(if (islandLong) R.string.set_long else R.string.set_short), Icons.Filled.AspectRatio, onClick = { dialog = "island" })
            SettingRow(stringResource(R.string.set_island_pos), if (islandPos == 0) stringResource(R.string.set_pos_top) else stringResource(R.string.set_pos_down, islandPos * 4), Icons.Filled.VerticalAlignTop, onClick = { dialog = "islandpos" })
            SettingRow(
                stringResource(R.string.island_a11y_title),
                stringResource(if (a11yOn) R.string.island_a11y_on else R.string.island_a11y_off),
                Icons.Filled.Accessibility,
                onClick = { dialog = "a11y" },
            )
            SettingRow("Island Glass", stringResource(R.string.set_island_glass_desc), Icons.Filled.BlurOn, toggle = glassEnabled, onToggle = { onGlass(it) })
            SettingRow(stringResource(R.string.set_clear), stringResource(R.string.set_clear_desc), Icons.Filled.DeleteSweep, onClick = { dialog = "clear" })
            SettingRow(stringResource(R.string.set_about), stringResource(R.string.set_about_desc), Icons.Filled.Info, onClick = onAbout)
            SettingRow(stringResource(R.string.set_support), stringResource(R.string.set_support_desc), Icons.Filled.Favorite, onClick = onSupport)
        }
        Spacer(Modifier.height(32.dp))
    }

    when (dialog) {
        "sleep" -> ChoiceDialog(
            stringResource(R.string.set_sleep),
            listOf<Pair<String, Int?>>(stringResource(R.string.set_off) to null, stringResource(R.string.set_minutes, 15) to 15, stringResource(R.string.set_minutes, 30) to 30, stringResource(R.string.set_minutes, 45) to 45, stringResource(R.string.set_hour1) to 60, stringResource(R.string.set_hours2) to 120),
            onDismiss = { dialog = null },
        ) {
            bridge.setSleepTimer(it)
            Toast.makeText(ctx, if (it == null) ctx.getString(R.string.set_sleep_off) else ctx.getString(R.string.set_sleep_on, it), Toast.LENGTH_SHORT).show()
        }
        "quality" -> ChoiceDialog(
            stringResource(R.string.set_audio_q),
            AudioQuality.values().map { qualityLabel(it) to (it as AudioQuality?) },
            onDismiss = { dialog = null },
        ) { quality = it ?: AudioQuality.AUTO }
        "effects" -> ChoiceDialog(
            stringResource(R.string.visual_effects),
            VisualEffectsMode.values().map { effectModeLabel(it) to (it as VisualEffectsMode?) },
            onDismiss = { dialog = null },
        ) { effects = it ?: VisualEffectsMode.AUTO }
        "pstyle" -> ChoiceDialog(
            stringResource(R.string.fx_style),
            ParticleStyle.values().map { particleStyleLabel(it) to (it as ParticleStyle?) },
            onDismiss = { dialog = null },
        ) { fxStyle = (it ?: ParticleStyle.BUBBLES).name }
        "videoquality" -> ChoiceDialog(
            stringResource(R.string.video_quality),
            VideoQuality.values().map { videoQualityLabel(it, profile.maxVideoHeight) to (it as VideoQuality?) },
            onDismiss = { dialog = null },
        ) { videoQuality = it ?: VideoQuality.AUTO }
        "island" -> ChoiceDialog(
            stringResource(R.string.set_island_size),
            listOf<Pair<String, Boolean?>>(stringResource(R.string.set_short) to false, stringResource(R.string.set_long) to true),
            onDismiss = { dialog = null },
        ) { v ->
            val long = v ?: false
            islandLong = long
            RaqPrefs.of(ctx).edit().putBoolean(RaqPrefs.ISLAND_LONG, long).apply()
            if (islandEnabled) {
                ctx.stopService(Intent(ctx, DynamicIslandService::class.java))
                ctx.startService(Intent(ctx, DynamicIslandService::class.java))
            }
        }
        "islandpos" -> ChoiceDialog(
            stringResource(R.string.set_island_pos),
            listOf<Pair<String, Int?>>(stringResource(R.string.set_pos_top_def) to 0, stringResource(R.string.set_pos_down, 4) to 1, stringResource(R.string.set_pos_down, 8) to 2),
            onDismiss = { dialog = null },
        ) { v ->
            val pos = v ?: 0
            islandPos = pos
            RaqPrefs.of(ctx).edit().putInt(RaqPrefs.ISLAND_POS, pos).apply()
            if (islandEnabled) {
                ctx.stopService(Intent(ctx, DynamicIslandService::class.java))
                ctx.startService(Intent(ctx, DynamicIslandService::class.java))
            }
        }
        "a11y" -> AlertDialog(
            onDismissRequest = { dialog = null },
            title = { Text(stringResource(R.string.island_a11y_dialog_title)) },
            text = { Text(stringResource(R.string.island_a11y_dialog_body), modifier = Modifier.verticalScroll(rememberScrollState())) },
            confirmButton = {
                TextButton(onClick = {
                    try {
                        ctx.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    } catch (e: ActivityNotFoundException) {
                        Toast.makeText(ctx, R.string.island_a11y_unavailable, Toast.LENGTH_SHORT).show()
                    }
                    dialog = null
                }) { Text(stringResource(R.string.island_a11y_open)) }
            },
            dismissButton = { TextButton(onClick = { dialog = null }) { Text(stringResource(R.string.island_a11y_close)) } },
        )
        "startup" -> ChoiceDialog(
            stringResource(R.string.set_startup),
            listOf("Home" to R.string.tab_home, "Search" to R.string.tab_search, "Library" to R.string.tab_library).map { stringResource(it.second) to (it.first as String?) },
            onDismiss = { dialog = null },
        ) { startup = it ?: "Home" }
        "clear" -> AlertDialog(
            onDismissRequest = { dialog = null },
            title = { Text(stringResource(R.string.set_clear_title)) },
            text = { Text(stringResource(R.string.set_clear_body)) },
            confirmButton = { TextButton(onClick = { bridge.clearHistory(); dialog = null }) { Text(stringResource(R.string.ui_delete)) } },
            dismissButton = { TextButton(onClick = { dialog = null }) { Text(stringResource(R.string.ui_cancel)) } },
        )
    }
}

@Composable
private fun effectModeLabel(m: VisualEffectsMode) = stringResource(
    when (m) {
        VisualEffectsMode.AUTO -> R.string.visual_effects_auto
        VisualEffectsMode.HIGH -> R.string.visual_effects_high
        VisualEffectsMode.MEDIUM -> R.string.visual_effects_medium
        VisualEffectsMode.LOW -> R.string.visual_effects_low
    },
)

@Composable
private fun particleStyleLabel(s: ParticleStyle) = stringResource(
    when (s) {
        ParticleStyle.SPARKLES -> R.string.fx_style_sparkles
        ParticleStyle.DOTS -> R.string.fx_style_dots
        ParticleStyle.BUBBLES -> R.string.fx_style_bubbles
        ParticleStyle.BARS -> R.string.fx_style_bars
    },
)

@Composable
private fun effectLabel(l: EffectLevel) = effectModeLabel(VisualEffectsMode.valueOf(l.name))

@Composable
private fun videoQualityLabel(q: VideoQuality, tierMax: Int): String {
    val name = if (q == VideoQuality.AUTO) stringResource(R.string.video_quality_auto) else "${q.height}p"
    val h = q.height
    // Pilihan di atas batas tingkat HP tetap bisa dipilih, tapi diberi tahu bahwa akan dibatasi.
    return if (h != null && h > tierMax) stringResource(R.string.video_quality_limited, name, tierMax) else name
}

private fun qualityLabel(q: AudioQuality) = when (q.name) {
    "AUTO" -> "Auto"
    "HIGH" -> "High"
    "LOW" -> "Low"
    else -> q.name.lowercase().replaceFirstChar { it.uppercase() }
}

/** Buka equalizer bawaan sistem untuk sesi audio player. */
private fun openEqualizer(ctx: android.content.Context, session: Int) {
    if (session == 0) {
        Toast.makeText(ctx, ctx.getString(R.string.set_eq_play_first), Toast.LENGTH_SHORT).show()
        return
    }
    val i = Intent(AudioEffect.ACTION_DISPLAY_AUDIO_EFFECT_CONTROL_PANEL)
        .putExtra(AudioEffect.EXTRA_AUDIO_SESSION, session)
        .putExtra(AudioEffect.EXTRA_PACKAGE_NAME, ctx.packageName)
        .putExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_MUSIC)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    try { ctx.startActivity(i) } catch (e: ActivityNotFoundException) {
        Toast.makeText(ctx, ctx.getString(R.string.set_eq_none), Toast.LENGTH_SHORT).show()
    }
}

@Composable
private fun Section(title: String, icon: ImageVector, content: @Composable ColumnScope.() -> Unit) {
    Row(Modifier.padding(top = 28.dp, bottom = 10.dp, start = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = Accent, modifier = Modifier.size(18.dp))
        Text(title.uppercase(), color = Color.White.copy(.7f), fontSize = 13.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp, modifier = Modifier.padding(start = 10.dp))
    }
    Glass(Modifier.fillMaxWidth().border(1.dp, Color.White.copy(.14f), RoundedCornerShape(28.dp)), radius = 28.dp) {
        Column(Modifier.padding(vertical = 4.dp), content = content)
    }
}

/** Satu baris pengaturan: toggle != null -> Switch; kalau tidak -> panah. */
@Composable
private fun SettingRow(
    title: String, subtitle: String, icon: ImageVector,
    toggle: Boolean? = null, onToggle: (Boolean) -> Unit = {}, onClick: (() -> Unit)? = null,
) {
    Column {
    Row(
        Modifier.fillMaxWidth()
            .press { if (toggle != null) onToggle(!toggle) else onClick?.invoke() }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(Accent.copy(.18f)), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = Accent, modifier = Modifier.size(22.dp))
        }
        Column(Modifier.padding(horizontal = 16.dp).weight(1f)) {
            Text(title, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Medium)
            Text(subtitle, color = Color.White.copy(.6f), fontSize = 13.sp)
        }
        if (toggle != null) {
            Switch(
                checked = toggle, onCheckedChange = onToggle,
                colors = SwitchDefaults.colors(checkedTrackColor = Accent, checkedThumbColor = Color.White),
            )
        } else {
            Icon(Icons.Filled.ChevronRight, null, tint = Color.White.copy(.5f))
        }
    }
    Box(Modifier.fillMaxWidth().padding(start = 72.dp, end = 16.dp).height(1.dp).background(Color.White.copy(.06f)))
    }
}

@Composable
private fun <T> ChoiceDialog(title: String, options: List<Pair<String, T?>>, onDismiss: () -> Unit, onPick: (T?) -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                options.forEach { (label, value) ->
                    Text(
                        label,
                        modifier = Modifier.fillMaxWidth().press { onPick(value); onDismiss() }.padding(vertical = 12.dp),
                    )
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.ui_close)) } },
    )
}
