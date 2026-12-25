package com.nuvio.app.features.player.desktop

import co.touchlab.kermit.Logger
import com.nuvio.app.features.player.SUBTITLE_DELAY_MAX_MS
import com.nuvio.app.features.player.SUBTITLE_DELAY_MIN_MS
import com.nuvio.app.features.player.SubtitleFontResolver
import com.nuvio.app.features.player.SubtitleStyleState
import com.nuvio.app.features.player.SubtitleTrack
import com.nuvio.app.features.player.mpvSubtitleTrack
import com.nuvio.app.features.player.resolveMpvTrackId
import com.nuvio.app.features.player.toMpvColorString
import com.nuvio.app.features.player.toMpvHexByte
import com.nuvio.app.features.player.toMpvSubtitleFontSize
import com.nuvio.app.features.player.toMpvSubtitlePosition
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.concurrent.Volatile
import kotlin.math.roundToInt

/**
 * Coordinates primary/secondary subtitle track selection, external subtitle normalization,
 * and subtitle delay/style settings for [NativePlayerController].
 */
internal class NativePlayerSubtitleCoordinator(
    private val currentHandle: () -> Long,
    private val decodeSubtitleTracks: () -> List<NativeMpvTrack>,
    private val log: Logger,
    private val formatLogKey: (String) -> String,
) {
    private val subtitleAttachLock = Any()
    private val subtitleScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var primarySubtitleLoadJob: Job? = null

    @Volatile
    private var secondarySubtitleLoadJob: Job? = null

    private var pendingSubtitleDelayMs: Int? = null
    private var pendingSubtitleStyle: SubtitleStyleState? = null
    private var pendingUseLibass: Boolean = false

    fun cancelPendingLoads() {
        primarySubtitleLoadJob?.cancel()
        primarySubtitleLoadJob = null
        secondarySubtitleLoadJob?.cancel()
        secondarySubtitleLoadJob = null
        subtitleScope.coroutineContext.cancelChildren()
    }

    fun getSubtitleTracks(): List<SubtitleTrack> {
        val externalTrackIds = externalSubtitleTrackIds()
        return decodeSubtitleTracks()
            .filterNot { it.id in externalTrackIds }
            .map { track ->
                mpvSubtitleTrack(
                    index = track.index,
                    id = track.id,
                    label = track.label,
                    language = track.language,
                    selected = track.selected,
                    forced = track.forced,
                    codec = track.codec,
                    hideRedundantLanguage = true,
                )
            }
    }

    private fun externalSubtitleTrackIds(): Set<String> {
        val current = currentHandle().takeIf { it != 0L } ?: return emptySet()
        val count = NativePlayerBridge.stringProperty(current, "track-list/count").toIntOrNull() ?: return emptySet()
        return (0 until count)
            .filter { index ->
                NativePlayerBridge.stringProperty(current, "track-list/$index/type") == "sub" &&
                    NativePlayerBridge.stringProperty(current, "track-list/$index/external") == "yes"
            }
            .map { index -> NativePlayerBridge.stringProperty(current, "track-list/$index/id") }
            .toSet()
    }

    fun selectSubtitleTrack(index: Int) {
        primarySubtitleLoadJob?.cancel()
        primarySubtitleLoadJob = null
        val current = currentHandle().takeIf { it != 0L } ?: return
        if (index < 0) {
            log.d { "selectSubtitleTrack off handle=$current" }
            NativePlayerBridge.selectSubtitleTrack(current, -1)
            return
        }
        val tracks = decodeSubtitleTracks()
        val trackId = resolveNativeMpvTrackId(index, tracks) ?: run {
            log.w { "selectSubtitleTrack missing track index=$index count=${tracks.size} handle=$current" }
            return
        }
        log.d { "selectSubtitleTrack index=$index trackId=$trackId count=${tracks.size} handle=$current" }
        NativePlayerBridge.selectSubtitleTrack(current, trackId)
        applyPendingSubtitleSettings()
    }

    fun selectSecondarySubtitleTrack(index: Int) {
        secondarySubtitleLoadJob?.cancel()
        secondarySubtitleLoadJob = null
        val current = currentHandle().takeIf { it != 0L } ?: return
        if (index < 0) {
            log.d { "selectSecondarySubtitleTrack off handle=$current" }
            NativePlayerBridge.selectSecondarySubtitleTrack(current, -1)
            return
        }
        val tracks = decodeSubtitleTracks()
        val trackId = resolveNativeMpvTrackId(index, tracks) ?: run {
            log.w { "selectSecondarySubtitleTrack missing track index=$index count=${tracks.size} handle=$current" }
            return
        }
        log.d { "selectSecondarySubtitleTrack index=$index trackId=$trackId count=${tracks.size} handle=$current" }
        NativePlayerBridge.selectSecondarySubtitleTrack(current, trackId)
    }

    fun setSubtitleUri(url: String) {
        val current = currentHandle()
        log.d { "setSubtitleUri ${formatLogKey(url)} handle=$current" }
        primarySubtitleLoadJob?.cancel()
        if (current == 0L) return
        if (!url.startsWith("http://", ignoreCase = true) && !url.startsWith("https://", ignoreCase = true)) {
            synchronized(subtitleAttachLock) {
                NativePlayerBridge.clearExternalSubtitles(current)
                NativePlayerBridge.addSubtitleUrl(current, url)
            }
            return
        }
        primarySubtitleLoadJob = subtitleScope.launch {
            val resolved = DesktopSubtitleNormalizer.prepareForMpv(url)
            if (!isActive || currentHandle() != current) return@launch
            synchronized(subtitleAttachLock) {
                if (currentHandle() != current) return@synchronized
                NativePlayerBridge.clearExternalSubtitles(current)
                NativePlayerBridge.addSubtitleUrl(current, resolved)
            }
        }
    }

    fun setSecondarySubtitleUri(url: String) {
        val current = currentHandle()
        log.d { "setSecondarySubtitleUri ${formatLogKey(url)} handle=$current" }
        secondarySubtitleLoadJob?.cancel()
        if (current == 0L) return
        if (!url.startsWith("http://", ignoreCase = true) && !url.startsWith("https://", ignoreCase = true)) {
            synchronized(subtitleAttachLock) {
                NativePlayerBridge.addSecondarySubtitleUrl(current, url)
            }
            return
        }
        secondarySubtitleLoadJob = subtitleScope.launch {
            val resolved = DesktopSubtitleNormalizer.prepareForMpv(url)
            if (!isActive || currentHandle() != current) return@launch
            synchronized(subtitleAttachLock) {
                if (currentHandle() != current) return@synchronized
                NativePlayerBridge.addSecondarySubtitleUrl(current, resolved)
            }
        }
    }

    fun clearExternalSubtitle() {
        primarySubtitleLoadJob?.cancel()
        primarySubtitleLoadJob = null
        val current = currentHandle()
        log.d { "clearExternalSubtitle handle=$current" }
        current.takeIf { it != 0L }?.let(NativePlayerBridge::clearExternalSubtitles)
    }

    fun clearExternalSubtitleAndSelect(trackIndex: Int) {
        primarySubtitleLoadJob?.cancel()
        primarySubtitleLoadJob = null
        val current = currentHandle().takeIf { it != 0L } ?: return
        val trackId = if (trackIndex < 0) {
            -1
        } else {
            val tracks = decodeSubtitleTracks()
            resolveNativeMpvTrackId(trackIndex, tracks) ?: run {
                log.w { "clearExternalSubtitleAndSelect missing track index=$trackIndex count=${tracks.size} handle=$current" }
                return
            }
        }
        log.d { "clearExternalSubtitleAndSelect trackIndex=$trackIndex trackId=$trackId handle=$current" }
        NativePlayerBridge.clearExternalSubtitlesAndSelect(current, trackId)
        applyPendingSubtitleSettings()
    }

    fun setSubtitleVisible(visible: Boolean) {
        currentHandle().takeIf { it != 0L }?.let { NativePlayerBridge.setSubtitleVisible(it, visible) }
    }

    fun setSubtitleDelayMs(delayMs: Int) {
        val clamped = delayMs.coerceIn(SUBTITLE_DELAY_MIN_MS, SUBTITLE_DELAY_MAX_MS)
        pendingSubtitleDelayMs = clamped
        currentHandle().takeIf { it != 0L }?.let { current ->
            NativePlayerBridge.setSubtitleDelayMs(current, clamped)
        }
    }

    fun applySubtitleStyle(style: SubtitleStyleState, useLibass: Boolean) {
        pendingSubtitleStyle = style
        pendingUseLibass = !style.appearance.customizeAss
        currentHandle().takeIf { it != 0L }?.let { current ->
            applySubtitleStyleInternal(current, style, !style.appearance.customizeAss)
        }
    }

    fun applyPendingSubtitleSettings() {
        val current = currentHandle().takeIf { it != 0L } ?: return
        pendingSubtitleDelayMs?.let { delayMs ->
            NativePlayerBridge.setSubtitleDelayMs(current, delayMs)
        }
        pendingSubtitleStyle?.let { style ->
            applySubtitleStyleInternal(current, style, pendingUseLibass)
        }
    }

    private fun applySubtitleStyleInternal(handle: Long, style: SubtitleStyleState, useLibass: Boolean) {
        val shadow = style.toMpvSubtitleShadow()
        NativePlayerBridge.applySubtitleStyle(
            handle = handle,
            textColor = style.textColor.toMpvColorString(),
            backgroundColor = style.backgroundColor.toMpvColorString(),
            outlineColor = shadow.outlineColor,
            outlineSize = shadow.outlineSize,
            bold = style.bold,
            fontSize = style.toMpvSubtitleFontSize(maximum = 120f),
            subPos = style.toMpvSubtitlePosition(),
            useLibass = useLibass,
            stripSdh = style.stripSdh,
        )
        NativePlayerBridge.setSubtitleAppearance(
            handle = handle,
            font = SubtitleFontResolver.mpvFontName(style.appearance.fontId),
            fontsDir = SubtitleFontResolver.fontsDir(),
            shadowColor = shadow.color,
            shadowOffset = shadow.offset,
            shadowBlur = shadow.blur,
        )
    }
}

private const val OUTLINED_SHADOW_OPACITY_SCALE = 0.47f

private data class MpvSubtitleShadow(
    val color: String,
    val offset: Float,
    val blur: Float,
    val outlineColor: String,
    val outlineSize: Float,
)

private fun SubtitleStyleState.toMpvSubtitleShadow(): MpvSubtitleShadow {
    val outlineSize = if (outlineEnabled) outlineWidth.toFloat() else 0f
    val outlineColor = outlineColor.toMpvColorString()
    if (!appearance.shadowEnabled) {
        return MpvSubtitleShadow(
            color = "#00000000",
            offset = 0f,
            blur = 0f,
            outlineColor = outlineColor,
            outlineSize = outlineSize,
        )
    }
    val softened = backgroundColor.alpha == 0f
    val needsGlyphGuard = softened && outlineSize == 0f
    val opacityScale = if (softened && !needsGlyphGuard) OUTLINED_SHADOW_OPACITY_SCALE else 1f
    val shadowAlpha = (appearance.shadowOpacity * 255 / 100 * opacityScale).roundToInt().coerceIn(0, 255)
    return MpvSubtitleShadow(
        color = "#" + shadowAlpha.toMpvHexByte() + "000000",
        offset = appearance.shadowSize.toFloat(),
        blur = if (softened) (appearance.shadowSize * 0.5f + 1f).coerceIn(1.5f, 4f) else 0f,
        outlineColor = if (needsGlyphGuard) "#00000000" else outlineColor,
        outlineSize = if (needsGlyphGuard) 1f else outlineSize,
    )
}

internal fun resolveNativeMpvTrackId(index: Int, tracks: List<NativeMpvTrack>): Int? =
    resolveMpvTrackId(index, tracks.size, { tracks[it].index }, { tracks[it].id })
