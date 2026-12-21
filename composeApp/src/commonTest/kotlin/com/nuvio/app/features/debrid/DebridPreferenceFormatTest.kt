package com.nuvio.app.features.debrid

import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals

class DebridPreferenceFormatTest {
    @Test fun partialSavedPreferencesKeepDefaultsAndEnumNames() {
        val json = """{"maxPerQuality":2,"preferredResolutions":["P1080"],"sortCriteria":[{"key":"QUALITY"}]}"""
        val settings = Json.decodeFromString(DebridStreamPreferencesSerializer, json)
        assertEquals(2, settings.maxPerQuality)
        assertEquals(listOf(DebridStreamResolution.P1080), settings.preferredResolutions)
        assertEquals(listOf(DebridStreamSortCriterion(DebridStreamSortKey.QUALITY)), settings.sortCriteria)
        val encoded = Json.encodeToString(DebridStreamPreferencesSerializer, settings)
        assertEquals(Json.parseToJsonElement(json), Json.parseToJsonElement(encoded))
    }
}
