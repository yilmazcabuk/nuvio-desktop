package com.nuvio.app.features.updater

import com.nuvio.app.features.addons.httpRequestRaw
import com.nuvio.app.features.updater.application.UpdateReleaseSource
import com.nuvio.app.features.updater.domain.AppUpdateAssetCandidate
import com.nuvio.app.features.updater.domain.UpdateChannel
import com.nuvio.app.features.updater.domain.UpdateRelease
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import nuvio.composeapp.generated.resources.Res
import nuvio.composeapp.generated.resources.updates_github_api_error
import org.jetbrains.compose.resources.getString

@Serializable
private data class GitHubReleaseDto(
    @SerialName("tag_name") val tagName: String? = null,
    val name: String? = null,
    val body: String? = null,
    val draft: Boolean = false,
    val prerelease: Boolean = false,
    @SerialName("html_url") val htmlUrl: String? = null,
    val assets: List<GitHubAssetDto> = emptyList(),
)

@Serializable
private data class GitHubAssetDto(
    val name: String,
    @SerialName("browser_download_url") val browserDownloadUrl: String,
    val size: Long? = null,
    @SerialName("content_type") val contentType: String? = null,
)

private fun GitHubReleaseDto.toRelease() = UpdateRelease(
    tagName = tagName,
    name = name,
    notes = body.orEmpty(),
    draft = draft,
    prerelease = prerelease,
    releaseUrl = htmlUrl,
    assets = assets.map { asset ->
        AppUpdateAssetCandidate(
            name = asset.name,
            downloadUrl = asset.browserDownloadUrl,
            size = asset.size,
            contentType = asset.contentType,
        )
    },
)

internal object AppUpdaterRepository : UpdateReleaseSource {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    override suspend fun releases(channel: UpdateChannel): List<UpdateRelease> {
        val source = AppUpdaterPlatform.releaseSource
        val response = httpRequestRaw(
            method = "GET",
            url = "https://api.github.com/repos/${source.owner}/${source.repo}/${releasePath(channel)}",
            headers = mapOf(
                "Accept" to "application/vnd.github+json",
                "User-Agent" to source.userAgent,
            ),
            body = "",
        )
        currentCoroutineContext().ensureActive()
        if (response.status == 404) return emptyList()
        if (response.status !in 200..299) {
            error(getString(Res.string.updates_github_api_error, response.status))
        }
        return decodeReleases(response.body, channel)
    }

    internal fun releasePath(channel: UpdateChannel): String = when (channel) {
        UpdateChannel.STABLE -> "releases/latest"
        UpdateChannel.BETA -> "releases?per_page=100"
        UpdateChannel.ALL_RELEASES -> "releases?per_page=20"
    }

    internal fun decodeReleases(responseBody: String, channel: UpdateChannel): List<UpdateRelease> =
        when (channel) {
            UpdateChannel.STABLE -> listOf(json.decodeFromString<GitHubReleaseDto>(responseBody).toRelease())
            UpdateChannel.BETA, UpdateChannel.ALL_RELEASES ->
                json.decodeFromString<List<GitHubReleaseDto>>(responseBody).map(GitHubReleaseDto::toRelease)
        }
}
