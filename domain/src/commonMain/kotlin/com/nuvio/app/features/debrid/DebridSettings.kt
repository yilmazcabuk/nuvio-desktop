package com.nuvio.app.features.debrid

data class DebridSettings(
    val enabled: Boolean = false,
    val cloudLibraryEnabled: Boolean = true,
    val providerApiKeys: Map<String, String> = emptyMap(),
    override val preferredResolverProviderId: String = "",
    val instantPlaybackPreparationLimit: Int = 0,
    val streamMaxResults: Int = 0,
    val streamSortMode: DebridStreamSortMode = DebridStreamSortMode.DEFAULT,
    val streamMinimumQuality: DebridStreamMinimumQuality = DebridStreamMinimumQuality.ANY,
    val streamDolbyVisionFilter: DebridStreamFeatureFilter = DebridStreamFeatureFilter.ANY,
    val streamHdrFilter: DebridStreamFeatureFilter = DebridStreamFeatureFilter.ANY,
    val streamCodecFilter: DebridStreamCodecFilter = DebridStreamCodecFilter.ANY,
    val streamPreferences: DebridStreamPreferences = DebridStreamPreferences(),
    val streamNameTemplate: String = DebridStreamFormatterDefaults.NAME_TEMPLATE,
    val streamDescriptionTemplate: String = DebridStreamFormatterDefaults.DESCRIPTION_TEMPLATE,
) : DebridCredentials {
    val torboxApiKey: String
        get() = apiKeyFor(DebridProviders.TORBOX_ID)

    val realDebridApiKey: String
        get() = apiKeyFor(DebridProviders.REAL_DEBRID_ID)

    val premiumizeApiKey: String
        get() = apiKeyFor(DebridProviders.PREMIUMIZE_ID)

    val hasAnyApiKey: Boolean
        get() = DebridProviders.configuredServices(this).isNotEmpty()

    val resolverServices: List<DebridServiceCredential>
        get() = DebridProviders.configuredResolverServices(this)

    val activeResolverCredential: DebridServiceCredential?
        get() = DebridProviders.preferredResolverService(this)

    val activeResolverProviderId: String?
        get() = activeResolverCredential?.provider?.id

    val hasResolverProvider: Boolean
        get() = activeResolverCredential != null

    val linkResolvingEnabled: Boolean
        get() = enabled

    val canResolvePlayableLinks: Boolean
        get() = linkResolvingEnabled && hasResolverProvider

    val hasCloudLibraryProvider: Boolean
        get() = DebridProviders.configuredServices(this)
            .any { credential -> credential.provider.supports(DebridProviderCapability.CloudLibrary) }

    val canUseCloudLibrary: Boolean
        get() = cloudLibraryEnabled && hasCloudLibraryProvider

    val hasCustomStreamFormatting: Boolean
        get() = DebridStreamFormatterDefaults.NAME_TEMPLATE.isNotBlank() ||
            DebridStreamFormatterDefaults.DESCRIPTION_TEMPLATE.isNotBlank() ||
            streamNameTemplate.isNotBlank() ||
            streamDescriptionTemplate.isNotBlank()

    override fun apiKeyFor(providerId: String?): String {
        val normalized = DebridProviders.byId(providerId)?.id
            ?: providerId?.trim()?.lowercase()
            ?: return ""
        return providerApiKeys[normalized].orEmpty()
    }
}

const val DEBRID_PREPARE_INSTANT_PLAYBACK_DEFAULT_LIMIT = 2
const val DEBRID_PREPARE_INSTANT_PLAYBACK_MAX_LIMIT = 5

enum class DebridStreamSortMode {
    DEFAULT,
    QUALITY_DESC,
    SIZE_DESC,
    SIZE_ASC,
}

enum class DebridStreamMinimumQuality(val minResolution: Int) {
    ANY(0),
    P720(720),
    P1080(1080),
    P2160(2160),
}

enum class DebridStreamFeatureFilter {
    ANY,
    EXCLUDE,
    ONLY,
}

enum class DebridStreamCodecFilter {
    ANY,
    H264,
    HEVC,
    AV1,
}

data class DebridStreamPreferences(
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

enum class DebridStreamResolution(val label: String, val value: Int) {
    P2160("2160p", 2160),
    P1440("1440p", 1440),
    P1080("1080p", 1080),
    P720("720p", 720),
    P576("576p", 576),
    P480("480p", 480),
    P360("360p", 360),
    UNKNOWN("Unknown", 0);

    companion object {
        val defaultOrder = listOf(P2160, P1440, P1080, P720, P576, P480, P360, UNKNOWN)
    }
}

enum class DebridStreamQuality(val label: String) {
    BLURAY_REMUX("BluRay REMUX"),
    BLURAY("BluRay"),
    WEB_DL("WEB-DL"),
    WEBRIP("WEBRip"),
    HDRIP("HDRip"),
    HD_RIP("HC HD-Rip"),
    DVDRIP("DVDRip"),
    HDTV("HDTV"),
    CAM("CAM"),
    TS("TS"),
    TC("TC"),
    SCR("SCR"),
    UNKNOWN("Unknown");

    companion object {
        val defaultOrder = listOf(BLURAY_REMUX, BLURAY, WEB_DL, WEBRIP, HDRIP, HD_RIP, DVDRIP, HDTV, CAM, TS, TC, SCR, UNKNOWN)
    }
}

enum class DebridStreamVisualTag(val label: String) {
    HDR_DV("HDR+DV"),
    DV_ONLY("DV Only"),
    HDR_ONLY("HDR Only"),
    HDR10_PLUS("HDR10+"),
    HDR10("HDR10"),
    DV("DV"),
    HDR("HDR"),
    HLG("HLG"),
    TEN_BIT("10bit"),
    THREE_D("3D"),
    IMAX("IMAX"),
    AI("AI"),
    SDR("SDR"),
    H_OU("H-OU"),
    H_SBS("H-SBS"),
    UNKNOWN("Unknown");

    companion object {
        val defaultOrder = listOf(HDR_DV, DV_ONLY, HDR_ONLY, HDR10_PLUS, HDR10, DV, HDR, HLG, TEN_BIT, IMAX, SDR, THREE_D, AI, H_OU, H_SBS, UNKNOWN)
    }
}

enum class DebridStreamAudioTag(val label: String) {
    ATMOS("Atmos"),
    DD_PLUS("DD+"),
    DD("DD"),
    DTS_X("DTS:X"),
    DTS_HD_MA("DTS-HD MA"),
    DTS_HD("DTS-HD"),
    DTS_ES("DTS-ES"),
    DTS("DTS"),
    TRUEHD("TrueHD"),
    OPUS("OPUS"),
    FLAC("FLAC"),
    AAC("AAC"),
    UNKNOWN("Unknown");

    companion object {
        val defaultOrder = listOf(ATMOS, DD_PLUS, DD, DTS_X, DTS_HD_MA, DTS_HD, DTS_ES, DTS, TRUEHD, OPUS, FLAC, AAC, UNKNOWN)
    }
}

enum class DebridStreamAudioChannel(val label: String) {
    CH_2_0("2.0"),
    CH_5_1("5.1"),
    CH_6_1("6.1"),
    CH_7_1("7.1"),
    UNKNOWN("Unknown");

    companion object {
        val defaultOrder = listOf(CH_7_1, CH_6_1, CH_5_1, CH_2_0, UNKNOWN)
    }
}

enum class DebridStreamEncode(val label: String) {
    AV1("AV1"),
    HEVC("HEVC"),
    AVC("AVC"),
    XVID("XviD"),
    DIVX("DivX"),
    UNKNOWN("Unknown");

    companion object {
        val defaultOrder = listOf(AV1, HEVC, AVC, XVID, DIVX, UNKNOWN)
    }
}

enum class DebridStreamLanguage(val code: String, val label: String) {
    EN("en", "English"),
    HI("hi", "Hindi"),
    IT("it", "Italian"),
    ES("es", "Spanish"),
    FR("fr", "French"),
    DE("de", "German"),
    PT("pt", "Portuguese"),
    PL("pl", "Polish"),
    CS("cs", "Czech"),
    LA("la", "Latino"),
    JA("ja", "Japanese"),
    KO("ko", "Korean"),
    ZH("zh", "Chinese"),
    MULTI("multi", "Multi"),
    UNKNOWN("unknown", "Unknown"),
}

data class DebridStreamSortCriterion(
    val key: DebridStreamSortKey = DebridStreamSortKey.RESOLUTION,
    val direction: DebridStreamSortDirection = DebridStreamSortDirection.DESC,
) {
    companion object {
        val originalOrder = emptyList<DebridStreamSortCriterion>()
        val defaultOrder = listOf(
            DebridStreamSortCriterion(DebridStreamSortKey.RESOLUTION, DebridStreamSortDirection.DESC),
            DebridStreamSortCriterion(DebridStreamSortKey.QUALITY, DebridStreamSortDirection.DESC),
            DebridStreamSortCriterion(DebridStreamSortKey.VISUAL_TAG, DebridStreamSortDirection.DESC),
            DebridStreamSortCriterion(DebridStreamSortKey.AUDIO_TAG, DebridStreamSortDirection.DESC),
            DebridStreamSortCriterion(DebridStreamSortKey.AUDIO_CHANNEL, DebridStreamSortDirection.DESC),
            DebridStreamSortCriterion(DebridStreamSortKey.ENCODE, DebridStreamSortDirection.DESC),
            DebridStreamSortCriterion(DebridStreamSortKey.SIZE, DebridStreamSortDirection.DESC),
        )
    }
}

enum class DebridStreamSortKey(val label: String) {
    RESOLUTION("Resolution"),
    QUALITY("Quality"),
    VISUAL_TAG("Visual tag"),
    AUDIO_TAG("Audio"),
    AUDIO_CHANNEL("Audio channel"),
    ENCODE("Encode"),
    SIZE("Size"),
    LANGUAGE("Language"),
    RELEASE_GROUP("Release group"),
}

enum class DebridStreamSortDirection {
    ASC,
    DESC,
}

fun normalizeDebridInstantPlaybackPreparationLimit(value: Int): Int =
    value.coerceIn(0, DEBRID_PREPARE_INSTANT_PLAYBACK_MAX_LIMIT)

fun normalizeDebridStreamMaxResults(value: Int): Int =
    if (value <= 0) 0 else value.coerceIn(1, 100)

fun DebridStreamPreferences.normalized(): DebridStreamPreferences =
    copy(
        maxResults = normalizeDebridStreamMaxResults(maxResults),
        maxPerResolution = maxPerResolution.coerceIn(0, 100),
        maxPerQuality = maxPerQuality.coerceIn(0, 100),
        sizeMinGb = sizeMinGb.coerceIn(0, 100),
        sizeMaxGb = sizeMaxGb.coerceIn(0, 100),
        preferredResolutions = preferredResolutions.ifEmpty { DebridStreamResolution.defaultOrder },
        requiredResolutions = requiredResolutions,
        excludedResolutions = excludedResolutions,
        preferredQualities = preferredQualities.ifEmpty { DebridStreamQuality.defaultOrder },
        requiredQualities = requiredQualities,
        excludedQualities = excludedQualities,
        preferredVisualTags = preferredVisualTags.ifEmpty { DebridStreamVisualTag.defaultOrder },
        requiredVisualTags = requiredVisualTags,
        excludedVisualTags = excludedVisualTags,
        preferredAudioTags = preferredAudioTags.ifEmpty { DebridStreamAudioTag.defaultOrder },
        requiredAudioTags = requiredAudioTags,
        excludedAudioTags = excludedAudioTags,
        preferredAudioChannels = preferredAudioChannels.ifEmpty { DebridStreamAudioChannel.defaultOrder },
        requiredAudioChannels = requiredAudioChannels,
        excludedAudioChannels = excludedAudioChannels,
        preferredEncodes = preferredEncodes.ifEmpty { DebridStreamEncode.defaultOrder },
        requiredEncodes = requiredEncodes,
        excludedEncodes = excludedEncodes,
        preferredLanguages = preferredLanguages,
        requiredLanguages = requiredLanguages,
        excludedLanguages = excludedLanguages,
        requiredReleaseGroups = requiredReleaseGroups.map { it.trim() }.filter { it.isNotBlank() }.distinct(),
        excludedReleaseGroups = excludedReleaseGroups.map { it.trim() }.filter { it.isNotBlank() }.distinct(),
        sortCriteria = sortCriteria,
    )

fun legacyStreamPreferences(
    maxResults: Int,
    sortMode: DebridStreamSortMode,
    minimumQuality: DebridStreamMinimumQuality,
    dolbyVisionFilter: DebridStreamFeatureFilter,
    hdrFilter: DebridStreamFeatureFilter,
    codecFilter: DebridStreamCodecFilter,
): DebridStreamPreferences =
    DebridStreamPreferences(
        maxResults = normalizeDebridStreamMaxResults(maxResults),
        sortCriteria = sortCriteriaForLegacyMode(sortMode),
        requiredResolutions = resolutionsForMinimumQuality(minimumQuality),
    )
        .applyDolbyVisionFilter(dolbyVisionFilter)
        .applyHdrFilter(hdrFilter)
        .applyCodecFilter(codecFilter)
        .normalized()

fun DebridStreamPreferences.applyDolbyVisionFilter(
    filter: DebridStreamFeatureFilter,
): DebridStreamPreferences =
    when (filter) {
        DebridStreamFeatureFilter.ANY -> copy(
            requiredVisualTags = requiredVisualTags - dolbyVisionTags.toSet(),
            excludedVisualTags = excludedVisualTags - dolbyVisionTags.toSet(),
        )
        DebridStreamFeatureFilter.EXCLUDE -> copy(
            requiredVisualTags = requiredVisualTags - dolbyVisionTags.toSet(),
            excludedVisualTags = (excludedVisualTags + dolbyVisionTags).distinct(),
        )
        DebridStreamFeatureFilter.ONLY -> copy(
            requiredVisualTags = (requiredVisualTags + dolbyVisionTags).distinct(),
            excludedVisualTags = excludedVisualTags - dolbyVisionTags.toSet(),
        )
    }

fun DebridStreamPreferences.applyHdrFilter(
    filter: DebridStreamFeatureFilter,
): DebridStreamPreferences =
    when (filter) {
        DebridStreamFeatureFilter.ANY -> copy(
            requiredVisualTags = requiredVisualTags - hdrTags.toSet(),
            excludedVisualTags = excludedVisualTags - hdrTags.toSet(),
        )
        DebridStreamFeatureFilter.EXCLUDE -> copy(
            requiredVisualTags = requiredVisualTags - hdrTags.toSet(),
            excludedVisualTags = (excludedVisualTags + hdrTags).distinct(),
        )
        DebridStreamFeatureFilter.ONLY -> copy(
            requiredVisualTags = (requiredVisualTags + hdrTags).distinct(),
            excludedVisualTags = excludedVisualTags - hdrTags.toSet(),
        )
    }

fun DebridStreamPreferences.applyCodecFilter(
    filter: DebridStreamCodecFilter,
): DebridStreamPreferences =
    copy(
        requiredEncodes = when (filter) {
            DebridStreamCodecFilter.ANY -> emptyList()
            DebridStreamCodecFilter.H264 -> listOf(DebridStreamEncode.AVC)
            DebridStreamCodecFilter.HEVC -> listOf(DebridStreamEncode.HEVC)
            DebridStreamCodecFilter.AV1 -> listOf(DebridStreamEncode.AV1)
        },
    )

fun resolutionsForMinimumQuality(quality: DebridStreamMinimumQuality): List<DebridStreamResolution> =
    DebridStreamResolution.defaultOrder.filter {
        it.value >= quality.minResolution && it != DebridStreamResolution.UNKNOWN
    }

fun sortCriteriaForLegacyMode(mode: DebridStreamSortMode): List<DebridStreamSortCriterion> =
    when (mode) {
        DebridStreamSortMode.DEFAULT -> DebridStreamSortCriterion.originalOrder
        DebridStreamSortMode.QUALITY_DESC -> listOf(
            DebridStreamSortCriterion(DebridStreamSortKey.RESOLUTION, DebridStreamSortDirection.DESC),
            DebridStreamSortCriterion(DebridStreamSortKey.QUALITY, DebridStreamSortDirection.DESC),
            DebridStreamSortCriterion(DebridStreamSortKey.SIZE, DebridStreamSortDirection.DESC),
        )
        DebridStreamSortMode.SIZE_DESC -> listOf(DebridStreamSortCriterion(DebridStreamSortKey.SIZE, DebridStreamSortDirection.DESC))
        DebridStreamSortMode.SIZE_ASC -> listOf(DebridStreamSortCriterion(DebridStreamSortKey.SIZE, DebridStreamSortDirection.ASC))
    }

fun legacyModeForSortCriteria(criteria: List<DebridStreamSortCriterion>): DebridStreamSortMode {
    val normalized = criteria.map { it.key to it.direction }
    val bestQuality = DebridStreamSortCriterion.defaultOrder.map { it.key to it.direction }
    fun legacySignature(mode: DebridStreamSortMode) = sortCriteriaForLegacyMode(mode).map { it.key to it.direction }
    return when {
        normalized.isEmpty() -> DebridStreamSortMode.DEFAULT
        normalized == bestQuality -> DebridStreamSortMode.QUALITY_DESC
        normalized == legacySignature(DebridStreamSortMode.QUALITY_DESC) -> DebridStreamSortMode.QUALITY_DESC
        normalized == legacySignature(DebridStreamSortMode.SIZE_DESC) -> DebridStreamSortMode.SIZE_DESC
        normalized == legacySignature(DebridStreamSortMode.SIZE_ASC) -> DebridStreamSortMode.SIZE_ASC
        else -> DebridStreamSortMode.DEFAULT
    }
}

private val dolbyVisionTags = listOf(
    DebridStreamVisualTag.DV,
    DebridStreamVisualTag.DV_ONLY,
    DebridStreamVisualTag.HDR_DV,
)

private val hdrTags = listOf(
    DebridStreamVisualTag.HDR,
    DebridStreamVisualTag.HDR10,
    DebridStreamVisualTag.HDR10_PLUS,
    DebridStreamVisualTag.HLG,
    DebridStreamVisualTag.HDR_ONLY,
    DebridStreamVisualTag.HDR_DV,
)
