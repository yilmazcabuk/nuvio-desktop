package com.nuvio.app.features.player

import android.text.SpannableStringBuilder
import android.text.Spanned
import androidx.annotation.OptIn
import androidx.annotation.VisibleForTesting
import androidx.media3.common.text.Cue
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.text.CuesWithTiming
import com.nuvio.app.features.player.SubtitleRtlRepair.Profile
import java.text.Normalizer
import java.util.concurrent.ConcurrentHashMap

/**
 * Normalizes RTL subtitle cues for [androidx.media3.ui.SubtitleView] (LTR container / FIRSTSTRONG_LTR).
 * Wraps RTL lines in RLE+RLM...PDF and repairs visual-order tracks while preserving styling spans.
 *
 * NOTE: Media3 1.9.0+ wraps RTL cues in SubtitlePainter with leading LRM on LTR locales; re-verify
 * [PlayerSubtitleRtlFixMediaVersionTest] before upgrading past 1.8.0.
 */
@OptIn(UnstableApi::class)
internal object PlayerSubtitleRtlFix : SubtitleRtlRepair() {
    // 1:1 same-width NFKC cache ("" = no replacement).
    private val presentationFormCache = ConcurrentHashMap<Int, String>(256)

    @VisibleForTesting(otherwise = VisibleForTesting.NONE)
    internal interface ReplaceableAppendable : Appendable, CharSequence {
        fun replaceRange(start: Int, end: Int, replacement: CharSequence)
    }

    @VisibleForTesting(otherwise = VisibleForTesting.NONE)
    internal var spannedBuilderFactory: (() -> Appendable)? = null

    override fun strongRtlDirection(cp: Int): Boolean? =
        when (Character.getDirectionality(cp)) {
            Character.DIRECTIONALITY_RIGHT_TO_LEFT,
            Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC -> true
            Character.DIRECTIONALITY_UNDEFINED -> null
            else -> false
        }

    override fun styledBuilder(source: CharSequence): Appendable? =
        if (source is Spanned) spannedBuilderFactory?.invoke() ?: SpannableStringBuilder() else null

    override fun styledCopy(source: CharSequence): StyledCopy? {
        if (source !is Spanned) return null
        val factory = spannedBuilderFactory
        if (factory != null) {
            val target = (factory() as ReplaceableAppendable).apply { append(source) }
            return object : StyledCopy {
                override val text = target
                override fun replace(start: Int, end: Int, replacement: String) {
                    target.replaceRange(start, end, replacement)
                }
            }
        }
        return object : StyledCopy {
            override val text = SpannableStringBuilder(source)
            override fun replace(start: Int, end: Int, replacement: String) {
                text.replace(start, end, replacement)
            }
        }
    }

    override fun singleCharPresentationReplacement(cp: Int, width: Int): String =
        presentationFormCache.getOrPut(cp) {
            val normalized = Normalizer.normalize(
                String(Character.toChars(cp)),
                Normalizer.Form.NFKC
            )
            if (normalized.codePointCount(0, normalized.length) == 1 &&
                normalized.length == width &&
                normalized.codePointAt(0) != cp
            ) {
                normalized
            } else {
                ""
            }
        }

    internal class Session {
        private val session = PlayerSubtitleRtlFix.TextSession()
        val profile get() = session.profile
        val sampleCount get() = session.sampleCount
        fun reset() = session.reset()
        fun fixText(text: CharSequence): CharSequence? = session.fixText(text)

        fun fixCue(cue: Cue): Cue {
            val text = cue.text ?: return cue
            val fixed = session.fixText(text) ?: return cue
            return cue.buildUpon().setText(fixed).build()
        }
    }

    fun newSession(): Session = Session()

    fun fixCueText(cue: Cue): Cue {
        val text = cue.text ?: return cue
        if (!containsStrongRtl(text)) return cue
        return fixCueText(cue, Profile())
    }

    fun fixTimedCues(cues: List<CuesWithTiming>): List<CuesWithTiming> {
        if (cues.isEmpty()) return cues
        val profile = analyzeLines(
            cues.asSequence()
                .flatMap { it.cues.asSequence() }
                .mapNotNull { it.text }
                .flatMap { splitLinesPreservingSpans(it).asSequence() }
        )

        var result: ArrayList<CuesWithTiming>? = null
        for (entryIndex in cues.indices) {
            val entry = cues[entryIndex]
            var fixedCues: ArrayList<Cue>? = null
            for (cueIndex in entry.cues.indices) {
                val original = entry.cues[cueIndex]
                val fixed = fixCueText(original, profile)
                if (fixed !== original) {
                    val target = fixedCues ?: ArrayList(entry.cues).also { fixedCues = it }
                    target[cueIndex] = fixed
                }
            }
            val fixedEntryCues = fixedCues ?: continue
            val target = result ?: ArrayList(cues).also { result = it }
            target[entryIndex] = copyTimedCues(entry, fixedEntryCues)
        }
        return result ?: cues
    }

    private fun fixCueText(cue: Cue, profile: Profile): Cue {
        val text = cue.text ?: return cue
        if (!containsStrongRtl(text)) return cue
        val fixed = fixText(text, profile) ?: return cue
        return cue.buildUpon().setText(fixed).build()
    }

    private fun copyTimedCues(entry: CuesWithTiming, cues: List<Cue>): CuesWithTiming =
        CuesWithTiming(cues, entry.startTimeUs, entry.durationUs)

    fun fixSyncCues(cues: List<SubtitleSyncCue>): List<SubtitleSyncCue> {
        if (cues.isEmpty()) return cues
        val profile = analyzeLines(
            cues.asSequence().flatMap { splitLinesPreservingSpans(it.text).asSequence() }
        )
        var result: ArrayList<SubtitleSyncCue>? = null
        for (i in cues.indices) {
            val original = cues[i]
            if (!containsStrongRtl(original.text)) continue
            val fixed = fixText(original.text, profile) ?: continue
            val target = result ?: ArrayList(cues).also { result = it }
            target[i] = original.copy(text = fixed.toString())
        }
        return result ?: cues
    }
}
