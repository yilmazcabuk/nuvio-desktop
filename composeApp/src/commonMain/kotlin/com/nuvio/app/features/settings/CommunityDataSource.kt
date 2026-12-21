package com.nuvio.app.features.settings

import com.nuvio.app.core.build.AppFeaturePolicy
import com.nuvio.app.features.addons.httpRequestRaw
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json

@Serializable
private data class ContributionsResponseDto(
    val contributors: List<ContributionDto> = emptyList(),
)

@Serializable
private data class ContributionDto(
    val name: String? = null,
    val avatar: String? = null,
    val profile: String? = null,
    val total: Int? = null,
)

@Serializable
private data class DonationsResponseDto(
    val monthlyGoal: DonationMonthlyGoalDto? = null,
)

@Serializable
private data class DonationMonthlyGoalDto(
    val progressPercent: Double? = null,
    val monthLabel: String? = null,
)

@Serializable
private data class SupportersWallResponseDto(
    val top: SupportersWallGroupDto = SupportersWallGroupDto(),
)

@Serializable
private data class SupportersWallGroupDto(
    val members: List<SupporterMemberDto> = emptyList(),
)

@Serializable
private data class SupporterMemberDto(
    val displayName: String? = null,
    val avatarUrl: String? = null,
    val membershipLevel: String? = null,
    val supporterSince: String? = null,
)

internal object CommunityDataSource {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    fun loader() = LoadCommunity(
        contributors = ::contributors,
        supporters = ::supporters,
        progress = { if (AppFeaturePolicy.donationProgressEnabled) progress() else null },
    )

    private suspend fun request(url: String): String {
        if (url.isBlank()) throw CommunityRequestException(CommunityError.NotConfigured)
        val response = httpRequestRaw(method = "GET", url = url, headers = emptyMap(), body = "")
        if (response.status !in 200..299) throw CommunityRequestException(CommunityError.RequestFailed)
        return response.body
    }

    private suspend fun contributors(): List<CommunityContributor> {
        val payload = request(CommunityConfig.CONTRIBUTIONS_URL.trim())
        return json.decodeFromString<ContributionsResponseDto>(payload).contributors.mapNotNull {
            communityContributor(it.name, it.avatar, it.profile, it.total)
        }
    }

    private suspend fun supporters(): List<CommunitySupporter> {
        val payload = request(CommunityConfig.SUPPORTERS_WALL_URL.trim())
        return json.decodeFromString<SupportersWallResponseDto>(payload).top.members.mapNotNull {
            communitySupporter(it.displayName, it.avatarUrl, it.membershipLevel, it.supporterSince)
        }
    }

    private suspend fun progress(): DonationProgress? {
        val baseUrl = CommunityConfig.DONATIONS_BASE_URL.trim().removeSuffix("/")
        if (baseUrl.isBlank()) return null
        val payload = request("$baseUrl/api/donations?view=recent")
        return json.decodeFromString<DonationsResponseDto>(payload).monthlyGoal?.progressPercent?.let(::donationProgress)
    }
}
