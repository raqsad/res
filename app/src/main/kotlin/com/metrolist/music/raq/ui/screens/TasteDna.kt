package com.metrolist.music.raq.ui.screens

import com.metrolist.music.raq.ui.MonthArtist
import com.metrolist.music.raq.ui.TasteData
import kotlin.math.roundToInt

class DnaTrait(val name: String, val value: Int, val blurb: String)
class Dna(val traits: List<DnaTrait>, val archetype: String, val code: String, val peakHour: Int)

/** Menghitung "sidik jari selera" dari riwayat dengar. Semua nilai 0-100. */
object TasteDna {
    private fun pct(x: Double, lo: Int = 4) = x.roundToInt().coerceIn(lo, 100)

    fun from(t: TasteData): Dna {
        val plays = t.plays.coerceAtLeast(1)
        val explorer = pct(t.artists.toDouble() / plays * 300)
        val top3 = t.topArtists.take(3).sumOf { it.plays }.toDouble() / plays
        val loyal = pct(top3 * 160)
        val night = (22..23).sumOf { t.hours[it] } + (0..4).sumOf { t.hours[it] }
        val owl = pct(night.toDouble() / plays * 220)
        val avgRepeat = t.plays.toDouble() / t.songs.coerceAtLeast(1)
        val repeater = pct((avgRepeat - 1) / 3.0 * 100)
        val steady = pct(t.activeDays.toDouble() / t.spanDays.coerceAtLeast(1) * 130)

        val traits = listOf(
            DnaTrait("Penjelajah", explorer, "Seberapa sering kamu mencoba artis baru."),
            DnaTrait("Setia", loyal, "Seberapa kuat kamu menempel pada artis favorit."),
            DnaTrait("Burung Hantu", owl, "Porsi lagu yang kamu dengar larut malam (22.00-04.59)."),
            DnaTrait("Pengulang", repeater, "Seberapa sering satu lagu kamu putar berulang."),
            DnaTrait("Rutin", steady, "Seberapa teratur kamu mendengarkan dari hari ke hari."),
        )
        val ranked = traits.sortedByDescending { it.value }
        val archetype = ranked[0].name + " \u00B7 " + ranked[1].name
        val code = "RQ-" + traits.joinToString("") { (it.value * 9 / 100).coerceIn(0, 9).toString() }
        val peak = t.hours.indices.maxByOrNull { t.hours[it] } ?: 0
        return Dna(traits, archetype, code, peak)
    }

    /** Taste Evolution: seberapa berubah 5 artis teratas bulan ini dibanding bulan sebelumnya (0-100). */
    fun shift(prev: List<MonthArtist>, cur: List<MonthArtist>): Int {
        val a = prev.take(5).map { it.name }.toSet(); val b = cur.take(5).map { it.name }.toSet()
        if (a.isEmpty() || b.isEmpty()) return 0
        val union = (a union b).size.toDouble()
        return ((1 - (a intersect b).size / union) * 100).roundToInt()
    }
}
