package com.nuvio.app.features.profiles

const val MAX_PROFILES = 6

enum class ProfileCreationResult {
    Created,
    Failed,
    LimitReached,
    SignInRequired,
}

data class ProfileFields(
    val name: String,
    val avatarColorHex: String,
    val avatarId: String? = null,
    val avatarUrl: String? = null,
    val profileBackgroundId: String? = null,
    val profileBackgroundUrl: String? = null,
    val usesPrimaryAddons: Boolean = false,
)

data class ProfileSlot(
    val index: Int,
    val fields: ProfileFields,
    val usesPrimaryPlugins: Boolean = false,
)

fun nextProfileIndex(profiles: List<ProfileSlot>): Int? =
    (1..MAX_PROFILES).firstOrNull { index -> profiles.none { it.index == index } }
