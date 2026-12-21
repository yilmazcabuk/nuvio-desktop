package com.nuvio.app.features.updater.application

import com.nuvio.app.features.updater.domain.UpdateChannel
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class UpdatePreferencesTest {
    @Test
    fun singleChannelCorrectsSavedChoiceWithoutClearingIgnoredRelease() {
        val store = Store(channel = UpdateChannel.BETA, ignoredTag = "2.0.0")
        val preferences = UpdatePreferences(store, "1.0.0", singleChannel = true, supported = true)
        preferences.setChannel(UpdateChannel.STABLE)
        assertEquals(UpdateChannel.ALL_RELEASES, preferences.channel.value)
        assertEquals(UpdateChannel.ALL_RELEASES, store.channel)
        assertEquals("2.0.0", store.ignoredTag)
    }

    @Test
    fun unsupportedBuildDoesNotPersistItsDefault() {
        val store = Store()
        val preferences = UpdatePreferences(store, "1.0.0-beta.1", singleChannel = false, supported = false)
        assertEquals(UpdateChannel.BETA, preferences.channel.value)
        assertNull(store.channel)
    }

    @Test
    fun onlyAnEffectiveChannelChangeClearsTheIgnoredRelease() {
        val store = Store()
        val preferences = UpdatePreferences(store, "1.0.0", singleChannel = false, supported = true)
        preferences.ignore("2.0.0")
        preferences.setChannel(UpdateChannel.STABLE)
        assertEquals("2.0.0", preferences.ignoredTag)
        preferences.setChannel(UpdateChannel.BETA)
        assertNull(store.ignoredTag)
        assertEquals(UpdateChannel.BETA, store.channel)
    }

    private class Store(
        var channel: UpdateChannel? = null,
        override var ignoredTag: String? = null,
    ) : UpdatePreferenceStore {
        override fun savedChannel() = channel
        override fun saveChannel(channel: UpdateChannel) {
            this.channel = channel
        }
    }
}
