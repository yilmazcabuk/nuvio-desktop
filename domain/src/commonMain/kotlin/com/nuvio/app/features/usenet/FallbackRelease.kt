package com.nuvio.app.features.usenet

/** Presentation (addon, badges, title) must not turn a copy of a release into a new attempt. */
data class FallbackKey(
    val source: String,
    val fileIndex: Int? = null,
    val selector: String? = null,
    val headers: Map<String, String> = emptyMap(),
    val servers: List<String> = emptyList(),
)

data class FallbackRelease(
    val key: FallbackKey,
    val isUsenet: Boolean,
    val externalUrl: String? = null,
    val youTubeId: String? = null,
    val playbackUrl: String? = null,
) {
    val canAutoFallback: Boolean
        get() = isUsenet && externalUrl.isNullOrBlank() && youTubeId.isNullOrBlank()
}
