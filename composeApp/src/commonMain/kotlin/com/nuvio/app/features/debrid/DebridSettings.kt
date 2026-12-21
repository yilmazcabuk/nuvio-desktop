@file:kotlinx.serialization.UseSerializers(
    com.nuvio.app.features.debrid.DebridStreamSortCriterionSerializer::class,
)

package com.nuvio.app.features.debrid

import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder

@Serializable
private data class DebridStreamSortCriterionRecord(
    val key: DebridStreamSortKey = DebridStreamSortKey.RESOLUTION,
    val direction: DebridStreamSortDirection = DebridStreamSortDirection.DESC,
)

internal object DebridStreamSortCriterionSerializer : KSerializer<DebridStreamSortCriterion> {
    private val record = DebridStreamSortCriterionRecord.serializer()
    override val descriptor = record.descriptor
    override fun serialize(encoder: Encoder, value: DebridStreamSortCriterion) = encoder.encodeSerializableValue(
        record, DebridStreamSortCriterionRecord(value.key, value.direction),
    )

    override fun deserialize(decoder: Decoder): DebridStreamSortCriterion = decoder.decodeSerializableValue(record).let {
        DebridStreamSortCriterion(it.key, it.direction)
    }
}

@Serializable
private data class DebridStreamPreferencesRecord(
    val maxResults: Int = 0,
    val maxPerResolution: Int = 0,
    val maxPerQuality: Int = 0,
    val sizeMinGb: Int = 0,
    val sizeMaxGb: Int = 0,
    val preferredResolutions: List<DebridStreamResolution> = DebridStreamResolution.defaultOrder,
    val requiredResolutions: List<DebridStreamResolution> = emptyList(),
    val excludedResolutions: List<DebridStreamResolution> = emptyList(),
    val preferredQualities: List<DebridStreamQuality> = DebridStreamQuality.defaultOrder,
    val requiredQualities: List<DebridStreamQuality> = emptyList(),
    val excludedQualities: List<DebridStreamQuality> = emptyList(),
    val preferredVisualTags: List<DebridStreamVisualTag> = DebridStreamVisualTag.defaultOrder,
    val requiredVisualTags: List<DebridStreamVisualTag> = emptyList(),
    val excludedVisualTags: List<DebridStreamVisualTag> = emptyList(),
    val preferredAudioTags: List<DebridStreamAudioTag> = DebridStreamAudioTag.defaultOrder,
    val requiredAudioTags: List<DebridStreamAudioTag> = emptyList(),
    val excludedAudioTags: List<DebridStreamAudioTag> = emptyList(),
    val preferredAudioChannels: List<DebridStreamAudioChannel> = DebridStreamAudioChannel.defaultOrder,
    val requiredAudioChannels: List<DebridStreamAudioChannel> = emptyList(),
    val excludedAudioChannels: List<DebridStreamAudioChannel> = emptyList(),
    val preferredEncodes: List<DebridStreamEncode> = DebridStreamEncode.defaultOrder,
    val requiredEncodes: List<DebridStreamEncode> = emptyList(),
    val excludedEncodes: List<DebridStreamEncode> = emptyList(),
    val preferredLanguages: List<DebridStreamLanguage> = emptyList(),
    val requiredLanguages: List<DebridStreamLanguage> = emptyList(),
    val excludedLanguages: List<DebridStreamLanguage> = emptyList(),
    val requiredReleaseGroups: List<String> = emptyList(),
    val excludedReleaseGroups: List<String> = emptyList(),
    val sortCriteria: List<DebridStreamSortCriterion> = DebridStreamSortCriterion.originalOrder,
)

internal object DebridStreamPreferencesSerializer : KSerializer<DebridStreamPreferences> {
    private val record = DebridStreamPreferencesRecord.serializer()
    override val descriptor = record.descriptor
    override fun serialize(encoder: Encoder, value: DebridStreamPreferences) = encoder.encodeSerializableValue(
        record, DebridStreamPreferencesRecord(
            maxResults = value.maxResults,
            maxPerResolution = value.maxPerResolution,
            maxPerQuality = value.maxPerQuality,
            sizeMinGb = value.sizeMinGb,
            sizeMaxGb = value.sizeMaxGb,
            preferredResolutions = value.preferredResolutions,
            requiredResolutions = value.requiredResolutions,
            excludedResolutions = value.excludedResolutions,
            preferredQualities = value.preferredQualities,
            requiredQualities = value.requiredQualities,
            excludedQualities = value.excludedQualities,
            preferredVisualTags = value.preferredVisualTags,
            requiredVisualTags = value.requiredVisualTags,
            excludedVisualTags = value.excludedVisualTags,
            preferredAudioTags = value.preferredAudioTags,
            requiredAudioTags = value.requiredAudioTags,
            excludedAudioTags = value.excludedAudioTags,
            preferredAudioChannels = value.preferredAudioChannels,
            requiredAudioChannels = value.requiredAudioChannels,
            excludedAudioChannels = value.excludedAudioChannels,
            preferredEncodes = value.preferredEncodes,
            requiredEncodes = value.requiredEncodes,
            excludedEncodes = value.excludedEncodes,
            preferredLanguages = value.preferredLanguages,
            requiredLanguages = value.requiredLanguages,
            excludedLanguages = value.excludedLanguages,
            requiredReleaseGroups = value.requiredReleaseGroups,
            excludedReleaseGroups = value.excludedReleaseGroups,
            sortCriteria = value.sortCriteria,
        ),
    )

    override fun deserialize(decoder: Decoder): DebridStreamPreferences = decoder.decodeSerializableValue(record).let {
        DebridStreamPreferences(
            maxResults = it.maxResults,
            maxPerResolution = it.maxPerResolution,
            maxPerQuality = it.maxPerQuality,
            sizeMinGb = it.sizeMinGb,
            sizeMaxGb = it.sizeMaxGb,
            preferredResolutions = it.preferredResolutions,
            requiredResolutions = it.requiredResolutions,
            excludedResolutions = it.excludedResolutions,
            preferredQualities = it.preferredQualities,
            requiredQualities = it.requiredQualities,
            excludedQualities = it.excludedQualities,
            preferredVisualTags = it.preferredVisualTags,
            requiredVisualTags = it.requiredVisualTags,
            excludedVisualTags = it.excludedVisualTags,
            preferredAudioTags = it.preferredAudioTags,
            requiredAudioTags = it.requiredAudioTags,
            excludedAudioTags = it.excludedAudioTags,
            preferredAudioChannels = it.preferredAudioChannels,
            requiredAudioChannels = it.requiredAudioChannels,
            excludedAudioChannels = it.excludedAudioChannels,
            preferredEncodes = it.preferredEncodes,
            requiredEncodes = it.requiredEncodes,
            excludedEncodes = it.excludedEncodes,
            preferredLanguages = it.preferredLanguages,
            requiredLanguages = it.requiredLanguages,
            excludedLanguages = it.excludedLanguages,
            requiredReleaseGroups = it.requiredReleaseGroups,
            excludedReleaseGroups = it.excludedReleaseGroups,
            sortCriteria = it.sortCriteria,
        )
    }
}
