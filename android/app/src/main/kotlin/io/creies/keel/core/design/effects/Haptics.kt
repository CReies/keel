package io.creies.keel.core.design.effects

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import io.creies.keel.core.design.theme.Feel
import io.creies.keel.core.design.theme.finish

/** Each theme has its touch: softer ones or a single dry one. What goes wrong is felt the same in all of them. */
fun feltAs(type: HapticFeedbackType, feel: Feel): HapticFeedbackType = when (feel) {
    Feel.Calm -> type
    Feel.Bouncy -> when (type) {
        HapticFeedbackType.SegmentTick, HapticFeedbackType.ToggleOn, HapticFeedbackType.ToggleOff -> HapticFeedbackType.SegmentFrequentTick
        HapticFeedbackType.ContextClick, HapticFeedbackType.VirtualKey -> HapticFeedbackType.SegmentTick
        else -> type
    }
    Feel.Dry -> when (type) {
        HapticFeedbackType.SegmentTick -> HapticFeedbackType.ContextClick
        HapticFeedbackType.ToggleOn, HapticFeedbackType.ToggleOff, HapticFeedbackType.ContextClick -> HapticFeedbackType.VirtualKey
        HapticFeedbackType.Confirm -> HapticFeedbackType.LongPress
        else -> type
    }
    // Short and quick, as a spark.
    Feel.Spark -> when (type) {
        HapticFeedbackType.SegmentTick -> HapticFeedbackType.KeyboardTap
        HapticFeedbackType.ToggleOn, HapticFeedbackType.ToggleOff, HapticFeedbackType.ContextClick -> HapticFeedbackType.GestureThresholdActivate
        else -> type
    }
    Feel.Smooth -> when (type) {
        HapticFeedbackType.SegmentTick, HapticFeedbackType.ToggleOn, HapticFeedbackType.ToggleOff -> HapticFeedbackType.SegmentFrequentTick
        HapticFeedbackType.ContextClick -> HapticFeedbackType.GestureEnd
        else -> type
    }
}

private class Touch(private val plain: HapticFeedback, private val feel: Feel) : HapticFeedback {
    override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) = plain.performHapticFeedback(feltAs(hapticFeedbackType, feel))
}

@Composable
fun Felt(content: @Composable () -> Unit) {
    val plain = LocalHapticFeedback.current
    val feel = finish.feel
    CompositionLocalProvider(LocalHapticFeedback provides remember(plain, feel) { Touch(plain, feel) }, content = content)
}
