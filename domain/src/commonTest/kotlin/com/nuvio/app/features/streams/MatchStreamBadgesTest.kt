package com.nuvio.app.features.streams

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class MatchStreamBadgesTest {
    private val filters = listOf(
        StreamBadgeFilter(name = "A", pattern = "1080p", groupId = "quality"),
        StreamBadgeFilter(name = "B", pattern = "720p", groupId = "quality"),
        StreamBadgeFilter(name = "C", pattern = "HEVC"),
    )

    @Test
    fun videoMatchesTakePriorityWithinTheirOwnGroup() {
        val matcher = MatchStreamBadges { pattern -> BadgeRegex { it.contains(pattern) } }
        val rules = StreamBadgeRules(listOf(StreamBadgeImport("https://badges", filters)))
        val badges = matcher.matchedPlayerBadges("720p", listOf("1080p HEVC"), matcher.compile(rules))
        assertEquals(listOf("B", "C"), badges.map { it.name })
    }

    @Test
    fun existingSourceCanBeUpdatedAtLimit() {
        val rules = StreamBadgeRules((1..3).map { StreamBadgeImport("https://source/" + it, filters) }).normalized()
        assertNull(rules.sourceIssue("https://SOURCE/1"))
        assertEquals(BadgeSourceIssue.LIMIT_REACHED, rules.sourceIssue("https://extra"))
        assertEquals(BadgeSourceIssue.INVALID_SCHEME, rules.sourceIssue("file:x"))
    }
}
