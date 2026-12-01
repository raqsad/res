package com.metrolist.music.raq.ui.screens

import com.metrolist.music.R
import androidx.compose.ui.res.stringResource
import android.net.Uri
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.metrolist.music.raq.ui.ImportPhase
import com.metrolist.music.raq.ui.MusicBridge
import com.metrolist.music.raq.ui.PlaylistItem
import com.metrolist.music.raq.ui.components.liquidGlass
import com.metrolist.music.raq.ui.components.press
import com.metrolist.music.raq.ui.theme.Accent
import com.metrolist.music.raq.ui.theme.Mint

private fun readFile(ctx: android.content.Context, uri: Uri): Pair<String, String>? = runCatching {
    var name = "Playlist import"
    ctx.contentResolver.query(uri, null, null, null, null)?.use { c ->
        val i = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
        if (i >= 0 && c.moveToFirst()) name = c.getString(i).substringBeforeLast('.').ifBlank { name }
    }
    val bytes = ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return null
    if (bytes.size > 8_000_000) return null
    name to String(bytes, Charsets.UTF_8)
}.getOrNull()

@Composable
private fun PrimaryBtn(text: String, icon: ImageVector? = null, enabled: Boolean = true, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(50))
            .background(if (enabled) Color.White else Color.White.copy(.25f))
            .press(0.98f) { if (enabled) onClick() }.padding(vertical = 13.dp),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) { Icon(icon, null, tint = Color.Black, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)) }
        Text(text, color = Color.Black, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun GhostBtn(text: String, icon: ImageVector? = null, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(50)).background(Color.White.copy(.14f)).press(0.98f) { onClick() }.padding(vertical = 13.dp),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) { Icon(icon, null, tint = Color.White, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)) }
        Text(text, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
    }
}

/**
 * Import playlist ala kartu kaca (latar di-blur oleh AppRoot).
 * Sumber: link Spotify / Deezer / YouTube Music, atau file CSV / JSON / M3U / TXT dari aplikasi lain.
 */
@Composable
fun ImportDialog(bridge: MusicBridge, onDismiss: () -> Unit, onOpen: (PlaylistItem) -> Unit) {
    val ctx = LocalContext.current
    val clip = LocalClipboardManager.current
    val st by bridge.importState.collectAsState()
    var link by remember { mutableStateOf("") }
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        // Bersihkan hasil lama, tapi jangan ganggu import yang sedang berjalan.
        val p = bridge.importState.value.phase
        if (p == ImportPhase.Done || p == ImportPhase.Error) bridge.resetImport()
        shown = true
    }
    val sc by animateFloatAsState(if (shown) 1f else 0.92f, spring(dampingRatio = 0.78f, stiffness = 420f), label = "impScale")
    val al by animateFloatAsState(if (shown) 1f else 0f, tween(200), label = "impAlpha")
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val f = readFile(ctx, uri)
            if (f == null) Toast.makeText(ctx, "File tidak bisa dibaca (maks. 8 MB)", Toast.LENGTH_SHORT).show()
            else bridge.importFromText(f.first, f.second)
        }
    }
    BackHandler(onBack = onDismiss)
    val shape = RoundedCornerShape(32.dp)

    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = .38f * al)).pointerInput(Unit) { detectTapGestures { onDismiss() } },
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier
                .graphicsLayer { scaleX = sc; scaleY = sc; alpha = al }
                .padding(horizontal = 24.dp).fillMaxWidth().widthIn(max = 400.dp).heightIn(max = 640.dp)
                .liquidGlass(shape)
                .background(Color(0xFF48484A).copy(alpha = .45f))
                .pointerInput(Unit) { detectTapGestures { } }
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            when (st.phase) {
                ImportPhase.Idle -> {
                    Icon(Icons.Filled.CloudDownload, null, tint = Mint, modifier = Modifier.size(34.dp))
                    Spacer(Modifier.height(8.dp))
                    Text(stringResource(R.string.ui_import_playlist), color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    Text(stringResource(R.string.ui_move_playlists_from_spotify_or_other_app), color = Color.White.copy(.65f), fontSize = 13.sp, textAlign = TextAlign.Center)
                    Spacer(Modifier.height(16.dp))
                    OutlinedTextField(
                        value = link, onValueChange = { link = it }, singleLine = true,
                        placeholder = { Text(stringResource(R.string.ui_paste_a_spotify_deezer_youtube_music_lin), fontSize = 13.sp) },
                        trailingIcon = {
                            Text(stringResource(R.string.ui_paste), color = Mint, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(end = 12.dp).press { clip.getText()?.text?.let { link = it } })
                        },
                        shape = RoundedCornerShape(16.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = Color.White, unfocusedTextColor = Color.White,
                            focusedBorderColor = Mint, unfocusedBorderColor = Color.White.copy(.3f), cursorColor = Mint,
                            focusedPlaceholderColor = Color.White.copy(.45f), unfocusedPlaceholderColor = Color.White.copy(.45f),
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(12.dp))
                    PrimaryBtn("Import dari link", enabled = link.isNotBlank()) { bridge.importFromUrl(link) }
                    Text(stringResource(R.string.ui_or), color = Color.White.copy(.5f), fontSize = 12.sp, modifier = Modifier.padding(vertical = 10.dp))
                    GhostBtn("Pilih file (CSV, JSON, M3U, TXT)", Icons.Filled.FolderOpen) { picker.launch(arrayOf("*/*")) }
                    Spacer(Modifier.height(16.dp))
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Color.White.copy(.07f)).padding(14.dp)) {
                        Text("Tips", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "\u2022 Spotify: link playlist publik (maks. sekitar 100 lagu). Lebih dari itu atau privat: ekspor ke CSV lewat exportify.net, lalu pilih filenya.\n" +
                                "\u2022 Apple Music, Tidal, Amazon, dan lainnya: ekspor ke file lewat tunemymusic.com atau soundiiz.com, lalu pilih filenya.\n" +
                                "\u2022 Link YouTube Music langsung memindahkan semua lagunya tanpa pencarian.\n" +
                                "\u2022 Lagu dicocokkan ke YouTube Music, jadi sebagian kecil bisa tidak ketemu.",
                            color = Color.White.copy(.65f), fontSize = 12.sp, lineHeight = 17.sp,
                        )
                    }
                }
                ImportPhase.Reading, ImportPhase.Matching -> {
                    Text(if (st.name.isBlank()) "Mengimpor..." else st.name, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 2, textAlign = TextAlign.Center)
                    Spacer(Modifier.height(18.dp))
                    if (st.total > 0) {
                        LinearProgressIndicator(
                            progress = { (st.done.toFloat() / st.total).coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(50)),
                            color = Mint, trackColor = Color.White.copy(.2f),
                        )
                        Spacer(Modifier.height(10.dp))
                        Text("${st.done} / ${st.total} lagu", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                    } else {
                        LinearProgressIndicator(Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(50)), color = Mint, trackColor = Color.White.copy(.2f))
                        Spacer(Modifier.height(10.dp))
                        Text(if (st.done > 0) "${st.done} lagu terbaca" else st.message, color = Color.White, fontSize = 15.sp)
                    }
                    Text(stringResource(R.string.ui_you_can_close_this_it_keeps_running_in_t), color = Color.White.copy(.5f), fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp), textAlign = TextAlign.Center)
                    Spacer(Modifier.height(18.dp))
                    GhostBtn("Batal") { bridge.cancelImport() }
                }
                ImportPhase.Done -> {
                    Icon(Icons.Filled.CheckCircle, null, tint = Mint, modifier = Modifier.size(46.dp))
                    Spacer(Modifier.height(10.dp))
                    Text(stringResource(R.string.ui_done), color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    Text(st.message, color = Color.White.copy(.8f), fontSize = 14.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 4.dp))
                    val miss = (st.total - st.matched).coerceAtLeast(0)
                    Text(
                        "${st.matched} dari ${st.total} lagu berhasil dipindahkan" + if (miss > 0) " ($miss tidak ditemukan)" else "",
                        color = Color.White.copy(.6f), fontSize = 13.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 6.dp),
                    )
                    Spacer(Modifier.height(18.dp))
                    PrimaryBtn("Buka playlist") {
                        val id = st.playlistId
                        if (id != null) onOpen(PlaylistItem(id, st.name, st.matched, st.cover))
                    }
                    Spacer(Modifier.height(10.dp))
                    GhostBtn("Tutup") { onDismiss() }
                }
                ImportPhase.Error -> {
                    Icon(Icons.Filled.ErrorOutline, null, tint = Accent, modifier = Modifier.size(42.dp))
                    Spacer(Modifier.height(10.dp))
                    Text(stringResource(R.string.ui_import_failed), color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    Text(st.message, color = Color.White.copy(.75f), fontSize = 14.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 6.dp))
                    Spacer(Modifier.height(18.dp))
                    PrimaryBtn("Coba lagi") { bridge.resetImport() }
                    Spacer(Modifier.height(10.dp))
                    GhostBtn("Tutup") { onDismiss() }
                }
            }
        }
    }
}
