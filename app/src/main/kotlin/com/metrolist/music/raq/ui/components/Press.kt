package com.metrolist.music.raq.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import com.metrolist.music.raq.perf.LocalFx

/** Efek dipencet: mengecil sedikit + meredup + getar halus (ala iPhone; getar bisa dimatikan di Pengaturan > Efek). */
fun Modifier.press(scaleTo: Float = 0.95f, haptic: Boolean = true, onClick: () -> Unit): Modifier = composed {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val s by animateFloatAsState(if (pressed) scaleTo else 1f, tween(110), label = "press")
    val feedback = LocalHapticFeedback.current
    val hapticsOn = LocalFx.current.haptics
    graphicsLayer {
        scaleX = s
        scaleY = s
        alpha = if (pressed) 0.8f else 1f
    }.clickable(interactionSource = source, indication = null) {
        if (haptic && hapticsOn) feedback.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        onClick()
    }
}
