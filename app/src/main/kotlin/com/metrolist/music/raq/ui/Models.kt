package com.metrolist.music.raq.ui

import kotlinx.coroutines.flow.StateFlow

data class Track(val id: String, val title: String, val artist: String, val coverUrl: String?, val durationSec: Int? = null)
data class PlaylistItem(val id: String, val name: String, val count: Int, val coverUrl: String?)
/** Halaman artis ala Spotify: [topSongs] = bagian "Populer", [moreSongs] = lagu lain dari artis itu. */
data class ArtistInfo(
    val name: String, val imageUrl: String?, val subtitle: String?, val description: String?,
    val topSongs: List<Track>, val moreSongs: List<Track>,
)
/** Statistik selera dari riwayat dengar (tabel event Metrolist). Dasar Music DNA dan Taste Evolution. */
data class MonthArtist(val name: String, val plays: Int)
data class TasteMonth(val key: String, val plays: Int, val uniqueArtists: Int, val artists: List<MonthArtist>)
data class TasteSong(val title: String, val artist: String, val coverUrl: String?, val plays: Int)
data class TasteData(
    val plays: Int, val songs: Int, val artists: Int, val activeDays: Int, val spanDays: Int, val totalMs: Long,
    val hours: List<Int>, val months: List<TasteMonth>, val topArtists: List<MonthArtist>,
    val topSongs: List<TasteSong> = emptyList(),
)
data class Shelf(val title: String, val tracks: List<Track>)
enum class ImportPhase { Idle, Reading, Matching, Done, Error }

/** Kemajuan import playlist. [playlistId] terisi saat selesai (untuk tombol "Buka playlist"). */
data class ImportState(
    val phase: ImportPhase = ImportPhase.Idle,
    val name: String = "",
    val done: Int = 0,
    val total: Int = 0,
    val matched: Int = 0,
    val message: String = "",
    val playlistId: String? = null,
    val playlistCount: Int = 0,
    val cover: String? = null,
)

data class QueueItem(val index: Int, val title: String, val artist: String, val coverUrl: String?, val current: Boolean, val id: String = "")
/** Stream video-saja (tanpa audio) yang dipakai mode Video. [userAgent] harus sama dengan client Innertube yang membuat URL-nya. */
data class VideoStream(val url: String, val height: Int, val userAgent: String?)
data class PlayerUi(
    val track: Track? = null,
    val isPlaying: Boolean = false,
    val positionMs: Long = 0,
    val durationMs: Long = 1,
    val liked: Boolean = false,
    val shuffle: Boolean = false,
    val repeat: Boolean = false,
)

/**
 * JEMBATAN ke Metrolist. Implementasikan pakai kode Metrolist:
 *  player        -> PlayerConnection (ExoPlayer / MediaSession)
 *  search        -> YouTube.search(...) dari modul :innertube
 *  home/library  -> YouTube.home() / MusicDatabase (Room)
 *  lyrics        -> LyricsHelper (LrcLib / KuGou)
 */
interface MusicBridge {
    val player: StateFlow<PlayerUi>
    val madeForYou: StateFlow<List<PlaylistItem>>
    val recentlyPlayed: StateFlow<List<Track>>
    val library: StateFlow<List<PlaylistItem>>
    val trending: StateFlow<List<Track>>
    val queue: StateFlow<List<QueueItem>>
    val homeShelves: StateFlow<List<Shelf>>
    val downloadStates: StateFlow<Map<String, Int>>
    fun download(tracks: List<Track>)
    fun removeDownload(track: Track)
    val queueTitle: StateFlow<String?>
    suspend fun search(query: String): List<Track>
    suspend fun playlistTracks(id: String): List<Track>
    /** Info + lagu populer sebuah artis (butuh internet). null = tidak ketemu / gagal. */
    suspend fun artistInfo(name: String): ArtistInfo? = null
    /** Ringkasan riwayat dengar untuk Music DNA / Taste Evolution. null = belum ada riwayat. */
    suspend fun tasteData(): TasteData? = null
    suspend fun lyrics(): String?
    /** Lirik mentah (format LRC bila tersinkron, lengkap dengan cap waktu). null = tidak tersedia. */
    suspend fun lyricsRaw(): String? = null
    fun createPlaylist(name: String)
    fun play(track: Track)
    fun playTracks(tracks: List<Track>, start: Int = 0, shuffle: Boolean = false, radio: Boolean = false)
    fun playQueueIndex(index: Int)
    fun togglePlay()
    fun next()
    fun previous()
    fun seekTo(ms: Long)
    fun toggleLike()
    fun toggleShuffle()
    fun toggleRepeat()
    val sleepTimerEndsAt: StateFlow<Long?>
    fun setSleepTimer(minutes: Int?)
    fun audioSessionId(): Int
    fun clearHistory()
    /** Muat ulang semua rak Home & Top Songs (juga jalan otomatis tiap 30 menit). */
    fun refreshHome()

    // --- Import playlist dari luar (Spotify, Deezer, YouTube, CSV/JSON/M3U/TXT) ---
    val importState: StateFlow<ImportState>
    fun importFromUrl(url: String)
    fun importFromText(defaultName: String, text: String)
    fun cancelImport()
    fun resetImport()

    // --- Antrean: transisi mulus & rekomendasi otomatis ---
    /** Smart Mix: lagu rekomendasi disisipkan otomatis ke antrean (2 lagu kamu, 1 rekomendasi). */
    val smartMix: StateFlow<Boolean>
    fun setSmartMix(on: Boolean)
    /** id lagu di antrean yang berasal dari rekomendasi Smart Mix (untuk diberi tanda). */
    val smartIds: StateFlow<Set<String>>
    /** Durasi fade antar lagu dalam detik; 0 = mati. */
    val crossfadeSec: StateFlow<Int>
    fun setCrossfade(sec: Int)
    fun removeFromQueue(index: Int)
    fun playNextInQueue(index: Int)
    fun clearUpcoming()
    fun playbackSpeed(): Float
    fun setPlaybackSpeed(speed: Float)

    /** Player audio utama; dipakai mode Video sebagai acuan posisi. null = tidak tersedia. */
    fun mainPlayer(): androidx.media3.common.Player? = null

    /** Cari stream video-saja dengan tinggi <= [maxHeight] (atau yang terendah yang ada). null kalau gagal. */
    suspend fun videoStream(videoId: String, maxHeight: Int): VideoStream? = null
}
