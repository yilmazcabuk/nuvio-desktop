package com.nuvio.app.core.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nuvio.app.isWindows

internal data class WindowsMotionSettings(
    val reduced: Boolean = false,
    val systemReduced: Boolean = false,
    val setReduced: (Boolean) -> Unit = {},
) {
    val enabled: Boolean get() = !reduced && !systemReduced
}

internal val LocalWindowsMotion = compositionLocalOf { WindowsMotionSettings() }

@Composable
internal fun rememberWindowsMotionEnabled(): Boolean = isWindows && LocalWindowsMotion.current.enabled

@Composable
internal fun allowRepeatingMotion(): Boolean =
    !isWindows || (LocalWindowsMotion.current.enabled && LocalScreenActive.current)

@Composable
internal fun windowsMotionColor(target: Color): Color {
    if (!rememberWindowsMotionEnabled()) return target
    return animateColorAsState(
        targetValue = target,
        animationSpec = tween(NuvioTokens.Motion.fastMillis, easing = NuvioTokens.Motion.standard),
        label = "windows_selection",
    ).value
}

@Composable
internal fun LazyItemScope.windowsItemMotion(): Modifier {
    if (!rememberWindowsMotionEnabled()) return Modifier
    return Modifier.animateItem(
        fadeInSpec = tween(NuvioTokens.Motion.fastMillis, easing = NuvioTokens.Motion.decelerate),
        placementSpec = tween(NuvioTokens.Motion.normalMillis, easing = NuvioTokens.Motion.standard),
        fadeOutSpec = tween(NuvioTokens.Motion.fastMillis, easing = NuvioTokens.Motion.accelerate),
    )
}

@Composable
internal fun Modifier.windowsRefreshRotation(refreshing: Boolean): Modifier {
    if (!refreshing || !rememberWindowsMotionEnabled() || !LocalScreenActive.current) return this
    val angle = rememberInfiniteTransition(label = "refresh").animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(950, easing = LinearEasing)),
        label = "refresh_angle",
    )
    return graphicsLayer { rotationZ = angle.value }
}

/**
 * Reveal the newly selected content in place. No outgoing copy, extra focus targets or
 * per-image layers. Use a stable group identity, never the list of every result so far.
 */
@Composable
internal fun Modifier.windowsGroupReveal(
    key: Any?,
    enabled: Boolean = true,
    animateInitial: Boolean = true,
    offsetY: Dp = 0.dp,
    offsetX: Dp = 0.dp,
    durationMillis: Int = NuvioTokens.Motion.fastMillis,
): Modifier {
    if (!enabled || !rememberWindowsMotionEnabled() || durationMillis <= 0) return this
    val active = LocalScreenActive.current
    val mounted = remember { mutableStateOf(false) }
    var finished by remember(key) { mutableStateOf(!active || (!animateInitial && !mounted.value)) }
    SideEffect { mounted.value = true }
    if (finished || !active) {
        if (!finished) SideEffect { finished = true }
        return this
    }
    val fraction = remember(key) { Animatable(0f) }
    val startX = remember(key) { offsetX }
    val startY = remember(key) { offsetY }
    LaunchedEffect(fraction) {
        fraction.animateTo(1f, tween(durationMillis, easing = NuvioTokens.Motion.standard))
        finished = true
    }
    return graphicsLayer {
        val progress = fraction.value
        alpha = progress
        translationX = startX.toPx() * (1f - progress)
        translationY = startY.toPx() * (1f - progress)
    }
}
