package com.metrolist.music.raq.ui.screens

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.metrolist.music.R
import com.metrolist.music.raq.HomeLayoutStore
import com.metrolist.music.raq.HomeSection
import com.metrolist.music.raq.ui.components.*
import com.metrolist.music.raq.ui.theme.*

@Composable
fun homeSectionLabel(s: HomeSection): String = stringResource(
    when (s) {
        HomeSection.Quick -> R.string.home_sec_quick
        HomeSection.Hero -> R.string.home_sec_hero
        HomeSection.TopArtists -> R.string.home_sec_top_artists
        HomeSection.TopSongs -> R.string.home_sec_top_songs
        HomeSection.Moods -> R.string.home_sec_moods
        HomeSection.Recent -> R.string.home_sec_recent
        HomeSection.Playlists -> R.string.home_sec_playlists
        HomeSection.Shelves -> R.string.home_sec_shelves
    },
)

private fun homeSectionIcon(s: HomeSection): ImageVector = when (s) {
    HomeSection.Quick -> Icons.Filled.FlashOn
    HomeSection.Hero -> Icons.Filled.ViewCarousel
    HomeSection.TopArtists -> Icons.Filled.Person
    HomeSection.TopSongs -> Icons.Filled.TrendingUp
    HomeSection.Moods -> Icons.Filled.Mood
    HomeSection.Recent -> Icons.Filled.History
    HomeSection.Playlists -> Icons.Filled.QueueMusic
    HomeSection.Shelves -> Icons.Filled.LibraryMusic
}

/** Editor layout Home: geser bagian ke atas/bawah, nyalakan/matikan, atau kembalikan ke bawaan. */
@Composable
fun HomeLayoutScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val v = HomeLayoutStore.version.value
    val layout = remember(v) { HomeLayoutStore.load(ctx) }

    Column(Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
        Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.home_layout), color = Color.White, fontSize = 32.sp, fontWeight = FontWeight.Bold)
                Text(stringResource(R.string.home_layout_hint), color = Color.White.copy(.7f), fontSize = 15.sp)
            }
            CircleBtn(Icons.Filled.Close, onClick = onBack)
        }
        Spacer(Modifier.height(20.dp))

        Glass(Modifier.fillMaxWidth().border(1.dp, Color.White.copy(.14f), RoundedCornerShape(28.dp)), radius = 28.dp) {
            Column(Modifier.padding(vertical = 4.dp)) {
                layout.order.forEachIndexed { i, s ->
                    val on = s !in layout.hidden
                    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(homeSectionIcon(s), null, tint = if (on) Accent else Color.White.copy(.35f), modifier = Modifier.size(26.dp))
                        Text(
                            homeSectionLabel(s),
                            color = Color.White.copy(if (on) 1f else .45f), fontSize = 16.sp, fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(horizontal = 14.dp).weight(1f),
                        )
                        IconButton(onClick = { HomeLayoutStore.save(ctx, layout.moved(s, -1)) }, enabled = i > 0) {
                            Icon(Icons.Filled.KeyboardArrowUp, stringResource(R.string.home_layout_up), tint = Color.White.copy(if (i > 0) .85f else .2f))
                        }
                        IconButton(onClick = { HomeLayoutStore.save(ctx, layout.moved(s, 1)) }, enabled = i < layout.order.lastIndex) {
                            Icon(Icons.Filled.KeyboardArrowDown, stringResource(R.string.home_layout_down), tint = Color.White.copy(if (i < layout.order.lastIndex) .85f else .2f))
                        }
                        Switch(
                            checked = on, onCheckedChange = { HomeLayoutStore.save(ctx, layout.toggled(s)) },
                            colors = SwitchDefaults.colors(checkedTrackColor = Accent, checkedThumbColor = Color.White),
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        TextButton(onClick = { HomeLayoutStore.reset(ctx) }, modifier = Modifier.align(Alignment.CenterHorizontally)) {
            Text(stringResource(R.string.home_layout_reset), color = Color.White.copy(.8f))
        }
        Spacer(Modifier.height(32.dp))
    }
}
