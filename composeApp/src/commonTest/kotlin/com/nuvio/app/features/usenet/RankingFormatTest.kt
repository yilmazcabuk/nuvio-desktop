package com.nuvio.app.features.usenet

import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals

class RankingFormatTest {
    @Test fun storedProfilePreservesNestedDefaultsAndEnumNames() {
        val json = """{"preset":"CUSTOM","custom":{"sort":[{"key":"SCORE"}],"rules":[{"conditions":[{"value":"sample"}]}]}}"""
        val decoded = Json.decodeFromString(StreamRankingSettingsSerializer, json)
        assertEquals(StreamRankingKey.SCORE, decoded.custom?.sort?.single()?.key)
        assertEquals("sample", decoded.custom?.rules?.single()?.conditions?.single()?.value)
        assertEquals(Json.parseToJsonElement(json), Json.parseToJsonElement(Json.encodeToString(StreamRankingSettingsSerializer, decoded)))
    }
}
