package com.nuvio.app.features.usenet

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TunePlanTest {
    private fun reading(connections: Int, mbps: Double, port: Int = 563, tls: Boolean = true) =
        TuneReading(port, tls, connections, mbps)

    @Test fun `usable connections leave a tenth of the limit`() {
        assertEquals(48, TunePlan.usable(53, 54))
        assertEquals(90, TunePlan.usable(100, 101))
        assertEquals(1, TunePlan.usable(1, 2))
        assertEquals(4, TunePlan.usable(5, 6))
        assertEquals(100, TunePlan.usable(null, 100))
    }

    @Test fun `the probe goes past a low allowance but not without bound`() {
        assertEquals(100, TunePlan.probeCap(20))
        assertEquals(150, TunePlan.probeCap(150))
        assertEquals(200, TunePlan.probeCap(4096))
    }

    @Test fun `the ladder ends at the usable count`() {
        assertEquals(listOf(4, 8, 12, 16, 24, 32, 48), TunePlan.ladder(48))
        assertEquals(listOf(4, 8, 10), TunePlan.ladder(10))
        assertEquals(listOf(3), TunePlan.ladder(3))
    }

    @Test fun `TLS providers only try TLS ports, the current one first`() {
        assertEquals(listOf(563 to true, 443 to true), TunePlan.ports(port = 563, tls = true))
        assertEquals(listOf(5563 to true, 563 to true, 443 to true), TunePlan.ports(port = 5563, tls = true))
        assertEquals(listOf(119 to false), TunePlan.ports(port = 119, tls = false))
    }

    @Test fun `the fewest connections near the best speed are the fastest`() {
        // 16 averages 202; 8 at 190 is below 95% of it, 24 at 198 is near but uses more.
        val readings = listOf(reading(4, 100.0), reading(8, 190.0), reading(16, 200.0), reading(24, 198.0), reading(16, 204.0))
        assertEquals(16, TunePlan.fastestConnections(readings))
        assertEquals(8, TunePlan.fastestConnections(listOf(reading(8, 195.0), reading(16, 202.0))))
        assertEquals(16, TunePlan.fastestConnections(listOf(reading(8, 150.0), reading(16, 200.0), reading(24, 205.0))))
        assertNull(TunePlan.fastestConnections(emptyList()))
    }

    @Test fun `the allowance is lowered only to the limit and raised only for speed`() {
        val initial = mapOf(10 to 100.0, 32 to 130.0)
        val repeat = mapOf(10 to 101.0, 32 to 125.0)
        assertEquals(48, TunePlan.recommend(100, 16, 53, 54, emptyMap(), emptyMap()))
        assertEquals(30, TunePlan.recommend(30, 16, 53, 54, initial, repeat))
        assertEquals(300, TunePlan.recommend(300, 16, null, 200, initial, repeat))
        assertEquals(32, TunePlan.recommend(10, 32, 53, 54, initial, repeat))
        assertEquals(10, TunePlan.recommend(10, 32, 53, 54, initial, mapOf(10 to 120.0, 32 to 125.0)))
        assertEquals(10, TunePlan.recommend(10, 32, 53, 54, initial, emptyMap()))
        assertEquals(10, TunePlan.recommend(10, 32, 53, 54, mapOf(32 to 130.0), repeat))
    }

    @Test fun `only a possible raise is measured again`() {
        assertEquals(listOf(8, 16), TunePlan.countsToRepeat(8, 16, mapOf(8 to 100.0, 16 to 130.0)))
        // The proposed count is not above the saved one.
        assertEquals(emptyList<Int>(), TunePlan.countsToRepeat(50, 12, mapOf(12 to 100.0, 16 to 98.0, 50 to 99.0)))
        // The saved count was above the usable range, so it was not measured.
        assertEquals(emptyList<Int>(), TunePlan.countsToRepeat(55, 54, mapOf(48 to 668.0, 54 to 703.0)))
        assertEquals(emptyList<Int>(), TunePlan.countsToRepeat(8, 16, mapOf(16 to 130.0)))
    }

    @Test fun `skipping the repeats never changes the recommendation`() {
        // Where nothing is repeated now, the two best counts measured again (as before) with any
        // speeds lead to the same recommendation as no repeat at all.
        val random = Random(7)
        val counts = listOf(4, 8, 12, 16, 24, 32, 48, 54)
        var checked = 0
        repeat(20_000) {
            val limit = if (random.nextBoolean()) null else random.nextInt(5, 70)
            val tried = limit?.plus(1) ?: random.nextInt(5, 70)
            val current = random.nextInt(1, 70)
            val measured = counts.shuffled(random).take(random.nextInt(1, counts.size + 1)) +
                if (random.nextBoolean()) listOf(current) else emptyList()
            // Coarse speeds, so ties and near ties happen.
            val round = measured.distinct().map { reading(it, random.nextInt(1, 20) * 10.0) }
            val initial = TunePlan.averages(round) { it.connections }
            val candidate = TunePlan.fastestConnections(round)!!
            if (TunePlan.countsToRepeat(current, candidate, initial).isNotEmpty()) return@repeat
            val repeated = initial.entries.sortedByDescending { it.value }.take(2)
                .map { reading(it.key, random.nextInt(1, 20) * 10.0) }
            val withRepeats = TunePlan.recommend(current, TunePlan.fastestConnections(round + repeated)!!, limit, tried,
                initial, repeated.associate { it.connections to it.mbps })
            assertEquals(TunePlan.recommend(current, candidate, limit, tried, initial, emptyMap()), withRepeats)
            checked++
        }
        assertTrue(checked > 5_000)
    }

    @Test fun `the current port stays unless another is clearly faster`() {
        val current = 563 to true
        fun pick(vararg readings: TuneReading) = TunePlan.pickPort(readings.toList(), current) { _, _ ->
            error("Equal counts should need no recheck")
        }
        assertEquals(current, pick(reading(8, 100.0), reading(8, 108.0, port = 443)))
        assertEquals(443 to true, pick(reading(8, 100.0), reading(8, 130.0, port = 443)))
        assertEquals(443 to true, pick(reading(8, 130.0, port = 443)))
        assertNull(pick())
    }

    @Test fun `partially opened port samples are compared at a common count`() {
        val current = 563 to true
        val partial = listOf(reading(3, 100.0), reading(8, 180.0, port = 443))
        assertEquals(current, TunePlan.pickPort(partial, current) { old, count ->
            assertEquals(443, old.port)
            assertEquals(3, count)
            old.copy(connections = count, mbps = 105.0)
        })
        assertEquals(443 to true, TunePlan.pickPort(partial, current) { old, count ->
            old.copy(connections = count, mbps = 120.0)
        })
        val partialAlternate = listOf(reading(8, 100.0), reading(3, 140.0, port = 443))
        assertEquals(current, TunePlan.pickPort(partialAlternate, current) { _, _ -> null })
        assertEquals(current, TunePlan.pickPort(partialAlternate, current) { old, _ -> old.copy(connections = 2) })
    }

    @Test fun `a rising round stops after two steps without gain`() {
        assertFalse(TunePlan.stopRising(listOf(50.0, 100.0)))
        assertFalse(TunePlan.stopRising(listOf(50.0, 100.0, 150.0, 151.0)))
        assertTrue(TunePlan.stopRising(listOf(50.0, 100.0, 150.0, 151.0, 149.0)))
        assertTrue(TunePlan.stopRising(listOf(100.0, 0.0, 0.0)))
    }

    @Test fun `message ids are read from segments`() {
        val nzb = """<file subject="x"><segments>
            <segment bytes="739666" number="1">abc-1@nyuu</segment>
            <segment number="2" bytes="10"> <def@host> </segment></segments></file>"""
        assertEquals(listOf("abc-1@nyuu", "def@host"), TunePlan.messageIds(nzb))
    }

    @Test fun `a finished step waits for the bodies still due, within bounds`() {
        // 16 connections, 4 bodies of 0.7 MB each, at 20 MB/s: 2.24 s expected, waited up to twice that.
        assertEquals(4480L, TunePlan.drainMs(16, 4, 700_000.0, 20_000_000.0))
        assertEquals(TunePlan.MIN_DRAIN_MS, TunePlan.drainMs(4, 4, 700_000.0, 20_000_000.0))
        assertEquals(TunePlan.MAX_DRAIN_MS, TunePlan.drainMs(48, 4, 700_000.0, 1_000_000.0))
        assertEquals(TunePlan.MIN_DRAIN_MS, TunePlan.drainMs(8, 4, 0.0, 20_000_000.0))
        assertEquals(TunePlan.MIN_DRAIN_MS, TunePlan.drainMs(8, 4, 700_000.0, 0.0))
    }
}
