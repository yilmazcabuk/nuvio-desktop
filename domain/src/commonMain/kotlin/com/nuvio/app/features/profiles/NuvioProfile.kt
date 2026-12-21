package com.nuvio.app.features.profiles

data class NuvioProfile(
    val id: String = "",
    val userId: String = "",
    val profileIndex: Int = 1,
    val name: String = "",
    val avatarColorHex: String = "#1E88E5",
    val avatarId: String? = null,
    val avatarUrl: String? = null,
    val profileBackgroundId: String? = null,
    val profileBackgroundUrl: String? = null,
    val usesPrimaryAddons: Boolean = false,
    val usesPrimaryPlugins: Boolean = false,
    val pinEnabled: Boolean = false,
    val pinLockedUntil: String? = null,
    val createdAt: String = "",
    val updatedAt: String = "",
)

data class PinVerifyResult(
    val unlocked: Boolean = false,
    val retryAfterSeconds: Int = 0,
    val message: String? = null,
)

data class ProfileState(
    val profiles: List<NuvioProfile> = emptyList(),
    val activeProfile: NuvioProfile? = null,
    val isLoaded: Boolean = false,
    val hasEverSelectedProfile: Boolean = false,
    val rememberLastProfileEnabled: Boolean = false,
)

fun normalizedAvatarUrl(url: String?): String? =
    url?.trim()?.takeIf { it.isValidAvatarUrl() }

fun String.isValidAvatarUrl(): Boolean {
    val value = trim()
    return value.length <= 2048 &&
        !value.any { it.isWhitespace() } &&
        (value.startsWith("https://") || value.startsWith("http://"))
}

fun NuvioProfile.toSlot() = ProfileSlot(
    index = profileIndex,
    fields = ProfileFields(
        name = name,
        avatarColorHex = avatarColorHex,
        avatarId = avatarId,
        avatarUrl = avatarUrl,
        profileBackgroundId = profileBackgroundId,
        profileBackgroundUrl = profileBackgroundUrl,
        usesPrimaryAddons = usesPrimaryAddons,
    ),
    usesPrimaryPlugins = usesPrimaryPlugins,
)

fun ProfileSlot.toLocalProfile(userId: String) = NuvioProfile(
    userId = userId,
    profileIndex = index,
    name = fields.name,
    avatarColorHex = fields.avatarColorHex,
    avatarId = fields.avatarId,
    avatarUrl = fields.avatarUrl,
    profileBackgroundId = fields.profileBackgroundId,
    profileBackgroundUrl = fields.profileBackgroundUrl,
    usesPrimaryAddons = fields.usesPrimaryAddons,
    usesPrimaryPlugins = usesPrimaryPlugins,
)
