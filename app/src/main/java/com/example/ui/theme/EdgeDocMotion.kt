package com.example.ui.theme

import android.animation.ValueAnimator
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer

/**
 * Global motion preference flag honoring both in-app reduced motion / animations toggle
 * and Android system Animator duration scale.
 */
val LocalReduceMotion = staticCompositionLocalOf { false }

object EdgeDocMotion {
    fun <T> jellySpring(reduceMotion: Boolean = false): FiniteAnimationSpec<T> {
        return if (reduceMotion) {
            snap()
        } else {
            spring(
                dampingRatio = 0.62f,
                stiffness = 430f
            )
        }
    }

    fun <T> panelSpring(reduceMotion: Boolean = false): FiniteAnimationSpec<T> {
        return if (reduceMotion) {
            snap()
        } else {
            spring(
                dampingRatio = 0.78f,
                stiffness = Spring.StiffnessMedium
            )
        }
    }

    fun <T> softSettleSpring(reduceMotion: Boolean = false): FiniteAnimationSpec<T> {
        return if (reduceMotion) {
            snap()
        } else {
            spring(
                dampingRatio = 0.72f,
                stiffness = Spring.StiffnessMediumLow
            )
        }
    }
}

fun isReducedMotionEffective(
    animationsEnabled: Boolean,
    userReducedMotion: Boolean
): Boolean {
    if (!animationsEnabled || userReducedMotion) return true
    val systemAnimatorsEnabled = runCatching { ValueAnimator.areAnimatorsEnabled() }.getOrDefault(true)
    return !systemAnimatorsEnabled
}

/**
 * Subtle spring press scale feedback using graphicsLayer so layout bounds do not shift.
 */
fun Modifier.jellyPressScale(
    interactionSource: MutableInteractionSource,
    enabled: Boolean = true,
    pressedScale: Float = 0.96f
): Modifier = composed {
    val reduceMotion = LocalReduceMotion.current
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (enabled && isPressed && !reduceMotion) pressedScale else 1f,
        animationSpec = EdgeDocMotion.jellySpring(reduceMotion),
        label = "jelly_press_scale"
    )
    graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}
