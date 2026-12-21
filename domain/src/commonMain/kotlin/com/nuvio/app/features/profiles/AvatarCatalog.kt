package com.nuvio.app.features.profiles

data class AvatarCatalogItem(
    val id: String,
    val displayName: String = "",
    val storagePath: String = "",
    val category: String = "character",
    val sortOrder: Int = 0,
    val isActive: Boolean = true,
    val bgColor: String? = null,
    val localImageUrl: String? = null,
    val memberOnly: Boolean = false,
)

data class MemberAvatarCatalogItem(
    val id: String,
    val displayName: String,
    val storagePath: String,
    val category: String,
    val sortOrder: Int = 0,
    val bgColor: String? = null,
    val assetVersion: Int,
)

fun availableAvatarCatalog(
    standardCatalog: List<AvatarCatalogItem>,
    memberCatalog: List<AvatarCatalogItem>,
    hasMemberAccess: Boolean,
): List<AvatarCatalogItem> = standardCatalog + if (hasMemberAccess) memberCatalog else emptyList()

fun List<AvatarCatalogItem>.activeByCategory(): List<AvatarCatalogItem> =
    filter { it.isActive }.sortedWith(compareBy({ it.category }, { it.sortOrder }))

fun MemberAvatarCatalogItem.toAvatarCatalogItem(localImageUrl: String): AvatarCatalogItem =
    AvatarCatalogItem(
        id = id,
        displayName = displayName,
        storagePath = storagePath,
        category = category,
        sortOrder = sortOrder,
        bgColor = bgColor,
        localImageUrl = localImageUrl,
        memberOnly = true,
    )
