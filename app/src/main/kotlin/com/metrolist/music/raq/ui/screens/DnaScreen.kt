package com.metrolist.music.raq.ui.screens

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.foundation.Image
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.withContext
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import android.widget.Toast
import com.metrolist.music.raq.RaqPrefs
import com.metrolist.music.raq.ui.Track
import kotlinx.coroutines.delay
import org.json.JSONArray
import org.json.JSONObject
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.metrolist.music.raq.ui.MusicBridge
import com.metrolist.music.raq.ui.TasteData
import com.metrolist.music.raq.ui.components.*
import com.metrolist.music.raq.ui.theme.*

/** Muat cover dari cache/jaringan Coil sebagai Bitmap biasa (bukan hardware) agar bisa digambar di Canvas. */
private suspend fun loadCover(ctx: Context, url: String?): Bitmap? = if (url == null) null else runCatching {
    val req = ImageRequest.Builder(ctx).data(url).size(360, 360).allowHardware(false).build()
    (ctx.imageLoader.execute(req) as? SuccessResult)?.image?.toBitmap()
}.getOrNull()

private const val PICK_KEY = "dna_songs"

private fun loadPicked(ctx: Context): List<Track> = runCatching {
    val a = JSONArray(RaqPrefs.of(ctx).getString(PICK_KEY, "[]"))
    (0 until a.length()).map { val o = a.getJSONObject(it); Track(o.optString("id"), o.getString("t"), o.optString("a"), o.optString("c").ifEmpty { null }) }
}.getOrDefault(emptyList())

private fun savePicked(ctx: Context, l: List<Track>) {
    val a = JSONArray()
    l.forEach { a.put(JSONObject().put("id", it.id).put("t", it.title).put("a", it.artist).put("c", it.coverUrl ?: "")) }
    RaqPrefs.of(ctx).edit().putString(PICK_KEY, a.toString()).apply()
}

private val MonthNames = listOf("Jan", "Feb", "Mar", "Apr", "Mei", "Jun", "Jul", "Agu", "Sep", "Okt", "Nov", "Des")
private fun monthLabel(key: String): String {
    val p = key.split("-")
    val m = p.getOrNull(1)?.toIntOrNull()?.minus(1) ?: return key
    return "${MonthNames.getOrElse(m) { "?" }} ${p[0]}"
}

/** Music DNA + Taste Evolution. Semua dihitung di HP dari riwayat dengar; tidak ada data yang dikirim ke mana pun. */
@Composable
fun DnaScreen(bridge: MusicBridge, onBack: () -> Unit) {
    val ctx = LocalContext.current
    var data by remember { mutableStateOf<TasteData?>(null) }
    var loading by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) { data = runCatching { bridge.tasteData() }.getOrNull(); loading = false }

    Column(Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 170.dp)) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Icon(Icons.Filled.ChevronLeft, null, tint = Color.White, modifier = Modifier.align(Alignment.CenterStart).size(30.dp).press { onBack() })
            Text("Music DNA", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
        }
        Spacer(Modifier.height(20.dp))
        val t = data
        when {
            loading -> Box(Modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            t == null || t.plays < 5 -> Text(
                "Belum cukup riwayat dengar. Putar beberapa lagu (minimal 30 detik per lagu), lalu buka halaman ini lagi.",
                color = Color.White.copy(.65f), fontSize = 15.sp,
            )
            else -> {
                val t = t!!
                val dna = remember(t) { TasteDna.from(t) }
                var paletteIdx by remember { mutableStateOf(0) }
                // Cover lagu top dimuat sekali; kartu digambar di thread latar supaya UI tetap lancar.
                // Lagu di kartu: pilihan pengguna (maks 4), atau otomatis 4 lagu yang paling sering diputar.
                val picked = remember { mutableStateListOf<Track>().apply { addAll(loadPicked(ctx)) } }
                val autoTracks = remember(t) { t.topSongs.map { Track("", it.title, it.artist, it.coverUrl) } }
                val cardTracks: List<Track> = if (picked.isNotEmpty()) picked.toList() else autoTracks.take(4)
                var songs by remember { mutableStateOf<List<CardSong>>(emptyList()) }
                LaunchedEffect(cardTracks) {
                    songs = withContext(Dispatchers.IO) {
                        cardTracks.take(4).map { s -> async { CardSong(s.title, s.artist, loadCover(ctx.applicationContext, s.coverUrl)) } }.awaitAll()
                    }
                }
                var card by remember { mutableStateOf<Bitmap?>(null) }
                LaunchedEffect(dna, paletteIdx, songs) {
                    card = withContext(Dispatchers.Default) { DnaCard.render(dna, WrappedCard.palettes[paletteIdx], songs) }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    WrappedCard.palettes.forEachIndexed { i, p ->
                        Box(
                            Modifier.size(if (i == paletteIdx) 38.dp else 30.dp).clip(CircleShape)
                                .background(Brush.linearGradient(listOf(Color(p.a), Color(p.c)))).press { paletteIdx = i },
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                Box(Modifier.fillMaxWidth(0.72f).align(Alignment.CenterHorizontally).aspectRatio(9f / 16f).clip(RoundedCornerShape(24.dp)).background(Color.White.copy(.06f)), contentAlignment = Alignment.Center) {
                    val cardNow = card
                    if (cardNow != null) Image(bitmap = cardNow.asImageBitmap(), contentDescription = null, modifier = Modifier.fillMaxSize())
                    else CircularProgressIndicator()
                }
                Spacer(Modifier.height(14.dp))
                Glass(Modifier.fillMaxWidth(), radius = 26.dp, onClick = { card?.let { WrappedCard.share(ctx, it, "Bagikan Music DNA", "Gagal membagikan") } }) {
                    Text("Bagikan Music DNA", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, modifier = Modifier.align(Alignment.Center).padding(vertical = 16.dp))
                }

                // ---------------- Pilih lagu untuk kartu
                Text("Lagu di kartu", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 26.dp, bottom = 4.dp))
                Text(
                    if (picked.isEmpty()) "Otomatis: 4 lagu yang paling sering kamu putar. Pilih sendiri kalau mau." else "${picked.size}/4 lagu pilihanmu",
                    color = Color.White.copy(.6f), fontSize = 13.sp,
                )
                if (picked.isNotEmpty()) {
                    Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        picked.forEachIndexed { i, tr ->
                            Box(Modifier.size(70.dp)) {
                                Cover(tr.coverUrl, 70.dp, 12.dp)
                                Box(
                                    Modifier.align(Alignment.TopEnd).size(24.dp).clip(CircleShape).background(Color.Black.copy(.7f)).press { picked.removeAt(i); savePicked(ctx, picked) },
                                    contentAlignment = Alignment.Center,
                                ) { Icon(Icons.Filled.Close, null, tint = Color.White, modifier = Modifier.size(15.dp)) }
                            }
                        }
                    }
                }
                var adding by remember { mutableStateOf(false) }
                Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(Modifier.clip(RoundedCornerShape(18.dp)).background(Accent).press { adding = !adding }.padding(horizontal = 16.dp, vertical = 10.dp)) {
                        Text(if (adding) "Tutup" else "Pilih lagu", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    }
                    if (picked.isNotEmpty()) {
                        Box(Modifier.clip(RoundedCornerShape(18.dp)).background(Color.White.copy(.12f)).press { picked.clear(); savePicked(ctx, picked) }.padding(horizontal = 16.dp, vertical = 10.dp)) {
                            Text("Kembali otomatis", color = Color.White, fontSize = 14.sp)
                        }
                    }
                }
                if (adding) {
                    var query by remember { mutableStateOf("") }
                    var results by remember { mutableStateOf<List<Track>>(emptyList()) }
                    var searching by remember { mutableStateOf(false) }
                    LaunchedEffect(query) {
                        if (query.trim().length < 2) { results = emptyList(); return@LaunchedEffect }
                        delay(450)
                        searching = true
                        results = runCatching { bridge.search(query.trim()) }.getOrDefault(emptyList()).take(10)
                        searching = false
                    }
                    TextField(
                        value = query, onValueChange = { query = it }, singleLine = true,
                        placeholder = { Text("Cari lagu apa saja...") }, shape = RoundedCornerShape(14.dp),
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = Color.White.copy(.09f), unfocusedContainerColor = Color.White.copy(.09f),
                            focusedTextColor = Color.White, unfocusedTextColor = Color.White, cursorColor = Mint,
                            focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
                            focusedPlaceholderColor = Color.White.copy(.4f), unfocusedPlaceholderColor = Color.White.copy(.4f),
                        ),
                        modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                    )
                    val suggestions = if (query.trim().length < 2) autoTracks.take(15) else results
                    Text(
                        if (query.trim().length < 2) "Lagu yang paling sering kamu putar" else if (searching) "Mencari..." else "Hasil pencarian",
                        color = Color.White.copy(.55f), fontSize = 12.sp, modifier = Modifier.padding(top = 10.dp, bottom = 2.dp),
                    )
                    suggestions.forEach { tr ->
                        val on = picked.any { it.title == tr.title && it.artist == tr.artist }
                        Row(
                            Modifier.fillMaxWidth().press(0.98f) {
                                when {
                                    on -> Unit
                                    picked.size >= 4 -> Toast.makeText(ctx, "Maksimal 4 lagu", Toast.LENGTH_SHORT).show()
                                    else -> { picked.add(tr); savePicked(ctx, picked) }
                                }
                            }.padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Cover(tr.coverUrl, 44.dp, 8.dp)
                            Column(Modifier.padding(horizontal = 12.dp).weight(1f)) {
                                Text(tr.title, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(tr.artist, color = Color.White.copy(.6f), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            if (on) Icon(Icons.Filled.Check, null, tint = Mint, modifier = Modifier.size(22.dp))
                        }
                    }
                }

                Text("Sifat musikmu", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 26.dp, bottom = 4.dp))
                Text("Puncak dengarmu sekitar jam %02d.00".format(dna.peakHour), color = Color.White.copy(.6f), fontSize = 13.sp)
                dna.traits.forEach { tr ->
                    Column(Modifier.fillMaxWidth().padding(top = 14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(tr.name, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                            Text("${tr.value}", color = Accent, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                        }
                        Box(Modifier.padding(vertical = 6.dp).fillMaxWidth().height(6.dp).clip(CircleShape).background(Color.White.copy(.12f))) {
                            Box(Modifier.fillMaxWidth(tr.value / 100f).fillMaxHeight().background(Accent))
                        }
                        Text(tr.blurb, color = Color.White.copy(.55f), fontSize = 12.sp)
                    }
                }

                // ---------------- Taste Evolution
                Text("Taste Evolution", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 30.dp, bottom = 4.dp))
                val ms = t.months
                if (ms.size >= 2) {
                    val cur = ms.last(); val prev = ms[ms.size - 2]
                    val shift = TasteDna.shift(prev.artists, cur.artists)
                    val seen = ms.dropLast(1).flatMap { m -> m.artists.map { it.name } }.toSet()
                    val fresh = cur.artists.count { it.name !in seen }
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Brush.linearGradient(listOf(Accent, Color(0xFF5B5BD6)))).padding(18.dp)) {
                        Text("Selera berubah $shift%", color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold)
                        Text("dibanding ${monthLabel(prev.key)} (dari 5 artis teratas)", color = Color.White.copy(.85f), fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
                        Text("$fresh artis baru di ${monthLabel(cur.key)}", color = Color.White.copy(.85f), fontSize = 13.sp, modifier = Modifier.padding(top = 2.dp))
                    }
                } else {
                    Text("Perlu riwayat minimal 2 bulan untuk melihat perubahan seleramu.", color = Color.White.copy(.6f), fontSize = 13.sp)
                }
                val maxPlays = ms.maxOfOrNull { it.plays }?.coerceAtLeast(1) ?: 1
                ms.reversed().take(6).forEach { m ->
                    Column(Modifier.fillMaxWidth().padding(top = 16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(monthLabel(m.key), color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                            Text("${m.plays} putaran \u00B7 ${m.uniqueArtists} artis", color = Color.White.copy(.6f), fontSize = 12.sp)
                        }
                        Box(Modifier.padding(vertical = 6.dp).fillMaxWidth().height(6.dp).clip(CircleShape).background(Color.White.copy(.10f))) {
                            Box(Modifier.fillMaxWidth(m.plays / maxPlays.toFloat()).fillMaxHeight().background(Color(0xFF5B5BD6)))
                        }
                        Text(m.artists.take(3).joinToString(" \u00B7 ") { it.name }, color = Color.White.copy(.7f), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}
