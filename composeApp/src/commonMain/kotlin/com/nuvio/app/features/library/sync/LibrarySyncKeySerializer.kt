package com.nuvio.app.features.library.sync

import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder

@Serializable
@SerialName("com.nuvio.app.features.library.sync.LibrarySyncKey")
private data class WireLibrarySyncKey(
    @SerialName("content_id") val contentId: String,
    @SerialName("content_type") val contentType: String,
)

internal object LibrarySyncKeySerializer : KSerializer<LibrarySyncKey> {
    private val wire = WireLibrarySyncKey.serializer()
    override val descriptor = wire.descriptor

    override fun serialize(encoder: Encoder, value: LibrarySyncKey) =
        wire.serialize(encoder, WireLibrarySyncKey(value.contentId, value.contentType))

    override fun deserialize(decoder: Decoder): LibrarySyncKey =
        with(wire.deserialize(decoder)) { LibrarySyncKey(contentId, contentType) }
}
