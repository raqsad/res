package com.metrolist.music.raq.ui.components

import com.metrolist.music.R
import androidx.compose.ui.res.stringResource
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.unit.IntOffset
import kotlin.math.roundToInt
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.metrolist.music.raq.image.thumbnailBucket
import com.metrolist.music.raq.image.withThumbnailSize
import com.metrolist.music.raq.perf.EffectProfile
import com.metrolist.music.raq.perf.LocalEffectProfile
import com.metrolist.music.raq.ui.PlayerUi
import com.metrolist.music.raq.ui.theme.*

private val GlassFillBrush = Brush.verticalGradient(listOf(Color.White.copy(.18f), Color.White.copy(.06f)))
// Tepi kaca: terang di sudut kiri-atas & kanan-bawah, redup di tengah (kilau ala Liquid Glass iOS 26).
private val GlassEdgeBrush = Brush.linearGradient(listOf(Color.White.copy(.75f), Color.White.copy(.12f), Color.White.copy(.05f), Color.White.copy(.45f)))

/**
 * Liquid Glass: dasar gelap tipis (teks tetap terbaca) + isi kaca + kilau (specular) atas + kilau diagonal
 * + bayangan dalam bawah + cahaya tepi dalam + tepi bercahaya. [tint] memberi warna pada kaca (mis. Accent).
 */
fun Modifier.liquidGlass(shape: Shape, tint: Color = Color.Transparent): Modifier = composed {
    val p = LocalEffectProfile.current
    val gb = LocalGlassBackdrop.current
    val refract = com.metrolist.music.raq.perf.LocalFx.current.refraction
    when {
        gb != null && refract && tint.alpha == 0f -> Modifier.refractiveGlass(gb, shape)
        p.luxe -> Modifier.luxeGlass(shape, tint)
        p.fullGlass -> Modifier.fullGlass(shape, tint)
        else -> Modifier.simpleGlass(shape, tint)
    }
}

// Kilau diagonal (pita terang tipis) + tepi cahaya dua nada, khusus HIGH.
private val LuxeSheenBrush = Brush.linearGradient(
    0f to Color.Transparent, 0.30f to Color.Transparent, 0.38f to Color.White.copy(.07f),
    0.44f to Color.White.copy(.20f), 0.50f to Color.White.copy(.05f), 0.58f to Color.Transparent, 1f to Color.Transparent,
)
private val LuxeEdgeBrush = Brush.linearGradient(
    listOf(Color.White.copy(.95f), Color.White.copy(.20f), Color.White.copy(.06f), Color.White.copy(.30f), Color.White.copy(.70f)),
)

/** Liquid Glass versi HIGH: [fullGlass] + pita kilau diagonal, garis cahaya di sisi atas, tepi lebih tajam dan bayangan dalam lebih dalam. */
private fun Modifier.luxeGlass(shape: Shape, tint: Color): Modifier = this
    .clip(shape)
    .background(Color.Black.copy(.16f))
    .background(GlassFillBrush)
    .then(if (tint.alpha > 0f) Modifier.background(tint) else Modifier)
    .drawBehind {
        drawRect(Brush.verticalGradient(colors = listOf(Color.White.copy(.26f), Color.Transparent), startY = 0f, endY = size.height * .45f))
        drawRect(LuxeSheenBrush)
        drawRect(Brush.verticalGradient(colors = listOf(Color.Transparent, Color.Black.copy(.20f)), startY = size.height * .55f, endY = size.height))
        // garis cahaya tipis di tepi atas (memantulkan lampu)
        drawLine(Color.White.copy(.55f), Offset(size.width * .12f, 1f), Offset(size.width * .88f, 1f), 1.2f)
    }
    .border(3.dp, Color.White.copy(.06f), shape)
    .border(1.1.dp, LuxeEdgeBrush, shape)

private fun Modifier.fullGlass(shape: Shape, tint: Color): Modifier = this
    .clip(shape)
    .background(Color.Black.copy(.14f))
    .background(GlassFillBrush)
    .then(if (tint.alpha > 0f) Modifier.background(tint) else Modifier)
    .drawBehind {
        drawRect(Brush.verticalGradient(colors = listOf(Color.White.copy(.22f), Color.Transparent), startY = 0f, endY = size.height * .5f))
        drawRect(Brush.linearGradient(listOf(Color.White.copy(.16f), Color.Transparent), start = Offset.Zero, end = Offset(size.width * .6f, size.height)))
        drawRect(Brush.verticalGradient(colors = listOf(Color.Transparent, Color.Black.copy(.14f)), startY = size.height * .6f, endY = size.height))
    }
    .border(2.5.dp, Color.White.copy(.07f), shape) // cahaya tepi bagian dalam
    .border(0.9.dp, GlassEdgeBrush, shape)

/** Kaca hemat (HP tingkat Rendah): satu isi + satu garis tepi, tanpa gradien berlapis. */
private fun Modifier.simpleGlass(shape: Shape, tint: Color): Modifier = this
    .clip(shape)
    .background(Color.Black.copy(.18f))
    .background(Color.White.copy(.10f))
    .then(if (tint.alpha > 0f) Modifier.background(tint) else Modifier)
    .border(0.9.dp, Color.White.copy(.28f), shape)

/** Liquid glass: kaca transparan dengan tepi terang di atas. */
@Composable
fun Glass(modifier: Modifier = Modifier, radius: Dp = 20.dp, onClick: (() -> Unit)? = null, content: @Composable BoxScope.() -> Unit) {
    val shape = RoundedCornerShape(radius)
    val base = if (onClick != null) modifier.press(0.97f) { onClick() } else modifier
    Box(base.liquidGlass(shape), content = content)
}

/**
 * Cover album. List / mini player / grid meminta ukuran sesuai tampilan (hemat memori); layar pemutar penuh
 * memakai [fullRes] = true untuk resolusi tertinggi yang diizinkan tingkat HP (1200 / 800 / 300 px).
 */
@Composable
fun Cover(url: String?, size: Dp, radius: Dp = 14.dp, modifier: Modifier = Modifier, fullRes: Boolean = false) {
    val profile = LocalEffectProfile.current
    Box(modifier.size(size).clip(RoundedCornerShape(radius)).background(Brush.linearGradient(listOf(Color(0xFF2C2C2E), Color(0xFF1C1C1E))))) {
        if (url != null) CoverImage(url, profile, Modifier.fillMaxSize(), sizeDp = size, fullRes = fullRes)
    }
}

/** Gambar cover dengan URL berukuran benar, size() eksplisit yang sama dengan URL-nya, dan crossfade Coil. */
@Composable
fun CoverImage(url: String, profile: EffectProfile, modifier: Modifier, sizeDp: Dp?, fullRes: Boolean) {
    val ctx = LocalContext.current
    val density = LocalDensity.current.density
    val px = if (fullRes || sizeDp == null) profile.coverPx else thumbnailBucket((sizeDp.value * density).toInt(), profile.coverPx)
    val request = remember(url, px, profile.animationsEnabled) {
        ImageRequest.Builder(ctx)
            .data(url.withThumbnailSize(px))
            .size(px, px)
            .crossfade(if (profile.animationsEnabled) 300 else 0)
            .build()
    }
    AsyncImage(request, null, modifier, contentScale = ContentScale.Crop)
}

@Composable
fun SectionHeader(title: String, onSeeAll: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
        if (onSeeAll != null) Text(stringResource(R.string.ui_see_all), color = Color.White.copy(.7f), fontSize = 12.sp, modifier = Modifier.press { onSeeAll() })
    }
}

/** Header seksi dengan ikon ungu di depan judul (dipakai di halaman Search). */
@Composable
fun IconSectionHeader(icon: ImageVector, title: String, onSeeAll: (() -> Unit)? = null, seeAllLabel: String = "See all") {
    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(34.dp).clip(RoundedCornerShape(11.dp)).background(Accent.copy(.20f)), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = Accent, modifier = Modifier.size(22.dp))
        }
        Text(title, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 12.dp).weight(1f))
        if (onSeeAll != null) Row(Modifier.clip(RoundedCornerShape(8.dp)).press { onSeeAll() }.padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(seeAllLabel, color = Color.White.copy(.7f), fontSize = 14.sp)
            Icon(Icons.Filled.ChevronRight, null, tint = Color.White.copy(.7f), modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
fun MiniPlayer(
    state: PlayerUi, onToggle: () -> Unit, onOpen: () -> Unit, modifier: Modifier = Modifier,
    onNext: () -> Unit = {}, onQueue: (() -> Unit)? = null,
) {
    val t = state.track ?: return
    val frac = (state.positionMs.toFloat() / state.durationMs.coerceAtLeast(1)).coerceIn(0f, 1f)
    val shape = RoundedCornerShape(30.dp)
    Box(
        modifier.fillMaxWidth().padding(horizontal = 16.dp).press(0.97f) { onOpen() }
            .liquidGlass(shape),
    ) {
        Row(Modifier.padding(horizontal = 10.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
            Cover(t.coverUrl, 48.dp, 12.dp)
            Column(Modifier.padding(horizontal = 14.dp).weight(1f)) {
                Text(t.title, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(t.artist, color = Color.White.copy(.65f), fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            IconButton(onClick = onToggle) { Icon(if (state.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow, null, tint = Color.White, modifier = Modifier.size(30.dp)) }
            IconButton(onClick = onNext) { Icon(Icons.Filled.SkipNext, null, tint = Color.White, modifier = Modifier.size(30.dp)) }
            if (onQueue != null) IconButton(onClick = onQueue) { Icon(Icons.Filled.QueueMusic, null, tint = Color.White, modifier = Modifier.size(28.dp)) }
        }
        Box(Modifier.align(Alignment.BottomStart).padding(horizontal = 22.dp).fillMaxWidth(frac).height(2.dp).background(Violet))
    }
}

enum class Tab(val label: String, val icon: ImageVector, val active: Color) {
    Home("Home", Icons.Filled.Home, Violet),
    Search("Search", Icons.Filled.Search, Violet),
    Library("Library", Icons.Filled.LibraryMusic, Violet),
    Profile("Profile", Icons.Filled.Person, Violet),
}

/** Bar bawah ala iOS 26: kapsul kaca melayang, penanda tab berupa kaca kecil yang MELUNCUR (spring) ke tab terpilih. */
@Composable
fun BottomNav(current: Tab, onSelect: (Tab) -> Unit) {
    val shape = RoundedCornerShape(34.dp)
    val tabs = Tab.values()
    val idx by animateFloatAsState(current.ordinal.toFloat(), spring(dampingRatio = 0.72f, stiffness = 380f), label = "navIndicator")
    Box(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp).liquidGlass(shape)) {
        BoxWithConstraints(Modifier.padding(5.dp)) {
            val tabW = maxWidth / tabs.size
            val tabWPx = with(LocalDensity.current) { tabW.toPx() }
            Box(
                Modifier.offset { IntOffset((tabWPx * idx).roundToInt(), 0) }
                    .width(tabW).height(56.dp)
                    .liquidGlass(RoundedCornerShape(29.dp), tint = Color.White.copy(.10f)),
            )
            Row(Modifier.fillMaxWidth()) {
                tabs.forEach { tab ->
                    val on = tab == current
                    Column(
                        Modifier.weight(1f).height(56.dp).press(0.9f) { onSelect(tab) },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Icon(tab.icon, null, tint = if (on) tab.active else Color.White.copy(.6f), modifier = Modifier.size(24.dp))
                        Text(tab.label, fontSize = 11.sp, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal, color = if (on) tab.active else Color.White.copy(.6f))
                    }
                }
            }
        }
    }
}

@Composable
fun Chip(text: String, selected: Boolean, onClick: () -> Unit) {
    Box(Modifier.liquidGlass(RoundedCornerShape(50), tint = if (selected) Accent.copy(.78f) else Color.Transparent).press { onClick() }.padding(horizontal = 16.dp, vertical = 8.dp)) {
        Text(text, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
fun CircleBtn(icon: ImageVector, size: Dp = 46.dp, tint: Color = Color.White, onClick: () -> Unit) {
    Box(
        Modifier.size(size).liquidGlass(androidx.compose.foundation.shape.CircleShape).press { onClick() },
        contentAlignment = Alignment.Center,
    ) { Icon(icon, null, tint = tint) }
}
