package com.nuvio.app.features.profiles

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
internal data class ProfileRecord(
    val id: String = "",
    @SerialName("user_id") val userId: String = "",
    @SerialName("profile_index") val profileIndex: Int = 1,
    val name: String = "",
    @SerialName("avatar_color_hex") val avatarColorHex: String = "#1E88E5",
    @SerialName("avatar_id") val avatarId: String? = null,
    @SerialName("avatar_url") val avatarUrl: String? = null,
    @SerialName("profile_background_id") val profileBackgroundId: String? = null,
    @SerialName("profile_background_url") val profileBackgroundUrl: String? = null,
    @SerialName("uses_primary_addons") val usesPrimaryAddons: Boolean = false,
    @SerialName("uses_primary_plugins") val usesPrimaryPlugins: Boolean = false,
    @SerialName("pin_enabled") val pinEnabled: Boolean = false,
    @SerialName("pin_locked_until") val pinLockedUntil: String? = null,
    @SerialName("created_at") val createdAt: String = "",
    @SerialName("updated_at") val updatedAt: String = "",
)

internal fun ProfileRecord.toDomain() = NuvioProfile(
    id = id,
    userId = userId,
    profileIndex = profileIndex,
    name = name,
    avatarColorHex = avatarColorHex,
    avatarId = avatarId,
    avatarUrl = avatarUrl,
    profileBackgroundId = profileBackgroundId,
    profileBackgroundUrl = profileBackgroundUrl,
    usesPrimaryAddons = usesPrimaryAddons,
    usesPrimaryPlugins = usesPrimaryPlugins,
    pinEnabled = pinEnabled,
    pinLockedUntil = pinLockedUntil,
    createdAt = createdAt,
    updatedAt = updatedAt,
)

internal fun NuvioProfile.toWire() = ProfileRecord(
    id = id,
    userId = userId,
    profileIndex = profileIndex,
    name = name,
    avatarColorHex = avatarColorHex,
    avatarId = avatarId,
    avatarUrl = avatarUrl,
    profileBackgroundId = profileBackgroundId,
    profileBackgroundUrl = profileBackgroundUrl,
    usesPrimaryAddons = usesPrimaryAddons,
    usesPrimaryPlugins = usesPrimaryPlugins,
    pinEnabled = pinEnabled,
    pinLockedUntil = pinLockedUntil,
    createdAt = createdAt,
    updatedAt = updatedAt,
)

@Serializable
internal data class PinVerifyResponse(
    val unlocked: Boolean = false,
    @SerialName("retry_after_seconds") val retryAfterSeconds: Int = 0,
    val message: String? = null,
)

internal fun PinVerifyResponse.toDomain() = PinVerifyResult(
    unlocked = unlocked,
    retryAfterSeconds = retryAfterSeconds,
    message = message,
)
