package com.metrolist.music.raq.importer

import org.json.JSONArray
import org.json.JSONObject

/** Satu lagu dari sumber luar. [artist] kosong = baris teks bebas (mis. "Artis - Judul"), dicari apa adanya. */
data class ImportedTrack(val title: String, val artist: String = "")

data class ImportedList(val name: String, val tracks: List<ImportedTrack>)

/** Kandidat hasil pencarian (dipisah dari tipe YouTube supaya bagian ini bisa diuji sendiri). */
data class Cand(val title: String, val artists: String, val ref: Any? = null)

/** Pembaca format: CSV (Exportify, TuneMyMusic, Soundiiz, dll.), JSON (termasuk ekspor data Spotify), M3U, dan teks biasa. */
object ImportParsers {

    // ------------------------------------------------------------------------------------------ link
    enum class Kind { SPOTIFY, DEEZER, YOUTUBE, UNKNOWN }

    fun kindOf(url: String): Kind {
        val u = url.lowercase()
        return when {
            "spotify" in u -> Kind.SPOTIFY
            "deezer" in u -> Kind.DEEZER
            "youtube.com" in u || "youtu.be" in u || "music.youtube" in u -> Kind.YOUTUBE
            else -> Kind.UNKNOWN
        }
    }

    /** Hasil: pasangan (jenis, id), jenis = playlist | album. Mendukung link web dan "spotify:playlist:ID". */
    fun spotifyRef(url: String): Pair<String, String>? {
        Regex("(playlist|album)[/:]([A-Za-z0-9]{10,})").find(url)?.let { return it.groupValues[1] to it.groupValues[2] }
        return null
    }

    fun deezerPlaylistId(url: String): String? = Regex("playlist/(\\d+)").find(url)?.groupValues?.get(1)

    fun youtubeListId(url: String): String? = Regex("[?&]list=([A-Za-z0-9_-]+)").find(url)?.groupValues?.get(1)

    // ------------------------------------------------------------------------------------------ Spotify embed
    /** Membaca halaman embed Spotify (open.spotify.com/embed/...). Tanpa login, maksimal sekitar 100 lagu. */
    fun spotifyEmbed(html: String): ImportedList? {
        val json = Regex("<script id=\"__NEXT_DATA__\"[^>]*>(.*?)</script>", RegexOption.DOT_MATCHES_ALL).find(html)?.groupValues?.get(1)
        if (json != null) runCatching {
            val root = JSONObject(json)
            val entity = findObjectWith(root, "trackList")
            val arr = entity?.optJSONArray("trackList")
            if (entity != null && arr != null) {
                val tracks = (0 until arr.length()).mapNotNull { i ->
                    val o = arr.optJSONObject(i) ?: return@mapNotNull null
                    val t = o.optString("title").trim()
                    if (t.isEmpty()) null else ImportedTrack(t, cleanArtist(o.optString("subtitle")))
                }
                if (tracks.isNotEmpty()) return ImportedList(entity.optString("name").ifBlank { entity.optString("title") }.ifBlank { "Playlist Spotify" }, tracks)
            }
        }
        // Cadangan kalau struktur halaman berubah: ambil pasangan "title"/"subtitle" langsung dari teks.
        val pairs = Regex("\"title\":\"((?:[^\"\\\\]|\\\\.)*)\",\"subtitle\":\"((?:[^\"\\\\]|\\\\.)*)\"").findAll(html)
            .map { ImportedTrack(unescape(it.groupValues[1]), cleanArtist(unescape(it.groupValues[2]))) }.filter { it.title.isNotBlank() }.toList()
        if (pairs.isEmpty()) return null
        val name = Regex("<title>(.*?)</title>", RegexOption.DOT_MATCHES_ALL).find(html)?.groupValues?.get(1)
            ?.substringBefore(" | ")?.substringBefore(" - ")?.trim().orEmpty().ifBlank { "Playlist Spotify" }
        return ImportedList(name, pairs.distinct())
    }

    private fun cleanArtist(s: String) = s.replace('\u00A0', ' ').trim()

    private fun unescape(s: String): String = runCatching { JSONObject("{\"v\":\"$s\"}").getString("v") }.getOrDefault(s)

    private fun findObjectWith(node: Any?, key: String): JSONObject? {
        when (node) {
            is JSONObject -> {
                if (node.has(key)) return node
                val keys = node.keys()
                while (keys.hasNext()) findObjectWith(node.opt(keys.next()), key)?.let { return it }
            }
            is JSONArray -> for (i in 0 until node.length()) findObjectWith(node.opt(i), key)?.let { return it }
        }
        return null
    }

    // ------------------------------------------------------------------------------------------ teks / file
    /** Satu file bisa berisi banyak playlist (mis. ekspor data Spotify). Mengembalikan daftar kosong kalau tidak terbaca. */
    fun parseText(defaultName: String, raw: String): List<ImportedList> {
        val text = raw.removePrefix("\uFEFF").trim()
        if (text.isEmpty()) return emptyList()
        val out = when {
            text.startsWith("[") || text.startsWith("{") -> runCatching { parseJson(defaultName, text) }.getOrNull() ?: emptyList()
            text.startsWith("#EXTM3U") || text.contains("#EXTINF") -> listOf(parseM3u(defaultName, text))
            looksLikeCsv(text) -> listOf(parseCsv(defaultName, text))
            else -> listOf(parseLines(defaultName, text))
        }
        return out.filter { it.tracks.isNotEmpty() }
    }

    private fun looksLikeCsv(text: String): Boolean {
        val first = text.lineSequence().firstOrNull().orEmpty()
        return first.count { it == ',' } >= 1 || first.count { it == ';' } >= 1 || first.count { it == '\t' } >= 1
    }

    // --- baris bebas
    private fun parseLines(name: String, text: String): ImportedList {
        val tracks = text.lineSequence().map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") && !it.startsWith("//") }
            .map { it.replace(Regex("^\\d+[.)]\\s+"), "").trim() }
            .filter { it.isNotEmpty() }.map { ImportedTrack(it) }.toList()
        return ImportedList(name, tracks)
    }

    // --- M3U
    private fun parseM3u(name: String, text: String): ImportedList {
        val tracks = mutableListOf<ImportedTrack>()
        text.lineSequence().map { it.trim() }.forEach { l ->
            if (l.startsWith("#EXTINF:")) {
                val title = l.substringAfter(',', "").trim()
                if (title.isNotEmpty()) tracks += ImportedTrack(title)
            }
        }
        return ImportedList(name, tracks)
    }

    // --- CSV
    private val titleKeys = listOf("trackname", "tracktitle", "songname", "songtitle", "title", "song", "track", "name")
    private val artistKeys = listOf("artistnames", "artistname", "artists", "artist", "performer", "creator")

    private fun norm(s: String) = s.lowercase().filter { it.isLetterOrDigit() }

    private fun splitCsv(text: String): List<List<String>> {
        val head = text.lineSequence().firstOrNull().orEmpty()
        val delim = listOf(',', ';', '\t').maxByOrNull { d -> head.count { it == d } } ?: ','
        val rows = mutableListOf<List<String>>()
        var row = mutableListOf<String>()
        val cell = StringBuilder()
        var q = false
        var i = 0
        while (i < text.length) {
            val c = text[i]
            when {
                q && c == '"' && i + 1 < text.length && text[i + 1] == '"' -> { cell.append('"'); i++ }
                c == '"' -> q = !q
                !q && c == delim -> { row.add(cell.toString()); cell.setLength(0) }
                !q && (c == '\n' || c == '\r') -> {
                    if (c == '\r' && i + 1 < text.length && text[i + 1] == '\n') i++
                    row.add(cell.toString()); cell.setLength(0)
                    if (row.any { it.isNotBlank() }) rows.add(row)
                    row = mutableListOf()
                }
                else -> cell.append(c)
            }
            i++
        }
        if (cell.isNotEmpty() || row.isNotEmpty()) { row.add(cell.toString()); if (row.any { it.isNotBlank() }) rows.add(row) }
        return rows
    }

    private fun parseCsv(name: String, text: String): ImportedList {
        val rows = splitCsv(text)
        if (rows.isEmpty()) return ImportedList(name, emptyList())
        val header = rows.first().map { norm(it) }
        val ti = titleKeys.firstNotNullOfOrNull { k -> header.indexOf(k).takeIf { it >= 0 } }
        val ai = artistKeys.firstNotNullOfOrNull { k -> header.indexOf(k).takeIf { it >= 0 } }
        val (data, tCol, aCol) = if (ti != null) Triple(rows.drop(1), ti, ai) else Triple(rows, 0, if ((rows.first().size) >= 2) 1 else null)
        val tracks = data.mapNotNull { r ->
            val t = r.getOrNull(tCol)?.trim().orEmpty()
            if (t.isEmpty()) null
            else ImportedTrack(t, aCol?.let { r.getOrNull(it) }?.replace(';', ' ')?.trim().orEmpty())
        }
        return ImportedList(name, tracks)
    }

    // --- JSON
    private val jTitle = listOf("trackName", "track_name", "title", "name", "track", "song", "songName")
    private val jArtist = listOf("artistName", "artist_name", "artist", "artists", "creator", "author")
    private val jLists = listOf("items", "tracks", "songs", "data")

    private fun parseJson(defaultName: String, text: String): List<ImportedList> {
        val root: Any = if (text.startsWith("[")) JSONArray(text) else JSONObject(text)
        if (root is JSONArray) return listOf(ImportedList(defaultName, tracksOf(root)))
        root as JSONObject
        root.optJSONArray("playlists")?.let { pls ->
            return (0 until pls.length()).mapNotNull { i ->
                val p = pls.optJSONObject(i) ?: return@mapNotNull null
                val arr = jLists.firstNotNullOfOrNull { p.optJSONArray(it) } ?: return@mapNotNull null
                ImportedList(p.optString("name").ifBlank { "$defaultName ${i + 1}" }, tracksOf(arr))
            }
        }
        val arr = jLists.firstNotNullOfOrNull { root.optJSONArray(it) } ?: return emptyList()
        return listOf(ImportedList(root.optString("name").ifBlank { root.optString("title") }.ifBlank { defaultName }, tracksOf(arr)))
    }

    private fun tracksOf(arr: JSONArray): List<ImportedTrack> = (0 until arr.length()).mapNotNull { i ->
        when (val it = arr.opt(i)) {
            is String -> if (it.isBlank()) null else ImportedTrack(it.trim())
            is JSONObject -> trackOf(it)
            else -> null
        }
    }

    private fun trackOf(o0: JSONObject): ImportedTrack? {
        var o = o0
        // Ekspor Spotify membungkus lagu di dalam "track": {...}
        o.optJSONObject("track")?.let { o = it }
        val t = jTitle.firstNotNullOfOrNull { k -> o.optString(k, "").takeIf { it.isNotBlank() && o.opt(k) !is JSONObject && o.opt(k) !is JSONArray } } ?: return null
        val a = jArtist.firstNotNullOfOrNull { k ->
            when (val v = o.opt(k)) {
                is String -> v.takeIf { it.isNotBlank() }
                is JSONArray -> (0 until v.length()).mapNotNull { j -> (v.opt(j) as? String) ?: (v.opt(j) as? JSONObject)?.optString("name") }.filter { it.isNotBlank() }.joinToString(" ").ifBlank { null }
                is JSONObject -> v.optString("name").ifBlank { null }
                else -> null
            }
        }.orEmpty()
        return ImportedTrack(t.trim(), a.trim())
    }

    // ------------------------------------------------------------------------------------------ pencocokan
    private val variantWords = listOf("live", "remix", "karaoke", "instrumental", "sped up", "slowed", "cover", "tribute", "8d", "nightcore")
    private val noise = setOf("feat", "ft", "featuring", "remastered", "remaster", "version", "official", "video", "audio", "lyrics", "explicit", "original", "radio", "edit")

    fun tokens(s: String): Set<String> =
        s.lowercase().replace(Regex("\\(.*?\\)|\\[.*?\\]"), " ").replace(Regex("[^\\p{L}\\p{N}]+"), " ")
            .split(' ').filter { it.isNotBlank() && it !in noise }.toSet()

    /** Pilih kandidat terbaik untuk [want], atau null kalau tidak ada yang cukup mirip. */
    fun pick(cands: List<Cand>, want: ImportedTrack): Cand? {
        if (cands.isEmpty()) return null
        val w = tokens(want.title)
        if (w.isEmpty()) return null
        if (want.artist.isBlank()) {
            // Baris bebas: judul kandidat harus "terkandung" di baris yang dicari.
            return cands.take(5).map { c -> c to (tokens(c.title).let { ct -> if (ct.isEmpty()) 0f else ct.count { it in w }.toFloat() / ct.size }) }
                .filter { it.second >= 0.5f }.maxByOrNull { it.second }?.first
        }
        val wa = tokens(want.artist)
        return cands.take(5).mapNotNull { c ->
            val ct = tokens(c.title)
            val t = w.count { it in ct }.toFloat() / w.size
            val ca = tokens(c.artists)
            val a = if (wa.isEmpty()) 1f else (wa.count { it in ca }.toFloat() / wa.size)
            if (t >= 0.5f && (a > 0f || t >= 1f)) {
                var score = t * 2 + a
                if (c.title.trim().equals(want.title.trim(), ignoreCase = true)) score += 0.5f   // judul persis
                val extra = variantWords.any { v -> v in c.title.lowercase() && v !in want.title.lowercase() }
                if (extra) score -= 1f                                                              // live / remix / karaoke, dll.
                c to score
            } else null
        }.maxByOrNull { it.second }?.first
    }
}
