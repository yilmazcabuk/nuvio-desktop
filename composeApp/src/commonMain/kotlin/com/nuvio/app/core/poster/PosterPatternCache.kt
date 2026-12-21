package com.nuvio.app.core.poster

import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized

/** Keep compiled templates across repeated requests while scrolling. */
internal object PosterPatternCache {
    private val lock = SynchronizedObject()
    private val patterns = mutableMapOf<String, CustomPosterUrlResolver.Pattern>()

    fun resolve(
        pattern: String,
        ids: CustomPosterUrlResolver.ContentIds,
        type: String,
        shape: String = "poster",
    ): String? {
        val prepared = synchronized(lock) {
            patterns.getOrPut(pattern) {
                if (patterns.size > 32) patterns.clear()
                CustomPosterUrlResolver.prepare(pattern)
            }
        }
        return prepared.resolve(ids, type, shape)
    }
}
