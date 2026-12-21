package com.nuvio.app.features.streams

import kotlinx.coroutines.CancellationException

enum class StreamPreparation { USENET, SERVER, DEBRID, DIRECT }

sealed interface PreparedStream<out S, out F> {
    data class Ready<S>(val stream: S) : PreparedStream<S, Nothing>
    data class Failed<F>(val reason: F, val stale: Boolean = false) : PreparedStream<Nothing, F>
}

interface StreamPreparationPort<S, F> {
    suspend fun prepareUsenet(stream: S): S
    suspend fun prepareServer(stream: S): S
    suspend fun resolveDebrid(stream: S): PreparedStream<S, F>
}

/** Retry the next listed candidate before surfacing a provider failure or refreshing a stale list. */
class PrepareStreamForAutoPlay<S : Any, F>(
    private val preparation: StreamPreparationPort<S, F>,
    private val skip: (S) -> Boolean,
    private val reload: () -> Unit,
) {
    suspend operator fun invoke(
        selected: S,
        kind: StreamPreparation,
        onPreparationError: suspend (Throwable) -> Unit,
        onResolutionFailure: (F) -> Unit,
    ): S? {
        val result = when (kind) {
            StreamPreparation.DIRECT -> return selected
            StreamPreparation.DEBRID -> preparation.resolveDebrid(selected)
            StreamPreparation.SERVER, StreamPreparation.USENET -> try {
                return if (kind == StreamPreparation.SERVER) preparation.prepareServer(selected)
                else preparation.prepareUsenet(selected)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Throwable) {
                if (!skip(selected)) onPreparationError(error)
                return null
            }
        }
        return when (result) {
            is PreparedStream.Ready -> result.stream
            is PreparedStream.Failed -> {
                if (!skip(selected)) {
                    onResolutionFailure(result.reason)
                    if (result.stale) reload()
                }
                null
            }
        }
    }
}
