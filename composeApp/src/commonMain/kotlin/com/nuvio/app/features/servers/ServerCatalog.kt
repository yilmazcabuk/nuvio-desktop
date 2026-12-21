package com.nuvio.app.features.servers

import com.nuvio.app.features.addons.AddonRepository
import com.nuvio.app.features.addons.enabledAddons
import kotlinx.coroutines.runBlocking
import nuvio.composeapp.generated.resources.Res
import nuvio.composeapp.generated.resources.media_movies
import nuvio.composeapp.generated.resources.media_series
import nuvio.composeapp.generated.resources.servers_resume_row
import org.jetbrains.compose.resources.getString

internal val ServerCatalog: BrowseServers = BrowseServers(
    servers = ServerRepository,
    metaManifests = { AddonRepository.uiState.value.addons.enabledAddons().mapNotNull { it.manifest } },
    resumeLabel = { runBlocking { getString(Res.string.servers_resume_row) } },
    searchLabel = { kind ->
        getString(if (kind == ServerMediaKind.SERIES) Res.string.media_series else Res.string.media_movies)
    },
)
