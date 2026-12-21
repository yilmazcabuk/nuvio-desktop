package com.nuvio.app.features.streams

import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder

@Serializable
private data class StreamSubtitleRecord(
    val url: String,
    val language: String,
    val name: String? = null,
    val headers: Map<String, String>? = null
)

internal object StreamSubtitleSerializer : KSerializer<StreamSubtitle> {
    private val record = StreamSubtitleRecord.serializer()
    override val descriptor = record.descriptor
    override fun serialize(encoder: Encoder, value: StreamSubtitle) = encoder.encodeSerializableValue(
        record, StreamSubtitleRecord(value.url, value.language, value.name, value.headers),
    )

    override fun deserialize(decoder: Decoder): StreamSubtitle = decoder.decodeSerializableValue(record).let {
        StreamSubtitle(it.url, it.language, it.name, it.headers)
    }
}

@Serializable
private data class StreamBadgeRecord(
    val name: String,
    val imageURL: String = "",
    val tagColor: String = "",
    val tagStyle: String = "",
    val textColor: String = "",
    val borderColor: String = "",
)

internal object StreamBadgeSerializer : KSerializer<StreamBadge> {
    private val record = StreamBadgeRecord.serializer()
    override val descriptor = record.descriptor
    override fun serialize(encoder: Encoder, value: StreamBadge) = encoder.encodeSerializableValue(
        record, StreamBadgeRecord(value.name, value.imageURL, value.tagColor, value.tagStyle, value.textColor, value.borderColor),
    )

    override fun deserialize(decoder: Decoder): StreamBadge = decoder.decodeSerializableValue(record).let {
        StreamBadge(it.name, it.imageURL, it.tagColor, it.tagStyle, it.textColor, it.borderColor)
    }
}
