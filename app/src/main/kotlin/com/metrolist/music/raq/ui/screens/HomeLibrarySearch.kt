package com.metrolist.music.raq.ui.screens

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.ui.draw.rotate
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import kotlinx.coroutines.launch
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.res.stringResource
import com.metrolist.music.R
import com.metrolist.music.raq.ui.*
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import com.metrolist.music.raq.ui.components.*
import com.metrolist.music.raq.ui.theme.*

@Composable
fun SearchBar(value: String, onChange: (String) -> Unit, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, onMic: (() -> Unit)? = null) {
    val shape = RoundedCornerShape(28.dp)
    Box(
        modifier.fillMaxWidth().padding(horizontal = 20.dp).height(56.dp).liquidGlass(shape)
            .then(if (onClick != null) Modifier.press { onClick() } else Modifier),
    ) {
        Row(Modifier.padding(horizontal = 8.dp).fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(40.dp).clip(CircleShape).background(Color.White.copy(.10f)), contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.Search, null, tint = Color.White)
            }
            Spacer(Modifier.width(12.dp))
            Box(Modifier.weight(1f)) {
                if (value.isEmpty()) Text(stringResource(R.string.ui_search_songs_artists), color = Color.White.copy(.55f), fontSize = 16.sp)
                BasicTextField(
                    value, onChange, enabled = onClick == null, singleLine = true,
                    textStyle = TextStyle(color = Color.White, fontSize = 16.sp),
                    cursorBrush = SolidColor(Color.White),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Box(
                Modifier.size(40.dp).clip(CircleShape).background(Color.White.copy(.10f))
                    .then(if (onMic != null) Modifier.press { onMic() } else Modifier),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Filled.Mic, null, tint = Color.White) }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// HOME: header glass, quick access, hero, Top Artists, Top Songs, mood, riwayat, rak YouTube Music.
// ---------------------------------------------------------------------------------------------

private val GlassTop = Color.White.copy(.16f)
private val GlassBottom = Color.White.copy(.07f)
private val GlassEdgeTop = Color.White.copy(.38f)
private val GlassEdgeBottom = Color.White.copy(.08f)

private data class ArtistUi(val name: String, val cover: String?, val tracks: List<Track>)
private data class MoodUi(val label: String, val icon: androidx.compose.ui.graphics.vector.ImageVector, val query: String, val c1: Color, val c2: Color)

private val Moods = listOf(
    MoodUi("Chill", Icons.Filled.Spa, "lagu santai chill populer", Color(0xFF2DE2C0), Color(0xFF0B6E7A)),
    MoodUi("Workout", Icons.Filled.FitnessCenter, "best workout songs 2026", Color(0xFFFA2D48), Color(0xFF8A1030)),
    MoodUi("Party", Icons.Filled.Celebration, "party songs hits 2026", Color(0xFFFF8A3D), Color(0xFFC21E56)),
    MoodUi("Focus", Icons.Filled.Headphones, "lagu enak buat fokus kerja", Color(0xFF4C6FFF), Color(0xFF1B2A7A)),
    MoodUi("Hits", Icons.Filled.LocalFireDepartment, "lagu hits terbaru 2026", Color(0xFFFFC53D), Color(0xFFE0601C)),
    MoodUi("Sleep", Icons.Filled.Bedtime, "lagu pengantar tidur tenang", Color(0xFF7C3AED), Color(0xFF2B1260)),
    MoodUi("Late Night", Icons.Filled.Nightlife, "lagu galau malam hari", Color(0xFF4A4A78), Color(0xFF12121F)),
)

/** Buang hasil yang bukan lagu: lebih dari 10 menit, mix berjam-jam, kompilasi, musik latar. Hasilnya antrean lagu pendek yang bisa di-next. */
private val NotSong = Regex("(?i)(\\d+\\s*(hour|hours|jam)|\\bmix\\b|compilation|playlist|background|no copyright|royalty|full album|non[- ]?stop)")
private const val MAX_SONG_SEC = 600 // lebih dari 10 menit dianggap bukan lagu (mix / live panjang)
private fun onlySongs(r: List<Track>): List<Track> {
    val short = r.filter { (it.durationSec ?: 0) <= MAX_SONG_SEC }
    val clean = short.filterNot { NotSong.containsMatchIn(it.title) }
    return if (clean.size >= 3) clean else short
}

/** Artis teratas: dihitung dari riwayat putar (bobot 3x) + isi rak Home, tanpa panggilan jaringan tambahan. */
private fun buildTopArtists(recent: List<Track>, shelves: List<Shelf>): List<ArtistUi> {
    fun main(t: Track) = t.artist.split(",", "&").firstOrNull()?.trim().orEmpty()
    val shelfTracks = shelves.flatMap { it.tracks }
    val recentCount = recent.groupingBy { main(it) }.eachCount()
    return (recent + shelfTracks)
        .filter { main(it).isNotBlank() }
        .groupBy { main(it) }
        .map { (name, ts) -> ArtistUi(name, ts.firstNotNullOfOrNull { it.coverUrl }, ts.distinctBy { it.id }) }
        .sortedByDescending { (recentCount[it.name] ?: 0) * 3 + it.tracks.size }
        .take(12)
}

private fun greeting(): String {
    val h = java.time.LocalTime.now().hour
    return when {
        h < 5 -> "Good Night,"
        h < 12 -> "Good Morning,"
        h < 15 -> "Good Afternoon,"
        h < 19 -> "Good Evening,"
        else -> "Good Night,"
    }
}

@Composable
private fun TrackRow(rank: Int?, t: Track, playing: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().press(0.98f) { onClick() }.padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (rank != null) {
            Text(
                "$rank", color = if (rank <= 3) Accent else Color.White.copy(.55f),
                fontSize = 18.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.width(28.dp),
            )
        }
        Cover(t.coverUrl, 52.dp, 12.dp)
        Column(Modifier.padding(horizontal = 14.dp).weight(1f)) {
            Text(t.title, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(t.artist, color = Color.White.copy(.65f), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (playing) Icon(Icons.Filled.GraphicEq, null, tint = Violet, modifier = Modifier.padding(end = 10.dp))
        Icon(Icons.Filled.PlayArrow, null, tint = Color.White.copy(.7f))
    }
}

@Composable
private fun QuickTile(p: PlaylistItem, modifier: Modifier, onClick: () -> Unit) {
    Glass(modifier.height(62.dp), radius = 18.dp, onClick = onClick) {
        Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(62.dp).background(
                    if (p.id == "LIKED") Brush.linearGradient(listOf(Accent, Color(0xFF7C3AED)))
                    else Brush.linearGradient(listOf(Color(0xFF3A3A3C), Color(0xFF1C1C1E)))
                ),
                contentAlignment = Alignment.Center,
            ) {
                if (p.coverUrl != null && p.id != "LIKED") Cover(p.coverUrl, 62.dp, 0.dp)
                else Icon(if (p.id == "LIKED") Icons.Filled.Favorite else Icons.Filled.QueueMusic, null, tint = Color.White)
            }
            Text(
                p.name, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                maxLines = 2, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 12.dp).weight(1f),
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HomeScreen(
    bridge: MusicBridge,
    onSearch: () -> Unit,
    onPlayList: (List<Track>, Int) -> Unit,
    onOpenPlaylist: (PlaylistItem) -> Unit,
    onPlayMix: () -> Unit,
) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val profile = com.metrolist.music.raq.perf.LocalEffectProfile.current
    val scope = rememberCoroutineScope()
    val made by bridge.madeForYou.collectAsState()
    val recent by bridge.recentlyPlayed.collectAsState()
    val shelves by bridge.homeShelves.collectAsState()
    val trending by bridge.trending.collectAsState()
    // Hanya id lagu yang diamati, supaya Home tidak ikut digambar ulang tiap detik saat lagu berjalan.
    val currentId by remember(bridge) { bridge.player.map { it.track?.id }.distinctUntilChanged() }.collectAsState(initial = null)
    val pager = rememberPagerState { 3 }
    val greet = remember { greeting() }
    val topArtists = remember(recent, shelves) { buildTopArtists(recent, shelves) }
    val topSongs = remember(trending, shelves) { (trending + shelves.flatMap { it.tracks }).distinctBy { it.id }.take(10) }
    var showAllTop by remember { mutableStateOf(false) }
    val layoutVersion = com.metrolist.music.raq.HomeLayoutStore.version.value
    val homeLayout = remember(layoutVersion) { com.metrolist.music.raq.HomeLayoutStore.load(ctx) }
    var showSleep by remember { mutableStateOf(false) }
    var loadingMood by remember { mutableStateOf<String?>(null) }
    val glassBrush = remember { Brush.verticalGradient(listOf(GlassTop, GlassBottom)) }
    val edgeBrush = remember { Brush.linearGradient(listOf(Color.White.copy(.70f), Color.White.copy(.10f), Color.White.copy(.04f), Color.White.copy(.38f))) }

    if (showSleep) com.metrolist.music.raq.SleepTimerDialog(bridge) { showSleep = false }
    Box(Modifier.fillMaxSize()) {
        // Cahaya lembut di belakang (hanya di HP yang kuat) supaya kaca terlihat "hidup".
        if (profile.level != com.metrolist.music.raq.perf.EffectLevel.LOW) {
            // Aurora dinamis: warna mengikuti cover lagu yang sedang diputar, bergerak pelan di HP kelas High.
            val homeCover by remember(bridge) { bridge.player.map { it.track?.coverUrl }.distinctUntilChanged() }.collectAsState(initial = null)
            val homeColors = com.metrolist.music.raq.ui.components.rememberCoverColors(homeCover, profile, Accent)
            val aurora by androidx.compose.animation.animateColorAsState(
                androidx.compose.ui.graphics.lerp(Accent, homeColors.base, if (homeCover == null) 0f else .75f), tween(900), label = "homeAurora",
            )
            val drift = if (profile.luxe) androidx.compose.animation.core.rememberInfiniteTransition(label = "auroraDrift").animateFloat(
                0f, 1f,
                androidx.compose.animation.core.infiniteRepeatable(tween(14000, easing = androidx.compose.animation.core.LinearEasing), androidx.compose.animation.core.RepeatMode.Reverse),
                label = "d",
            ) else null
            Box(
                Modifier.fillMaxWidth().height(520.dp).drawBehind {
                    val d = drift?.value ?: 0.5f
                    drawRect(Brush.radialGradient(listOf(aurora.copy(.26f), Color.Transparent), center = Offset(size.width * (0.75f + 0.2f * d), size.height * 0.02f), radius = size.width * 0.95f))
                    drawRect(Brush.radialGradient(listOf(Color(0xFF7C3AED).copy(.14f), Color.Transparent), center = Offset(size.width * (0.1f + 0.15f * (1f - d)), size.height * 0.5f), radius = size.width * 0.8f))
                    if (drift != null) drawRect(Brush.radialGradient(listOf(Color(0xFF22D3EE).copy(.10f), Color.Transparent), center = Offset(size.width * (0.2f + 0.6f * d), size.height * 0.85f), radius = size.width * 0.7f))
                }
            )
        }
        LazyColumn(Modifier.fillMaxSize().statusBarsPadding(), contentPadding = PaddingValues(bottom = 220.dp)) {
            item(key = "header") {
                Row(Modifier.padding(start = 22.dp, end = 20.dp, top = 18.dp, bottom = 18.dp), verticalAlignment = Alignment.Top) {
                    Column(Modifier.weight(1f)) {
                        Text(greet, color = Color.White.copy(.85f), fontSize = 22.sp)
                        Text("Raq \uD83D\uDC4B", color = Color.White, fontSize = 36.sp, fontWeight = FontWeight.Bold)
                    }
                    Glass(Modifier.size(48.dp), radius = 24.dp, onClick = {
                        bridge.refreshHome()
                        android.widget.Toast.makeText(ctx, "Memuat ulang lagu...", android.widget.Toast.LENGTH_SHORT).show()
                    }) {
                        Icon(Icons.Filled.Refresh, null, tint = Color.White, modifier = Modifier.align(Alignment.Center).size(24.dp))
                    }
                    Spacer(Modifier.width(10.dp))
                    Glass(Modifier.size(48.dp), radius = 24.dp, onClick = { showSleep = true }) {
                        Icon(Icons.Filled.Bedtime, null, tint = Color.White, modifier = Modifier.align(Alignment.Center).size(24.dp))
                        if (com.metrolist.music.raq.SleepTimer.endAtMs > 0L) Box(Modifier.align(Alignment.TopEnd).padding(11.dp).size(9.dp).clip(CircleShape).background(Mint))
                    }
                }
                SearchBar("", {}, onClick = onSearch)
                Spacer(Modifier.height(20.dp))
            }
            val sections = homeLayout.visible()
            if (sections.isEmpty()) item(key = "empty_layout") {
                Text(stringResource(R.string.home_layout_empty), color = Color.White.copy(.6f), fontSize = 14.sp, modifier = Modifier.padding(horizontal = 24.dp, vertical = 16.dp))
            }
            sections.forEach { section ->
                when (section) {
                    com.metrolist.music.raq.HomeSection.Quick -> {
                    // Akses cepat 2 kolom ala Spotify.
                    if (made.isNotEmpty()) item(key = "quick") {
                        Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            made.take(6).chunked(2).forEach { pair ->
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    pair.forEach { p -> QuickTile(p, Modifier.weight(1f)) { onOpenPlaylist(p) } }
                                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                        Spacer(Modifier.height(20.dp))
                    }
                    }
                    com.metrolist.music.raq.HomeSection.Hero -> {
                    item(key = "hero") {
                        HorizontalPager(pager, contentPadding = PaddingValues(horizontal = 20.dp), pageSpacing = 12.dp) { i ->
                            val p = made.getOrNull(i)
                            val bg = p?.coverUrl ?: recent.getOrNull(i)?.coverUrl
                            val shape = RoundedCornerShape(28.dp)
                            Box(
                                Modifier.fillMaxWidth().height(204.dp).clip(shape)
                                    .background(Brush.linearGradient(listOf(Color(0xFF3A2A5E), Color(0xFF1C1C1E))))
                                    .border(0.8.dp, edgeBrush, shape)
                                    .press { if (p != null) onOpenPlaylist(p) else onPlayMix() },
                            ) {
                                if (bg != null) {
                                    com.metrolist.music.raq.ui.components.CoverImage(bg, profile, Modifier.fillMaxSize(), null, false)
                                    Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(listOf(Color.Black.copy(.78f), Color.Black.copy(.15f)))))
                                }
                                Column(Modifier.align(Alignment.CenterStart).padding(24.dp)) {
                                    Glass(radius = 50.dp) {
                                        Text(if (p != null) "MADE FOR YOU" else "MIX", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp))
                                    }
                                    Spacer(Modifier.height(10.dp))
                                    Text(p?.name ?: "Chill Vibes", color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(if (p != null) "${p.count} songs" else "Relax \u00B7 Unwind \u00B7 Breathe", color = Color.White.copy(.8f), fontSize = 15.sp)
                                    Spacer(Modifier.height(14.dp))
                                    Box(Modifier.size(54.dp).clip(CircleShape).background(Color.White).press { onPlayMix() }, contentAlignment = Alignment.Center) {
                                        Icon(Icons.Filled.PlayArrow, null, tint = Color.Black, modifier = Modifier.size(30.dp))
                                    }
                                }
                            }
                        }
                        Row(Modifier.fillMaxWidth().padding(10.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                            repeat(3) {
                                val on = pager.currentPage == it
                                Box(
                                    Modifier.padding(3.dp).size(width = if (on) 20.dp else 7.dp, height = 7.dp).clip(CircleShape)
                                        .background(if (on) Color.White else Color.White.copy(.3f))
                                )
                            }
                        }
                    }
                    }
                    com.metrolist.music.raq.HomeSection.TopArtists -> {
                    // TOP ARTISTS
                    if (topArtists.isNotEmpty()) item(key = "top_artists") {
                        SectionHeader("Top Artists")
                        LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            items(topArtists, key = { it.name }) { a ->
                                Column(Modifier.width(92.dp).press { onPlayList(a.tracks, 0) }, horizontalAlignment = Alignment.CenterHorizontally) {
                                    Box(Modifier.size(92.dp).border(1.dp, Color.White.copy(.18f), CircleShape).padding(3.dp)) { Cover(a.cover, 86.dp, 43.dp) }
                                    Spacer(Modifier.height(8.dp))
                                    Text(a.name, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(stringResource(R.string.ui_artist), color = Color.White.copy(.5f), fontSize = 11.sp, maxLines = 1)
                                }
                            }
                        }
                        Spacer(Modifier.height(24.dp))
                    }
                    }
                    com.metrolist.music.raq.HomeSection.TopSongs -> {
                    // TOP SONGS
                    if (topSongs.isNotEmpty()) item(key = "top_songs") {
                        SectionHeader("Top Songs")
                        Glass(Modifier.padding(horizontal = 20.dp).fillMaxWidth(), radius = 22.dp) {
                            Column(Modifier.padding(vertical = 6.dp)) {
                                topSongs.take(if (showAllTop) 10 else 5).forEachIndexed { i, t ->
                                    TrackRow(i + 1, t, currentId == t.id) { onPlayList(topSongs, i) }
                                }
                                if (topSongs.size > 5) Text(
                                    if (showAllTop) "Show less" else "Show more", color = Color.White.copy(.7f), fontSize = 13.sp, fontWeight = FontWeight.Medium,
                                    modifier = Modifier.fillMaxWidth().press(0.98f) { showAllTop = !showAllTop }.padding(vertical = 12.dp),
                                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                )
                            }
                        }
                        Spacer(Modifier.height(20.dp))
                    }
                    }
                    com.metrolist.music.raq.HomeSection.Moods -> {
                    // BROWSE BY MOOD: sekali ketuk langsung memutar.
                    item(key = "moods") {
                        SectionHeader("Browse by Mood")
                        LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            items(Moods, key = { it.label }) { m ->
                                Box(
                                    Modifier.size(width = 136.dp, height = 80.dp).clip(RoundedCornerShape(18.dp))
                                        .background(Brush.linearGradient(listOf(m.c1, m.c2)))
                                        .press {
                                            if (loadingMood == null) {
                                                loadingMood = m.label
                                                scope.launch {
                                                    val r = runCatching { bridge.search(m.query) }.getOrDefault(emptyList())
                                                    loadingMood = null
                                                    val songs = onlySongs(r).take(30)
                                                    if (songs.isNotEmpty()) onPlayList(songs, 0)
                                                    else android.widget.Toast.makeText(ctx, "Gagal memuat ${m.label}", android.widget.Toast.LENGTH_SHORT).show()
                                                }
                                            }
                                        },
                                ) {
                                    Icon(m.icon, null, tint = Color.White.copy(.28f), modifier = Modifier.align(Alignment.BottomEnd).padding(8.dp).size(44.dp))
                                    Text(m.label, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.align(Alignment.TopStart).padding(14.dp))
                                    if (loadingMood == m.label) CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.align(Alignment.BottomStart).padding(14.dp).size(18.dp))
                                }
                            }
                        }
                        Spacer(Modifier.height(24.dp))
                    }
                    }
                    com.metrolist.music.raq.HomeSection.Recent -> {
                    // RECENTLY PLAYED
                    item(key = "recent") {
                        SectionHeader("Recently Played")
                        Glass(Modifier.padding(horizontal = 20.dp).fillMaxWidth(), radius = 22.dp) {
                            Column(Modifier.padding(vertical = 6.dp)) {
                                recent.take(5).forEachIndexed { i, t -> TrackRow(null, t, currentId == t.id) { onPlayList(recent, i) } }
                                if (recent.isEmpty()) Text(stringResource(R.string.ui_no_history_yet_like_or_play_a_song_first), color = Color.White.copy(.6f), modifier = Modifier.padding(16.dp), fontSize = 13.sp)
                            }
                        }
                        Spacer(Modifier.height(20.dp))
                    }
                    }
                    com.metrolist.music.raq.HomeSection.Playlists -> {
                    // PLAYLIST LAIN
                    if (made.size > 6) item(key = "playlists") {
                        SectionHeader("Your Playlists")
                        LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            items(made.drop(6), key = { it.id }) { p ->
                                Glass(Modifier.size(width = 130.dp, height = 140.dp), radius = 22.dp, onClick = { onOpenPlaylist(p) }) {
                                    Box(Modifier.align(Alignment.TopStart).padding(12.dp).size(38.dp).clip(RoundedCornerShape(12.dp)).background(Accent.copy(.25f)), contentAlignment = Alignment.Center) {
                                        Icon(Icons.Filled.QueueMusic, null, tint = Accent)
                                    }
                                    Column(Modifier.align(Alignment.BottomStart).padding(12.dp)) {
                                        Text(p.name, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text("${p.count} songs", color = Color.White.copy(.65f), fontSize = 12.sp)
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(20.dp))
                    }
                    }
                    com.metrolist.music.raq.HomeSection.Shelves -> {
                    // Rak-rak lagu dari YouTube Music (Quick picks, dll.) supaya Home panjang dan bisa di-scroll seperti Spotify.
                    itemsIndexed(shelves, key = { i, s -> "${i}_${s.title}" }) { _, shelf ->
                        SectionHeader(shelf.title)
                        LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            itemsIndexed(shelf.tracks.take(20), key = { i, t -> "${i}_${t.id}" }) { i, t ->
                                Column(Modifier.width(140.dp).press { onPlayList(shelf.tracks, i) }) {
                                    Box {
                                        Cover(t.coverUrl, 140.dp, 16.dp)
                                        Box(Modifier.matchParentSize().border(0.8.dp, edgeBrush, RoundedCornerShape(16.dp)))
                                        Glass(Modifier.align(Alignment.BottomEnd).padding(8.dp).size(32.dp), radius = 16.dp) {
                                            Icon(Icons.Filled.PlayArrow, null, tint = Color.White, modifier = Modifier.align(Alignment.Center).size(20.dp))
                                        }
                                    }
                                    Spacer(Modifier.height(8.dp))
                                    Text(t.title, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(t.artist, color = Color.White.copy(.6f), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                        Spacer(Modifier.height(16.dp))
                    }
                    if (shelves.isEmpty()) item(key = "loading") {
                        Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(color = Color.White.copy(.7f), strokeWidth = 2.dp)
                        }
                    }
                    }
                }
            }
        }
    }
}

@Composable
fun LibraryScreen(bridge: MusicBridge, onOpenPlaylist: (PlaylistItem) -> Unit, onCreate: () -> Unit, onSearch: () -> Unit, onPlayList: (List<Track>, Int) -> Unit, onImport: () -> Unit = {}) {
    val lib by bridge.library.collectAsState()
    val recent by bridge.recentlyPlayed.collectAsState()
    val profile = com.metrolist.music.raq.perf.LocalEffectProfile.current
    var tab by remember { mutableStateOf("Playlists") }
    val artists = remember(recent) { recent.map { it.artist }.filter { it.isNotBlank() }.distinct() }
    val avatarBrush = remember { Brush.linearGradient(listOf(Accent, Color(0xFF3B1E8F))) }
    Box(Modifier.fillMaxSize()) {
        if (profile.level != com.metrolist.music.raq.perf.EffectLevel.LOW) {
            Box(
                Modifier.fillMaxWidth().height(380.dp).drawBehind {
                    drawRect(Brush.radialGradient(listOf(Accent.copy(.20f), Color.Transparent), center = Offset(size.width * 0.1f, 0f), radius = size.width))
                    drawRect(Brush.radialGradient(listOf(Color(0xFF7C3AED).copy(.14f), Color.Transparent), center = Offset(size.width, size.height * 0.4f), radius = size.width * 0.8f))
                },
            )
        }
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            Row(Modifier.padding(start = 22.dp, end = 20.dp, top = 18.dp, bottom = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.ui_your_library), color = Color.White, fontSize = 32.sp, fontWeight = FontWeight.Bold)
                    Text(stringResource(R.string.lib_summary, lib.size, recent.size), color = Color.White.copy(.6f), fontSize = 14.sp)
                }
                Glass(Modifier.size(44.dp), radius = 22.dp, onClick = onSearch) {
                    Icon(Icons.Filled.Search, null, tint = Color.White, modifier = Modifier.align(Alignment.Center).size(22.dp))
                }
                Spacer(Modifier.width(10.dp))
                Glass(Modifier.size(44.dp), radius = 22.dp, onClick = onCreate) {
                    Icon(Icons.Filled.Add, null, tint = Color.White, modifier = Modifier.align(Alignment.Center).size(24.dp))
                }
            }
            Row(Modifier.padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    "Playlists" to R.string.lib_tab_playlists, "Artists" to R.string.lib_tab_artists,
                    "Albums" to R.string.lib_tab_albums, "Songs" to R.string.lib_tab_songs,
                ).forEach { (k, r) -> Chip(stringResource(r), tab == k) { tab = k } }
            }
            LazyColumn(contentPadding = PaddingValues(start = 20.dp, top = 18.dp, end = 20.dp, bottom = 170.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (tab == "Playlists") item {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Glass(Modifier.weight(1f), radius = 22.dp, onClick = onCreate) {
                            Column(Modifier.padding(16.dp)) {
                                Box(Modifier.size(40.dp).clip(CircleShape).background(avatarBrush), contentAlignment = Alignment.Center) { Icon(Icons.Filled.Add, null, tint = Color.White) }
                                Spacer(Modifier.height(12.dp))
                                Text(stringResource(R.string.ui_create_playlist), color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                            }
                        }
                        Glass(Modifier.weight(1f), radius = 22.dp, onClick = onImport) {
                            Column(Modifier.padding(16.dp)) {
                                Box(Modifier.size(40.dp).clip(CircleShape).background(Mint.copy(.22f)), contentAlignment = Alignment.Center) { Icon(Icons.Filled.CloudDownload, null, tint = Mint) }
                                Spacer(Modifier.height(12.dp))
                                Text(stringResource(R.string.ui_import_playlist), color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                            }
                        }
                    }
                }
                if (tab == "Playlists") items(lib) { p ->
                    Glass(Modifier.fillMaxWidth(), radius = 20.dp, onClick = { onOpenPlaylist(p) }) {
                        Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (p.id == "LIKED") Box(Modifier.size(56.dp).clip(RoundedCornerShape(14.dp)).background(avatarBrush), contentAlignment = Alignment.Center) { Icon(Icons.Filled.Favorite, null, tint = Color.White) }
                            else Cover(p.coverUrl, 56.dp, 14.dp)
                            Column(Modifier.padding(horizontal = 14.dp).weight(1f)) {
                                Text(p.name, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, maxLines = 1)
                                Text(stringResource(R.string.lib_songs_count, p.count), color = Color.White.copy(.6f), fontSize = 13.sp)
                            }
                            Icon(Icons.Filled.ChevronRight, null, tint = Color.White.copy(.5f))
                        }
                    }
                }
                if (tab == "Songs") itemsIndexed(recent) { i, t ->
                    Glass(Modifier.fillMaxWidth(), radius = 20.dp, onClick = { onPlayList(recent, i) }) {
                        Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Cover(t.coverUrl, 52.dp, 12.dp)
                            Column(Modifier.padding(horizontal = 14.dp).weight(1f)) {
                                Text(t.title, color = Color.White, fontWeight = FontWeight.Medium, maxLines = 1)
                                Text(t.artist, color = Color.White.copy(.6f), fontSize = 13.sp, maxLines = 1)
                            }
                        }
                    }
                }
                if (tab == "Artists") items(artists) { a ->
                    Glass(Modifier.fillMaxWidth(), radius = 20.dp, onClick = onSearch) {
                        Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(48.dp).clip(CircleShape).background(avatarBrush), contentAlignment = Alignment.Center) {
                                Text(a.take(1).uppercase(), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                            }
                            Text(a, color = Color.White, fontWeight = FontWeight.Medium, maxLines = 1, modifier = Modifier.padding(start = 14.dp).weight(1f))
                            Icon(Icons.Filled.ChevronRight, null, tint = Color.White.copy(.5f))
                        }
                    }
                }
                if (tab == "Albums") item {
                    Column(Modifier.fillMaxWidth().padding(top = 48.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Filled.Album, null, tint = Color.White.copy(.35f), modifier = Modifier.size(56.dp))
                        Spacer(Modifier.height(10.dp))
                        Text(stringResource(R.string.ui_no_albums_in_this_section_yet), color = Color.White.copy(.6f))
                    }
                }
            }
        }
    }
}

private data class Cat(val name: String, val icon: androidx.compose.ui.graphics.vector.ImageVector, val c1: Color, val c2: Color)

private val Cats = listOf(
    Cat("Pop", Icons.Filled.LocalFireDepartment, Color(0xFFEC3B73), Color(0xFFBE1E52)),
    Cat("Hip-Hop", Icons.Filled.Headphones, Color(0xFF6A2FF0), Color(0xFF4A1FB8)),
    Cat("Rock", Icons.Filled.Bolt, Color(0xFF3F5BEA), Color(0xFF2A38B5)),
    Cat("R&B", Icons.Filled.Favorite, Color(0xFFD62A8C), Color(0xFF8E1760)),
    Cat("EDM", Icons.Filled.GraphicEq, Color(0xFF1F8FE8), Color(0xFF1A4FB0)),
    Cat("Indie", Icons.Filled.Album, Color(0xFF14B8A6), Color(0xFF0B6E73)),
    Cat("Dangdut", Icons.Filled.MusicNote, Color(0xFFE8602C), Color(0xFFB8400F)),
    Cat("K-Pop", Icons.Filled.Star, Color(0xFFB049F8), Color(0xFF7A22C2)),
    Cat("Jazz", Icons.Filled.Audiotrack, Color(0xFF8D6E3F), Color(0xFF5E4725)),
    Cat("Acoustic", Icons.Filled.Spa, Color(0xFF1E8A4C), Color(0xFF0F5A30)),
    Cat("Lo-fi", Icons.Filled.Headphones, Color(0xFF5B6B8A), Color(0xFF38455E)),
    Cat("Metal", Icons.Filled.Bolt, Color(0xFF555555), Color(0xFF2B2B2B)),
)

// ---------------------------------------------------------------------------------------------
// SEARCH: Apple Music + Liquid Glass (iOS 26). Kolom kaca kapsul, filter Semua/Lagu/Artis,
// "Hasil Teratas", baris artis bulat, daftar lagu dalam kartu kaca, kata yang cocok disorot.
// ---------------------------------------------------------------------------------------------

private val IosGray = Color(0xFF8E8E93)
private val IosHairline = Color.White.copy(alpha = 0.12f)
private val GlassPill = RoundedCornerShape(50)
private val GlassCard = RoundedCornerShape(26.dp)

private enum class SearchFilter(val label: String) { All("Semua"), Songs("Lagu"), Artists("Artis") }

/** Kolom pencarian kaca: kapsul, ikon kaca pembesar, mic / tombol hapus, dan "Batal" (kaca) saat fokus. */
@Composable
private fun GlassSearchField(
    value: String,
    onChange: (String) -> Unit,
    focused: Boolean,
    focusRequester: FocusRequester,
    onFocusChange: (Boolean) -> Unit,
    onMic: () -> Unit,
    onSubmit: () -> Unit,
    onCancel: () -> Unit,
) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier.weight(1f).height(50.dp)
                .press(1f, false) { focusRequester.requestFocus() }
                .liquidGlass(GlassPill, tint = if (focused) Accent.copy(.10f) else Color.Transparent)
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Filled.Search, null, tint = if (focused) Color.White else IosGray, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(10.dp))
            Box(Modifier.weight(1f)) {
                if (value.isEmpty()) Text(stringResource(R.string.ui_artists_songs_and_more), color = IosGray, fontSize = 17.sp, maxLines = 1)
                BasicTextField(
                    value, onChange, singleLine = true,
                    textStyle = TextStyle(color = Color.White, fontSize = 17.sp),
                    cursorBrush = SolidColor(Accent),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { onSubmit() }),
                    modifier = Modifier.fillMaxWidth().focusRequester(focusRequester).onFocusChanged { onFocusChange(it.isFocused) },
                )
            }
            if (value.isEmpty()) {
                Icon(Icons.Filled.Mic, null, tint = IosGray, modifier = Modifier.size(22.dp).press(1f, false) { onMic() })
            } else {
                Icon(Icons.Filled.Cancel, null, tint = IosGray, modifier = Modifier.size(22.dp).press(1f, false) { onChange("") })
            }
        }
        AnimatedVisibility(
            visible = focused || value.isNotEmpty(),
            enter = expandHorizontally() + fadeIn(),
            exit = shrinkHorizontally() + fadeOut(),
        ) {
            Box(Modifier.padding(start = 10.dp).height(50.dp).press(0.95f, false) { onCancel() }.liquidGlass(GlassPill).padding(horizontal = 18.dp), contentAlignment = Alignment.Center) {
                Text(stringResource(R.string.ui_cancel), color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Medium, maxLines = 1)
            }
        }
    }
}

@Composable
private fun IosSectionTitle(text: String, action: String? = null, onAction: () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 24.dp, bottom = 10.dp), verticalAlignment = Alignment.Bottom) {
        Text(text, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        if (action != null) Text(action, color = Accent, fontSize = 15.sp, modifier = Modifier.press(1f, false) { onAction() }.padding(4.dp))
    }
}

/** Sorot bagian judul yang cocok dengan kata kunci. */
private fun highlight(text: String, q: String): AnnotatedString = buildAnnotatedString {
    val key = q.trim()
    if (key.isEmpty()) { append(text); return@buildAnnotatedString }
    var i = 0
    while (i < text.length) {
        val f = text.indexOf(key, i, ignoreCase = true)
        if (f < 0) { append(text.substring(i)); break }
        append(text.substring(i, f))
        withStyle(SpanStyle(color = Accent, fontWeight = FontWeight.Bold)) { append(text.substring(f, f + key.length)) }
        i = f + key.length
    }
}

/** Baris lagu di dalam kartu kaca. Garis tipis menjorok dari kiri, kecuali baris terakhir. */
@Composable
private fun GlassSongRow(t: Track, q: String, divider: Boolean, onClick: () -> Unit, onMenu: () -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().press(1f) { onClick() }.padding(start = 14.dp, end = 6.dp, top = 9.dp, bottom = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Cover(t.coverUrl, 52.dp, 10.dp)
            Column(Modifier.padding(horizontal = 12.dp).weight(1f)) {
                Text(highlight(t.title, q), color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(t.artist, color = Color.White.copy(.6f), fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Icon(
                Icons.Filled.MoreHoriz, null, tint = Color.White.copy(.6f),
                modifier = Modifier.size(40.dp).clip(CircleShape).clickable { onMenu() }.padding(8.dp),
            )
        }
        if (divider) Box(Modifier.padding(start = 78.dp).fillMaxWidth().height(0.5.dp).background(IosHairline))
    }
}

/** Kartu besar "Hasil Teratas" dengan tombol putar. */
@Composable
private fun TopResultCard(t: Track, q: String, onPlay: () -> Unit) {
    Row(
        Modifier.padding(horizontal = 16.dp).fillMaxWidth().press(0.98f) { onPlay() }.liquidGlass(GlassCard).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Cover(t.coverUrl, 92.dp, 16.dp)
        Column(Modifier.padding(horizontal = 14.dp).weight(1f)) {
            Text(stringResource(R.string.ui_top_result), color = Accent, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
            Text(highlight(t.title, q), color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
            Text(t.artist, color = Color.White.copy(.65f), fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        CircleBtn(Icons.Filled.PlayArrow, 50.dp) { onPlay() }
    }
}

@Composable
private fun ArtistBubble(a: ArtistUi, onClick: () -> Unit) {
    Column(Modifier.width(88.dp).press(0.95f) { onClick() }, horizontalAlignment = Alignment.CenterHorizontally) {
        Cover(a.cover, 84.dp, 42.dp)
        Text(a.name, color = Color.White, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 6.dp))
    }
}

/** Artis utama dari hasil pencarian, urut menurut jumlah lagu yang muncul. */
private fun artistsFrom(results: List<Track>): List<ArtistUi> =
    results.groupBy { it.artist.split(",", "&").firstOrNull()?.trim().orEmpty() }
        .filterKeys { it.isNotEmpty() }
        .map { (name, ts) -> ArtistUi(name, ts.firstOrNull { it.coverUrl != null }?.coverUrl, ts) }
        .sortedByDescending { it.tracks.size }

/** Kerangka berdenyut dalam kartu kaca saat hasil sedang dimuat. */
@Composable
private fun SkeletonRows() {
    val a by rememberInfiniteTransition(label = "skeleton").animateFloat(
        0.06f, 0.18f, infiniteRepeatable(tween(800), RepeatMode.Reverse), label = "skeletonAlpha",
    )
    Column(Modifier.padding(horizontal = 16.dp).fillMaxWidth().liquidGlass(GlassCard).padding(vertical = 6.dp)) {
        repeat(6) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(52.dp).clip(RoundedCornerShape(10.dp)).background(Color.White.copy(a)))
                Column(Modifier.padding(start = 12.dp)) {
                    Box(Modifier.width(160.dp).height(14.dp).clip(RoundedCornerShape(7.dp)).background(Color.White.copy(a)))
                    Spacer(Modifier.height(8.dp))
                    Box(Modifier.width(96.dp).height(11.dp).clip(RoundedCornerShape(6.dp)).background(Color.White.copy(a)))
                }
            }
        }
    }
}

/** Kartu kategori: gradien berwarna dilapisi kaca (kilau + tepi terang), judul tebal kiri-bawah. */
@Composable
private fun GlassCategoryCard(cat: Cat, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(22.dp)
    Box(
        modifier.height(104.dp).press(0.97f) { onClick() }
            .background(Brush.linearGradient(listOf(cat.c1, cat.c2)), shape)
            .liquidGlass(shape, tint = cat.c1.copy(.18f)),
    ) {
        Icon(
            cat.icon, null, tint = Color.White.copy(.30f),
            modifier = Modifier.align(Alignment.TopEnd).offset(x = 10.dp, y = (-6).dp).size(72.dp).rotate(14f),
        )
        Text(cat.name, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold, modifier = Modifier.align(Alignment.BottomStart).padding(14.dp))
    }
}

@Composable
fun SearchScreen(bridge: MusicBridge, onPlayList: (List<Track>, Int) -> Unit) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val focusManager = LocalFocusManager.current
    val focusRequester = remember { FocusRequester() }
    val listState = rememberLazyListState()
    val trending by bridge.trending.collectAsState()
    var q by remember { mutableStateOf("") }
    var focused by remember { mutableStateOf(false) }
    var filter by remember { mutableStateOf(SearchFilter.All) }
    var results by remember { mutableStateOf<List<Track>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var menuIdx by remember { mutableStateOf<Int?>(null) }
    var recents by remember { mutableStateOf(com.metrolist.music.raq.RaqPrefs.recentSearches(ctx)) }
    val query = q.trim()
    val searching = query.length > 1
    LaunchedEffect(query) {
        if (searching) {
            loading = true
            kotlinx.coroutines.delay(300)
            results = runCatching { bridge.search(query) }.getOrDefault(emptyList())
            loading = false
        } else { results = emptyList(); loading = false }
    }
    // Keyboard tertutup saat daftar di-scroll, seperti di iPhone.
    LaunchedEffect(listState.isScrollInProgress) {
        if (listState.isScrollInProgress) focusManager.clearFocus()
    }
    val voice = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()) { r ->
        r.data?.getStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.let { q = it }
    }
    val list = (if (searching) results else trending).take(if (searching) 20 else 10)
    val artists = remember(results) { artistsFrom(results) }
    val saveRecent: () -> Unit = {
        if (searching) { com.metrolist.music.raq.RaqPrefs.addRecentSearch(ctx, query); recents = com.metrolist.music.raq.RaqPrefs.recentSearches(ctx) }
    }
    val playAt: (Int) -> Unit = { i -> saveRecent(); onPlayList(list, i) }
    // Hasil lama meredup saat hasil baru dimuat, jadi layar tidak berkedip.
    val listAlpha by animateFloatAsState(if (loading && list.isNotEmpty()) 0.45f else 1f, tween(200), label = "resultsAlpha")

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        AnimatedVisibility(visible = !focused && q.isEmpty()) {
            Text(stringResource(R.string.ui_search), color = Color.White, fontSize = 34.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 20.dp, top = 12.dp, bottom = 4.dp))
        }
        GlassSearchField(
            value = q, onChange = { q = it }, focused = focused, focusRequester = focusRequester,
            onFocusChange = { focused = it },
            onMic = {
                runCatching {
                    voice.launch(
                        android.content.Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                            .putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL, android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    )
                }.onFailure { android.widget.Toast.makeText(ctx, "Pencarian suara tidak tersedia", android.widget.Toast.LENGTH_SHORT).show() }
            },
            onSubmit = { saveRecent(); focusManager.clearFocus() },
            onCancel = { q = ""; filter = SearchFilter.All; focusManager.clearFocus() },
        )
        if (searching && list.isNotEmpty()) {
            Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SearchFilter.values().forEach { f -> Chip(f.label, filter == f) { filter = f } }
            }
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = listState, contentPadding = PaddingValues(bottom = 190.dp)) {
            if (searching) {
                if (list.isEmpty()) item {
                    if (loading) { Spacer(Modifier.height(8.dp)); SkeletonRows() }
                    else Column(Modifier.fillMaxWidth().padding(top = 72.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(Modifier.size(84.dp).liquidGlass(CircleShape), contentAlignment = Alignment.Center) {
                            Icon(Icons.Filled.SearchOff, null, tint = Color.White.copy(.8f), modifier = Modifier.size(40.dp))
                        }
                        Spacer(Modifier.height(16.dp))
                        Text(stringResource(R.string.ui_no_results), color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                        Text(
                            "Tidak ada yang cocok dengan \"$query\". Coba ejaan lain.", color = IosGray, fontSize = 15.sp,
                            textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = 32.dp, vertical = 6.dp),
                        )
                    }
                } else {
                    val showTop = filter == SearchFilter.All
                    val showArtists = (filter == SearchFilter.All && artists.size >= 2) || filter == SearchFilter.Artists
                    val showSongs = filter != SearchFilter.Artists
                    if (showTop) item { Spacer(Modifier.height(8.dp)); Box(Modifier.graphicsLayer { alpha = listAlpha }) { TopResultCard(list.first(), query) { playAt(0) } } }
                    if (showArtists && filter == SearchFilter.All) {
                        item { IosSectionTitle("Artis") }
                        item {
                            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.graphicsLayer { alpha = listAlpha }) {
                                items(artists.take(8)) { a -> ArtistBubble(a) { q = a.name } }
                            }
                        }
                    }
                    if (filter == SearchFilter.Artists) {
                        item { Spacer(Modifier.height(8.dp)) }
                        item {
                            Column(Modifier.padding(horizontal = 16.dp).fillMaxWidth().liquidGlass(GlassCard).graphicsLayer { alpha = listAlpha }) {
                                artists.take(12).forEachIndexed { i, a ->
                                    Row(
                                        Modifier.fillMaxWidth().press(1f) { q = a.name; filter = SearchFilter.All }.padding(horizontal = 14.dp, vertical = 9.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Cover(a.cover, 52.dp, 26.dp)
                                        Column(Modifier.padding(start = 12.dp).weight(1f)) {
                                            Text(a.name, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text("${a.tracks.size} lagu", color = Color.White.copy(.6f), fontSize = 14.sp)
                                        }
                                        Icon(Icons.Filled.ChevronRight, null, tint = Color.White.copy(.5f))
                                    }
                                    if (i < minOf(artists.size, 12) - 1) Box(Modifier.padding(start = 78.dp).fillMaxWidth().height(0.5.dp).background(IosHairline))
                                }
                            }
                        }
                    }
                    if (showSongs) {
                        item { IosSectionTitle("Lagu") }
                        item {
                            val from = if (filter == SearchFilter.All) 1 else 0
                            val shown = list.drop(from)
                            Column(Modifier.padding(horizontal = 16.dp).fillMaxWidth().liquidGlass(GlassCard).graphicsLayer { alpha = listAlpha }) {
                                shown.forEachIndexed { k, t ->
                                    GlassSongRow(t, query, k < shown.lastIndex, { playAt(k + from) }, { menuIdx = k + from })
                                }
                            }
                        }
                    }
                }
            } else {
                if (recents.isNotEmpty()) {
                    item {
                        IosSectionTitle("Pencarian Terakhir", "Hapus") {
                            com.metrolist.music.raq.RaqPrefs.clearRecentSearches(ctx); recents = emptyList()
                        }
                    }
                    item {
                        val shown = recents.take(5)
                        Column(Modifier.padding(horizontal = 16.dp).fillMaxWidth().liquidGlass(GlassCard)) {
                            shown.forEachIndexed { i, r ->
                                Row(
                                    Modifier.fillMaxWidth().press(1f) { q = r }.padding(horizontal = 16.dp, vertical = 14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(Icons.Filled.History, null, tint = IosGray, modifier = Modifier.size(20.dp))
                                    Text(r, color = Color.White, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 12.dp).weight(1f))
                                    Icon(Icons.Filled.NorthWest, null, tint = IosGray, modifier = Modifier.size(18.dp))
                                }
                                if (i < shown.lastIndex) Box(Modifier.padding(start = 48.dp).fillMaxWidth().height(0.5.dp).background(IosHairline))
                            }
                        }
                    }
                }
                if (list.isNotEmpty()) {
                    item { IosSectionTitle("Trending") }
                    item {
                        Column(Modifier.padding(horizontal = 16.dp).fillMaxWidth().liquidGlass(GlassCard)) {
                            list.forEachIndexed { i, t -> GlassSongRow(t, "", i < list.lastIndex, { playAt(i) }, { menuIdx = i }) }
                        }
                    }
                }
                item {
                    IosSectionTitle("Telusuri Kategori")
                    Cats.chunked(2).forEach { row ->
                        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            row.forEach { c -> GlassCategoryCard(c, Modifier.weight(1f)) { q = "${c.name} hits" } }
                            repeat(2 - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }
        }
    }

    menuIdx?.let { i ->
        list.getOrNull(i)?.let { t ->
            ActionSheet(
                title = t.title, subtitle = t.artist, coverUrl = t.coverUrl, onDismiss = { menuIdx = null },
                actions = listOf(SheetAction(Icons.Filled.PlayArrow, "Play now") { onPlayList(list, i) }) + trackLinkActions(ctx, t),
            )
        }
    }
}
