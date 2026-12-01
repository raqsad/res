package com.metrolist.music.raq

import android.content.Context
import com.metrolist.music.raq.ui.Track
import org.json.JSONArray
import org.json.JSONObject

/**
 * Statistik dengar milik RaqMusic (Music Wrapped). Dihitung sendiri dari pemutaran sejak fitur ini aktif,
 * disimpan di SharedPreferences "raq_ui". Satu "putaran" dihitung bila lagu didengar >= 30 detik.
 */
object WrappedStore {
    class Entry(val id: String, var title: String, var artist: String, var cover: String?, var plays: Int, var sec: Long)

    private const val KEY = "wrapped_stats"
    private const val SINCE = "wrapped_since"
    private var cache: LinkedHashMap<String, Entry>? = null
    private var dirty = 0

    private fun map(ctx: Context): LinkedHashMap<String, Entry> = cache ?: run {
        val m = LinkedHashMap<String, Entry>()
        runCatching {
            val arr = JSONArray(RaqPrefs.of(ctx).getString(KEY, "[]"))
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                m[o.getString("id")] = Entry(o.getString("id"), o.optString("t"), o.optString("a"), o.optString("c").ifEmpty { null }, o.optInt("p"), o.optLong("s"))
            }
        }
        cache = m
        m
    }

    @Synchronized
    fun add(ctx: Context, t: Track, sec: Long, countPlay: Boolean) {
        val p = RaqPrefs.of(ctx)
        if (!p.contains(SINCE)) p.edit().putLong(SINCE, System.currentTimeMillis()).apply()
        val e = map(ctx).getOrPut(t.id) { Entry(t.id, t.title, t.artist, t.coverUrl, 0, 0) }
        e.title = t.title; e.artist = t.artist; e.cover = t.coverUrl ?: e.cover
        e.sec += sec
        if (countPlay) e.plays++
        if (++dirty >= 15) flush(ctx)
    }

    @Synchronized
    fun flush(ctx: Context) {
        val m = cache ?: return
        val arr = JSONArray()
        m.values.forEach { arr.put(JSONObject().put("id", it.id).put("t", it.title).put("a", it.artist).put("c", it.cover ?: "").put("p", it.plays).put("s", it.sec)) }
        RaqPrefs.of(ctx).edit().putString(KEY, arr.toString()).apply()
        dirty = 0
    }

    @Synchronized
    fun all(ctx: Context): List<Entry> = map(ctx).values.toList()

    fun since(ctx: Context): Long = RaqPrefs.of(ctx).getLong(SINCE, 0L)

    @Synchronized
    fun reset(ctx: Context) {
        cache = LinkedHashMap(); dirty = 0
        RaqPrefs.of(ctx).edit().remove(KEY).remove(SINCE).apply()
    }
}
