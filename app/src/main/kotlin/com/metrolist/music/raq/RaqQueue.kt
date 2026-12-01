package com.metrolist.music.raq

import androidx.media3.common.MediaItem
import com.metrolist.innertube.YouTube
import com.metrolist.innertube.models.WatchEndpoint
import com.metrolist.music.extensions.toMediaItem
import com.metrolist.music.models.MediaMetadata
import com.metrolist.music.playback.queues.Queue
import kotlinx.coroutines.Dispatchers.IO
import kotlinx.coroutines.withContext

/**
 * Antrean autoplay ala Spotify/YouTube Music:
 * lagu yang dipilih + sisa daftar (hasil search / rak Home) dulu, lalu otomatis lanjut ke lagu-lagu
 * serupa (radio YouTube Music dari lagu yang dipilih). Halaman radio dimuat otomatis oleh pemutar saat antrean hampir habis.
 */
class RaqQueue(
    private val title: String,
    private val seed: List<MediaItem>,
    radioId: String,
    override val preloadItem: MediaMetadata?,
) : Queue {
    private var endpoint = WatchEndpoint(videoId = radioId, playlistId = "RDAMVM$radioId")
    private var continuation: String? = null
    private var started = false
    private var failures = 0
    private val seen = seed.map { it.mediaId }.toMutableSet()

    override suspend fun getInitialStatus(): Queue.Status = Queue.Status(title, seed, 0)

    override fun hasNextPage(): Boolean = failures < 3 && (!started || continuation != null)

    override suspend fun nextPage(): List<MediaItem> = withContext(IO) {
        try {
            val r = YouTube.next(endpoint, continuation).getOrThrow()
            started = true
            endpoint = r.endpoint
            continuation = r.continuation
            r.items.map { it.toMediaItem() }.filter { seen.add(it.mediaId) }
        } catch (e: Exception) {
            failures++
            emptyList()
        }
    }
}
