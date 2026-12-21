package com.nuvio.app.features.downloads

import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder

@Serializable
private data class DownloadedSubtitleRecord(
    val sourceUrl: String,
    val fileName: String,
    val language: String,
    val name: String? = null,
)

internal object DownloadedSubtitleSerializer : KSerializer<DownloadedSubtitle> {
    private val record = DownloadedSubtitleRecord.serializer()
    override val descriptor = record.descriptor
    override fun serialize(encoder: Encoder, value: DownloadedSubtitle) = encoder.encodeSerializableValue(
        record, DownloadedSubtitleRecord(value.sourceUrl, value.fileName, value.language, value.name),
    )

    override fun deserialize(decoder: Decoder): DownloadedSubtitle = decoder.decodeSerializableValue(record).let {
        DownloadedSubtitle(it.sourceUrl, it.fileName, it.language, it.name)
    }
}
