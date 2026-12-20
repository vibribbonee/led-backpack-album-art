package dev.vibribbonee.backpackart.ui

import android.view.SoundEffectConstants
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView

/**
 * Every buzz the app gives also makes the phone's own tap sound. No sounds of our own: Android plays it only when
 * the phone's "Touch sounds" setting is on, so that setting is the switch.
 */
@Composable
internal fun WithTapSound(content: @Composable () -> Unit) {
    val buzz = LocalHapticFeedback.current
    val view = LocalView.current
    val both = remember(buzz, view) {
        object : HapticFeedback {
            override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {
                buzz.performHapticFeedback(hapticFeedbackType)
                view.playSoundEffect(SoundEffectConstants.CLICK)
            }
        }
    }
    CompositionLocalProvider(LocalHapticFeedback provides both, content = content)
}
