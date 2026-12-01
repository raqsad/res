package com.metrolist.music.raq.ui.screens

import androidx.compose.animation.animateColorAsState
import android.view.HapticFeedbackConstants
import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.slideInVertically
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import com.metrolist.music.raq.perf.EffectLevel
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import com.metrolist.music.R
import com.metrolist.music.raq.perf.LocalEffectProfile
import com.metrolist.music.raq.perf.LocalFx
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.TileMode
import com.metrolist.music.raq.perf.rememberVideoQuality
import androidx.compose.foundation.background
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.metrolist.music.raq.ui.*
import com.metrolist.music.raq.ui.components.*
import com.metrolist.music.raq.ui.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlin.math.roundToInt
import kotlinx.coroutines.withContext

private fun fmt(ms: Long): String { val s = ms / 1000; return "%d:%02d".format(s / 60, s % 60) }

// Tepi cover: kilau terang di kiri-atas, redup di tengah, sedikit terang lagi di kanan-bawah.
private val LuxeCoverEdge = Brush.linearGradient(listOf(Color.White.copy(.85f), Color.White.copy(.10f), Color.White.copy(.35f)))
private val CoverEdge = Brush.linearGradient(listOf(Color.White.copy(.50f), Color.White.copy(.06f), Color.White.copy(.22f)))

/** Ikon shuffle / repeat dengan titik kecil di bawahnya saat aktif (ala Apple Music). */
@Composable
private fun ToggleIcon(icon: androidx.compose.ui.graphics.vector.ImageVector, on: Boolean, onClick: () -> Unit) {
    Column(Modifier.press { onClick() }, horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(icon, null, tint = if (on) Violet else Color.White.copy(.8f), modifier = Modifier.size(24.dp))
        Box(Modifier.padding(top = 3.dp).size(4.dp).clip(CircleShape).background(if (on) Violet else Color.Transparent))
    }
}

/**
 * Bar tipis ala Apple Music: trek berbentuk pil, tanpa thumb, menebal saat disentuh/digeser.
 * Dipakai untuk progress lagu dan volume. Area sentuhnya lebih tinggi (28dp) dari garisnya supaya mudah.
 */
@Composable
internal fun SlimBar(
    value: Float,
    onChange: (Float) -> Unit,
    onFinish: () -> Unit,
    modifier: Modifier = Modifier,
    activeAlpha: Float = .85f,
) {
    val change by rememberUpdatedState(onChange)
    val finish by rememberUpdatedState(onFinish)
    var dragging by remember { mutableStateOf(false) }
    val h by animateDpAsState(if (dragging) 11.dp else 6.dp, spring(dampingRatio = 0.7f, stiffness = 500f), label = "barH")
    Box(
        modifier.fillMaxWidth().height(28.dp)
            .pointerInput(Unit) {
                detectTapGestures { off -> change((off.x / size.width).coerceIn(0f, 1f)); finish() }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { off -> dragging = true; change((off.x / size.width).coerceIn(0f, 1f)) },
                    onDragEnd = { dragging = false; finish() },
                    onDragCancel = { dragging = false; finish() },
                    onHorizontalDrag = { c, _ -> c.consume(); change((c.position.x / size.width).coerceIn(0f, 1f)) },
                )
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(Modifier.fillMaxWidth().height(h).clip(CircleShape).background(Color.White.copy(.28f))) {
            Box(Modifier.fillMaxWidth(value.coerceIn(0f, 1f)).fillMaxHeight().background(Color.White.copy(activeAlpha)))
        }
    }
}

@Composable
private fun GlassCircle(size: Int = 44, onClick: () -> Unit = {}, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Box(
        modifier.size(size.dp).liquidGlass(CircleShape).press { onClick() },
        contentAlignment = Alignment.Center,
    ) { content() }
}

/** Tombol geser "Lagu | Video". */
@Composable
private fun ModeToggle(video: Boolean, animate: Boolean, modifier: Modifier = Modifier, onChange: (Boolean) -> Unit) {
    Row(modifier.liquidGlass(RoundedCornerShape(50)).padding(3.dp)) {
        listOf(false to stringResource(R.string.player_mode_song), true to stringResource(R.string.player_mode_video)).forEach { (isVideo, label) ->
            val on = video == isVideo
            val bg = if (animate) animateColorAsState(if (on) Color.White.copy(.9f) else Color.Transparent, tween(250), label = "mode").value
                     else if (on) Color.White.copy(.9f) else Color.Transparent
            Box(
                Modifier.clip(RoundedCornerShape(50)).background(bg).press(0.96f) { if (!on) onChange(isVideo) }
                    .padding(horizontal = 22.dp, vertical = 7.dp),
                contentAlignment = Alignment.Center,
            ) { Text(label, color = if (on) Color.Black else Color.White.copy(.85f), fontSize = 13.sp, fontWeight = FontWeight.Medium) }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlayerScreen(bridge: MusicBridge, onClose: () -> Unit, onLyrics: () -> Unit, onQueue: () -> Unit, onArtist: (String) -> Unit = {}) {
    val gb = rememberGlassBackdrop()
    val on = LocalFx.current.refraction
    CompositionLocalProvider(LocalGlassBackdrop provides (if (on) gb else null)) {
        PlayerScreenBody(bridge, onClose, onLyrics, onQueue, gb, on, onArtist)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PlayerScreenBody(bridge: MusicBridge, onClose: () -> Unit, onLyrics: () -> Unit, onQueue: () -> Unit, gb: GlassBackdrop, refract: Boolean, onArtist: (String) -> Unit = {}) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val st by bridge.player.collectAsState()
    val source by bridge.queueTitle.collectAsState()
    val t = st.track
    var menu by remember { mutableStateOf(false) }
    var sleep by remember { mutableStateOf(false) }
    if (sleep) com.metrolist.music.raq.SleepTimerDialog(bridge) { sleep = false }
    val profile = LocalEffectProfile.current
    val fx = LocalFx.current
    var vinylPref by com.metrolist.music.raq.rememberRaqBool(com.metrolist.music.raq.perf.FxKeys.VINYL, false)
    val coverColors = rememberCoverColors(t?.coverUrl, profile, Accent)
    // Blur Transition: layar pemutar mulai buram lalu fokus (450 ms). Dibaca di graphicsLayer -> tanpa recomposition.
    val enterBlur = remember { Animatable(if (fx.blurTransition) 22f * (fx.intensity / 0.7f) else 0f) }
    LaunchedEffect(Unit) { if (fx.blurTransition) enterBlur.animateTo(0f, tween(450)) }
    // Particle Visualizer: level audio hanya dihitung kalau efeknya aktif.
    // Sumber data audio: Visualizer asli (opt-in + izin mic) atau irama simulasi. Mati total kalau tidak ada efek yang memakainya
    // (dan di HP tingkat Rendah, di mana denyut efek dimatikan).
    val needAudio = fx.needsAudio && profile.animationsEnabled
    val analyzer = rememberAudioAnalyzer(if (needAudio) bridge.audioSessionId() else 0, st.isPlaying, needAudio, fx.realAudio)
    val smoothPos = rememberSmoothPosition(bridge)
    val videoQuality by rememberVideoQuality()
    var videoMode by rememberSaveable { mutableStateOf(false) }
    var videoFull by rememberSaveable { mutableStateOf(false) }
    val view = LocalView.current

    val am = remember { ctx.getSystemService(android.content.Context.AUDIO_SERVICE) as android.media.AudioManager }
    val maxVol = remember { am.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC).coerceAtLeast(1) }
    var volume by remember { mutableStateOf(am.getStreamVolume(android.media.AudioManager.STREAM_MUSIC).toFloat() / maxVol) }
    var drag by remember { mutableStateOf<Float?>(null) }
    val queueSize by remember(bridge) { bridge.queue.map { it.size }.distinctUntilChanged() }.collectAsState(initial = 0)
    val coverFraction = if (androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp < 780) 0.78f else 0.92f

    // Cover "bernapas": mengecil saat jeda, membesar membal saat diputar. LOW: tidak beranimasi.
    val breathe by animateFloatAsState(
        if (st.isPlaying || !profile.animationsEnabled) 1f else 0.88f,
        spring(dampingRatio = 0.62f, stiffness = 220f), label = "breathe",
    )
    val glowColor by animateColorAsState(coverColors.base, tween(500), label = "coverGlow")
    // Bintang membal sekali saat baru di-like.
    val likePop = remember { Animatable(1f) }
    var likeSeen by remember { mutableStateOf(st.liked) }
    LaunchedEffect(st.liked) {
        if (st.liked && !likeSeen) { likePop.snapTo(0.55f); likePop.animateTo(1f, spring(dampingRatio = 0.3f, stiffness = 380f)) }
        likeSeen = st.liked
    }

    Box(
        Modifier.fillMaxSize().then(
            if (fx.blurTransition) Modifier.graphicsLayer {
                val r = enterBlur.value * density
                renderEffect = if (r > 0.5f) BlurEffect(r, r, TileMode.Clamp) else null
            } else Modifier,
        ),
    ) {
        Box(Modifier.fillMaxSize().then(if (refract) Modifier.glassSource(gb) else Modifier)) { PlayerBackdrop(t?.coverUrl, coverColors, profile) }
        ParticleVisualizer(analyzer.level, androidx.compose.ui.graphics.lerp(Color.White, coverColors.base, .35f), st.isPlaying, fx.particleCount, fx.particleStyle, fx.intensity)
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 22.dp)) {
            // pegangan di atas (tap untuk menutup)
            Box(
                Modifier.align(Alignment.CenterHorizontally).padding(top = 8.dp, bottom = 14.dp)
                    .size(width = 40.dp, height = 5.dp).clip(RoundedCornerShape(3.dp)).background(Color.White.copy(.45f)).press { onClose() },
            )
            Box(Modifier.fillMaxWidth()) {
                if (t != null) ModeToggle(videoMode, profile.animationsEnabled, Modifier.align(Alignment.Center)) { videoMode = it }
                // Ganti bentuk cover: kotak <-> piringan hitam (hanya di HP yang mendukung Vinyl; tersimpan).
                if (t != null && profile.vinyl && !videoMode) GlassCircle(40, onClick = { vinylPref = !vinylPref }, modifier = Modifier.align(Alignment.CenterEnd)) {
                    Icon(Icons.Filled.Album, null, tint = if (fx.vinyl) Accent else Color.White)
                }
            }
            Spacer(Modifier.height(if (fx.spectrum && !videoMode) 26.dp else 12.dp))
            Box(
                Modifier.fillMaxWidth(coverFraction).align(Alignment.CenterHorizontally)
                    // HIGH: bayangan lembut di bawah cover kotak (piringan punya bayangan sendiri).
                    .then(
                        if (!videoMode && profile.luxe && !fx.vinyl) Modifier.drawBehind {
                            val pv = Offset(size.width / 2f, size.height * 0.985f)
                            scale(1f, 0.16f, pv) {
                                drawCircle(Brush.radialGradient(listOf(Color.Black.copy(.55f), Color.Transparent), center = pv, radius = size.width * .46f), size.width * .46f, pv)
                            }
                        } else Modifier,
                    )
                    // Ambient Album Glow + Circular Spectrum (di belakang cover; tidak dipakai di mode Video).
                    .then(
                        if (!videoMode && fx.albumGlow) Modifier.ambientAlbumGlow(
                            glowColor, { ((breathe - .88f) / .12f) }, if (needAudio) analyzer else null, fx.intensity,
                        ) else Modifier,
                    )
                    .then(
                        if (!videoMode && fx.spectrum && needAudio) Modifier.circularSpectrum(
                            analyzer, androidx.compose.ui.graphics.lerp(Color.White, coverColors.base, .3f), fx.intensity, circle = fx.vinyl,
                        ) else Modifier,
                    )
                    .then(if (profile.animationsEnabled) Modifier.animateContentSize(tween(300)) else Modifier),
            ) {
                val shape = RoundedCornerShape(24.dp)
                if (videoMode && t != null && videoFull) {
                    // Layar penuh aktif: di sini cukup bingkai hitam (supaya tata letak tidak melompat), videonya ada di dialog.
                    Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(shape).background(Color.Black))
                    VideoFullscreen(
                        bridge = bridge, videoId = t.id, title = t.title, artist = t.artist, posterUrl = t.coverUrl,
                        maxHeight = profile.videoHeight(videoQuality), profile = profile,
                        onExit = { videoFull = false },
                        onClosed = { why ->
                            videoFull = false; videoMode = false
                            if (why == VideoClosed.ERROR) Toast.makeText(ctx, R.string.video_load_failed, Toast.LENGTH_SHORT).show()
                        },
                    )
                } else if (videoMode && t != null) {
                  Box {
                    VideoSurface(
                        bridge = bridge,
                        videoId = t.id,
                        maxHeight = profile.videoHeight(videoQuality),
                        profile = profile,
                        posterUrl = t.coverUrl,
                        onClosed = { why ->
                            videoMode = false
                            if (why == VideoClosed.ERROR) Toast.makeText(ctx, R.string.video_load_failed, Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(shape)
                            .border(1.dp, CoverEdge, shape),
                    )
                    // Tombol layar penuh di pojok kanan bawah video.
                    Box(
                        Modifier.align(Alignment.BottomEnd).padding(10.dp).size(36.dp).clip(CircleShape)
                            .background(Color.Black.copy(.5f)).press { videoFull = true },
                        contentAlignment = Alignment.Center,
                    ) { Icon(Icons.Filled.Fullscreen, null, tint = Color.White, modifier = Modifier.size(22.dp)) }
                  }
                } else {
                    // Cover berganti halus (fade + sedikit zoom, 300 ms); di HP kelas bawah langsung tanpa animasi.
                    AnimatedContent(
                        targetState = t?.coverUrl,
                        modifier = Modifier.graphicsLayer {
                            val sc = if (fx.vinyl) 1f else breathe // piringan tidak "bernapas": ia berputar / berhenti
                            scaleX = sc; scaleY = sc
                        },
                        transitionSpec = {
                            if (profile.animationsEnabled)
                                (fadeIn(tween(300)) + scaleIn(tween(300), initialScale = 0.94f)) togetherWith fadeOut(tween(200))
                            else EnterTransition.None togetherWith ExitTransition.None
                        },
                        label = "cover",
                    ) { url ->
                        if (fx.vinyl) VinylDisc(url, st.isPlaying, Modifier.fillMaxWidth(), luxe = profile.luxe)
                        else Cover(
                            url, 320.dp, 24.dp,
                            Modifier.fillMaxWidth().aspectRatio(1f)
                                .then(
                                    // HIGH: tepi cahaya lebih terang + pantulan kaca diagonal di atas cover.
                                    if (profile.luxe) Modifier.border(1.4.dp, LuxeCoverEdge, shape).clip(shape).drawWithContent {
                                        drawContent()
                                        drawRect(Brush.linearGradient(0f to Color.White.copy(.20f), 0.32f to Color.Transparent, 1f to Color.Transparent))
                                    } else Modifier.border(1.dp, CoverEdge, shape),
                                ),
                            fullRes = true,
                        )
                    }
                }
            }
            Spacer(Modifier.height(18.dp))
            Row(
                Modifier.liquidGlass(RoundedCornerShape(14.dp)).press { onQueue() }.padding(horizontal = 8.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Cover(t?.coverUrl, 20.dp, 10.dp)
                Spacer(Modifier.width(6.dp))
                Text(source ?: "Queue", color = Color.White.copy(.85f), fontSize = 12.sp, maxLines = 1)
            }
            Spacer(Modifier.height(14.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                AnimatedContent(
                    targetState = (t?.title ?: "-") to (t?.artist ?: ""),
                    modifier = Modifier.weight(1f),
                    transitionSpec = {
                        if (profile.animationsEnabled)
                            (fadeIn(tween(280, 80)) + slideInVertically(tween(280)) { it / 4 }) togetherWith fadeOut(tween(160))
                        else EnterTransition.None togetherWith ExitTransition.None
                    },
                    label = "titles",
                ) { (title, artist) ->
                    Column {
                        Text(title, color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                        Text(artist, color = Color.White.copy(.65f), fontSize = 17.sp, maxLines = 1, modifier = Modifier.press { if (artist.isNotBlank()) onArtist(primaryArtist(artist)) })
                    }
                }
                GlassCircle(40, onClick = { bridge.toggleLike() }) {
                    Icon(
                        if (st.liked) Icons.Filled.Star else Icons.Outlined.StarBorder, null,
                        tint = if (st.liked) Color(0xFFFFD54F) else Color.White,
                        modifier = Modifier.graphicsLayer { scaleX = likePop.value; scaleY = likePop.value },
                    )
                }
                Spacer(Modifier.width(8.dp))
                GlassCircle(40, onClick = { menu = true }) { Icon(Icons.Filled.MoreHoriz, null, tint = Color.White) }
            }
            Spacer(Modifier.height(12.dp))
            val frac = (st.positionMs.toFloat() / st.durationMs.coerceAtLeast(1)).coerceIn(0f, 1f)
            if (fx.waveform) WaveformSeekBar(
                trackId = t?.id,
                progress = { drag ?: (smoothPos.value.toFloat() / st.durationMs.coerceAtLeast(1)).coerceIn(0f, 1f) },
                onChange = { drag = it },
                onFinish = { drag?.let { val ms = (it * st.durationMs).toLong(); bridge.seekTo(ms); smoothPos.seek(ms) }; drag = null },
                analyzer = if (needAudio) analyzer else null, intensity = fx.intensity, pulse = needAudio,
            ) else SlimBar(
                value = drag ?: frac,
                onChange = { drag = it },
                onFinish = { drag?.let { bridge.seekTo((it * st.durationMs).toLong()) }; drag = null },
                activeAlpha = .9f,
            )
            val shownMs = ((drag ?: frac) * st.durationMs).toLong()
            Row(Modifier.fillMaxWidth()) {
                Text(fmt(shownMs), color = Color.White.copy(.6f), fontSize = 12.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                Text("-" + fmt((st.durationMs - shownMs).coerceAtLeast(0)), color = Color.White.copy(.6f), fontSize = 12.sp, fontWeight = FontWeight.Medium)
            }
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                ToggleIcon(Icons.Filled.Shuffle, st.shuffle) { bridge.toggleShuffle() }
                Icon(Icons.Filled.FastRewind, null, tint = Color.White, modifier = Modifier.size(46.dp).press { bridge.previous() })
                Crossfade(st.isPlaying, animationSpec = tween(if (profile.animationsEnabled) 200 else 0), label = "playPause") { playing ->
                    Icon(
                        if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, null, tint = Color.White,
                        modifier = Modifier.size(66.dp)
                            .then(
                                if (playing && profile.animationsEnabled) Modifier.drawBehind {
                                    drawCircle(Brush.radialGradient(listOf(Color.White.copy(.20f), Color.Transparent), radius = size.minDimension * .95f), radius = size.minDimension * .95f)
                                } else Modifier,
                            )
                            .press(haptic = false) {
                            view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK) // getaran ringan
                            bridge.togglePlay()
                        },
                    )
                }
                Icon(Icons.Filled.FastForward, null, tint = Color.White, modifier = Modifier.size(46.dp).press { bridge.next() })
                ToggleIcon(Icons.Filled.Repeat, st.repeat) { bridge.toggleRepeat() }
            }
            Spacer(Modifier.height(14.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.VolumeMute, null, tint = Color.White.copy(.7f), modifier = Modifier.size(18.dp))
                SlimBar(
                    value = volume,
                    onChange = {
                        volume = it
                        am.setStreamVolume(android.media.AudioManager.STREAM_MUSIC, (it * maxVol).roundToInt(), 0)
                    },
                    onFinish = {},
                    modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
                    activeAlpha = .6f,
                )
                Icon(Icons.Filled.VolumeUp, null, tint = Color.White.copy(.7f), modifier = Modifier.size(18.dp))
            }
            Spacer(Modifier.height(16.dp))
            Row(Modifier.fillMaxWidth().padding(bottom = 12.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Subtitles, null, tint = Color.White.copy(.85f), modifier = Modifier.size(26.dp).press { onLyrics() })
                Row(
                    Modifier.liquidGlass(RoundedCornerShape(24.dp)).padding(horizontal = 20.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(20.dp), verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        Icons.Outlined.Cast, null, tint = Color.White,
                        modifier = Modifier.size(22.dp).press {
                            runCatching { ctx.startActivity(android.content.Intent(android.provider.Settings.ACTION_CAST_SETTINGS).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
                        },
                    )
                    Box(Modifier.press { sleep = true }) {
                        Icon(Icons.Filled.Bedtime, null, tint = Color.White, modifier = Modifier.size(22.dp))
                        if (com.metrolist.music.raq.SleepTimer.endAtMs > 0L) Box(Modifier.align(Alignment.TopEnd).size(7.dp).clip(CircleShape).background(Mint))
                    }
                    Row(Modifier.press { onQueue() }, verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Group, null, tint = Color.White, modifier = Modifier.size(22.dp))
                        Text(" $queueSize", color = Color.White, fontSize = 13.sp)
                    }
                }
                Icon(Icons.Filled.FormatListBulleted, null, tint = Color.White.copy(.85f), modifier = Modifier.size(26.dp).press { onQueue() })
            }
        }
    }

    val dls by bridge.downloadStates.collectAsState()
    if (menu && t != null) {
        var speed by remember { mutableStateOf(bridge.playbackSpeed()) }
        ActionSheet(
            title = t.title, subtitle = t.artist, coverUrl = t.coverUrl, onDismiss = { menu = false },
            extra = {
                Text(stringResource(R.string.ui_playback_speed), color = Color.White.copy(.65f), fontSize = 13.sp, modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp))
                Row(Modifier.padding(horizontal = 24.dp).padding(bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(0.75f, 1f, 1.25f, 1.5f, 2f).forEach { v ->
                        Chip("${v}x".replace(".0x", "x"), kotlin.math.abs(speed - v) < 0.01f) { speed = v; bridge.setPlaybackSpeed(v) }
                    }
                }
            },
            actions = listOf(
                SheetAction(if (st.liked) Icons.Filled.Star else Icons.Outlined.StarBorder, if (st.liked) "Remove from liked" else "Add to liked") { bridge.toggleLike() },
                SheetAction(Icons.Filled.MusicNote, "Lyrics") { onLyrics() },
                SheetAction(Icons.Filled.QueueMusic, "Queue") { onQueue() },
                when (dls[t.id]) {
                    3 -> SheetAction(Icons.Filled.DownloadDone, "Hapus unduhan") { bridge.removeDownload(t) }
                    1, 2 -> SheetAction(Icons.Filled.Download, "Sedang diunduh...") {
                        android.widget.Toast.makeText(ctx, "Sedang diunduh", android.widget.Toast.LENGTH_SHORT).show()
                    }
                    else -> SheetAction(Icons.Filled.Download, "Download") {
                        bridge.download(listOf(t))
                        android.widget.Toast.makeText(ctx, "Mulai mengunduh", android.widget.Toast.LENGTH_SHORT).show()
                    }
                },
            ) + momentActions(ctx, t, st.positionMs, bridge) + trackLinkActions(ctx, t),
        )
    }
}

/** Favorite Moment: tandai posisi saat ini, loncat ke momen tersimpan, atau hapus semuanya. */
private fun momentActions(ctx: android.content.Context, t: Track, pos: Long, bridge: MusicBridge): List<SheetAction> {
    val saved = com.metrolist.music.raq.RaqPrefs.moments(ctx, t.id)
    val out = ArrayList<SheetAction>()
    out += SheetAction(Icons.Filled.Bookmark, "Tandai momen favorit (${fmt(pos)})") {
        com.metrolist.music.raq.RaqPrefs.addMoment(ctx, t.id, pos)
        Toast.makeText(ctx, "Momen ${fmt(pos)} disimpan", Toast.LENGTH_SHORT).show()
    }
    saved.take(6).forEach { ms -> out += SheetAction(Icons.Filled.PlayArrow, "Loncat ke ${fmt(ms)}") { bridge.seekTo(ms) } }
    if (saved.isNotEmpty()) out += SheetAction(Icons.Filled.Delete, "Hapus semua momen") {
        com.metrolist.music.raq.RaqPrefs.clearMoments(ctx, t.id)
        Toast.makeText(ctx, "Momen dihapus", Toast.LENGTH_SHORT).show()
    }
    return out
}
