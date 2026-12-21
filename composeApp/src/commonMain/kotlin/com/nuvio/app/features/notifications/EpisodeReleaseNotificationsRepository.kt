package com.nuvio.app.features.notifications

import co.touchlab.kermit.Logger
import com.nuvio.app.core.deeplink.buildMetaDeepLinkUrl
import com.nuvio.app.core.time.parseEpisodeReleaseLocalDate
import com.nuvio.app.features.calendar.CalendarRepository
import com.nuvio.app.features.calendar.CalendarSeries
import com.nuvio.app.features.profiles.ProfileRepository
import com.nuvio.app.features.watchprogress.CurrentDateProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import nuvio.composeapp.generated.resources.*
import org.jetbrains.compose.resources.getString

private val log = Logger.withTag("EpisodeReleaseNotifications")
private val json = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
}

private fun readEnabled(): Boolean {
    val payload = EpisodeReleaseNotificationsStorage.loadPayload().orEmpty().trim()
    val stored = payload.takeIf { it.isNotEmpty() }
        ?.let { rawPayload ->
            runCatching {
                json.decodeFromString<StoredEpisodeReleaseNotificationsPayload>(rawPayload)
            }.onFailure { error ->
                log.w { "Failed to decode episode release notifications payload: ${error.message}" }
            }.getOrNull()
        }
    return stored?.enabled ?: false
}

private fun buildUpcomingRequests(series: List<CalendarSeries>): List<EpisodeReleaseNotificationRequest> =
    planReleaseNotifications(
        series, ProfileRepository.activeProfileId, CurrentDateProvider.todayIsoDate(), ::parseEpisodeReleaseLocalDate,
    )
        .map { (id, episode) ->
            EpisodeReleaseNotificationRequest(
                requestId = id,
                notificationTitle = episode.showName,
                notificationBody = buildEpisodeReleaseNotificationBody(episode.season, episode.episode, episode.title),
                releaseDateIso = episode.releaseDateIso,
                deepLinkUrl = buildMetaDeepLinkUrl(type = episode.contentType, id = episode.contentId),
                backdropUrl = episode.backdrop,
            )
        }

internal val EpisodeReleaseNotificationsRepository = ManageReleaseNotifications(
    scope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
    load = ::readEnabled,
    save = { enabled ->
        EpisodeReleaseNotificationsStorage.savePayload(
            json.encodeToString(StoredEpisodeReleaseNotificationsPayload(enabled)),
        )
    },
    permissionDenied = { getString(Res.string.settings_notifications_permission_disabled) },
    watchCalendar = { CalendarRepository.refreshOnTargetChanges() },
    completedRefreshes = { CalendarRepository.completedRefreshes },
    request = {
        runCatching { EpisodeReleaseNotificationPlatform.requestAuthorization() }
            .onFailure { error ->
                log.e(error) { "Failed to request episode release notification permission" }
            }
            .getOrDefault(false)
    },
    authorized = {
        runCatching { EpisodeReleaseNotificationPlatform.notificationsAuthorized() }
            .onFailure { error ->
                log.w { "Failed to read episode release notification permission: ${error.message}" }
            }
            .getOrDefault(false)
    },
    upcoming = {
        CalendarRepository.ensureSourcesLoaded()
        buildUpcomingRequests(CalendarRepository.series.first())
    },
    schedule = { requests ->
        runCatching { EpisodeReleaseNotificationPlatform.scheduleEpisodeReleaseNotifications(requests) }
            .onFailure { error -> log.e(error) { "Failed to schedule episode release notifications" } }
            .isSuccess
    },
    cancel = {
        runCatching { EpisodeReleaseNotificationPlatform.clearScheduledEpisodeReleaseNotifications() }
            .onFailure { log.w { "Failed to clear scheduled episode release notifications: ${it.message}" } }
    },
)
