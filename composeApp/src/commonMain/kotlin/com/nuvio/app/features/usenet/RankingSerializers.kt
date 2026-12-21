@file:kotlinx.serialization.UseSerializers(
    com.nuvio.app.features.usenet.StreamRankingSortSerializer::class,
    com.nuvio.app.features.usenet.StreamRankingTierSerializer::class,
    com.nuvio.app.features.usenet.StreamRankingConditionSerializer::class,
    com.nuvio.app.features.usenet.StreamRankingRuleSerializer::class,
    com.nuvio.app.features.usenet.StreamRankingProfileSerializer::class,
)

package com.nuvio.app.features.usenet

import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder

@Serializable
private data class StreamRankingSortRecord(val key: StreamRankingKey, val descending: Boolean = true
)

internal object StreamRankingSortSerializer : KSerializer<StreamRankingSort> {
    private val record = StreamRankingSortRecord.serializer()
    override val descriptor = record.descriptor
    override fun serialize(encoder: Encoder, value: StreamRankingSort) = encoder.encodeSerializableValue(
        record, StreamRankingSortRecord(value.key, value.descending),
    )

    override fun deserialize(decoder: Decoder): StreamRankingSort = decoder.decodeSerializableValue(record).let {
        StreamRankingSort(it.key, it.descending)
    }
}

@Serializable
private data class StreamRankingTierRecord(
    val name: String,
    val resolutions: List<Int> = emptyList(),
    val qualities: List<StreamReleaseQuality> = emptyList()
)

internal object StreamRankingTierSerializer : KSerializer<StreamRankingTier> {
    private val record = StreamRankingTierRecord.serializer()
    override val descriptor = record.descriptor
    override fun serialize(encoder: Encoder, value: StreamRankingTier) = encoder.encodeSerializableValue(
        record, StreamRankingTierRecord(value.name, value.resolutions, value.qualities),
    )

    override fun deserialize(decoder: Decoder): StreamRankingTier = decoder.decodeSerializableValue(record).let {
        StreamRankingTier(it.name, it.resolutions, it.qualities)
    }
}

@Serializable
private data class StreamRankingConditionRecord(
    val field: StreamRankingField = StreamRankingField.TITLE,
    val operator: StreamRankingOperator = StreamRankingOperator.CONTAINS,
    val value: String = ""
)

internal object StreamRankingConditionSerializer : KSerializer<StreamRankingCondition> {
    private val record = StreamRankingConditionRecord.serializer()
    override val descriptor = record.descriptor
    override fun serialize(encoder: Encoder, value: StreamRankingCondition) = encoder.encodeSerializableValue(
        record, StreamRankingConditionRecord(value.field, value.operator, value.value),
    )

    override fun deserialize(decoder: Decoder): StreamRankingCondition = decoder.decodeSerializableValue(record).let {
        StreamRankingCondition(it.field, it.operator, it.value)
    }
}

@Serializable
private data class StreamRankingRuleRecord(
    val name: String = "New rule",
    val enabled: Boolean = true,
    val action: StreamRankingAction = StreamRankingAction.BOOST,
    val score: Int = 100,
    val matchAny: Boolean = false,
    val conditions: List<StreamRankingCondition> = emptyList(),
    /** Filters are only applied if this many candidates would remain; 0 means a strict filter. */
    val minimumRemaining: Int = 0
)

internal object StreamRankingRuleSerializer : KSerializer<StreamRankingRule> {
    private val record = StreamRankingRuleRecord.serializer()
    override val descriptor = record.descriptor
    override fun serialize(encoder: Encoder, value: StreamRankingRule) = encoder.encodeSerializableValue(
        record, StreamRankingRuleRecord(
            name = value.name,
            enabled = value.enabled,
            action = value.action,
            score = value.score,
            matchAny = value.matchAny,
            conditions = value.conditions,
            minimumRemaining = value.minimumRemaining,
        ),
    )

    override fun deserialize(decoder: Decoder): StreamRankingRule = decoder.decodeSerializableValue(record).let {
        StreamRankingRule(
            name = it.name,
            enabled = it.enabled,
            action = it.action,
            score = it.score,
            matchAny = it.matchAny,
            conditions = it.conditions,
            minimumRemaining = it.minimumRemaining,
        )
    }
}

@Serializable
private data class StreamRankingProfileRecord(
    val version: Int = 1,
    val name: String = "My profile",
    val tiers: List<StreamRankingTier> = emptyList(),
    val sort: List<StreamRankingSort> = listOf(
        StreamRankingSort(StreamRankingKey.SIZE_PREFERENCE),
        StreamRankingSort(StreamRankingKey.TIER),
        StreamRankingSort(StreamRankingKey.SCORE),
        StreamRankingSort(StreamRankingKey.LANGUAGE),
        StreamRankingSort(StreamRankingKey.SIZE, descending = false)
    ),
    val preferredLanguages: List<String> = emptyList(),
    val preferredMovieSizeGb: Double = 0.0,
    val preferredEpisodeSizeGb: Double = 0.0,
    /** Soft diversity limit: extra releases follow the first N from each resolution/quality bucket. */
    val topPerBucket: Int = 3,
    val rules: List<StreamRankingRule> = emptyList()
)

internal object StreamRankingProfileSerializer : KSerializer<StreamRankingProfile> {
    private val record = StreamRankingProfileRecord.serializer()
    override val descriptor = record.descriptor
    override fun serialize(encoder: Encoder, value: StreamRankingProfile) = encoder.encodeSerializableValue(
        record, StreamRankingProfileRecord(
            version = value.version,
            name = value.name,
            tiers = value.tiers,
            sort = value.sort,
            preferredLanguages = value.preferredLanguages,
            preferredMovieSizeGb = value.preferredMovieSizeGb,
            preferredEpisodeSizeGb = value.preferredEpisodeSizeGb,
            topPerBucket = value.topPerBucket,
            rules = value.rules,
        ),
    )

    override fun deserialize(decoder: Decoder): StreamRankingProfile = decoder.decodeSerializableValue(record).let {
        StreamRankingProfile(
            version = it.version,
            name = it.name,
            tiers = it.tiers,
            sort = it.sort,
            preferredLanguages = it.preferredLanguages,
            preferredMovieSizeGb = it.preferredMovieSizeGb,
            preferredEpisodeSizeGb = it.preferredEpisodeSizeGb,
            topPerBucket = it.topPerBucket,
            rules = it.rules,
        )
    }
}

@Serializable
private data class StreamRankingSettingsRecord(
    val preset: StreamRankingPreset = StreamRankingPreset.ORIGINAL,
    val custom: StreamRankingProfile? = null,
    /** A quick preference for built-in presets; custom profiles keep their own language priorities. */
    val preferredLanguage: String = ""
)

internal object StreamRankingSettingsSerializer : KSerializer<StreamRankingSettings> {
    private val record = StreamRankingSettingsRecord.serializer()
    override val descriptor = record.descriptor
    override fun serialize(encoder: Encoder, value: StreamRankingSettings) = encoder.encodeSerializableValue(
        record, StreamRankingSettingsRecord(value.preset, value.custom, value.preferredLanguage),
    )

    override fun deserialize(decoder: Decoder): StreamRankingSettings = decoder.decodeSerializableValue(record).let {
        StreamRankingSettings(it.preset, it.custom, it.preferredLanguage)
    }
}
