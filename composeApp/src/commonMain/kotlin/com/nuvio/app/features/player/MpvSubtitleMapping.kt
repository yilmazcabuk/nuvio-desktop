package com.nuvio.app.features.player

import androidx.compose.ui.graphics.Color

internal fun mpvSubtitleTrack(
    index: Int,
    id: String,
    label: String,
    language: String,
    selected: Boolean,
    codec: String,
    forced: Boolean = false,
    hideRedundantLanguage: Boolean = false,
): SubtitleTrack = SubtitleTrack(
    index = index,
    id = id,
    label = if (hideRedundantLanguage && label.equals(language, ignoreCase = true)) "" else label,
    language = language.takeUnless { hideRedundantLanguage && it.isBlank() },
    isSelected = selected,
    isForced = inferForcedSubtitleTrack(label, language, id, hasForcedSelectionFlag = forced),
    formatBadge = subtitleFormatBadgeForCodec(codec),
)

internal fun Color.toMpvColorString(): String {
    val alphaInt = (alpha * 255f).toInt().coerceIn(0, 255)
    val redInt = (red * 255f).toInt().coerceIn(0, 255)
    val greenInt = (green * 255f).toInt().coerceIn(0, 255)
    val blueInt = (blue * 255f).toInt().coerceIn(0, 255)
    return buildString {
        append('#')
        append(alphaInt.toMpvHexByte())
        append(redInt.toMpvHexByte())
        append(greenInt.toMpvHexByte())
        append(blueInt.toMpvHexByte())
    }
}

internal fun SubtitleStyleState.toMpvSubtitlePosition(): Int =
    (100 - (bottomOffset / 2)).coerceIn(0, 150)

internal fun SubtitleStyleState.toMpvSubtitleFontSize(maximum: Float): Float =
    (fontSizeSp * 3f).coerceIn(18f, maximum)

internal fun Int.toMpvHexByte(): String {
    val digits = "0123456789ABCDEF"
    val value = coerceIn(0, 255)
    return buildString {
        append(digits[value / 16])
        append(digits[value % 16])
    }
}
