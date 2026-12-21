package com.nuvio.app.features.usenet

/** A run holds the signed-in sessions until releaseProbe(), even when cancelled. Each
 * successful measurement appends its reading before returning. */
interface ProviderMeasurements {
    val readings: List<TuneReading>
    val failure: TuneFailure?
    val downloadedBytes: Long
    fun probe(count: Int): List<UsenetProviderTestResult>
    fun releaseProbe()
    fun measure(phase: TuneProgress.Phase, port: Int, tls: Boolean, connections: Int): TuneReading?
}

/** Runs synchronously so the socket adapter can interrupt a run and release its sessions. */
fun ProviderMeasurements.tuneProvider(
    current: Int,
    savedPort: Int,
    savedTls: Boolean,
    onProbing: (Int) -> Unit,
    prepareArticles: () -> Boolean,
): TuneOutcome {
    val cap = TunePlan.probeCap(current)
    var held = 0
    var limit: Int? = null
    try {
        while (held < cap) {
            onProbing(held)
            val batch = probe(minOf(TunePlan.PROBE_BATCH, cap - held))
            held += batch.count { it == UsenetProviderTestResult.SUCCESS }
            val problem = batch.firstOrNull { it != UsenetProviderTestResult.SUCCESS } ?: continue
            if (held == 0) return TuneOutcome.Failed(TuneFailure.CONNECT, problem)
            // Only a second refusal confirms the limit. A transient failure does not.
            val retry = probe(1).single()
            if (retry != UsenetProviderTestResult.SUCCESS) {
                if (retry == UsenetProviderTestResult.REFUSED && UsenetProviderTestResult.REFUSED in batch) {
                    limit = held
                }
                break
            }
            held++
        }
    } finally {
        releaseProbe()
    }
    val tried = if (limit == null) held else limit + 1
    if (!prepareArticles()) return TuneOutcome.Failed(TuneFailure.TEST_DATA)
    val usable = TunePlan.usable(limit, tried)

    // 2. The port, at a few connections.
    val ports = TunePlan.ports(savedPort, savedTls)
    val portConnections = minOf(TunePlan.PORT_CONNECTIONS, usable)
    for ((port, tls) in ports) {
        val reading = measure(TuneProgress.Phase.PORT, port, tls, portConnections)
        if (reading == null && failure == TuneFailure.MISSING_ARTICLES) return TuneOutcome.Failed(TuneFailure.MISSING_ARTICLES)
    }
    val (port, tls) = TunePlan.pickPort(readings, savedPort to savedTls) { reading, count ->
        measure(TuneProgress.Phase.PORT, reading.port, reading.tls, count)
    } ?: return TuneOutcome.Failed(failure ?: TuneFailure.TOO_SLOW)

    // 3. The connection count on that port, rising until more stop helping or the limit is reached.
    val rising = mutableListOf<Double>()
    for (count in TunePlan.ladder(usable)) {
        val reading = measure(TuneProgress.Phase.CONNECTIONS, port, tls, count)
        rising += reading?.mbps ?: 0.0
        if (reading == null && failure == TuneFailure.CONNECT) break
        if (TunePlan.stopRising(rising)) break
    }
    if (current <= usable && readings.none { it.port == port && it.tls == tls && it.connections == current }) {
        measure(TuneProgress.Phase.CONNECTIONS, port, tls, current)
    }
    val round = readings.filter { it.port == port && it.tls == tls }
    val initial = TunePlan.averages(round) { it.connections }
    val candidate = TunePlan.fastestConnections(round) ?: return TuneOutcome.Failed(TuneFailure.TOO_SLOW)
    val repeats = mutableMapOf<Int, Double>()
    for (count in TunePlan.countsToRepeat(current, candidate, initial)) {
        val repeat = measure(TuneProgress.Phase.CONNECTIONS, port, tls, count)
        if (repeat?.connections == count) repeats[count] = repeat.mbps
    }
    val final = readings.filter { it.port == port && it.tls == tls }
    val fastest = TunePlan.fastestConnections(final) ?: return TuneOutcome.Failed(TuneFailure.TOO_SLOW)
    val recommended = TunePlan.recommend(current, fastest, limit, tried, initial, repeats)
    val speed = TunePlan.averages(final) { it.connections }
    val mbps = speed[recommended] ?: speed.filterKeys { it <= recommended }.maxByOrNull { it.key }?.value ?: speed.getValue(fastest)
    return TuneOutcome.Success(TuneResult(limit, tried, port, tls, recommended, fastest, mbps, readings.toList(), downloadedBytes))
}
