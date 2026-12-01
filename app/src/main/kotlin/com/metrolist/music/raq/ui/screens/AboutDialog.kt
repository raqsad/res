package com.metrolist.music.raq.ui.screens

import androidx.compose.ui.res.stringResource
import android.content.Intent
import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.net.Uri
import android.view.Surface
import android.view.TextureView
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Send
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.metrolist.music.R
import com.metrolist.music.raq.ui.components.liquidGlass
import com.metrolist.music.raq.ui.components.press

private const val TELEGRAM_URL = "https://t.me/raqkdp"
private const val WHATSAPP_URL = "https://whatsapp.com/channel/0029VbDSpCr3GJOyeFoZ0004"

/** Video pendek yang berputar terus (tanpa suara). TextureView supaya sudut bisa dibulatkan oleh Compose. */
@Composable
private fun LoopVideo(modifier: Modifier = Modifier) {
    val player = remember { MediaPlayer() }
    DisposableEffect(Unit) { onDispose { runCatching { player.release() } } }
    AndroidView(
        modifier = modifier,
        factory = { c ->
            TextureView(c).apply {
                surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                    override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, h: Int) {
                        runCatching {
                            player.setSurface(Surface(st))
                            player.setDataSource(c, Uri.parse("android.resource://${c.packageName}/${R.raw.raq_about_video}"))
                            player.isLooping = true
                            player.setVolume(0f, 0f)
                            player.setOnPreparedListener { it.start() }
                            player.prepareAsync()
                        }
                    }
                    override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) {}
                    override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean { runCatching { player.setSurface(null) }; return true }
                    override fun onSurfaceTextureUpdated(st: SurfaceTexture) {}
                }
            }
        },
    )
}

@Composable
private fun LinkRow(icon: ImageVector, brand: Color, title: String, sub: String, url: String) {
    val ctx = LocalContext.current
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Color.White.copy(.08f))
            .press(0.98f) { runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(38.dp).clip(CircleShape).background(brand), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = Color.White, modifier = Modifier.size(20.dp))
        }
        Column(Modifier.padding(horizontal = 12.dp).weight(1f)) {
            Text(title, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Text(sub, color = Color.White.copy(.6f), fontSize = 12.sp)
        }
        Icon(Icons.Filled.OpenInNew, null, tint = Color.White.copy(.55f), modifier = Modifier.size(18.dp))
    }
}

/**
 * "About" ala kartu kaca: video kecil di atas, info singkat, lalu tautan saluran Telegram & WhatsApp.
 * Latar di belakangnya di-blur oleh AppRoot (sama seperti kartu Now Playing). Tap di luar / back = tutup.
 */
@Composable
fun AboutDialog(onDismiss: () -> Unit) {
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }
    val sc by animateFloatAsState(if (shown) 1f else 0.92f, spring(dampingRatio = 0.78f, stiffness = 420f), label = "aboutScale")
    val al by animateFloatAsState(if (shown) 1f else 0f, tween(200), label = "aboutAlpha")
    val shape = RoundedCornerShape(32.dp)
    BackHandler(onBack = onDismiss)

    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = .38f * al)).pointerInput(Unit) { detectTapGestures { onDismiss() } },
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier
                .graphicsLayer { scaleX = sc; scaleY = sc; alpha = al }
                .padding(horizontal = 24.dp).fillMaxWidth().widthIn(max = 380.dp).heightIn(max = 640.dp)
                .liquidGlass(shape)
                .background(Color(0xFF48484A).copy(alpha = .45f))
                .pointerInput(Unit) { detectTapGestures { } }
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Video kecil 16:9 (lebar mengikuti kartu, jadi tidak terlalu besar).
            Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(22.dp)).background(Color(0xFF1C1C1E))) {
                LoopVideo(Modifier.fillMaxSize())
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(.35f)))))
            }
            Spacer(Modifier.height(16.dp))
            Text("Berst", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
            Text("by Raq", color = Color.White.copy(.6f), fontSize = 14.sp)
            Spacer(Modifier.height(10.dp))
            Text(
                "Tampilan baru di atas mesin Metrolist (open source, GPL-3.0). Semua fitur pemutaran, lirik, dan library berasal dari Metrolist.",
                color = Color.White.copy(.75f), fontSize = 13.sp, textAlign = TextAlign.Center, lineHeight = 18.sp,
            )
            Spacer(Modifier.height(16.dp))
            Text(stringResource(R.string.ui_join_the_community), color = Color.White.copy(.5f), fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.align(Alignment.Start))
            Spacer(Modifier.height(8.dp))
            LinkRow(Icons.Filled.Send, Color(0xFF29A9EB), "Saluran Info Telegram", "t.me/raqkdp", TELEGRAM_URL)
            Spacer(Modifier.height(8.dp))
            LinkRow(Icons.Filled.Chat, Color(0xFF25D366), "Saluran WhatsApp", "Info & update terbaru", WHATSAPP_URL)
            Spacer(Modifier.height(14.dp))
            Text(
                "Tutup", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(50)).background(Color.White.copy(.14f)).press(0.98f) { onDismiss() }.padding(vertical = 12.dp),
            )
        }
    }
}
