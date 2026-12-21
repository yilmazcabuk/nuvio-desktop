package com.nuvio.app.features.downloads

import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder

@Serializable
private data class DownloadTorrentSourceRecord(
    val infoHash: String,
    val fileIdx: Int? = null,
    val filename: String? = null,
    val trackers: List<String> = emptyList(),
)

internal object DownloadTorrentSourceSerializer : KSerializer<DownloadTorrentSource> {
    private val record = DownloadTorrentSourceRecord.serializer()
    override val descriptor = record.descriptor
    override fun serialize(encoder: Encoder, value: DownloadTorrentSource) = encoder.encodeSerializableValue(
        record, DownloadTorrentSourceRecord(value.infoHash, value.fileIdx, value.filename, value.trackers),
    )

    override fun deserialize(decoder: Decoder): DownloadTorrentSource = decoder.decodeSerializableValue(record).let {
        DownloadTorrentSource(it.infoHash, it.fileIdx, it.filename, it.trackers)
    }
}
