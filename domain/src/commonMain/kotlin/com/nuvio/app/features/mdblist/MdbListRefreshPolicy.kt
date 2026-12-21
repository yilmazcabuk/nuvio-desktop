package com.nuvio.app.features.mdblist

private const val JOURNAL_RETENTION_MS = 30L * 24 * 60 * 60 * 1_000

fun mdbListJournalExpired(serverTimeMs: Long, watermarkMs: Long?): Boolean =
    watermarkMs == null || serverTimeMs - watermarkMs !in 0 until JOURNAL_RETENTION_MS

interface MdbListActivityLog {
    val values: Map<String, String?>

    fun watchedChanged(previous: MdbListActivityLog): Boolean = changed(previous) {
        it.contains("watched") || it == "journal_at"
    }

    fun playbackChanged(previous: MdbListActivityLog): Boolean = changed(previous) { it.contains("paused") }
    fun droppedChanged(previous: MdbListActivityLog): Boolean = changed(previous) { it.contains("dropped") }
    fun ratingsChanged(previous: MdbListActivityLog): Boolean = changed(previous) {
        it == "rated_at" || it == "journal_at"
    }

    private fun changed(previous: MdbListActivityLog, includes: (String) -> Boolean): Boolean =
        (values.keys + previous.values.keys).filter(includes).any { values[it] != previous.values[it] }
}
