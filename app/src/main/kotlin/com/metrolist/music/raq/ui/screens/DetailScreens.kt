package com.metrolist.music.raq.ui.screens

import com.metrolist.music.R
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.draw.alpha
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Switch
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import com.metrolist.music.raq.perf.LocalEffectProfile
import com.metrolist.music.raq.ui.*
import com.metrolist.music.raq.ui.components.*
import com.metrolist.music.raq.ui.theme.*

/** Nama artis utama dari teks seperti "A, B & C" atau "A feat. B". */
fun primaryArtist(name: String): String =
    name.split(Regex("\\s*(,|&|\\bfeat\\.?\\b|\\bft\\.?\\b)\\s*", RegexOption.IGNORE_CASE)).firstOrNull()?.trim().orEmpty()

private fun durationText(sec: Int): String {
    val h = sec / 3600; val m = (sec % 3600) / 60
    return if (h > 0) "$h j $m mnt" else "$m mnt"
}

/** Satu baris lagu ala Spotify: [number] opsional (daftar populer), judul hijau saat sedang diputar. */
@Composable
private fun SongRow(
    t: Track, number: Int?, current: Boolean, playingNow: Boolean,
    onArtist: ((String) -> Unit)?, onClick: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().press(0.98f) { onClick() }.padding(horizontal = 20.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (number != null) {
            Text("$number", color = if (current) Mint else Color.White.copy(.55f), fontSize = 15.sp, fontWeight = FontWeight.Medium, modifier = Modifier.width(28.dp))
        }
        Cover(t.coverUrl, 50.dp, 6.dp)
        Column(Modifier.padding(horizontal = 14.dp).weight(1f)) {
            Text(t.title, color = if (current) Mint else Color.White, fontSize = 16.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (current && playingNow) {
                    Icon(Icons.Filled.GraphicEq, null, tint = Mint, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                }
                val m = if (onArtist != null) Modifier.press { onArtist(primaryArtist(t.artist)) } else Modifier
                Text(t.artist, color = Color.White.copy(.6f), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = m)
            }
        }
        t.durationSec?.let { d -> Text("%d:%02d".format(d / 60, d % 60), color = Color.White.copy(.45f), fontSize = 12.sp) }
    }
}

@Composable
private fun BackCircle(modifier: Modifier, onBack: () -> Unit) {
    Box(
        modifier.statusBarsPadding().padding(12.dp).size(38.dp).clip(CircleShape).background(Color.Black.copy(.35f)).press { onBack() },
        contentAlignment = Alignment.Center,
    ) { Icon(Icons.Filled.ChevronLeft, null, tint = Color.White, modifier = Modifier.size(28.dp)) }
}

@Composable
private fun PlayButton(onClick: () -> Unit) {
    Box(Modifier.size(58.dp).clip(CircleShape).background(Mint).press { onClick() }, contentAlignment = Alignment.Center) {
        Icon(Icons.Filled.PlayArrow, null, tint = Color.Black, modifier = Modifier.size(36.dp))
    }
}

/** Halaman playlist ala Spotify: cover besar, judul, info, baris aksi (unduh · acak · PLAY), lalu daftar lagu. */
@Composable
fun PlaylistDetailScreen(
    bridge: MusicBridge, item: PlaylistItem, onBack: () -> Unit,
    onArtist: (String) -> Unit = {}, onPlayList: (List<Track>, Int, Boolean) -> Unit,
) {
    var tracks by remember(item.id) { mutableStateOf<List<Track>?>(null) }
    LaunchedEffect(item.id) { tracks = runCatching { bridge.playlistTracks(item.id) }.getOrDefault(emptyList()) }
    val st by bridge.player.collectAsState()
    val ctx = LocalContext.current
    val list = tracks
    val heroUrl = item.coverUrl ?: list?.firstOrNull()?.coverUrl
    val cc = rememberCoverColors(heroUrl, LocalEffectProfile.current, Color(0xFF2C2C2E))
    val tint by animateColorAsState(cc.base, tween(500), label = "plTint")

    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxWidth().height(440.dp).background(Brush.verticalGradient(listOf(tint.copy(.75f), Color.Transparent))))
        LazyColumn(contentPadding = PaddingValues(bottom = 130.dp)) {
            item {
                Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
                    Spacer(Modifier.statusBarsPadding().height(56.dp))
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Cover(heroUrl, 230.dp, 10.dp, modifier = Modifier.shadow(24.dp, RoundedCornerShape(10.dp)), fullRes = true)
                    }
                    Spacer(Modifier.height(18.dp))
                    Text(item.name, color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    val total = list?.sumOf { it.durationSec ?: 0 } ?: 0
                    Text(
                        "Playlist \u00B7 ${list?.size ?: item.count} lagu" + if (total > 0) " \u00B7 ${durationText(total)}" else "",
                        color = Color.White.copy(.6f), fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp),
                    )
                    Spacer(Modifier.height(14.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (item.id != "DOWNLOADS" && !list.isNullOrEmpty()) {
                            Icon(
                                Icons.Filled.Download, null, tint = Color.White.copy(.85f),
                                modifier = Modifier.size(44.dp).press {
                                    bridge.download(list)
                                    android.widget.Toast.makeText(ctx, "Mengunduh ${list.size} lagu...", android.widget.Toast.LENGTH_SHORT).show()
                                }.padding(10.dp),
                            )
                        }
                        if (!list.isNullOrEmpty()) {
                            Icon(Icons.Filled.Shuffle, null, tint = Color.White.copy(.85f), modifier = Modifier.size(44.dp).press { onPlayList(list, 0, true) }.padding(10.dp))
                        }
                        Spacer(Modifier.weight(1f))
                        if (!list.isNullOrEmpty()) PlayButton { onPlayList(list, 0, false) }
                    }
                    Spacer(Modifier.height(10.dp))
                }
            }
            when {
                list == null -> item { Box(Modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() } }
                list.isEmpty() -> item { Box(Modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) { Text(stringResource(R.string.ui_this_playlist_is_empty), color = Color.White.copy(.6f)) } }
                else -> itemsIndexed(list) { i, t ->
                    SongRow(t, null, st.track?.id == t.id, st.isPlaying, onArtist) { onPlayList(list, i, false) }
                }
            }
        }
        BackCircle(Modifier.align(Alignment.TopStart), onBack)
    }
}

/** Halaman artis ala Spotify: foto besar memudar ke latar, nama, tombol play/acak, "Populer" bernomor, lagu lain, tentang. */
@Composable
fun ArtistScreen(bridge: MusicBridge, name: String, onBack: () -> Unit, onPlayList: (List<Track>, Int, Boolean) -> Unit) {
    var info by remember(name) { mutableStateOf<ArtistInfo?>(null) }
    var loading by remember(name) { mutableStateOf(true) }
    var showAll by remember(name) { mutableStateOf(false) }
    var aboutOpen by remember(name) { mutableStateOf(false) }
    LaunchedEffect(name) { loading = true; info = runCatching { bridge.artistInfo(name) }.getOrNull(); loading = false }
    val st by bridge.player.collectAsState()
    val profile = LocalEffectProfile.current
    val data = info
    val all = remember(data) { data?.let { (it.topSongs + it.moreSongs).distinctBy { t -> t.id } }.orEmpty() }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(contentPadding = PaddingValues(bottom = 130.dp)) {
            item {
                Box(Modifier.fillMaxWidth().height(340.dp)) {
                    if (data?.imageUrl != null) {
                        Box(
                            Modifier.fillMaxSize()
                                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                                .drawWithContent {
                                    drawContent()
                                    drawRect(
                                        Brush.verticalGradient(listOf(Color.Black, Color.Transparent), startY = size.height * 0.55f, endY = size.height),
                                        blendMode = BlendMode.DstIn,
                                    )
                                },
                        ) { CoverImage(data.imageUrl, profile, Modifier.fillMaxSize(), sizeDp = null, fullRes = true) }
                    }
                    Text(
                        data?.name ?: name, color = Color.White, fontSize = 36.sp, fontWeight = FontWeight.Bold,
                        maxLines = 2, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.align(Alignment.BottomStart).padding(horizontal = 20.dp, vertical = 6.dp),
                    )
                }
            }
            when {
                loading -> item { Box(Modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() } }
                data == null -> item {
                    Text("Artis tidak ditemukan. Pastikan ada koneksi internet.", color = Color.White.copy(.6f), modifier = Modifier.padding(20.dp))
                }
                else -> {
                    item {
                        Column(Modifier.padding(horizontal = 20.dp)) {
                            data.subtitle?.let { Text(it, color = Color.White.copy(.65f), fontSize = 13.sp) }
                            Spacer(Modifier.height(10.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (all.isNotEmpty()) {
                                    Icon(Icons.Filled.Shuffle, null, tint = Color.White.copy(.85f), modifier = Modifier.size(44.dp).press { onPlayList(all, 0, true) }.padding(10.dp))
                                }
                                Spacer(Modifier.weight(1f))
                                if (all.isNotEmpty()) PlayButton { onPlayList(all, 0, false) }
                            }
                        }
                    }
                    if (data.topSongs.isNotEmpty()) {
                        item { Text("Populer", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 20.dp, top = 14.dp, bottom = 6.dp)) }
                        val shown = if (showAll) data.topSongs else data.topSongs.take(5)
                        itemsIndexed(shown) { i, t ->
                            SongRow(t, i + 1, st.track?.id == t.id, st.isPlaying, null) { onPlayList(data.topSongs, i, false) }
                        }
                        if (data.topSongs.size > 5) item {
                            Text(
                                if (showAll) "Lihat lebih sedikit" else "Lihat lainnya", color = Color.White.copy(.7f), fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp).press { showAll = !showAll },
                            )
                        }
                    }
                    if (data.moreSongs.isNotEmpty()) {
                        item { Text("Lagu lainnya", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 20.dp, top = 18.dp, bottom = 6.dp)) }
                        itemsIndexed(data.moreSongs) { i, t ->
                            SongRow(t, null, st.track?.id == t.id, st.isPlaying, null) { onPlayList(data.moreSongs, i, false) }
                        }
                    }
                    data.description?.let { d ->
                        item {
                            Column(Modifier.padding(horizontal = 20.dp, vertical = 18.dp)) {
                                Text("Tentang", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                                Spacer(Modifier.height(8.dp))
                                Glass(Modifier.fillMaxWidth().press(0.99f) { aboutOpen = !aboutOpen }, radius = 18.dp) {
                                    Text(d, color = Color.White.copy(.8f), fontSize = 14.sp, maxLines = if (aboutOpen) Int.MAX_VALUE else 5, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(16.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
        BackCircle(Modifier.align(Alignment.TopStart), onBack)
    }
}

@Composable
fun QueueScreen(bridge: MusicBridge, onBack: () -> Unit) {
    val q by bridge.queue.collectAsState()
    val st by bridge.player.collectAsState()
    val title by bridge.queueTitle.collectAsState()
    val smart by bridge.smartMix.collectAsState()
    val smartIds by bridge.smartIds.collectAsState()
    val fade by bridge.crossfadeSec.collectAsState()
    val listState = rememberLazyListState()
    val curIdx = q.indexOfFirst { it.current }

    // Otomatis gulir ke lagu yang sedang diputar.
    LaunchedEffect(curIdx) { if (curIdx > 0) listState.animateScrollToItem(curIdx + 1) }

    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.padding(start = 20.dp, end = 12.dp, top = 20.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.KeyboardArrowDown, null, tint = Color.White, modifier = Modifier.size(30.dp).press { onBack() })
            Column(Modifier.padding(start = 12.dp).weight(1f)) {
                Text(stringResource(R.string.ui_queue), color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Text(
                    "${q.size} lagu" + if (!title.isNullOrBlank()) " \u00B7 $title" else "",
                    color = Color.White.copy(.55f), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            CircleBtn(Icons.Filled.Shuffle, 40.dp, tint = if (st.shuffle) Accent else Color.White) { bridge.toggleShuffle() }
            Spacer(Modifier.width(8.dp))
            CircleBtn(Icons.Filled.Repeat, 40.dp, tint = if (st.repeat) Accent else Color.White) { bridge.toggleRepeat() }
            Spacer(Modifier.width(8.dp))
            CircleBtn(Icons.Filled.DeleteSweep, 40.dp, tint = Color.White) { bridge.clearUpcoming() }
        }
        if (q.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text(stringResource(R.string.ui_queue_is_empty), color = Color.White.copy(.6f)) }
        } else LazyColumn(state = listState, contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            // Pengaturan antrean: Smart Mix + transisi mulus.
            item(key = "settings") {
                Glass(Modifier.fillMaxWidth().padding(bottom = 14.dp), radius = 22.dp) {
                    Column(Modifier.padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.AutoAwesome, null, tint = Mint, modifier = Modifier.size(22.dp))
                            Column(Modifier.padding(horizontal = 12.dp).weight(1f)) {
                                Text("Smart Mix", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                                Text(stringResource(R.string.ui_automatically_add_recommended_songs_to_t), color = Color.White.copy(.6f), fontSize = 12.sp)
                            }
                            Switch(
                                checked = smart, onCheckedChange = { bridge.setSmartMix(it) },
                                colors = SwitchDefaults.colors(checkedTrackColor = Mint, checkedThumbColor = Color.White, uncheckedTrackColor = Color.White.copy(.2f), uncheckedThumbColor = Color.White.copy(.8f), uncheckedBorderColor = Color.Transparent),
                            )
                        }
                        Spacer(Modifier.height(14.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Tune, null, tint = Color.White, modifier = Modifier.size(22.dp))
                            Column(Modifier.padding(horizontal = 12.dp).weight(1f)) {
                                Text(stringResource(R.string.ui_smooth_transitions), color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                                Text(stringResource(R.string.ui_songs_fade_smoothly_with_no_silent_gap), color = Color.White.copy(.6f), fontSize = 12.sp)
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(listOf(0, 3, 6, 9, 12)) { sec -> Chip(if (sec == 0) "Mati" else "$sec dtk", fade == sec) { bridge.setCrossfade(sec) } }
                        }
                    }
                }
            }
            itemsIndexed(q, key = { _, it -> "q${it.index}_${it.id}" }) { i, it ->
                if (it.current) {
                    SectionLabel("Sedang diputar")
                    Glass(Modifier.fillMaxWidth().press(0.98f) { bridge.playQueueIndex(it.index) }, radius = 20.dp) {
                        Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Cover(it.coverUrl, 56.dp, 12.dp)
                            Column(Modifier.padding(horizontal = 12.dp).weight(1f)) {
                                Text(it.title, color = Accent, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(it.artist, color = Color.White.copy(.65f), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Icon(if (st.isPlaying) Icons.Filled.GraphicEq else Icons.Filled.Pause, null, tint = Accent, modifier = Modifier.padding(end = 6.dp))
                        }
                    }
                } else {
                    if (i == curIdx + 1) SectionLabel("Berikutnya")
                    if (i == 0 && curIdx > 0) SectionLabel("Sudah diputar")
                    val played = curIdx >= 0 && i < curIdx
                    val rec = it.id in smartIds
                    Row(
                        Modifier.fillMaxWidth().press(0.98f) { bridge.playQueueIndex(it.index) }.padding(vertical = 6.dp).alpha(if (played) .5f else 1f),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Cover(it.coverUrl, 48.dp, 10.dp)
                        Column(Modifier.padding(horizontal = 12.dp).weight(1f)) {
                            Text(it.title, color = Color.White, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (rec) {
                                    Icon(Icons.Filled.AutoAwesome, null, tint = Mint, modifier = Modifier.size(12.dp))
                                    Spacer(Modifier.width(4.dp))
                                }
                                Text(
                                    if (rec) "Rekomendasi \u00B7 ${it.artist}" else it.artist,
                                    color = if (rec) Mint.copy(.9f) else Color.White.copy(.6f), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        if (!played) Icon(Icons.Filled.VerticalAlignTop, null, tint = Color.White.copy(.6f), modifier = Modifier.size(36.dp).press { bridge.playNextInQueue(it.index) }.padding(7.dp))
                        Icon(Icons.Filled.Close, null, tint = Color.White.copy(.6f), modifier = Modifier.size(36.dp).press { bridge.removeFromQueue(it.index) }.padding(7.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(text, color = Color.White.copy(.5f), fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 10.dp, bottom = 6.dp))
}
