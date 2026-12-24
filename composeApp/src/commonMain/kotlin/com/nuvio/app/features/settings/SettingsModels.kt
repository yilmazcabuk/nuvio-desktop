package com.nuvio.app.features.settings

import com.nuvio.app.core.ui.SolarIcons
import androidx.compose.ui.graphics.vector.ImageVector
import nuvio.composeapp.generated.resources.Res
import nuvio.composeapp.generated.resources.compose_settings_category_about
import nuvio.composeapp.generated.resources.compose_settings_category_general
import nuvio.composeapp.generated.resources.compose_settings_page_account
import nuvio.composeapp.generated.resources.compose_settings_page_addons
import nuvio.composeapp.generated.resources.compose_settings_page_advanced
import nuvio.composeapp.generated.resources.compose_settings_page_appearance
import nuvio.composeapp.generated.resources.compose_settings_page_content_discovery
import nuvio.composeapp.generated.resources.compose_settings_page_debrid
import nuvio.composeapp.generated.resources.compose_settings_page_continue_watching
import nuvio.composeapp.generated.resources.compose_settings_page_homescreen
import nuvio.composeapp.generated.resources.compose_settings_page_hover_preview
import nuvio.composeapp.generated.resources.compose_settings_page_integrations
import nuvio.composeapp.generated.resources.compose_settings_page_licenses_attributions
import nuvio.composeapp.generated.resources.compose_settings_page_mdblist_ratings
import nuvio.composeapp.generated.resources.compose_settings_page_media_server
import nuvio.composeapp.generated.resources.compose_settings_page_media_servers
import nuvio.composeapp.generated.resources.compose_settings_page_meta_screen
import nuvio.composeapp.generated.resources.compose_settings_page_notifications
import nuvio.composeapp.generated.resources.compose_settings_page_playback
import nuvio.composeapp.generated.resources.compose_settings_page_plugins
import nuvio.composeapp.generated.resources.compose_settings_page_poster_customization
import nuvio.composeapp.generated.resources.compose_settings_page_root
import nuvio.composeapp.generated.resources.compose_settings_page_streams
import nuvio.composeapp.generated.resources.compose_settings_page_supporters_contributors
import nuvio.composeapp.generated.resources.compose_settings_page_tmdb_enrichment
import nuvio.composeapp.generated.resources.compose_settings_page_trakt
import nuvio.composeapp.generated.resources.compose_settings_page_tracking
import nuvio.composeapp.generated.resources.settings_account
import nuvio.composeapp.generated.resources.*
import org.jetbrains.compose.resources.StringResource

internal enum class SettingsCategory(
    val labelRes: StringResource,
    val icon: ImageVector,
) {
    You(Res.string.settings_group_you, SolarIcons.Person),
    Look(Res.string.settings_group_look, SolarIcons.Palette),
    Watch(Res.string.settings_group_watch, SolarIcons.PlayArrow),
    Services(Res.string.settings_group_services, SolarIcons.Link),
    System(Res.string.settings_group_system, SolarIcons.Settings),
}

internal enum class SettingsPage(
    val titleRes: StringResource,
    val category: SettingsCategory,
    val parentPage: SettingsPage?,
) {
    Root(
        titleRes = Res.string.compose_settings_page_root,
        category = SettingsCategory.Look,
        parentPage = null,
    ),
    Layout(
        titleRes = Res.string.compose_settings_page_layout,
        category = SettingsCategory.Look,
        parentPage = Root,
    ),
    About(
        titleRes = Res.string.compose_settings_category_about,
        category = SettingsCategory.System,
        parentPage = Root,
    ),
    Account(
        titleRes = Res.string.compose_settings_page_account,
        category = SettingsCategory.You,
        parentPage = Root,
    ),
    SupportersContributors(
        titleRes = Res.string.compose_settings_page_supporters_contributors,
        category = SettingsCategory.System,
        parentPage = About,
    ),
    LicensesAttributions(
        titleRes = Res.string.compose_settings_page_licenses_attributions,
        category = SettingsCategory.System,
        parentPage = About,
    ),
    Playback(
        titleRes = Res.string.compose_settings_page_playback,
        category = SettingsCategory.Watch,
        parentPage = Root,
    ),
    PlaybackPlayer(
        titleRes = Res.string.settings_playback_page_player,
        category = SettingsCategory.Watch,
        parentPage = Playback,
    ),
    PlaybackStreamSelection(
        titleRes = Res.string.settings_playback_page_stream_selection,
        category = SettingsCategory.Watch,
        parentPage = Playback,
    ),
    PlaybackUpNext(
        titleRes = Res.string.settings_playback_page_up_next,
        category = SettingsCategory.Watch,
        parentPage = Playback,
    ),
    PlaybackSkipSegments(
        titleRes = Res.string.settings_playback_page_skip,
        category = SettingsCategory.Watch,
        parentPage = Playback,
    ),
    PlaybackInterface(
        titleRes = Res.string.settings_playback_page_interface,
        category = SettingsCategory.Watch,
        parentPage = Playback,
    ),
    PlaybackAudio(
        titleRes = Res.string.settings_playback_page_audio,
        category = SettingsCategory.Watch,
        parentPage = Playback,
    ),
    PlaybackSubtitles(
        titleRes = Res.string.settings_playback_page_subtitles,
        category = SettingsCategory.Watch,
        parentPage = Playback,
    ),
    PlaybackVideo(
        titleRes = Res.string.settings_playback_page_video,
        category = SettingsCategory.Watch,
        parentPage = Playback,
    ),
    PlaybackBuffer(
        titleRes = Res.string.settings_playback_page_buffer,
        category = SettingsCategory.Watch,
        parentPage = Playback,
    ),
    PlaybackP2p(
        titleRes = Res.string.settings_playback_page_p2p,
        category = SettingsCategory.Watch,
        parentPage = Playback,
    ),
    Appearance(
        titleRes = Res.string.settings_appearance_title,
        category = SettingsCategory.Look,
        parentPage = Root,
    ),
    HoverPreview(
        titleRes = Res.string.compose_settings_page_hover_preview,
        category = SettingsCategory.Look,
        parentPage = Layout,
    ),
    Streams(
        titleRes = Res.string.compose_settings_page_streams,
        category = SettingsCategory.Look,
        parentPage = Layout,
    ),
    Advanced(
        titleRes = Res.string.compose_settings_page_advanced,
        category = SettingsCategory.System,
        parentPage = Root,
    ),
    Notifications(
        titleRes = Res.string.compose_settings_page_notifications,
        category = SettingsCategory.System,
        parentPage = Root,
    ),
    ContinueWatching(
        titleRes = Res.string.compose_settings_page_continue_watching,
        category = SettingsCategory.Look,
        parentPage = Layout,
    ),
    PosterCustomization(
        titleRes = Res.string.compose_settings_page_poster_customization,
        category = SettingsCategory.Look,
        parentPage = Layout,
    ),
    ContentDiscovery(
        titleRes = Res.string.compose_settings_page_content_discovery,
        category = SettingsCategory.Watch,
        parentPage = Root,
    ),
    Addons(
        titleRes = Res.string.compose_settings_page_addons,
        category = SettingsCategory.Watch,
        parentPage = ContentDiscovery,
    ),
    Plugins(
        titleRes = Res.string.compose_settings_page_plugins,
        category = SettingsCategory.Watch,
        parentPage = ContentDiscovery,
    ),
    MediaServers(
        titleRes = Res.string.compose_settings_page_media_servers,
        category = SettingsCategory.Watch,
        parentPage = ContentDiscovery,
    ),
    MediaServer(
        titleRes = Res.string.compose_settings_page_media_server,
        category = SettingsCategory.Watch,
        parentPage = MediaServers,
    ),
    Catalogs(
        titleRes = Res.string.compose_settings_page_catalogs,
        category = SettingsCategory.Watch,
        parentPage = ContentDiscovery,
    ),
    Homescreen(
        titleRes = Res.string.compose_settings_page_homescreen,
        category = SettingsCategory.Look,
        parentPage = Layout,
    ),
    MetaScreen(
        titleRes = Res.string.compose_settings_page_meta_screen,
        category = SettingsCategory.Look,
        parentPage = Layout,
    ),
    Integrations(
        titleRes = Res.string.compose_settings_page_integrations,
        category = SettingsCategory.Services,
        parentPage = Root,
    ),
    TmdbEnrichment(
        titleRes = Res.string.compose_settings_page_tmdb_enrichment,
        category = SettingsCategory.Services,
        parentPage = Integrations,
    ),
    MdbListRatings(
        titleRes = Res.string.compose_settings_page_mdblist_ratings,
        category = SettingsCategory.Services,
        parentPage = Integrations,
    ),
    Debrid(
        titleRes = Res.string.compose_settings_page_debrid,
        category = SettingsCategory.Services,
        parentPage = Integrations,
    ),
    Usenet(
        titleRes = Res.string.compose_settings_page_usenet,
        category = SettingsCategory.Services,
        parentPage = Integrations,
    ),
    UsenetSorting(
        titleRes = Res.string.compose_settings_page_usenet_sorting,
        category = SettingsCategory.Watch,
        parentPage = Usenet,
    ),
    UsenetDiagnostics(
        titleRes = Res.string.compose_settings_page_usenet_diagnostics,
        category = SettingsCategory.Watch,
        parentPage = Usenet,
    ),
    UsenetStats(
        titleRes = Res.string.compose_settings_page_usenet_stats,
        category = SettingsCategory.Watch,
        parentPage = Usenet,
    ),
    TraktAuthentication(
        titleRes = Res.string.compose_settings_page_tracking,
        category = SettingsCategory.Services,
        parentPage = Root,
    ),
}

internal val SettingsPage.opensInlineOnTablet: Boolean
    get() = parentPage != null

internal fun SettingsPage.previousPage(): SettingsPage? = parentPage

internal fun settingsCategoryForName(name: String): SettingsCategory = when (name) {
    "Account" -> SettingsCategory.You
    "General" -> SettingsCategory.Look
    "About", "Advanced" -> SettingsCategory.System
    else -> SettingsCategory.entries.firstOrNull { it.name == name } ?: SettingsCategory.Look
}

internal val SettingsPage.icon: ImageVector
    get() = when (this) {
        SettingsPage.Root -> SolarIcons.Settings
        SettingsPage.Account -> SolarIcons.Person
        SettingsPage.SupportersContributors -> SolarIcons.Favorite
        SettingsPage.LicensesAttributions -> SolarIcons.Info
        SettingsPage.Playback -> SolarIcons.PlayArrow
        SettingsPage.Appearance -> SolarIcons.Palette
        SettingsPage.Layout -> SolarIcons.GridView
        SettingsPage.HoverPreview -> SolarIcons.Style
        SettingsPage.About -> SolarIcons.Info
        SettingsPage.Streams -> SolarIcons.ViewList
        SettingsPage.Advanced -> SolarIcons.Build
        SettingsPage.Notifications -> SolarIcons.Notifications
        SettingsPage.ContinueWatching -> SolarIcons.History
        SettingsPage.PosterCustomization -> SolarIcons.RoundedCorner
        SettingsPage.ContentDiscovery -> SolarIcons.Explore
        SettingsPage.Addons -> SolarIcons.Extension
        SettingsPage.Plugins -> SolarIcons.Power
        SettingsPage.MediaServers -> SolarIcons.Dns
        SettingsPage.MediaServer -> SolarIcons.Dns
        SettingsPage.Catalogs -> SolarIcons.ViewModule
        SettingsPage.Usenet -> SolarIcons.Dns
        SettingsPage.UsenetSorting -> SolarIcons.Dns
        SettingsPage.UsenetDiagnostics -> SolarIcons.Dns
        SettingsPage.UsenetStats -> SolarIcons.Dns
        SettingsPage.Homescreen -> SolarIcons.Dashboard
        SettingsPage.MetaScreen -> SolarIcons.Description
        SettingsPage.Integrations -> SolarIcons.Link
        SettingsPage.TmdbEnrichment -> SolarIcons.Link
        SettingsPage.MdbListRatings -> SolarIcons.Link
        SettingsPage.Debrid -> SolarIcons.Link
        SettingsPage.TraktAuthentication -> SolarIcons.Sync
        SettingsPage.PlaybackPlayer -> SolarIcons.SmartDisplay
        SettingsPage.PlaybackStreamSelection -> SolarIcons.PlaylistPlay
        SettingsPage.PlaybackUpNext -> SolarIcons.QueuePlayNext
        SettingsPage.PlaybackSkipSegments -> SolarIcons.FastForward
        SettingsPage.PlaybackInterface -> SolarIcons.Layers
        SettingsPage.PlaybackAudio -> SolarIcons.VolumeUp
        SettingsPage.PlaybackSubtitles -> SolarIcons.Subtitles
        SettingsPage.PlaybackVideo -> SolarIcons.VideoSettings
        SettingsPage.PlaybackBuffer -> SolarIcons.NetworkCheck
        SettingsPage.PlaybackP2p -> SolarIcons.Hub
    }
