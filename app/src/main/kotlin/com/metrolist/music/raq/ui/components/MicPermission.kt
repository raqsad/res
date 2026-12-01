package com.metrolist.music.raq.ui.components

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import com.metrolist.music.raq.RaqPrefs

private const val MIC = Manifest.permission.RECORD_AUDIO
private const val KEY_PERMANENT = "mic_denied_permanently"

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/**
 * Status izin mikrofon (dipakai Visualizer asli). Hal yang dikelola:
 *  - [granted] ikut berubah saat pengguna mencabut / memberi izin lewat Pengaturan sistem (dicek tiap app kembali aktif);
 *  - [permanentlyDenied]: ditolak dan sistem tidak akan menampilkan dialog lagi -> [request] membuka Pengaturan aplikasi;
 *  - dialog izin hanya muncul dari [request], yang dipanggil dari tindakan pengguna (toggle), bukan saat app dibuka.
 */
@Stable
class MicPermission internal constructor(
    private val grantedState: State<Boolean>,
    private val permanentState: State<Boolean>,
    private val launch: ((Boolean) -> Unit) -> Unit,
    private val openSettings: () -> Unit,
) {
    val granted: Boolean get() = grantedState.value
    val permanentlyDenied: Boolean get() = permanentState.value

    /** [onResult] true = izin ada. Kalau ditolak permanen, Pengaturan aplikasi dibuka dan hasilnya false. */
    fun request(onResult: (Boolean) -> Unit = {}) {
        when {
            granted -> onResult(true)
            permanentlyDenied -> { openSettings(); onResult(false) }
            else -> launch(onResult)
        }
    }
}

@Composable
fun rememberMicPermission(): MicPermission {
    val ctx = LocalContext.current
    val activity = remember(ctx) { ctx.findActivity() }
    val prefs = remember(ctx) { RaqPrefs.of(ctx) }
    fun has() = ContextCompat.checkSelfPermission(ctx, MIC) == PackageManager.PERMISSION_GRANTED

    val granted = remember { mutableStateOf(has()) }
    val permanent = remember { mutableStateOf(!granted.value && prefs.getBoolean(KEY_PERMANENT, false)) }
    var pending by remember { mutableStateOf<((Boolean) -> Unit)?>(null) }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        granted.value = ok
        if (ok) {
            permanent.value = false
            prefs.edit().remove(KEY_PERMANENT).apply()
        } else {
            // Setelah penolakan, kalau sistem tidak mau menjelaskan lagi (rationale = false) berarti ditolak permanen.
            val perm = activity?.let { !ActivityCompat.shouldShowRequestPermissionRationale(it, MIC) } ?: false
            permanent.value = perm
            prefs.edit().putBoolean(KEY_PERMANENT, perm).apply()
        }
        pending?.invoke(ok)
        pending = null
    }

    // Pengguna bisa mengubah izin di Pengaturan sistem lalu kembali: segarkan status tiap ON_RESUME.
    DisposableEffect(activity) {
        val owner = activity as? LifecycleOwner
        val obs = LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_RESUME) {
                val g = has()
                granted.value = g
                if (g) { permanent.value = false; prefs.edit().remove(KEY_PERMANENT).apply() }
                else if (prefs.getBoolean(KEY_PERMANENT, false)) permanent.value = true
            }
        }
        owner?.lifecycle?.addObserver(obs)
        onDispose { owner?.lifecycle?.removeObserver(obs) }
    }

    return remember {
        MicPermission(
            grantedState = granted, permanentState = permanent,
            launch = { cb -> pending = cb; launcher.launch(MIC) },
            openSettings = {
                runCatching {
                    ctx.startActivity(
                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}"))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    )
                }
            },
        )
    }
}
