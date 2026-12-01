package com.metrolist.music.raq

import android.content.Context
import androidx.compose.runtime.mutableStateOf

/** Bagian-bagian di layar Home yang bisa diatur urutan & tampil/sembunyinya oleh pengguna. */
enum class HomeSection(val key: String) {
    Quick("quick"),
    Hero("hero"),
    TopArtists("top_artists"),
    TopSongs("top_songs"),
    Moods("moods"),
    Recent("recent"),
    Playlists("playlists"),
    Shelves("shelves"),
}

/** [order] = urutan semua bagian (dari atas ke bawah), [hidden] = bagian yang disembunyikan. */
data class HomeLayout(val order: List<HomeSection>, val hidden: Set<HomeSection>) {
    fun visible(): List<HomeSection> = order.filter { it !in hidden }

    fun moved(section: HomeSection, delta: Int): HomeLayout {
        val i = order.indexOf(section)
        val j = i + delta
        if (i < 0 || j !in order.indices) return this
        val l = order.toMutableList()
        l[i] = l[j]; l[j] = section
        return copy(order = l)
    }

    fun toggled(section: HomeSection): HomeLayout =
        copy(hidden = if (section in hidden) hidden - section else hidden + section)

    companion object {
        val Default = HomeLayout(HomeSection.values().toList(), emptySet())
    }
}

/** Penyimpanan layout Home di RaqPrefs. [version] berubah tiap simpan, supaya Home & editor ikut ter-refresh. */
object HomeLayoutStore {
    private const val K_ORDER = "home_order"
    private const val K_HIDDEN = "home_hidden"
    val version = mutableStateOf(0)

    fun load(ctx: Context): HomeLayout {
        val p = RaqPrefs.of(ctx)
        val byKey = HomeSection.values().associateBy { it.key }
        val saved = p.getString(K_ORDER, null)?.split(",")?.mapNotNull { byKey[it.trim()] }?.distinct().orEmpty()
        // Bagian baru (dari update app) otomatis ditaruh di bawah.
        val order = saved + HomeSection.values().filter { it !in saved }
        val hidden = p.getString(K_HIDDEN, "")?.split(",")?.mapNotNull { byKey[it.trim()] }?.toSet().orEmpty()
        return HomeLayout(order, hidden)
    }

    fun save(ctx: Context, l: HomeLayout) {
        RaqPrefs.of(ctx).edit()
            .putString(K_ORDER, l.order.joinToString(",") { it.key })
            .putString(K_HIDDEN, l.hidden.joinToString(",") { it.key })
            .apply()
        version.value++
    }

    fun reset(ctx: Context) {
        RaqPrefs.of(ctx).edit().remove(K_ORDER).remove(K_HIDDEN).apply()
        version.value++
    }
}
