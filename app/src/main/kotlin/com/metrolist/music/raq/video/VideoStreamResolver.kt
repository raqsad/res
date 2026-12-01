package com.metrolist.music.raq.video

import com.metrolist.innertube.YouTube
import com.metrolist.innertube.models.YouTubeClient
import com.metrolist.music.raq.ui.VideoStream

/**
 * Mengambil stream video-saja lewat Innertube yang sudah ada di project.
 *
 * PERHATIAN: bagian ini ditulis tanpa bisa melihat modul :innertube (tidak ikut di zip). Nama yang dipakai:
 * YouTube.player(videoId, client = ...), PlayerResponse.streamingData.adaptiveFormats, serta field
 * Format.url / mimeType / height dan YouTubeClient.IOS / .userAgent. Kalau ada yang berbeda di fork-mu,
 * cukup sesuaikan file ini; bagian lain tidak bergantung pada Innertube.
 */
object VideoStreamResolver {
    suspend fun resolve(videoId: String, maxHeight: Int): VideoStream? {
        val client = YouTubeClient.IOS // client yang mengembalikan URL langsung (tanpa cipher)
        val response = YouTube.player(videoId, client = client).getOrNull() ?: return null
        val videoOnly = response.streamingData?.adaptiveFormats.orEmpty()
            .filter { it.mimeType.startsWith("video/") && it.height != null && !it.url.isNullOrBlank() }
        if (videoOnly.isEmpty()) return null

        // mp4/avc1 didekode hardware di hampir semua HP; VP9/AV1 boros baterai di HP kelas bawah.
        val preferred = videoOnly.filter { it.mimeType.startsWith("video/mp4") }.ifEmpty { videoOnly }
        val best = preferred.filter { (it.height ?: 0) <= maxHeight }.maxByOrNull { it.height ?: 0 }
            ?: preferred.minByOrNull { it.height ?: Int.MAX_VALUE }
            ?: return null
        return VideoStream(url = best.url!!, height = best.height ?: 0, userAgent = client.userAgent)
    }
}
