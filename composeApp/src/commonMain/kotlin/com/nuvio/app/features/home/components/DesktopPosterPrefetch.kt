package com.nuvio.app.features.home.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalDensity
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import com.nuvio.app.core.poster.CustomPosterFallbackInterceptor
import com.nuvio.app.core.ui.AnimatedArtworkMode
import com.nuvio.app.core.ui.LocalWindowsMotion
import com.nuvio.app.core.ui.NuvioDesktopImageScaling
import com.nuvio.app.core.ui.ScreenActivityEffect
import com.nuvio.app.core.ui.applyDesktopImageOptions
import com.nuvio.app.core.ui.desktopCatalogShelfPosterBaseWidthDp
import com.nuvio.app.core.ui.desktopPosterScaling
import com.nuvio.app.core.ui.rememberPosterCardStyleUiState
import com.nuvio.app.features.home.MetaPreview
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

internal data class PosterPrefetchRequest(
    val url: String,
    val fallback: String?,
    val scaling: NuvioDesktopImageScaling.Card,
    val animated: Boolean,
) {
    fun build(context: PlatformContext): ImageRequest = ImageRequest.Builder(context)
        .data(url)
        .applyDesktopImageOptions(scaling, animated)
        .apply {
            if (fallback != null) memoryCacheKeyExtra(CustomPosterFallbackInterceptor.FALLBACK_URL_KEY, fallback)
        }
        .build()
}

internal val LocalPosterPrefetchQueue = staticCompositionLocalOf<PosterPrefetchQueue<PosterPrefetchRequest>?> { null }

@Composable
internal fun rememberPosterPrefetchQueue(): PosterPrefetchQueue<PosterPrefetchRequest> {
    val context = LocalPlatformContext.current
    val scope = rememberCoroutineScope()
    return remember(context, scope) {
        PosterPrefetchQueue(scope) { request: PosterPrefetchRequest ->
            SingletonImageLoader.get(context).execute(request.build(context)) is SuccessResult
        }
    }
}

/**
 * One queue on the composition dispatcher. A shelf owns only its current lookahead window.
 * Keep overlapping jobs on small scrolls, share identical requests across shelves and cancel
 * obsolete work immediately. Only speculative loads use these permits.
 */
internal class PosterPrefetchQueue<T : Any>(
    private val scope: CoroutineScope,
    concurrency: Int = 4,
    private val limit: Int = 24,
    private val load: suspend (T) -> Boolean,
) {
    private val permits = Semaphore(concurrency)
    private val windows = linkedMapOf<Any, List<T>>()
    private val jobs = mutableMapOf<T, Job>()

    fun update(owner: Any, requests: List<T>, settleMillis: Long) {
        windows.remove(owner)
        if (requests.isNotEmpty()) windows[owner] = requests.take(limit)
        val wanted = windows.values.toList().asReversed().asSequence()
            .flatten().distinct().take(limit).toSet()
        for (key in jobs.keys - wanted) jobs.remove(key)?.cancel()
        for (key in wanted) {
            if (key in jobs) continue
            val job = scope.launch(start = CoroutineStart.LAZY) {
                delay(settleMillis)
                val success = try {
                    permits.withPermit { load(key) }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    false
                }
                // Retain successful keys only while requested. A transient failure can retry
                // on the next window change without waiting for an unrelated LRU eviction.
                if (!success && jobs[key] === coroutineContext[Job]) jobs.remove(key)
            }
            jobs[key] = job
            job.start()
        }
    }
}

internal fun posterPrefetchIndices(
    first: Int,
    last: Int,
    itemCount: Int,
    backwards: Boolean,
    count: Int,
): IntProgression = if (backwards) {
    val start = first.coerceAtMost(itemCount)
    start - 1 downTo (start - count).coerceAtLeast(0)
} else {
    last + 1 until (last + 1 + count).coerceAtMost(itemCount)
}

@Composable
internal fun DesktopPosterPrefetch(
    vararg keys: Any?,
    settleMillis: Long,
    indices: () -> IntProgression,
    items: (IntProgression) -> List<MetaPreview>,
) {
    val queue = LocalPosterPrefetchQueue.current ?: return
    val style = rememberPosterCardStyleUiState()
    val density = LocalDensity.current.density
    val animated = LocalWindowsMotion.current.enabled && style.animatedArtworkMode != AnimatedArtworkMode.Off
    val width = desktopCatalogShelfPosterBaseWidthDp(style.widthDp)
    val landscape = style.catalogLandscapeModeEnabled
    val clearLogo = style.alwaysShowLandscapeClearlogo
    ScreenActivityEffect(queue, width, density, animated, landscape, clearLogo, *keys) { active ->
        if (!active) return@ScreenActivityEffect
        val owner = Any()
        try {
            snapshotFlow(indices).collect { range ->
                val requests = items(range).mapNotNull { item ->
                    val artwork = item.shelfArtwork(landscape, clearLogo)
                    val url = artwork.url ?: return@mapNotNull null
                    PosterPrefetchRequest(
                        url = url,
                        fallback = artwork.fallback?.takeIf { it.isNotBlank() && it != url },
                        scaling = artwork.shape.desktopPosterScaling(width, density),
                        animated = animated,
                    )
                }
                queue.update(owner, requests, settleMillis)
            }
        } finally {
            queue.update(owner, emptyList(), 0L)
        }
    }
}
