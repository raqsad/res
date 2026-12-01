package com.metrolist.music.raq

import com.metrolist.music.R
import androidx.compose.ui.res.stringResource
import android.content.Intent
import com.metrolist.music.raq.ui.components.glassSource
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.distinctUntilChanged
import androidx.compose.ui.draw.blur
import androidx.compose.foundation.layout.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import com.metrolist.music.raq.perf.LocalEffectProfile
import com.metrolist.music.raq.perf.LocalFx
import com.metrolist.music.raq.perf.rememberFx
import com.metrolist.music.raq.perf.rememberEffectProfile
import com.metrolist.music.raq.island.DynamicIslandService
import com.metrolist.music.raq.ui.MusicBridge
import com.metrolist.music.raq.ui.PlaylistItem
import com.metrolist.music.raq.ui.Track
import com.metrolist.music.raq.ui.components.*
import com.metrolist.music.raq.ui.screens.*
import com.metrolist.music.raq.ui.theme.*

/** true = tampilkan UI RaqMusic; false = UI asli Metrolist (restart app untuk kembali). */
object RaqSwitch { var useRaq by mutableStateOf(true) }

private enum class Overlay { None, Player, Lyrics, Queue, Themes, HomeLayout, Settings, Playlist, Wrapped, Artist, Dna }

@Composable
fun AppRoot(bridge: MusicBridge) {
    val ctx = LocalContext.current
    val prefs = remember { ctx.getSharedPreferences("raq_ui", android.content.Context.MODE_PRIVATE) }
    var palette by remember { mutableStateOf(AppPalette.values().getOrElse(prefs.getInt("palette", 0)) { AppPalette.Dynamic }) }
    var name by remember { mutableStateOf(prefs.getString("name", "Raq") ?: "Raq") }
    var tab by remember { mutableStateOf(Tab.values().firstOrNull { it.name == RaqPrefs.of(ctx).getString(RaqPrefs.STARTUP_TAB, "Home") } ?: Tab.Home) }
    var overlay by remember { mutableStateOf(Overlay.None) }
    var card by remember { mutableStateOf(false) } // kartu now-playing ala Control Center
    var playlist by remember { mutableStateOf<PlaylistItem?>(null) }
    var island by remember { mutableStateOf(prefs.getBoolean("island", false) && Settings.canDrawOverlays(ctx)) }
    var glass by remember { mutableStateOf(prefs.getBoolean("island_glass", false)) }
    var dialog by remember { mutableStateOf("") }
    val recent by bridge.recentlyPlayed.collectAsState()
    val appScope = rememberCoroutineScope()

    // Music Wrapped: hitung waktu dengar tiap detik saat lagu diputar; 1 putaran = dengar >= 30 detik.
    LaunchedEffect(bridge) {
        var lastId: String? = null
        var acc = 0L
        var counted = false
        try {
            while (true) {
                delay(1000)
                val s = bridge.player.value
                val t = s.track ?: continue
                if (t.id != lastId) { lastId = t.id; acc = 0; counted = false }
                if (!s.isPlaying) continue
                acc++
                val first30 = !counted && acc >= 30
                if (first30) counted = true
                WrappedStore.add(ctx, t, 1, first30)
            }
        } finally { WrappedStore.flush(ctx) }
    }

    // Shake to Change: goyang HP 3x untuk lagu berikutnya. Sensor hanya aktif saat pengaturannya menyala.
    var shakeOn by remember { mutableStateOf(RaqPrefs.of(ctx).getBoolean("shake_next", false)) }
    DisposableEffect(Unit) {
        val sp = RaqPrefs.of(ctx)
        val l = android.content.SharedPreferences.OnSharedPreferenceChangeListener { p, k -> if (k == "shake_next") shakeOn = p.getBoolean(k, false) }
        sp.registerOnSharedPreferenceChangeListener(l)
        onDispose { sp.unregisterOnSharedPreferenceChangeListener(l) }
    }
    DisposableEffect(shakeOn, bridge) {
        val sm = ctx.getSystemService(android.content.Context.SENSOR_SERVICE) as? android.hardware.SensorManager
        val sensor = sm?.getDefaultSensor(android.hardware.Sensor.TYPE_ACCELEROMETER)
        val listener = object : android.hardware.SensorEventListener {
            var lastCount = 0L; var firstShake = 0L; var count = 0; var lastTrigger = 0L
            override fun onAccuracyChanged(s: android.hardware.Sensor?, a: Int) {}
            override fun onSensorChanged(e: android.hardware.SensorEvent) {
                val g = Math.sqrt((e.values[0] * e.values[0] + e.values[1] * e.values[1] + e.values[2] * e.values[2]).toDouble()).toFloat() / android.hardware.SensorManager.GRAVITY_EARTH
                if (g < 2.6f) return
                val now = android.os.SystemClock.elapsedRealtime()
                if (now - lastTrigger < 1500 || now - lastCount < 150) return
                lastCount = now
                if (now - firstShake > 800) { count = 1; firstShake = now } else count++
                if (count >= 3) { count = 0; lastTrigger = now; bridge.next() }
            }
        }
        if (shakeOn && sm != null && sensor != null) sm.registerListener(listener, sensor, android.hardware.SensorManager.SENSOR_DELAY_GAME)
        onDispose { sm?.unregisterListener(listener) }
    }

    // Bridge harus selalu tersedia (bukan hanya saat Island aktif) karena pemutar layar kunci memakainya.
    SideEffect { DynamicIslandService.glass = glass; DynamicIslandService.bridge = bridge }
    // Simpan lirik tiap lagu baru selagi ada internet, supaya tetap muncul di widget/layar kunci saat offline.
    LaunchedEffect(bridge) {
        bridge.player
            .distinctUntilChanged { a, b -> a.track?.id == b.track?.id }
            .collectLatest { if (it.track != null) runCatching { bridge.lyricsRaw() } }
    }
    // Widget layar utama: perbarui tiap lagu atau status play/pause berubah.
    LaunchedEffect(bridge) {
        bridge.player
            .distinctUntilChanged { a, b -> a.track?.id == b.track?.id && a.isPlaying == b.isPlaying }
            .collectLatest { runCatching { com.metrolist.music.raq.widget.NowPlayingWidget.sync(ctx.applicationContext, it) } }
    }
    // Baris lirik aktif untuk widget lirik (hanya jalan kalau widget itu terpasang).
    LaunchedEffect(bridge) { runCatching { com.metrolist.music.raq.widget.NowPlayingWidget.runLyricFeeder(ctx.applicationContext, bridge) } }
    // Progress bar widget (bergerak tiap 3 detik selama lagu diputar).
    LaunchedEffect(bridge) { runCatching { com.metrolist.music.raq.widget.NowPlayingWidget.runProgressTicker(ctx.applicationContext, bridge) } }
    // Pulihkan Dynamic Island kalau tadi aktif (service ikut mati saat app dibersihkan dari recents).
    LaunchedEffect(Unit) {
        if (island) {
            DynamicIslandService.bridge = bridge
            runCatching { ctx.startService(Intent(ctx, DynamicIslandService::class.java)) }
        }
    }

    fun toast(t: String) = Toast.makeText(ctx, t, Toast.LENGTH_SHORT).show()
    fun openUrl(u: String) = runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(u)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    fun playList(l: List<Track>, i: Int) = bridge.playTracks(l, i, radio = true)
    fun playMix() { if (recent.isEmpty()) toast("Belum ada lagu. Cari dan suka dulu beberapa lagu.") else bridge.playTracks(recent, 0, shuffle = true) }
    fun openPlaylist(p: PlaylistItem) { playlist = p; overlay = Overlay.Playlist }

    var artistName by remember { mutableStateOf("") }
    var artistReturn by remember { mutableStateOf(Overlay.None) }
    fun openArtist(n: String) {
        if (n.isBlank()) return
        artistReturn = if (overlay == Overlay.Artist) artistReturn else overlay
        artistName = n; overlay = Overlay.Artist
    }
    BackHandler(enabled = overlay != Overlay.None && !card) {
        overlay = when (overlay) {
            Overlay.Artist -> artistReturn
            Overlay.Lyrics, Overlay.Queue -> Overlay.Player
            Overlay.Themes, Overlay.HomeLayout -> Overlay.Settings
            else -> Overlay.None
        }
    }

    val profile = rememberEffectProfile()
    val fx = rememberFx(profile)
    RaqTheme(palette) {
      CompositionLocalProvider(LocalEffectProfile provides profile, LocalFx provides fx) {
        // Saat kartu now-playing terbuka, seluruh layar di belakangnya di-blur (Android 12+; di bawahnya hanya digelapkan).
        val blurDp by animateDpAsState(if ((card || dialog.isNotEmpty()) && profile.level != com.metrolist.music.raq.perf.EffectLevel.LOW) 24.dp else 0.dp, tween(300), label = "bgBlur")
        Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().then(if (blurDp > 0.dp) Modifier.blur(blurDp) else Modifier)) {
        // Mini player <-> player penuh: geser vertikal + fade 350 ms (200 ms saat tutup). HP kelas bawah: langsung ganti.
        AnimatedContent(
            targetState = overlay,
            transitionSpec = {
                val opening = targetState == Overlay.Player && initialState == Overlay.None
                val closing = initialState == Overlay.Player && targetState == Overlay.None
                when {
                    !profile.animationsEnabled -> EnterTransition.None togetherWith ExitTransition.None
                    opening -> (slideInVertically(tween(350)) { it / 4 } + fadeIn(tween(350))) togetherWith fadeOut(tween(200))
                    closing -> fadeIn(tween(250)) togetherWith (slideOutVertically(tween(300)) { it / 4 } + fadeOut(tween(250)))
                    // Fluid Navigation: halaman (Settings, Playlist, dll.) masuk dari kanan, keluar ke kanan.
                    fx.fluidNav && initialState == Overlay.None -> (slideInHorizontally(tween(320)) { it / 5 } + fadeIn(tween(280))) togetherWith fadeOut(tween(160))
                    fx.fluidNav && targetState == Overlay.None -> fadeIn(tween(240)) togetherWith (slideOutHorizontally(tween(300)) { it / 5 } + fadeOut(tween(220)))
                    else -> fadeIn(tween(200)) togetherWith fadeOut(tween(200))
                }
            },
            label = "overlay",
        ) { target ->
        when (target) {
            Overlay.Player -> PlayerScreen(bridge, { overlay = Overlay.None }, { overlay = Overlay.Lyrics }, { overlay = Overlay.Queue }, ::openArtist)
            Overlay.Lyrics -> LyricsScreen(bridge) { overlay = Overlay.Player }
            Overlay.Wrapped -> WrappedScreen(onBack = { overlay = Overlay.None })
            Overlay.Dna -> DnaScreen(bridge, onBack = { overlay = Overlay.None })
            Overlay.Queue -> QueueScreen(bridge) { overlay = Overlay.Player }
            Overlay.Themes -> ThemesScreen(palette, { overlay = Overlay.Settings }) {
                palette = it; prefs.edit().putInt("palette", it.ordinal).apply(); overlay = Overlay.Settings
            }
            Overlay.HomeLayout -> HomeLayoutScreen { overlay = Overlay.Settings }
            Overlay.Playlist -> playlist?.let { p ->
                PlaylistDetailScreen(bridge, p, { overlay = Overlay.None }, ::openArtist) { l, i, sh -> bridge.playTracks(l, i, sh) }
            }
            Overlay.Artist -> ArtistScreen(bridge, artistName, { overlay = artistReturn }) { l, i, sh -> bridge.playTracks(l, i, sh) }
            Overlay.Settings -> SettingsScreen(
                bridge = bridge,
                onBack = { overlay = Overlay.None },
                onThemes = { overlay = Overlay.Themes },
                onHomeLayout = { overlay = Overlay.HomeLayout },
                onAbout = { dialog = "about" },
                onSupport = { openUrl("https://github.com/MetrolistGroup/Metrolist") },
                islandEnabled = island,
                glassEnabled = glass,
                onGlass = { glass = it; prefs.edit().putBoolean("island_glass", it).apply() },
                onIsland = { on ->
                    if (on && !Settings.canDrawOverlays(ctx)) {
                        ctx.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${ctx.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    } else {
                        island = on
                        prefs.edit().putBoolean("island", on).apply()
                        DynamicIslandService.bridge = bridge
                        val i = Intent(ctx, DynamicIslandService::class.java)
                        if (on) ctx.startService(i) else ctx.stopService(i)
                    }
                },
            )
            // Bar bawah MELAYANG di atas konten (kaca), jadi isi layar terlihat samar di belakangnya.
            Overlay.None -> Box(Modifier.fillMaxSize()) {
                val glassBackdrop = com.metrolist.music.raq.ui.components.rememberGlassBackdrop()
                Box(Modifier.fillMaxSize().then(if (fx.refraction) Modifier.glassSource(glassBackdrop) else Modifier)) {
                    val tabContent: @Composable (Tab) -> Unit = { tb ->
                        when (tb) {
                            Tab.Home -> HomeScreen(bridge, { tab = Tab.Search }, ::playList, ::openPlaylist, ::playMix)
                            Tab.Search -> SearchScreen(bridge, ::playList)
                            Tab.Library -> LibraryScreen(bridge, ::openPlaylist, { dialog = "create" }, { tab = Tab.Search }, ::playList, onImport = { dialog = "import" })
                            Tab.Profile -> ProfileScreen(
                                name = name,
                                onSettings = { overlay = Overlay.Settings },
                                onPlayMix = ::playMix,
                                onLiked = { openPlaylist(PlaylistItem("LIKED", "Liked Songs", 0, null)) },
                                onActivity = { openPlaylist(PlaylistItem("RECENT", "Your Activity", 0, null)) },
                                onDownloads = { openPlaylist(PlaylistItem("DOWNLOADS", "Downloads", 0, null)) },
                                onEdit = { dialog = "edit" },
                                onPremium = { dialog = "premium" },
                                onHelp = { openUrl("https://github.com/MetrolistGroup/Metrolist/issues") },
                                onAbout = { dialog = "about" },
                                onWrapped = { overlay = Overlay.Wrapped },
                                onDna = { overlay = Overlay.Dna },
                                onMood = { q ->
                                    appScope.launch {
                                        toast("Memuat lagu...")
                                        val r = runCatching { bridge.search(q) }.getOrDefault(emptyList())
                                        if (r.isEmpty()) toast("Tidak ada hasil untuk mood ini") else bridge.playTracks(r, 0, radio = true)
                                    }
                                },
                            )
                        }
                    }
                    // Fluid Navigation: pindah tab = geser searah urutan tab + fade; tanpa efek ini langsung ganti.
                    if (fx.fluidNav) AnimatedContent(
                        targetState = tab,
                        transitionSpec = {
                            val dir = if (targetState.ordinal > initialState.ordinal) 1 else -1
                            (slideInHorizontally(tween(300)) { dir * it / 6 } + fadeIn(tween(260))) togetherWith
                                (slideOutHorizontally(tween(240)) { -dir * it / 6 } + fadeOut(tween(160)))
                        },
                        label = "tabs",
                    ) { tabContent(it) } else tabContent(tab)
                }
                Column(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                        .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(.55f)))),
                ) {
                    CompositionLocalProvider(com.metrolist.music.raq.ui.components.LocalGlassBackdrop provides (if (fx.refraction) glassBackdrop else null)) {
                        MiniHost(bridge, { card = true }, { overlay = Overlay.Queue })
                        BottomNav(tab) { tab = it }
                    }
                }
            }
        }
        } // AnimatedContent
        } // konten yang di-blur
        if (card) NowPlayingCard(
            bridge,
            onDismiss = { card = false },
            onOpenFull = { card = false; overlay = Overlay.Player },
            onQueue = { card = false; overlay = Overlay.Queue },
        )
        if (dialog == "about") com.metrolist.music.raq.ui.screens.AboutDialog(onDismiss = { dialog = "" })
        if (dialog == "import") com.metrolist.music.raq.ui.screens.ImportDialog(bridge, onDismiss = { dialog = "" }, onOpen = { openPlaylist(it); dialog = "" })
        } // Box pembungkus
      } // CompositionLocalProvider

        var text by remember(dialog) { mutableStateOf(if (dialog == "edit") name else "") }
        when (dialog) {
            "create" -> AlertDialog(
                onDismissRequest = { dialog = "" },
                containerColor = Color(0xE61C1C1E), shape = androidx.compose.foundation.shape.RoundedCornerShape(28.dp),
                titleContentColor = Color.White, textContentColor = Color.White.copy(.85f),
                title = { Text(stringResource(R.string.ui_new_playlist)) },
                text = { OutlinedTextField(text, { text = it }, singleLine = true, label = { Text(stringResource(R.string.ui_playlist_name)) }) },
                confirmButton = { TextButton({ if (text.isNotBlank()) { bridge.createPlaylist(text.trim()); toast("Playlist dibuat"); dialog = "" } }) { Text(stringResource(R.string.ui_create)) } },
                dismissButton = { TextButton({ dialog = "" }) { Text(stringResource(R.string.ui_cancel)) } },
            )
            "edit" -> AlertDialog(
                onDismissRequest = { dialog = "" },
                containerColor = Color(0xE61C1C1E), shape = androidx.compose.foundation.shape.RoundedCornerShape(28.dp),
                titleContentColor = Color.White, textContentColor = Color.White.copy(.85f),
                title = { Text(stringResource(R.string.ui_edit_profile)) },
                text = { OutlinedTextField(text, { text = it }, singleLine = true, label = { Text(stringResource(R.string.ui_name)) }) },
                confirmButton = { TextButton({ if (text.isNotBlank()) { name = text.trim(); prefs.edit().putString("name", name).apply(); dialog = "" } }) { Text(stringResource(R.string.ui_save)) } },
                dismissButton = { TextButton({ dialog = "" }) { Text(stringResource(R.string.ui_cancel)) } },
            )
            "premium" -> AlertDialog(
                onDismissRequest = { dialog = "" },
                containerColor = Color(0xE61C1C1E), shape = androidx.compose.foundation.shape.RoundedCornerShape(28.dp),
                titleContentColor = Color.White, textContentColor = Color.White.copy(.85f),
                title = { Text("Premium") },
                text = { Text(stringResource(R.string.ui_berst_is_free_and_ad_free_so_there_is_no)) },
                confirmButton = { TextButton({ dialog = "" }) { Text("OK") } },
            )
        }
    }
}

/** Titik masuk dari MainActivity: ambil PlayerConnection & database Metrolist, lalu tampilkan UI RaqMusic. */
@Composable
fun RaqAppHost() {
    val pc = com.metrolist.music.LocalPlayerConnection.current
    val db = com.metrolist.music.LocalDatabase.current
    val scope = rememberCoroutineScope()
    val appCtx = androidx.compose.ui.platform.LocalContext.current
    // Service kecil yang mematikan app total saat disapu dari recents.
    LaunchedEffect(Unit) { runCatching { appCtx.startService(Intent(appCtx, TaskCleanupService::class.java)) } }
    // Layar loading tampil minimal ~1,6 detik supaya animasinya sempat terlihat.
    var splashDone by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { kotlinx.coroutines.delay(1600); splashDone = true }
    if (pc == null) {
        BerstLoading()
        return
    }
    val bridge = remember(pc) { MetrolistBridge(pc, db, scope) }
    if (splashDone) AppRoot(bridge) else BerstLoading()
}

/** Mini player mengamati progres sendiri, jadi bagian app lain tidak ikut digambar ulang tiap detik. */
@Composable
private fun MiniHost(bridge: MusicBridge, onOpen: () -> Unit, onQueue: () -> Unit) {
    val st by bridge.player.collectAsState()
    MiniPlayer(st, bridge::togglePlay, onOpen, onNext = bridge::next, onQueue = onQueue)
}
