package com.metrolist.music.raq

import androidx.media3.common.Player
import com.metrolist.innertube.YouTube
import com.metrolist.innertube.models.ArtistItem
import com.metrolist.innertube.models.SongItem
import com.metrolist.innertube.models.YTItem
import com.metrolist.music.raq.ui.ArtistInfo
import com.metrolist.music.raq.ui.MonthArtist
import com.metrolist.music.raq.ui.TasteData
import com.metrolist.music.raq.ui.TasteMonth
import com.metrolist.music.raq.ui.TasteSong
import com.metrolist.innertube.models.WatchEndpoint
import com.metrolist.innertube.pages.ChartsPage
import com.metrolist.music.raq.importer.PlaylistImportEngine
import com.metrolist.music.db.MusicDatabase
import com.metrolist.music.db.entities.LyricsEntity
import com.metrolist.music.db.entities.PlaylistEntity
import com.metrolist.music.models.MediaMetadata
import com.metrolist.music.extensions.toMediaItem
import com.metrolist.music.models.toMediaMetadata
import com.metrolist.music.playback.PlayerConnection
import com.metrolist.music.playback.queues.ListQueue
import com.metrolist.music.raq.ui.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

/**
 * Menyambungkan UI RaqMusic ke mesin Metrolist.
 * Dipakai di MainActivity (di dalam CompositionLocalProvider yang sudah ada):
 *   val pc = LocalPlayerConnection.current ; val db = LocalDatabase.current
 *   val bridge = remember(pc) { MetrolistBridge(pc!!, db, scope) }
 *   AppRoot(bridge)
 */
class MetrolistBridge(
    private val pc: PlayerConnection,
    private val db: MusicDatabase,
    private val scope: CoroutineScope,
) : MusicBridge {

    private val position = MutableStateFlow(0L)
    private val durationMs = MutableStateFlow(1L)

    init {
        scope.launch {
            while (isActive) {
                runCatching {
                    position.value = pc.player.currentPosition
                    val d = pc.player.duration
                    durationMs.value = if (d > 0) d else (pc.mediaMetadata.value?.duration?.takeIf { it > 0 }?.let { it * 1000L } ?: 1L)
                }
                delay(500)
            }
        }
    }

    override val player: StateFlow<PlayerUi> = combine(
        pc.mediaMetadata, pc.isPlaying, combine(position, durationMs) { p, d -> p to d }, pc.shuffleModeEnabled, pc.repeatMode,
    ) { meta, playing, pd, shuffle, repeat ->
        PlayerUi(
            track = meta?.let { Track(it.id, it.title, it.artists.joinToString { a -> a.name }, it.thumbnailUrl) },
            isPlaying = playing,
            positionMs = pd.first,
            durationMs = pd.second.coerceAtLeast(1),
            liked = meta?.liked ?: false,
            shuffle = shuffle,
            repeat = repeat != Player.REPEAT_MODE_OFF,
        )
    }.stateIn(scope, SharingStarted.Eagerly, PlayerUi())

    override val library: StateFlow<List<PlaylistItem>> =
        combine(db.playlistsByCreateDateAsc(), db.likedSongsCount()) { list, liked ->
            listOf(PlaylistItem("LIKED", "Liked Songs", liked, null)) +
                list.map { PlaylistItem(it.playlist.id, it.playlist.name, it.songCount, it.thumbnails.firstOrNull()) }
        }.stateIn(scope, SharingStarted.Eagerly, emptyList())

    override val queueTitle: StateFlow<String?> = pc.queueTitle

    // Status unduhan per lagu (angka dari Media3 Download.STATE_*: 3 = selesai, 2 = sedang diunduh, 1 = antre).
    override val downloadStates: StateFlow<Map<String, Int>> =
        pc.service.downloadUtil.downloads.map { m -> m.mapValues { it.value.state } }
            .stateIn(scope, SharingStarted.Eagerly, emptyMap())

    override fun download(tracks: List<Track>) {
        val du = pc.service.downloadUtil
        tracks.forEach { t ->
            du.download(
                MediaMetadata(
                    id = t.id,
                    title = t.title,
                    artists = listOf(MediaMetadata.Artist(null, t.artist)),
                    duration = -1,
                    thumbnailUrl = t.coverUrl,
                )
            )
        }
    }

    override fun removeDownload(track: Track) {
        androidx.media3.exoplayer.offline.DownloadService.sendRemoveDownload(
            pc.service, com.metrolist.music.playback.ExoDownloadService::class.java, track.id, false,
        )
    }

    private val _shelves = MutableStateFlow<List<Shelf>>(emptyList())
    override val homeShelves: StateFlow<List<Shelf>> = _shelves

    override val queue: StateFlow<List<QueueItem>> =
        combine(pc.queueWindows, pc.currentWindowIndex) { wins, cur ->
            wins.mapIndexed { i, w ->
                val m = w.mediaItem.mediaMetadata
                QueueItem(i, m.title?.toString() ?: "-", m.artist?.toString() ?: "", m.artworkUri?.toString(), i == cur, w.mediaItem.mediaId)
            }
        }.stateIn(scope, SharingStarted.Eagerly, emptyList())

    override val madeForYou: StateFlow<List<PlaylistItem>> = library

    override val recentlyPlayed: StateFlow<List<Track>> = run {
        val now = java.time.LocalDateTime.now()
        val today = now.toLocalDate().atStartOfDay()
        val monday = today.minusDays((today.dayOfWeek.value - 1).toLong())
        db.historyEvents(now.plusDays(1), today, today.minusDays(1), monday, monday.minusDays(7)).map { events ->
            events.map { it.song.toMediaMetadata() }.distinctBy { it.id }.take(20).map { m ->
                Track(m.id, m.title, m.artists.joinToString { a -> a.name }, m.thumbnailUrl)
            }
        }
    }.stateIn(scope, SharingStarted.Eagerly, emptyList())

    private val _sleepEnd = MutableStateFlow<Long?>(null)
    override val sleepTimerEndsAt: StateFlow<Long?> = _sleepEnd
    private var sleepJob: Job? = null

    override fun setSleepTimer(minutes: Int?) {
        sleepJob?.cancel()
        sleepJob = null
        if (minutes == null) { _sleepEnd.value = null; return }
        val ms = minutes * 60_000L
        _sleepEnd.value = System.currentTimeMillis() + ms
        sleepJob = scope.launch {
            delay(ms)
            withContext(Dispatchers.Main) { pc.player.pause() }
            _sleepEnd.value = null
        }
    }

    override fun audioSessionId(): Int = runCatching { pc.player.audioSessionId }.getOrDefault(0)

    override fun clearHistory() { db.query { clearListenHistory() } }

    private val _trending = MutableStateFlow<List<Track>>(emptyList())
    override val trending: StateFlow<List<Track>> = _trending

    private suspend fun searchInternal(q: String): List<Track> =
        YouTube.search(q, YouTube.SearchFilter.FILTER_SONG).getOrNull()?.items
            ?.filterIsInstance<SongItem>()
            ?.map { Track(it.id, it.title, it.artists.joinToString { a -> a.name }, it.thumbnail, it.duration) }
            ?: emptyList()

    /**
     * Statistik dari tabel event Metrolist lewat SQL langsung. Timestamp disimpan sebagai jam dinding lokal yang
     * dikodekan seperti UTC (lihat Converters), jadi strftime TANPA modifier 'localtime'.
     * Putaran dihitung bila didengar >= 30 detik; artis = artis pertama lagu (position 0) agar tidak dobel.
     */
    override suspend fun tasteData(): TasteData? = withContext(Dispatchers.IO) {
        runCatching {
            val d = db.openHelper.readableDatabase
            val min = 30_000L
            var plays = 0; var songs = 0; var days = 0; var first = 0L; var last = 0L; var total = 0L
            d.query("SELECT COUNT(*), COUNT(DISTINCT songId), COUNT(DISTINCT strftime('%Y-%m-%d', timestamp/1000, 'unixepoch')), " +
                "COALESCE(MIN(timestamp),0), COALESCE(MAX(timestamp),0), COALESCE(SUM(playTime),0) FROM event WHERE playTime >= $min").use { c ->
                if (c.moveToFirst()) { plays = c.getInt(0); songs = c.getInt(1); days = c.getInt(2); first = c.getLong(3); last = c.getLong(4); total = c.getLong(5) }
            }
            if (plays == 0) return@runCatching null
            var artists = 0
            d.query("SELECT COUNT(DISTINCT sam.artistId) FROM event e JOIN song_artist_map sam ON sam.songId = e.songId AND sam.position = 0 WHERE e.playTime >= $min").use { c ->
                if (c.moveToFirst()) artists = c.getInt(0)
            }
            val hours = MutableList(24) { 0 }
            d.query("SELECT CAST(strftime('%H', timestamp/1000, 'unixepoch') AS INTEGER) AS h, COUNT(*) FROM event WHERE playTime >= $min GROUP BY h").use { c ->
                while (c.moveToNext()) { val h = c.getInt(0); if (h in 0..23) hours[h] = c.getInt(1) }
            }
            val byMonth = LinkedHashMap<String, MutableList<MonthArtist>>()
            d.query("SELECT strftime('%Y-%m', e.timestamp/1000, 'unixepoch') AS m, a.name, COUNT(*) AS c FROM event e " +
                "JOIN song_artist_map sam ON sam.songId = e.songId AND sam.position = 0 JOIN artist a ON a.id = sam.artistId " +
                "WHERE e.playTime >= $min GROUP BY m, a.id ORDER BY m ASC, c DESC").use { c ->
                while (c.moveToNext()) byMonth.getOrPut(c.getString(0)) { ArrayList() }.add(MonthArtist(c.getString(1) ?: "-", c.getInt(2)))
            }
            val months = byMonth.entries.toList().takeLast(12).map { (k, l) ->
                TasteMonth(k, l.sumOf { it.plays }, l.size, l.take(8))
            }
            val top = byMonth.values.flatten().groupBy { it.name }.map { (n, l) -> MonthArtist(n, l.sumOf { it.plays }) }
                .sortedByDescending { it.plays }.take(10)
            val topSongs = ArrayList<TasteSong>()
            d.query("SELECT s.title, COALESCE(a.name, ''), s.thumbnailUrl, COUNT(*) AS c FROM event e JOIN song s ON s.id = e.songId " +
                "LEFT JOIN song_artist_map sam ON sam.songId = s.id AND sam.position = 0 LEFT JOIN artist a ON a.id = sam.artistId " +
                "WHERE e.playTime >= $min GROUP BY e.songId ORDER BY c DESC LIMIT 20").use { c ->
                while (c.moveToNext()) topSongs += TasteSong(c.getString(0) ?: "-", c.getString(1) ?: "", c.getString(2), c.getInt(3))
            }
            val span = (((last - first) / 86_400_000L).toInt() + 1).coerceAtLeast(1)
            TasteData(plays, songs, artists, days, span, total, hours, months, top, topSongs)
        }.getOrNull()
    }

    override suspend fun artistInfo(name: String): ArtistInfo? = withContext(Dispatchers.IO) {
        val q = name.trim()
        if (q.isBlank()) return@withContext null
        val hits = YouTube.search(q, YouTube.SearchFilter.FILTER_ARTIST).getOrNull()?.items?.filterIsInstance<ArtistItem>()
        val a = hits?.firstOrNull { it.title.trim().equals(q, ignoreCase = true) } ?: hits?.firstOrNull() ?: return@withContext null
        val page = YouTube.artist(a.id).getOrNull()
            ?: return@withContext ArtistInfo(a.title, a.thumbnail, null, null, emptyList(), emptyList())
        fun List<YTItem>.songs() = filterIsInstance<SongItem>()
            .map { Track(it.id, it.title, it.artists.joinToString { x -> x.name }, it.thumbnail, it.duration) }
        val sections = page.sections.map { it.items.songs() }.filter { it.isNotEmpty() }
        // Halaman artis hanya memberi ~5 lagu pertama. Ambil daftar LENGKAP lewat "moreEndpoint" bagian lagu pertama
        // (plus lanjutan halaman, maksimal 4 kali) supaya "Populer" tidak berhenti di 5.
        val firstSongSection = page.sections.firstOrNull { sec -> sec.items.any { it is SongItem } }
        var top = sections.firstOrNull().orEmpty()
        firstSongSection?.moreEndpoint?.let { ep ->
            runCatching {
                var res = YouTube.artistItems(ep).getOrNull()
                val full = ArrayList<Track>(res?.items?.songs().orEmpty())
                var n = 0
                while (res?.continuation != null && n++ < 4) {
                    res = YouTube.artistItemsContinuation(res.continuation!!).getOrNull()?.let {
                        com.metrolist.innertube.pages.ArtistItemsPage("", it.items, it.continuation)
                    }
                    full += res?.items?.songs().orEmpty()
                }
                if (full.size > top.size) top = full.distinctBy { it.id }
            }
        }
        val more = sections.drop(1).flatten().distinctBy { it.id }.filter { m -> top.none { it.id == m.id } }
        ArtistInfo(
            name = page.artist.title.ifBlank { a.title },
            imageUrl = page.artist.thumbnail ?: a.thumbnail,
            subtitle = page.monthlyListenerCount ?: page.subscriberCountText,
            description = page.description?.takeIf { it.isNotBlank() },
            topSongs = top, moreSongs = more,
        )
    }

    override suspend fun search(query: String): List<Track> = withContext(Dispatchers.IO) { searchInternal(query) }

    override fun play(track: Track) = playTracks(listOf(track))

    override fun playTracks(tracks: List<Track>, start: Int, shuffle: Boolean, radio: Boolean) {
        if (tracks.isEmpty()) return
        if (radio) {
            val sel = tracks.drop(start.coerceIn(0, tracks.lastIndex))
            val metas = sel.map { t ->
                MediaMetadata(
                    id = t.id, title = t.title,
                    artists = listOf(MediaMetadata.Artist(null, t.artist)),
                    duration = -1, thumbnailUrl = t.coverUrl,
                )
            }
            scope.launch(Dispatchers.Main) {
                pc.playQueue(RaqQueue("Autoplay", metas.map { it.toMediaItem() }, sel.first().id, metas.first()))
                if (shuffle) pc.player.shuffleModeEnabled = true
            }
            return
        }
        val items = tracks.map { t ->
            MediaMetadata(
                id = t.id,
                title = t.title,
                artists = listOf(MediaMetadata.Artist(null, t.artist)),
                duration = -1,
                thumbnailUrl = t.coverUrl,
            ).toMediaItem()
        }
        scope.launch(Dispatchers.Main) {
            pc.playQueue(ListQueue(title = tracks[start.coerceIn(0, tracks.lastIndex)].title, items = items, startIndex = start.coerceIn(0, tracks.lastIndex)))
            if (shuffle) pc.player.shuffleModeEnabled = true
        }
    }

    override fun playQueueIndex(index: Int) {
        scope.launch(Dispatchers.Main) { runCatching { pc.player.seekToDefaultPosition(index); pc.player.play() } }
    }

    override suspend fun playlistTracks(id: String): List<Track> = withContext(Dispatchers.IO) {
        if (id == "RECENT") return@withContext recentlyPlayed.value
        val songs = if (id == "LIKED") db.likedSongsByCreateDateAsc().first()
        else if (id == "DOWNLOADS") db.downloadedSongsByCreateDateAsc().first()
        else db.playlistSongs(id).first().map { it.song }
        songs.map {
            val m = it.toMediaMetadata()
            Track(m.id, m.title, m.artists.joinToString { a -> a.name }, m.thumbnailUrl)
        }
    }

    private fun cleanLyrics(raw: String): String =
        raw.replace(Regex("\\[\\d+:\\d+(\\.\\d+)?]"), "").replace(Regex("<\\d+:\\d+(\\.\\d+)?>"), "")
            .lines().filterNot { it.startsWith("[ar:") || it.startsWith("[ti:") || it.startsWith("[al:") || it.startsWith("[by:") }
            .joinToString("\n") { it.trim() }.trim()

    /**
     * Ambil lirik: DB dulu (jalan offline). Kalau belum ada, unduh lalu SIMPAN ke DB, jadi lagu yang sudah pernah
     * diputar online tetap punya lirik saat tidak ada kuota. Hasil "tidak ditemukan" karena offline tidak disimpan,
     * supaya dicoba lagi begitu internet kembali.
     */
    private suspend fun fetchLyricsRaw(): String? {
        val meta = pc.mediaMetadata.value ?: return null
        val cached = db.lyrics(meta.id).first()?.lyrics
        if (!cached.isNullOrBlank() && cached != LyricsEntity.LYRICS_NOT_FOUND) return cached
        val res = runCatching { pc.service.lyricsHelper.getLyrics(meta) }.getOrNull() ?: return null
        val text = res.lyrics.takeIf { it.isNotBlank() && it != LyricsEntity.LYRICS_NOT_FOUND } ?: return null
        runCatching { db.query { upsert(LyricsEntity(meta.id, text, res.provider)) } }
        return text
    }

    override suspend fun lyrics(): String? = withContext(Dispatchers.IO) { fetchLyricsRaw()?.let { cleanLyrics(it) } }

    override suspend fun lyricsRaw(): String? = withContext(Dispatchers.IO) { fetchLyricsRaw() }

    override fun createPlaylist(name: String) {
        db.query { insert(PlaylistEntity(name = name)) }
    }

    override fun mainPlayer(): Player = pc.player

    override suspend fun videoStream(videoId: String, maxHeight: Int): VideoStream? = withContext(Dispatchers.IO) {
        runCatching { com.metrolist.music.raq.video.VideoStreamResolver.resolve(videoId, maxHeight) }.getOrNull()
    }

    override fun togglePlay() = pc.togglePlayPause()
    override fun next() = pc.seekToNext()
    override fun previous() = pc.seekToPrevious()
    override fun seekTo(ms: Long) = pc.seekTo(ms)
    override fun toggleLike() = pc.toggleLike()
    override fun playbackSpeed(): Float = pc.player.playbackParameters.speed
    override fun setPlaybackSpeed(speed: Float) { pc.player.setPlaybackSpeed(speed) }
    override fun toggleShuffle() { pc.player.shuffleModeEnabled = !pc.player.shuffleModeEnabled }
    override fun toggleRepeat() {
        pc.player.repeatMode =
            if (pc.player.repeatMode == Player.REPEAT_MODE_OFF) Player.REPEAT_MODE_ALL else Player.REPEAT_MODE_OFF
    }

    // ---------------------------------------------------------------------------------------------------------
    // Antrean: transisi mulus (fade) & rekomendasi otomatis (Smart Mix)
    // ---------------------------------------------------------------------------------------------------------
    private val raqPrefs = RaqPrefs.of(pc.service)

    private val _crossfade = MutableStateFlow(raqPrefs.getInt("crossfade_sec", 0))
    override val crossfadeSec: StateFlow<Int> = _crossfade
    override fun setCrossfade(sec: Int) {
        _crossfade.value = sec
        raqPrefs.edit().putInt("crossfade_sec", sec).apply()
    }

    private val _smartMix = MutableStateFlow(raqPrefs.getBoolean("smart_mix", false))
    override val smartMix: StateFlow<Boolean> = _smartMix
    private val _smartIds = MutableStateFlow<Set<String>>(emptySet())
    override val smartIds: StateFlow<Set<String>> = _smartIds
    private var smartBusy = false

    private class QueueSnap(val seed: String?, val upcomingRec: Int, val all: Set<String>)

    override fun setSmartMix(on: Boolean) {
        _smartMix.value = on
        raqPrefs.edit().putBoolean("smart_mix", on).apply()
        if (on) scope.launch { topUpSmart() }
        else scope.launch(Dispatchers.Main) {
            // Matikan: buang rekomendasi yang belum diputar, lagu pilihan kamu tidak disentuh.
            runCatching {
                val p = pc.player
                val marked = _smartIds.value
                for (i in p.mediaItemCount - 1 downTo p.currentMediaItemIndex + 1) if (p.getMediaItemAt(i).mediaId in marked) p.removeMediaItem(i)
            }
            _smartIds.value = emptySet()
        }
    }

    /** Pastikan masih ada >= 3 lagu rekomendasi di depan; kalau kurang, ambil dari radio lagu yang sedang diputar. */
    private suspend fun topUpSmart() {
        if (smartBusy || !_smartMix.value) return
        smartBusy = true
        try {
            val snap = withContext(Dispatchers.Main) {
                val p = pc.player
                val ids = (0 until p.mediaItemCount).map { p.getMediaItemAt(it).mediaId }
                val cur = p.currentMediaItemIndex
                QueueSnap(p.currentMediaItem?.mediaId, ids.drop(cur + 1).count { it in _smartIds.value }, ids.toSet())
            }
            val seed = snap.seed ?: return
            if (snap.upcomingRec >= 3) return
            val fresh = withContext(Dispatchers.IO) {
                runCatching { YouTube.next(WatchEndpoint(videoId = seed, playlistId = "RDAMVM$seed"), null).getOrThrow().items }.getOrNull()
            }.orEmpty().filter { it.id !in snap.all }.take(5)
            if (fresh.isEmpty()) return
            withContext(Dispatchers.Main) {
                val p = pc.player
                val added = mutableSetOf<String>()
                fresh.forEachIndexed { k, song ->
                    // Pola: 2 lagu kamu, 1 rekomendasi, 2 lagu kamu, 1 rekomendasi, ...
                    val at = minOf(p.currentMediaItemIndex + 3 + k * 3, p.mediaItemCount)
                    p.addMediaItem(at, song.toMediaItem())
                    added += song.id
                }
                _smartIds.value = _smartIds.value + added
            }
        } finally {
            smartBusy = false
        }
    }

    override fun removeFromQueue(index: Int) {
        scope.launch(Dispatchers.Main) {
            runCatching { if (index != pc.player.currentMediaItemIndex) pc.player.removeMediaItem(index) }
        }
    }

    override fun playNextInQueue(index: Int) {
        scope.launch(Dispatchers.Main) {
            runCatching {
                val p = pc.player
                val cur = p.currentMediaItemIndex
                if (index != cur) p.moveMediaItem(index, if (index > cur) cur + 1 else cur)
            }
        }
    }

    override fun clearUpcoming() {
        scope.launch(Dispatchers.Main) {
            runCatching {
                val p = pc.player
                val c = p.currentMediaItemIndex
                if (c + 1 < p.mediaItemCount) p.removeMediaItems(c + 1, p.mediaItemCount)
            }
            _smartIds.value = emptySet()
        }
    }

    init {
        // Tiap lagu berganti, isi ulang rekomendasi kalau Smart Mix aktif.
        scope.launch { pc.mediaMetadata.collect { if (_smartMix.value) topUpSmart() } }

        // Transisi mulus: volume turun halus di akhir lagu dan naik halus di awal lagu berikutnya,
        // jadi pergantian lagu tidak terdengar patah / hening. Dihitung dari posisi, jadi aman saat seek.
        scope.launch(Dispatchers.Main) {
            var faded = false
            while (isActive) {
                val sec = _crossfade.value
                val p = pc.player
                if (sec <= 0) {
                    if (faded) { p.volume = 1f; faded = false }
                    delay(400)
                } else if (p.isPlaying) {
                    val dur = p.duration
                    val pos = p.currentPosition
                    if (dur > 0) {
                        val fadeMs = minOf(sec * 1000L, dur / 4).coerceAtLeast(1L)
                        val f = minOf(pos.toFloat() / fadeMs, (dur - pos).toFloat() / fadeMs, 1f).coerceIn(0f, 1f)
                        p.volume = Math.sqrt(f.toDouble()).toFloat() // kurva daya-sama: terdengar rata, tidak "lompat"
                        faded = true
                    }
                    delay(100)
                } else delay(300)
            }
        }
    }

    // ---------------------------------------------------------------------------------------------------------
    // Home: banyak rak lagu (halaman Home berlanjut + chart asli + "mirip dengan lagu terakhir"), diperbarui berkala
    // ---------------------------------------------------------------------------------------------------------
    private fun SongItem.asRaqTrack() = Track(id, title, artists.joinToString { it.name }, thumbnail, duration)

    private suspend fun loadHome() {
        val shelves = mutableListOf<Shelf>()
        var chartTop: List<Track> = emptyList()

        // 1) Chart asli YouTube Music (urutannya peringkat sungguhan, bukan urutan hasil pencarian).
        runCatching { YouTube.getChartsPage().getOrThrow() }.getOrNull()?.sections?.forEach { sec ->
            val songs = sec.items.filterIsInstance<SongItem>()
                .sortedBy { it.chartPosition ?: Int.MAX_VALUE }.map { it.asRaqTrack() }
            if (songs.size >= 3) {
                if (sec.chartType == ChartsPage.ChartType.TOP && chartTop.isEmpty()) chartTop = songs
                shelves += Shelf(sec.title, songs)
            }
        }

        // 2) Halaman Home + lanjutannya (sampai 4 halaman) -> jauh lebih banyak rak.
        var cont: String? = null
        var pages = 0
        do {
            val page = runCatching { YouTube.home(cont).getOrThrow() }.getOrNull() ?: break
            for (sec in page.sections) {
                val songs = sec.items.filterIsInstance<SongItem>().map { it.asRaqTrack() }
                if (songs.size >= 3) shelves += Shelf(sec.title, songs)
            }
            cont = page.continuation
            pages++
        } while (cont != null && pages < 4)

        // 3) Rekomendasi pribadi: lagu mirip dengan yang terakhir kamu putar (rak paling atas).
        val seed = withTimeoutOrNull(3000) { recentlyPlayed.first { it.isNotEmpty() } }?.firstOrNull()
        if (seed != null) {
            val similar = runCatching { YouTube.next(WatchEndpoint(videoId = seed.id, playlistId = "RDAMVM${seed.id}"), null).getOrThrow().items }
                .getOrNull().orEmpty().filter { it.id != seed.id }.map { it.asRaqTrack() }
            if (similar.size >= 3) shelves.add(0, Shelf("Mirip dengan ${seed.title}", similar))
        }

        // Jangan kosongkan Home kalau jaringan gagal: pakai data lama.
        if (shelves.isNotEmpty()) _shelves.value = shelves.distinctBy { it.title }

        // Top Songs: chart asli kalau ada, kalau tidak pencarian "top hits".
        _trending.value = chartTop.take(10).ifEmpty {
            runCatching { searchInternal("top hits") }.getOrDefault(emptyList()).take(10)
        }.ifEmpty { _trending.value }
    }

    override fun refreshHome() { scope.launch(Dispatchers.IO) { loadHome() } }

    // ---- Import playlist dari luar -------------------------------------------------------------------------
    private val _importState = MutableStateFlow(ImportState())
    override val importState: StateFlow<ImportState> = _importState
    private val importer = PlaylistImportEngine(db, scope, _importState)
    override fun importFromUrl(url: String) = importer.fromUrl(url)
    override fun importFromText(defaultName: String, text: String) = importer.fromText(defaultName, text)
    override fun cancelImport() = importer.cancel()
    override fun resetImport() = importer.reset()

    init {
        scope.launch(Dispatchers.IO) {
            loadHome()
            while (isActive) {
                delay(30 * 60_000L) // segarkan otomatis tiap 30 menit selama app hidup
                loadHome()
            }
        }
    }
}
