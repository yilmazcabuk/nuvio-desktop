package com.nuvio.app.features.trakt

import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SendTraktScrobbleTest {
    @Test
    fun suppressesOnlyRecentNearbyDuplicatesForTheSameProfileActionAndItem() {
        val stamp = TraktScrobbleStamp(1, "start", "a", 20f, 0L)
        assertTrue(stamp.suppresses(1, "start", "a", 21.5f, 7999))
        assertFalse(stamp.suppresses(1, "start", "a", 21.5f, 8000))
        assertFalse(stamp.suppresses(1, "start", "a", 22f, 1))
        assertFalse(stamp.suppresses(1, "stop", "a", 20f, 1))
        assertFalse(stamp.suppresses(2, "start", "a", 20f, 1))
        assertFalse(stamp.suppresses(1, "start", "b", 20f, 1))
    }

    @Test
    fun stopRetriesOverloadAndTransportFailureThenRefreshesOnceOnConflict() = runTest {
        var refreshes = 0
        var attempts = 0
        val progress = mutableListOf<Float>()
        val sender = SendTraktScrobble(
            activeProfileId = { 1 },
            authorize = {
                TraktScrobbleTransport { _, _, percent ->
                    progress.add(percent)
                    suspend {
                        when (++attempts) {
                            1 -> TraktScrobbleResponse(503)
                            2 -> error("temporary failure")
                            else -> TraktScrobbleResponse(409)
                        }
                    }
                }
            },
            resolveEpisode = { null },
            now = { 1L },
            refresh = { refreshes++ },
            warn = { _, _ -> },
        )
        assertNull(sender.buildItem("movie", "bad", null, "title", null, null, null))
        val item = requireNotNull(sender.buildItem("movie", "bad", "tt12345", "title", null, null, null))
        sender.scrobbleStop(2, item, 99f)
        sender.scrobbleStop(1, item, 120f)
        sender.scrobbleStop(1, item, 99f)
        assertEquals(3, attempts)
        assertEquals(listOf(100f), progress)
        assertEquals(1, refreshes)
    }
}
