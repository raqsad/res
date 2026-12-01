package com.metrolist.music.raq

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext

/** Penyimpanan pengaturan khusus UI RaqMusic (SharedPreferences "raq_ui"). */
object RaqPrefs {
    const val FILE = "raq_ui"
    const val AUTO_LYRICS = "auto_lyrics"
    const val STARTUP_TAB = "startup_tab"
    const val ISLAND_SCALE = "island_scale"
    const val ISLAND_LONG = "island_long"
    const val ISLAND_POS = "island_pos" // 0 = rapat atas, 1 = normal

    fun recentSearches(ctx: Context): List<String> =
        of(ctx).getString("recent_searches", "")?.split("\n")?.filter { it.isNotBlank() } ?: emptyList()

    fun addRecentSearch(ctx: Context, q: String) {
        val t = q.trim()
        if (t.length < 2) return
        val l = (listOf(t) + recentSearches(ctx).filter { !it.equals(t, true) }).take(10)
        of(ctx).edit().putString("recent_searches", l.joinToString("\n")).apply()
    }

    fun clearRecentSearches(ctx: Context) {
        of(ctx).edit().remove("recent_searches").apply()
    }

    /** Momen favorit: posisi (ms) yang ditandai per lagu. */
    fun moments(ctx: Context, id: String): List<Long> =
        of(ctx).getString("moment_$id", "")?.split(",")?.mapNotNull { it.toLongOrNull() }?.sorted() ?: emptyList()

    fun addMoment(ctx: Context, id: String, ms: Long) {
        val l = (moments(ctx, id) + ms).distinct().sorted().takeLast(20)
        of(ctx).edit().putString("moment_$id", l.joinToString(",")).apply()
    }

    fun clearMoments(ctx: Context, id: String) {
        of(ctx).edit().remove("moment_$id").apply()
    }

    fun of(ctx: Context): SharedPreferences = ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE)
}

private class PersistedState<T>(initial: T, private val save: (T) -> Unit) : MutableState<T> {
    private val state = mutableStateOf(initial)
    override var value: T
        get() = state.value
        set(v) {
            state.value = v
            save(v)
        }

    override fun component1(): T = value
    override fun component2(): (T) -> Unit = { value = it }
}

@Composable
fun rememberRaqBool(key: String, default: Boolean): MutableState<Boolean> {
    val p = RaqPrefs.of(LocalContext.current)
    return remember(key) { PersistedState(p.getBoolean(key, default)) { p.edit().putBoolean(key, it).apply() } }
}

@Composable
fun rememberRaqString(key: String, default: String): MutableState<String> {
    val p = RaqPrefs.of(LocalContext.current)
    return remember(key) { PersistedState(p.getString(key, default) ?: default) { p.edit().putString(key, it).apply() } }
}
