package com.metrolist.music.raq.importer

import com.metrolist.innertube.YouTube
import com.metrolist.innertube.models.SongItem
import com.metrolist.music.db.MusicDatabase
import com.metrolist.music.db.entities.PlaylistEntity
import com.metrolist.music.db.entities.PlaylistSongMap
import com.metrolist.music.models.toMediaMetadata
import com.metrolist.music.raq.ui.ImportPhase
import com.metrolist.music.raq.ui.ImportState
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDateTime
import java.util.concurrent.atomic.AtomicInteger

/**
 * Memindahkan playlist dari luar ke library app:
 *  - link Spotify (playlist/album publik, maks. ~100 lagu), Deezer, YouTube / YouTube Music
 *  - file / teks hasil ekspor aplikasi lain (CSV, JSON, M3U, daftar teks)
 * Lagu dicocokkan ke YouTube Music lewat pencarian, lalu dibuat sebagai playlist baru (lokal).
 */
class PlaylistImportEngine(
    private val db: MusicDatabase,
    private val scope: CoroutineScope,
    private val state: MutableStateFlow<ImportState>,
) {
    private var job: Job? = null

    fun cancel() { job?.cancel(); state.value = ImportState() }
    fun reset() { if (job?.isActive != true) state.value = ImportState() }

    fun fromUrl(url: String) = start {
        val u = url.trim()
        state.value = ImportState(ImportPhase.Reading, message = "Membaca playlist...")
        when (ImportParsers.kindOf(u)) {
            ImportParsers.Kind.SPOTIFY -> {
                val ref = ImportParsers.spotifyRef(u)
                    ?: return@start fail("Link Spotify tidak dikenali. Pakai link playlist atau album.")
                val html = http("https://open.spotify.com/embed/${ref.first}/${ref.second}")
                    ?: return@start fail("Tidak bisa membuka Spotify. Cek koneksi internet.")
                val list = ImportParsers.spotifyEmbed(html)
                    ?: return@start fail("Playlist tidak terbaca (mungkin privat). Ekspor ke CSV lewat exportify.net lalu pilih filenya.")
                matchAndSave(listOf(list))
            }
            ImportParsers.Kind.DEEZER -> {
                val id = deezerId(u) ?: return@start fail("Link Deezer tidak dikenali.")
                val list = deezerList(id) ?: return@start fail("Playlist Deezer tidak terbaca (mungkin privat).")
                matchAndSave(listOf(list))
            }
            ImportParsers.Kind.YOUTUBE -> {
                val id = ImportParsers.youtubeListId(u) ?: return@start fail("Link YouTube harus berupa playlist (ada ?list=...).")
                youtubeDirect(id)
            }
            ImportParsers.Kind.UNKNOWN ->
                fail("Link belum didukung. Untuk Apple Music, Tidal, dan lainnya: ekspor ke CSV (tunemymusic.com / soundiiz.com) lalu pilih filenya.")
        }
    }

    fun fromText(defaultName: String, text: String) = start {
        state.value = ImportState(ImportPhase.Reading, message = "Membaca file...")
        val lists = ImportParsers.parseText(defaultName, text)
        if (lists.isEmpty()) fail("Isi file tidak terbaca. Pakai CSV, JSON, M3U, atau daftar lagu per baris.") else matchAndSave(lists)
    }

    // ------------------------------------------------------------------------------------------------ inti
    private fun start(block: suspend () -> Unit) {
        job?.cancel()
        job = scope.launch(Dispatchers.IO) {
            try { block() }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { fail("Gagal: ${e.message ?: "kesalahan tidak diketahui"}") }
        }
    }

    private fun fail(msg: String) { state.value = ImportState(ImportPhase.Error, message = msg) }

    private suspend fun matchAndSave(lists: List<ImportedList>) {
        val total = lists.sumOf { it.tracks.size }
        val done = AtomicInteger(0)
        var matchedAll = 0
        var firstId: String? = null
        var firstName = ""
        var firstCover: String? = null
        var saved = 0
        val gate = Semaphore(4)
        for (list in lists) {
            val songs: List<SongItem?> = coroutineScope {
                list.tracks.map { t ->
                    async {
                        gate.withPermit {
                            val r = findSong(t)
                            val d = done.incrementAndGet()
                            state.value = ImportState(ImportPhase.Matching, name = list.name, done = d, total = total, matched = matchedAll, message = "Mencocokkan lagu...")
                            r
                        }
                    }
                }.awaitAll()
            }
            val found = songs.filterNotNull().distinctBy { it.id }
            matchedAll += found.size
            if (found.isEmpty()) continue
            val id = savePlaylist(list.name, found)
            saved++
            if (firstId == null) { firstId = id; firstName = list.name; firstCover = found.firstOrNull()?.thumbnail }
        }
        if (saved == 0 || firstId == null) {
            fail("Tidak ada lagu yang cocok di YouTube Music. Cek isi file atau linknya.")
        } else {
            state.value = ImportState(
                ImportPhase.Done, name = firstName, done = total, total = total, matched = matchedAll,
                playlistId = firstId, playlistCount = saved, cover = firstCover,
                message = if (saved > 1) "$saved playlist dibuat." else "Playlist \"$firstName\" dibuat.",
            )
        }
    }

    private suspend fun findSong(t: ImportedTrack): SongItem? {
        val q = if (t.artist.isBlank()) t.title else "${t.title} ${t.artist}"
        val items = runCatching { YouTube.search(q, YouTube.SearchFilter.FILTER_SONG).getOrNull()?.items }.getOrNull()
            ?.filterIsInstance<SongItem>().orEmpty()
        val cands = items.map { Cand(it.title, it.artists.joinToString(" ") { a -> a.name }, it) }
        return ImportParsers.pick(cands, t)?.ref as? SongItem
    }

    private suspend fun savePlaylist(name: String, songs: List<SongItem>): String {
        val pl = PlaylistEntity(name = name.ifBlank { "Playlist import" })
        db.withTransaction {
            insert(pl)
            val now = LocalDateTime.now()
            songs.forEachIndexed { i, s ->
                insert(s.toMediaMetadata())
                inLibrary(s.id, now)
                insert(PlaylistSongMap(songId = s.id, playlistId = pl.id, position = i))
            }
        }
        return pl.id
    }

    /** Link YouTube / YouTube Music: lagunya sudah dari YouTube, tidak perlu dicocokkan. */
    private suspend fun youtubeDirect(listId: String) {
        val page = YouTube.playlist(listId).getOrNull() ?: return fail("Playlist YouTube tidak terbaca (mungkin privat).")
        val songs = page.songs.toMutableList()
        var cont = page.continuation
        var guard = 0
        while (cont != null && guard++ < 20) {
            state.value = ImportState(ImportPhase.Reading, name = page.playlist.title, done = songs.size, message = "Mengambil lagu...")
            val next = YouTube.playlistContinuation(cont).getOrNull() ?: break
            songs += next.songs
            cont = next.continuation
        }
        val unique = songs.distinctBy { it.id }
        if (unique.isEmpty()) return fail("Playlist kosong atau bukan berisi lagu.")
        val id = savePlaylist(page.playlist.title, unique)
        state.value = ImportState(
            ImportPhase.Done, name = page.playlist.title, done = unique.size, total = unique.size, matched = unique.size,
            playlistId = id, playlistCount = 1, cover = unique.first().thumbnail, message = "Playlist \"${page.playlist.title}\" dibuat.",
        )
    }

    // ------------------------------------------------------------------------------------------------ jaringan
    private fun http(url: String): String? = runCatching {
        val c = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 12000; readTimeout = 15000; instanceFollowRedirects = true
            setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Mobile Safari/537.36")
            setRequestProperty("Accept-Language", "en-US,en;q=0.9")
        }
        if (c.responseCode !in 200..299) null else c.inputStream.bufferedReader().use { it.readText() }
    }.getOrNull()

    private fun deezerId(url: String): String? {
        ImportParsers.deezerPlaylistId(url)?.let { return it }
        // Link pendek (link.deezer.com/...) diarahkan ulang ke link panjang.
        return runCatching {
            val c = (URL(url).openConnection() as HttpURLConnection).apply { instanceFollowRedirects = false; connectTimeout = 10000; readTimeout = 10000 }
            ImportParsers.deezerPlaylistId(c.getHeaderField("Location").orEmpty())
        }.getOrNull()
    }

    private fun deezerList(id: String): ImportedList? {
        val meta = http("https://api.deezer.com/playlist/$id")?.let { runCatching { JSONObject(it) }.getOrNull() } ?: return null
        if (meta.has("error")) return null
        val name = meta.optString("title").ifBlank { "Playlist Deezer" }
        val tracks = mutableListOf<ImportedTrack>()
        var index = 0
        while (index < 1000) {
            val page = http("https://api.deezer.com/playlist/$id/tracks?limit=100&index=$index")?.let { runCatching { JSONObject(it) }.getOrNull() } ?: break
            val arr = page.optJSONArray("data") ?: break
            if (arr.length() == 0) break
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val t = o.optString("title").trim()
                if (t.isNotEmpty()) tracks += ImportedTrack(t, o.optJSONObject("artist")?.optString("name").orEmpty())
            }
            if (!page.has("next")) break
            index += 100
        }
        return if (tracks.isEmpty()) null else ImportedList(name, tracks)
    }
}
