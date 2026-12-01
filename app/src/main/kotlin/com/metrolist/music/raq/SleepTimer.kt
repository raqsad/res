package com.metrolist.music.raq

import com.metrolist.music.R
import androidx.compose.ui.res.stringResource
import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.metrolist.music.raq.ui.MusicBridge
import com.metrolist.music.raq.ui.components.press
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Timer tidur: musik berhenti otomatis setelah sekian menit. Hanya menjeda kalau musik masih jalan. */
object SleepTimer {
    /** Waktu berhenti (epoch ms), 0 = timer mati. State Compose, jadi UI ikut berubah. */
    var endAtMs by mutableStateOf(0L)
        private set

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var job: Job? = null

    fun start(minutes: Int, bridge: MusicBridge) {
        job?.cancel()
        val ms = minutes * 60_000L
        endAtMs = System.currentTimeMillis() + ms
        job = scope.launch {
            delay(ms)
            if (bridge.player.value.isPlaying) bridge.togglePlay()
            endAtMs = 0L
        }
    }

    fun cancel() { job?.cancel(); job = null; endAtMs = 0L }
}

@Composable
fun SleepTimerDialog(bridge: MusicBridge, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val remain = if (SleepTimer.endAtMs > 0L) ((SleepTimer.endAtMs - System.currentTimeMillis()) / 60_000L + 1).coerceAtLeast(1L) else 0L
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xE61C1C1E),
        shape = RoundedCornerShape(28.dp),
        titleContentColor = Color.White,
        textContentColor = Color.White,
        title = { Text("Sleep Timer") },
        text = {
            Column {
                Text(
                    if (remain > 0L) "Musik berhenti sekitar $remain menit lagi." else "Musik berhenti otomatis setelah:",
                    color = Color.White.copy(.7f), fontSize = 13.sp, modifier = Modifier.padding(bottom = 8.dp),
                )
                listOf(15, 30, 45, 60, 90).forEach { m ->
                    Text(
                        "$m menit", color = Color.White, fontSize = 17.sp,
                        modifier = Modifier.fillMaxWidth().press(0.98f) {
                            SleepTimer.start(m, bridge)
                            Toast.makeText(ctx, "Timer tidur $m menit", Toast.LENGTH_SHORT).show()
                            onDismiss()
                        }.padding(vertical = 12.dp),
                    )
                }
            }
        },
        confirmButton = {
            if (remain > 0L) TextButton({ SleepTimer.cancel(); onDismiss() }) { Text("Matikan timer") }
            else TextButton(onDismiss) { Text(stringResource(R.string.ui_close)) }
        },
        dismissButton = if (remain > 0L) ({ TextButton(onDismiss) { Text(stringResource(R.string.ui_close)) } }) else null,
    )
}
