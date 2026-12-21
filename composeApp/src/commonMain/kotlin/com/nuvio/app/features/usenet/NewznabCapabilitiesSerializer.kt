package com.nuvio.app.features.usenet

import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder

@Serializable
private data class NewznabCapabilitiesRecord(
    val movieParams: Set<String> = setOf("imdbid"),
    val tvParams: Set<String> = setOf("imdbid", "season", "ep"),
    val searchAvailable: Boolean = true,
    val limit: Int = 100
)

internal object NewznabCapabilitiesSerializer : KSerializer<NewznabCapabilities> {
    private val record = NewznabCapabilitiesRecord.serializer()
    override val descriptor = record.descriptor
    override fun serialize(encoder: Encoder, value: NewznabCapabilities) = encoder.encodeSerializableValue(
        record, NewznabCapabilitiesRecord(value.movieParams, value.tvParams, value.searchAvailable, value.limit),
    )

    override fun deserialize(decoder: Decoder): NewznabCapabilities = decoder.decodeSerializableValue(record).let {
        NewznabCapabilities(it.movieParams, it.tvParams, it.searchAvailable, it.limit)
    }
}
