package com.nuvio.app.core.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp

@Composable
fun NuvioProgressBar(
    progress: Float,
    modifier: Modifier = Modifier,
    height: Dp = NuvioTokens.Space.s4,
    trackColor: Color = MaterialTheme.nuvio.colors.playerTimelineTrack,
    fillColor: Color = MaterialTheme.nuvio.colors.playerTimelineFill,
    resumeVideoId: String? = null,
) {
    val tokens = MaterialTheme.nuvio
    val clampedProgress = progress.coerceIn(0f, 1f)
    val fraction = if (resumeVideoId != null && rememberWindowsMotionEnabled()) {
        key(resumeVideoId) { rememberResumeFraction(clampedProgress) }
    } else clampedProgress
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(tokens.shapes.chip)
            .background(trackColor),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(fraction)
                .width(NuvioTokens.Space.none)
                .height(height)
                .clip(tokens.shapes.chip)
                .background(fillColor),
        )
    }
}

/** A returning viewer sees only the change since the last visit, never a fill from zero. */
@Composable
private fun rememberResumeFraction(target: Float): Float {
    val previous = rememberSaveable { mutableFloatStateOf(target) }
    val fill = remember { Animatable(previous.floatValue) }
    ScreenActivityEffect(target) { active ->
        if (!active) return@ScreenActivityEffect
        previous.floatValue = target
        if (fill.value != target) {
            fill.animateTo(target, tween(NuvioTokens.Motion.normalMillis, easing = NuvioTokens.Motion.standard))
        }
    }
    return fill.value
}
