package com.nuvio.app.features.streams

const val STREAM_BADGE_IMPORT_LIMIT = 3

data class StreamBadgeRules(
    val imports: List<StreamBadgeImport> = emptyList(),
) {
    val hasImport: Boolean
        get() = imports.isNotEmpty()

    val activeImport: StreamBadgeImport?
        get() = imports.firstOrNull { it.isActive } ?: imports.firstOrNull()

    val enabledFilterCount: Int
        get() = activeImport?.enabledFilterCount ?: 0

    fun normalized(): StreamBadgeRules {
        val normalizedImports = mutableListOf<StreamBadgeImport>()
        imports.forEach { import ->
            val normalizedUrl = import.sourceUrl.trim()
            if (normalizedUrl.isBlank() || import.filters.isEmpty()) return@forEach
            val normalizedImport = import.copy(sourceUrl = normalizedUrl)
            val existingIndex = normalizedImports.indexOfFirst { it.sourceUrl.equals(normalizedUrl, ignoreCase = true) }
            if (existingIndex >= 0) {
                normalizedImports[existingIndex] = normalizedImport
            } else if (normalizedImports.size < STREAM_BADGE_IMPORT_LIMIT) {
                normalizedImports += normalizedImport
            }
        }
        if (normalizedImports.isEmpty()) return copy(imports = emptyList())
        val activeIndex = normalizedImports.indexOfFirst { it.isActive }.takeIf { it >= 0 } ?: 0
        return copy(
            imports = normalizedImports.mapIndexed { index, import ->
                import.copy(isActive = index == activeIndex)
            },
        )
    }

    fun upsert(import: StreamBadgeImport, activate: Boolean = true): StreamBadgeRules {
        val normalizedUrl = import.sourceUrl.trim()
        if (normalizedUrl.isBlank()) return normalized()
        val normalizedImport = import.copy(sourceUrl = normalizedUrl, isActive = activate)
        val replaced = imports.map { existing ->
            if (existing.sourceUrl.equals(normalizedUrl, ignoreCase = true)) normalizedImport else existing
        }
        val nextImports = if (imports.any { it.sourceUrl.equals(normalizedUrl, ignoreCase = true) }) {
            replaced
        } else {
            imports + normalizedImport
        }
        val activeImports = if (activate) {
            nextImports.map { existing ->
                existing.copy(isActive = existing.sourceUrl.equals(normalizedUrl, ignoreCase = true))
            }
        } else {
            nextImports
        }
        return copy(imports = activeImports).normalized()
    }

    fun setActiveSource(sourceUrl: String): StreamBadgeRules {
        val normalizedUrl = sourceUrl.trim()
        if (normalizedUrl.isBlank() || imports.none { it.sourceUrl.equals(normalizedUrl, ignoreCase = true) }) {
            return normalized()
        }
        return copy(
            imports = imports.map { import ->
                import.copy(isActive = import.sourceUrl.equals(normalizedUrl, ignoreCase = true))
            },
        ).normalized()
    }

    fun forPlayer(sourceUrl: String): StreamBadgeRules =
        if (sourceUrl.isBlank()) normalized() else setActiveSource(sourceUrl)

    fun removeSource(sourceUrl: String): StreamBadgeRules =
        copy(imports = imports.filterNot { it.sourceUrl.equals(sourceUrl.trim(), ignoreCase = true) }).normalized()

    override fun toString(): String =
        "StreamBadgeRules(imports=${imports.size}, activeFilters=$enabledFilterCount, groups=${imports.sumOf { it.groups.size }})"
}

data class StreamBadgeImport(
    val sourceUrl: String = "",
    val filters: List<StreamBadgeFilter> = emptyList(),
    val groups: List<StreamBadgeGroup> = emptyList(),
    val isActive: Boolean = true,
) {
    val enabledFilterCount: Int
        get() = filters.count { it.isEnabled }

    override fun toString(): String =
        "StreamBadgeImport(sourceUrl=$sourceUrl, filters=${filters.size}, groups=${groups.size}, isActive=$isActive)"
}

data class StreamBadgeFilter(
    val id: String = "",
    val groupId: String = "",
    val name: String = "",
    val pattern: String = "",
    val imageURL: String = "",
    val isEnabled: Boolean = true,
    val tagColor: String = "",
    val tagStyle: String = "",
    val textColor: String = "",
    val borderColor: String = "",
)

data class StreamBadgeGroup(
    val id: String = "",
    val name: String = "",
    val color: String = "",
    val isExpanded: Boolean = true,
)

sealed interface StreamBadgeImportResult {
    data class Success(val rules: StreamBadgeRules) : StreamBadgeImportResult
    data class Error(val message: String) : StreamBadgeImportResult
}

/** A badge filter's compiled pattern. */
fun interface BadgeRegex {
    fun containsMatchIn(input: String): Boolean
}

open class MatchStreamBadges(private val compileBadgeRegex: (String) -> BadgeRegex?) {
    private val WHITESPACE_PATTERN = Regex("\\s+")

    fun compile(rules: StreamBadgeRules): List<CompiledStreamBadgeFilter> {
        if (!rules.hasImport) return emptyList()
        return rules.normalized().imports.filter { it.isActive }.flatMap { import ->
            import.filters.mapNotNull { filter ->
                if (!filter.isEnabled || filter.name.isBlank() || filter.pattern.isBlank()) {
                    return@mapNotNull null
                }
                val regex = compileBadgeRegex(filter.pattern) ?: return@mapNotNull null
                CompiledStreamBadgeFilter(
                    name = filter.name,
                    badge = StreamBadge(
                        name = filter.name,
                        imageURL = filter.imageURL,
                        tagColor = filter.tagColor,
                        tagStyle = filter.tagStyle,
                        textColor = filter.textColor,
                        borderColor = filter.borderColor,
                    ),
                    regex = regex,
                    groupId = filter.groupId,
                )
            }
        }
    }

    fun matchedNames(stream: StreamItem, rules: StreamBadgeRules): List<String> =
        matchedNames(stream, compile(rules))

    fun matchedNames(stream: StreamItem, filters: List<CompiledStreamBadgeFilter>): List<String> {
        return matchedBadges(stream, filters).map { it.name }
    }

    fun matchedBadges(stream: StreamItem, filters: List<CompiledStreamBadgeFilter>): List<StreamBadge> {
        if (filters.isEmpty()) return emptyList()
        return matchedBadges(badgeMatchCandidates(stream), filters)
    }

    /** [ensureActive] runs before each filter, so a caller can stop a long match part way through. */
    fun matchedBadges(
        candidates: List<String>,
        filters: List<CompiledStreamBadgeFilter>,
        ensureActive: () -> Unit = {},
    ): List<StreamBadge> {
        if (filters.isEmpty() || candidates.isEmpty()) return emptyList()

        val normalized = candidates.map { it.replace(WHITESPACE_PATTERN, " ") }
        val matched = linkedMapOf<String, StreamBadge>()
        filters.forEach { filter ->
            ensureActive()
            if (normalized.any { candidate -> filter.regex.containsMatchIn(candidate) }) {
                val key = filter.badge.dedupeKey()
                if (key !in matched) matched[key] = filter.badge
            }
        }
        return matched.values.toList()
    }

    /**
     * Two-phase badge matching for the player.
     * @see [matchedBadges] for the single-phase stream list variant.
     */
    fun matchedPlayerBadges(
        playbackCandidate: String?,
        metaCandidates: List<String>,
        filters: List<CompiledStreamBadgeFilter>
    ): List<StreamBadge> {
        if (filters.isEmpty()) return emptyList()
        val playback = playbackCandidate?.replace(WHITESPACE_PATTERN, " ")
        val meta = metaCandidates.map { it.replace(WHITESPACE_PATTERN, " ") }
        val playbackHits = filters.map { playback != null && it.regex.containsMatchIn(playback) }
        val coveredGroups = filters.filterIndexed { i, f -> playbackHits[i] && f.groupId.isNotBlank() }
            .mapTo(hashSetOf()) { it.groupId }
        val matched = linkedMapOf<String, StreamBadge>()
        filters.forEachIndexed { i, filter ->
            val hit = playbackHits[i] ||
                (filter.groupId.isBlank() || filter.groupId !in coveredGroups) &&
                meta.any { filter.regex.containsMatchIn(it) }
            if (hit) {
                val key = filter.badge.dedupeKey()
                if (key !in matched) matched[key] = filter.badge
            }
        }
        return matched.values.toList()
    }

    fun badgeMatchCandidates(stream: StreamItem): List<String> {
        val candidates = candidateSources(stream)
            .filterNotNull()
            .map { it.replace(WHITESPACE_PATTERN, " ").trim() }
            .filter { it.isNotBlank() }
            .distinct()

        return if (candidates.size <= 1) {
            candidates
        } else {
            candidates + candidates.joinToString(" ")
        }
    }

    /**
     * Joins everything [badgeMatchCandidates] reads from [stream], so streams with the same key
     * match the same badges and a stream's badges can be found again after it is replaced.
     */
    fun matchKey(stream: StreamItem): String =
        candidateSources(stream).joinToString(MATCH_KEY_SEPARATOR) { it.orEmpty() }

    private fun candidateSources(stream: StreamItem): List<String?> {
        val resolve = stream.clientResolve
        val raw = resolve?.stream?.raw
        val parsed = raw?.parsed
        return listOf(
            raw?.filename,
            resolve?.filename,
            stream.behaviorHints.filename,
            stream.debridCacheStatus?.cachedName,
            raw?.torrentName,
            resolve?.torrentName,
            stream.name,
            stream.title,
            stream.description,
            parsed?.rawTitle,
            parsed?.parsedTitle,
            parsed?.resolution,
            parsed?.quality,
            parsed?.codec,
            parsed?.edition,
            parsed?.audio?.joinToString(" "),
            parsed?.channels?.joinToString(" "),
            parsed?.hdr?.joinToString(" "),
            parsed?.group,
            stream.sourceName,
            stream.addonName,
        )
    }
}

private const val MATCH_KEY_SEPARATOR = "\u0001"

data class CompiledStreamBadgeFilter(
    val name: String,
    val badge: StreamBadge,
    val regex: BadgeRegex,
    val groupId: String = "",
)

private fun StreamBadge.dedupeKey(): String =
    (imageURL.takeIf { it.isNotBlank() } ?: name).lowercase()


enum class BadgeSourceIssue { MISSING_URL, INVALID_SCHEME, LIMIT_REACHED }

fun StreamBadgeRules.sourceIssue(url: String): BadgeSourceIssue? {
    if (url.isBlank()) return BadgeSourceIssue.MISSING_URL
    if (!url.startsWith("https://", true) && !url.startsWith("http://", true)) return BadgeSourceIssue.INVALID_SCHEME
    if (imports.size >= STREAM_BADGE_IMPORT_LIMIT && imports.none { it.sourceUrl.equals(url, true) }) {
        return BadgeSourceIssue.LIMIT_REACHED
    }
    return null
}
