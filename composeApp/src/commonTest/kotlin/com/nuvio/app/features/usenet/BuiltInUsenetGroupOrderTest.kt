package com.nuvio.app.features.usenet

import com.nuvio.app.features.streams.AddonStreamGroup
import com.nuvio.app.features.streams.StreamAutoPlaySelector
import kotlin.test.Test
import kotlin.test.assertEquals

/** NuvioTV's tests of the same rules. */
class BuiltInUsenetGroupOrderTest {
    private val urls = listOf("https://a.example", "https://b.example", "https://c.example")

    @Test
    fun streamGroupsFollowBuiltInUsenetsPlace() {
        val names = listOf("Addon 0", "Addon 1", "Addon 2")
        val groups = (names + BUILT_IN_USENET_GROUP_NAME + "A plugin").map {
            AddonStreamGroup(addonName = it, addonId = it, streams = emptyList())
        }
        val order = BuiltInUsenetOrder.sourceOrder(names, urls, BUILT_IN_USENET_GROUP_NAME, listOf("https://a.example"))
        assertEquals(
            listOf("Addon 0", BUILT_IN_USENET_GROUP_NAME, "Addon 1", "Addon 2", "A plugin"),
            StreamAutoPlaySelector.orderAddonStreams(groups, order).map { it.addonName },
        )
        // Never placed, or with no search, it follows the addons as before.
        assertEquals(names + BUILT_IN_USENET_GROUP_NAME, BuiltInUsenetOrder.sourceOrder(names, urls, BUILT_IN_USENET_GROUP_NAME, null))
        assertEquals(names, BuiltInUsenetOrder.sourceOrder(names, urls, null, emptyList()))
    }
}
