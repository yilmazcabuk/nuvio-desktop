package com.nuvio.app.features.home

import kotlinx.coroutines.CancellationException

interface CollectionAnimationCache {
    fun read(url: String): ByteArray?
    fun discard(url: String)
    fun store(url: String, bytes: ByteArray)
}

/**
 * A still image is a valid result but never belongs in the animation cache.
 * A failed decode can be retried, including by replacing a corrupt cached copy.
 */
class LoadCollectionAnimation<Image : Any>(
    private val download: suspend (String) -> ByteArray?,
    private val decode: (ByteArray) -> Image?,
    private val cache: CollectionAnimationCache? = null,
    private val isAnimated: (Image) -> Boolean = { true },
) {
    suspend operator fun invoke(url: String): Image? {
        cache?.read(url)?.let { bytes ->
            val image = decode(bytes)
            if (image == null || !isAnimated(image)) cache.discard(url)
            if (image != null) return image
        }

        return try {
            val bytes = download(url) ?: return null
            val image = decode(bytes) ?: return null
            if (isAnimated(image)) cache?.store(url, bytes)
            image
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
    }
}
