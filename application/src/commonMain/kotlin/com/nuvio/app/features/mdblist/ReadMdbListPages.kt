package com.nuvio.app.features.mdblist

data class MdbListPage<T>(
    val items: List<T>,
    val nextCursor: String? = null,
    val nextOffset: Int? = null,
    val serverTime: String? = null,
    val requiresFullSync: Boolean = false
)

class MdbListDecodingException : Exception("MDBList returned an incomplete response")

data class MdbListPagePosition(val cursor: String? = null, val offset: Int? = null)

/** A journal requires cursor pagination and can invalidate all pages already received. */
suspend fun <T> readMdbListPages(
    journal: Boolean,
    fetch: suspend (MdbListPagePosition) -> MdbListPage<T>,
): MdbListPage<T> {
    val results = mutableListOf<T>()
    val visited = mutableSetOf<MdbListPagePosition>()
    var position = MdbListPagePosition()
    var serverTime: String? = null
    repeat(1_000) {
        if (!visited.add(position)) throw MdbListDecodingException()
        val page = fetch(position)
        if (page.requiresFullSync) return page.copy(items = emptyList())
        results += page.items
        serverTime = serverTime ?: page.serverTime
        position = when {
            page.nextCursor != null -> MdbListPagePosition(cursor = page.nextCursor)
            page.nextOffset != null && !journal -> MdbListPagePosition(offset = page.nextOffset)
            page.nextOffset != null -> throw MdbListDecodingException()
            else -> return MdbListPage(results, serverTime = serverTime)
        }
    }
    throw MdbListDecodingException()
}
