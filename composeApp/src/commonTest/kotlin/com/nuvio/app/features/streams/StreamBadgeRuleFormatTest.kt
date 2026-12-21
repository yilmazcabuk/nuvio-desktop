package com.nuvio.app.features.streams

import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals

class StreamBadgeRuleFormatTest {
    @Test
    fun readAndWriteNestedBadgePack() {
        val source = """{"imports":[{"sourceUrl":"https://badges","filters":[{"name":"UHD","pattern":"2160p"}]}]}"""
        val rules = Json.decodeFromString(StreamBadgeRulesSerializer, source)
        assertEquals("UHD", rules.activeImport?.filters?.single()?.name)
        assertEquals(source, Json.encodeToString(StreamBadgeRulesSerializer, rules))
    }
}
