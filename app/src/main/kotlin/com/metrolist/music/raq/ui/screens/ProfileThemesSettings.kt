package com.metrolist.music.raq.ui.screens

import com.metrolist.music.R
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.metrolist.music.raq.ui.components.*
import com.metrolist.music.raq.ui.theme.*

@Composable
fun ThemesScreen(selected: AppPalette, onBack: () -> Unit, onApply: (AppPalette) -> Unit) {
    var pick by remember { mutableStateOf(selected) }
    Column(Modifier.fillMaxSize().statusBarsPadding().padding(20.dp)) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Icon(Icons.Filled.ChevronLeft, null, tint = Color.White, modifier = Modifier.align(Alignment.CenterStart).press { onBack() })
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(stringResource(R.string.ui_themes), color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                Text(stringResource(R.string.ui_choose_your_favorite_theme), color = Color.White.copy(.7f), fontSize = 13.sp)
            }
        }
        Spacer(Modifier.height(20.dp))
        LazyVerticalGrid(
            GridCells.Fixed(3), Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            items(AppPalette.values().toList()) { p ->
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        Modifier.fillMaxWidth().aspectRatio(.82f).clip(RoundedCornerShape(16.dp))
                            .background(Brush.linearGradient(listOf(p.top, p.mid, p.bottom)))
                            .then(if (p == pick) Modifier.border(2.dp, Mint, RoundedCornerShape(16.dp)) else Modifier)
                            .press { pick = p },
                        contentAlignment = Alignment.BottomEnd,
                    ) { if (p == pick) Icon(Icons.Filled.CheckCircle, null, tint = Color.White, modifier = Modifier.padding(8.dp)) }
                    Text(p.label, color = Color.White, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
                }
            }
        }
        Box(
            Modifier.fillMaxWidth().height(54.dp).clip(RoundedCornerShape(27.dp))
                .background(Brush.horizontalGradient(listOf(Color(0xFF5B5BD6), AccentSoft))).press { onApply(pick) },
            contentAlignment = Alignment.Center,
        ) { Text(stringResource(R.string.ui_apply_theme), color = Color.White, fontWeight = FontWeight.SemiBold) }
    }
}

@Composable
fun ProfileScreen(
    name: String,
    onSettings: () -> Unit,
    onPlayMix: () -> Unit,
    onLiked: () -> Unit,
    onActivity: () -> Unit,
    onDownloads: () -> Unit,
    onEdit: () -> Unit,
    onPremium: () -> Unit,
    onHelp: () -> Unit,
    onAbout: () -> Unit,
    onWrapped: () -> Unit = {},
    onDna: () -> Unit = {},
    onMood: (String) -> Unit = {},
) {
    var moodOpen by remember { mutableStateOf(false) }
    Column(
        Modifier.fillMaxSize()
            // Gradien warna aksen di bagian atas, memudar ke latar (ala halaman profil Spotify).
            .drawBehind { drawRect(Brush.verticalGradient(listOf(Accent.copy(.38f), Color.Transparent), endY = size.height * .5f)) }
            .statusBarsPadding().verticalScroll(rememberScrollState())
            .padding(start = 20.dp, top = 20.dp, end = 20.dp, bottom = 170.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(24.dp))
        // Avatar bulat dengan huruf depan nama.
        Box(Modifier.size(120.dp).clip(CircleShape).background(Color(0xFF3A3A3C)), contentAlignment = Alignment.Center) {
            Text(name.trim().take(1).uppercase().ifEmpty { "B" }, color = Color.White, fontSize = 48.sp, fontWeight = FontWeight.Bold)
        }
        Text(name, color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 16.dp).press { onEdit() })
        Text("Developer: Raq", color = Color.White.copy(.6f), fontSize = 13.sp, modifier = Modifier.padding(top = 2.dp))
        Text(
            "248 Playlists  \u00B7  12.4K Followers  \u00B7  120 Following",
            color = Color.White.copy(.7f), fontSize = 13.sp, modifier = Modifier.padding(top = 12.dp),
        )
        Box(
            Modifier.padding(top = 14.dp).press { onPremium() }.clip(RoundedCornerShape(50))
                .border(1.dp, Color.White.copy(.5f), RoundedCornerShape(50))
                .padding(horizontal = 16.dp, vertical = 7.dp),
        ) { Text("\uD83D\uDC51 Premium", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold) }
        Row(
            Modifier.fillMaxWidth().padding(top = 26.dp).press { moodOpen = !moodOpen }.clip(RoundedCornerShape(8.dp))
                .background(Color.White.copy(.08f)).padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(56.dp).clip(RoundedCornerShape(4.dp)).background(Accent), contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.GraphicEq, null, tint = Color.White, modifier = Modifier.size(28.dp))
            }
            Column(Modifier.padding(horizontal = 14.dp).weight(1f)) {
                Text(stringResource(R.string.ui_your_mood), color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                Text(if (moodOpen) "Pilih suasana hatimu" else "Perfect Playlist for your vibe", color = Color.White.copy(.6f), fontSize = 13.sp)
            }
            Box(Modifier.size(44.dp).clip(CircleShape).background(Color.White), contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.PlayArrow, null, tint = Color.Black, modifier = Modifier.size(28.dp))
            }
        }
        if (moodOpen) {
            Row(Modifier.fillMaxWidth().padding(top = 10.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    "Chill" to "chill lofi playlist",
                    "Semangat" to "semangat upbeat energi playlist",
                    "Galau" to "lagu galau sedih indonesia",
                    "Fokus" to "focus instrumental study music",
                    "Party" to "party dance hits",
                    "Malam" to "santai malam acoustic",
                ).forEach { (label, q) ->
                    Box(
                        Modifier.press { moodOpen = false; onMood(q) }.clip(RoundedCornerShape(50))
                            .background(Color.White.copy(.12f)).padding(horizontal = 16.dp, vertical = 9.dp),
                    ) { Text(label, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Medium) }
                }
                Box(
                    Modifier.press { moodOpen = false; onPlayMix() }.clip(RoundedCornerShape(50))
                        .background(Color.White).padding(horizontal = 16.dp, vertical = 9.dp),
                ) { Text(stringResource(R.string.ui_shuffle_collection), color = Color.Black, fontSize = 14.sp, fontWeight = FontWeight.SemiBold) }
            }
        }
        Spacer(Modifier.height(14.dp))
        listOf(
            Triple(Icons.Outlined.Timeline, "Your Activity", onActivity),
            Triple(Icons.Outlined.Download, "Downloads", onDownloads),
            Triple(Icons.Outlined.FavoriteBorder, "Liked Songs", onLiked),
            Triple(Icons.Outlined.BarChart, "Music Wrapped", onWrapped),
            Triple(Icons.Outlined.Fingerprint, "Music DNA", onDna),
            Triple(Icons.Outlined.Settings, "Settings", onSettings),
            Triple(Icons.Outlined.HelpOutline, "Help & Support", onHelp),
            Triple(Icons.Outlined.Info, "About Berst", onAbout),
        ).forEach { (ic, t, action) ->
            Row(Modifier.fillMaxWidth().press(0.98f) { action() }.padding(vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(ic, null, tint = Color.White.copy(.9f), modifier = Modifier.size(24.dp))
                Text(t, color = Color.White, fontSize = 16.sp, modifier = Modifier.padding(start = 16.dp).weight(1f))
                Icon(Icons.Filled.ChevronRight, null, tint = Color.White.copy(.5f))
            }
        }
    }
}
