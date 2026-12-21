@file:kotlinx.serialization.UseSerializers(
    com.nuvio.app.features.streams.StreamBadgeGroupSerializer::class,
    com.nuvio.app.features.streams.StreamBadgeFilterSerializer::class,
    com.nuvio.app.features.streams.StreamBadgeImportSerializer::class,
)

package com.nuvio.app.features.streams

import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder

@Serializable
private data class StreamBadgeGroupRecord(
    val id: String = "",
    val name: String = "",
    val color: String = "",
    val isExpanded: Boolean = true,
)

internal object StreamBadgeGroupSerializer : KSerializer<StreamBadgeGroup> {
    private val record = StreamBadgeGroupRecord.serializer()
    override val descriptor = record.descriptor
    override fun serialize(encoder: Encoder, value: StreamBadgeGroup) = encoder.encodeSerializableValue(
        record, StreamBadgeGroupRecord(value.id, value.name, value.color, value.isExpanded),
    )

    override fun deserialize(decoder: Decoder): StreamBadgeGroup = decoder.decodeSerializableValue(record).let {
        StreamBadgeGroup(it.id, it.name, it.color, it.isExpanded)
    }
}

@Serializable
private data class StreamBadgeFilterRecord(
    val id: String = "",
    val groupId: String = "",
    val name: String = "",
    val pattern: String = "",
    val imageURL: String = "",
    val isEnabled: Boolean = true,
    val tagColor: String = "",
    val tagStyle: String = "",
    val textColor: String = "",
    val borderColor: String = "",
)

internal object StreamBadgeFilterSerializer : KSerializer<StreamBadgeFilter> {
    private val record = StreamBadgeFilterRecord.serializer()
    override val descriptor = record.descriptor
    override fun serialize(encoder: Encoder, value: StreamBadgeFilter) = encoder.encodeSerializableValue(
        record, StreamBadgeFilterRecord(
            id = value.id,
            groupId = value.groupId,
            name = value.name,
            pattern = value.pattern,
            imageURL = value.imageURL,
            isEnabled = value.isEnabled,
            tagColor = value.tagColor,
            tagStyle = value.tagStyle,
            textColor = value.textColor,
            borderColor = value.borderColor,
        ),
    )

    override fun deserialize(decoder: Decoder): StreamBadgeFilter = decoder.decodeSerializableValue(record).let {
        StreamBadgeFilter(
            id = it.id,
            groupId = it.groupId,
            name = it.name,
            pattern = it.pattern,
            imageURL = it.imageURL,
            isEnabled = it.isEnabled,
            tagColor = it.tagColor,
            tagStyle = it.tagStyle,
            textColor = it.textColor,
            borderColor = it.borderColor,
        )
    }
}

@Serializable
private data class StreamBadgeImportRecord(
    val sourceUrl: String = "",
    val filters: List<StreamBadgeFilter> = emptyList(),
    val groups: List<StreamBadgeGroup> = emptyList(),
    val isActive: Boolean = true,
)

internal object StreamBadgeImportSerializer : KSerializer<StreamBadgeImport> {
    private val record = StreamBadgeImportRecord.serializer()
    override val descriptor = record.descriptor
    override fun serialize(encoder: Encoder, value: StreamBadgeImport) = encoder.encodeSerializableValue(
        record, StreamBadgeImportRecord(value.sourceUrl, value.filters, value.groups, value.isActive),
    )

    override fun deserialize(decoder: Decoder): StreamBadgeImport = decoder.decodeSerializableValue(record).let {
        StreamBadgeImport(it.sourceUrl, it.filters, it.groups, it.isActive)
    }
}

@Serializable
private data class StreamBadgeRulesRecord(
    val imports: List<StreamBadgeImport> = emptyList(),
)

internal object StreamBadgeRulesSerializer : KSerializer<StreamBadgeRules> {
    private val record = StreamBadgeRulesRecord.serializer()
    override val descriptor = record.descriptor
    override fun serialize(encoder: Encoder, value: StreamBadgeRules) = encoder.encodeSerializableValue(
        record, StreamBadgeRulesRecord(value.imports),
    )

    override fun deserialize(decoder: Decoder): StreamBadgeRules = decoder.decodeSerializableValue(record).let {
        StreamBadgeRules(it.imports)
    }
}
