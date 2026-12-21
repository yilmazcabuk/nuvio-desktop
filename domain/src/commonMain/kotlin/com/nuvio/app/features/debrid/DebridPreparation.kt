package com.nuvio.app.features.debrid

import com.nuvio.app.features.streams.AddonStreamGroup
import com.nuvio.app.features.streams.StreamAutoPlayMode
import com.nuvio.app.features.streams.StreamItem

object DebridPreparation {
    fun prioritizeCandidates(
        streams: List<StreamItem>,
        limit: Int,
        autoPlayMode: StreamAutoPlayMode,
        autoPlayRegex: String,
        select: () -> StreamItem?,
    ): List<StreamItem> {
        if (limit <= 0) return emptyList()
        val candidates = streams
            .filter { stream ->
                stream.playableDirectUrl == null &&
                    stream.isAddonDebridCandidate &&
                    (stream.isDirectDebridStream || stream.isCachedDebridTorrentStream)
            }
            .distinctBy { it.preparationKey() }
        if (candidates.isEmpty()) return emptyList()

        val prioritized = mutableListOf<StreamItem>()
        val autoPlaySelection = select()
        if (autoPlaySelection?.let { it.isAddonDebridCandidate && (it.isDirectDebridStream || it.isCachedDebridTorrentStream) } == true) {
            candidates.firstOrNull { it.preparationKey() == autoPlaySelection.preparationKey() }
                ?.let(prioritized::add)
        }

        if (autoPlayMode == StreamAutoPlayMode.REGEX_MATCH) {
            val regex = runCatching {
                Regex(autoPlayRegex.trim(), RegexOption.IGNORE_CASE)
            }.getOrNull()
            if (regex != null) {
                candidates
                    .filter { candidate ->
                        prioritized.none { it.preparationKey() == candidate.preparationKey() } &&
                            regex.containsMatchIn(candidate.searchableText())
                    }
                    .forEach(prioritized::add)
            }
        }

        candidates
            .filter { candidate -> prioritized.none { it.preparationKey() == candidate.preparationKey() } }
            .forEach(prioritized::add)

        return prioritized.take(limit)
    }

    fun replacePreparedStream(
        groups: List<AddonStreamGroup>,
        original: StreamItem,
        prepared: StreamItem,
        eligibleGroupIds: Set<String>? = null,
    ): List<AddonStreamGroup> {
        val key = original.preparationKey()
        return groups.map { group ->
            if (eligibleGroupIds != null && group.addonId !in eligibleGroupIds) return@map group
            var changed = false
            val updatedStreams = group.streams.map { stream ->
                if (stream.preparationKey() == key) {
                    changed = true
                    prepared.copy(
                        addonName = stream.addonName,
                        addonId = stream.addonId,
                        sourceName = stream.sourceName,
                    )
                } else {
                    stream
                }
            }
            if (changed) group.copy(streams = updatedStreams) else group
        }
    }
}

private fun StreamItem.preparationKey(): String {
    val resolve = clientResolve
    if (resolve != null) {
        return listOf(
            resolve.service.orEmpty().lowercase(),
            resolve.infoHash.orEmpty().lowercase(),
            resolve.fileIdx?.toString().orEmpty(),
            resolve.filename.orEmpty().lowercase(),
            resolve.torrentName.orEmpty().lowercase(),
            resolve.magnetUri.orEmpty().lowercase(),
        ).joinToString("|")
    }

    return listOf(
        addonId.lowercase(),
        infoHash.orEmpty().lowercase(),
        fileIdx?.toString().orEmpty(),
        behaviorHints.filename.orEmpty().lowercase(),
        playableDirectUrl.orEmpty().lowercase(),
        name.orEmpty().lowercase(),
        title.orEmpty().lowercase(),
    ).joinToString("|")
}

private fun StreamItem.searchableText(): String =
    buildString {
        append(addonName).append(' ')
        append(name.orEmpty()).append(' ')
        append(title.orEmpty()).append(' ')
        append(description.orEmpty()).append(' ')
        append(playableDirectUrl.orEmpty())
    }
