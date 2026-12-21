package com.nuvio.app.features.updater

import com.nuvio.app.features.updater.domain.UpdateChannel
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PlatformUpdatePreferencesTest {
    @Test
    fun savedChannelsAreCaseInsensitive() {
        assertEquals(UpdateChannel.STABLE, UpdateChannel.fromStoredValue("stable"))
        assertEquals(UpdateChannel.BETA, UpdateChannel.fromStoredValue("BETA"))
        assertEquals(UpdateChannel.ALL_RELEASES, UpdateChannel.fromStoredValue("all"))
        assertNull(UpdateChannel.fromStoredValue(null))
        assertNull(UpdateChannel.fromStoredValue("nightly"))
    }
}
