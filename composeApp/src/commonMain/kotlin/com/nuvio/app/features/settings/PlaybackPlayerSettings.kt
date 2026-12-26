package com.nuvio.app.features.settings

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import com.nuvio.app.core.ui.DialogButton
import com.nuvio.app.core.ui.DialogButtons
import com.nuvio.app.core.ui.DialogOption
import com.nuvio.app.core.ui.DialogSurface
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.nuvio.app.features.player.ExternalPlayerApp
import com.nuvio.app.features.player.ExternalPlayerPlatform
import com.nuvio.app.features.player.PlayerSettingsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import nuvio.composeapp.generated.resources.*
import org.jetbrains.compose.resources.stringResource
import com.nuvio.app.features.player.PlayerSettingsUiState

@Composable
internal fun PlaybackPlayerSettings(
    isTablet: Boolean,
    settings: PlayerSettingsUiState,
) {
    var showExternalPlayerDialog by remember { mutableStateOf(false) }
    var showExternalPlayerAppDialog by remember { mutableStateOf(false) }
    var availableExternalPlayers by remember(showExternalPlayerAppDialog, showExternalPlayerDialog) {
        mutableStateOf(ExternalPlayerPlatform.availablePlayers())
    }
    LaunchedEffect(showExternalPlayerAppDialog, showExternalPlayerDialog) {
        if (showExternalPlayerAppDialog || showExternalPlayerDialog) {
            availableExternalPlayers = withContext(Dispatchers.Default) {
                ExternalPlayerPlatform.availablePlayers(refresh = true)
            }
        }
    }
    val selectedExternalPlayer = availableExternalPlayers.firstOrNull { it.id == settings.externalPlayerId }
    Column(verticalArrangement = Arrangement.spacedBy(if (isTablet) 18.dp else 12.dp)) {
        SettingsSection(
            title = stringResource(Res.string.settings_playback_section_player),
            isTablet = isTablet,
        ) {
            SettingsGroup(isTablet = isTablet) {
                SettingsNavigationRow(
                    title = stringResource(Res.string.settings_playback_player_preference),
                    description = if (settings.externalPlayerEnabled) {
                        stringResource(Res.string.settings_playback_player_preference_external)
                    } else {
                        stringResource(Res.string.settings_playback_player_preference_internal)
                    },
                    isTablet = isTablet,
                    onClick = { showExternalPlayerDialog = true },
                )
                SettingsGroupDivider(isTablet = isTablet)
                SettingsNavigationRow(
                    title = stringResource(Res.string.settings_playback_external_player_app),
                    description = selectedExternalPlayer?.name
                        ?: if (availableExternalPlayers.isEmpty()) {
                            stringResource(Res.string.settings_playback_external_player_custom)
                        } else {
                            stringResource(Res.string.settings_playback_not_set)
                        },
                    isTablet = isTablet,
                    onClick = { showExternalPlayerAppDialog = true },
                )
                val canForward = selectedExternalPlayer?.supportsPlaybackOptions == true
                if (canForward) {
                    SettingsGroupDivider(isTablet = isTablet)
                    SettingsSwitchRow(
                        title = stringResource(Res.string.settings_playback_external_player_forward_subtitles),
                        description = stringResource(Res.string.settings_playback_external_player_forward_subtitles_description),
                        checked = settings.externalPlayerForwardSubtitles,
                        isTablet = isTablet,
                        onCheckedChange = PlayerSettingsRepository::setExternalPlayerForwardSubtitles,
                    )
                }
            }
        }
    }

    if (showExternalPlayerDialog) {
        PlayerPreferenceDialog(
            isExternal = settings.externalPlayerEnabled,
            canUseExternal = availableExternalPlayers.isNotEmpty(),
            onPreferenceSelected = { external ->
                if (external && selectedExternalPlayer == null) {
                    PlayerSettingsRepository.setExternalPlayerId(availableExternalPlayers.firstOrNull()?.id)
                }
                PlayerSettingsRepository.setExternalPlayerEnabled(external)
                showExternalPlayerDialog = false
            },
            onDismiss = { showExternalPlayerDialog = false },
        )
    }

    if (showExternalPlayerAppDialog) {
        ExternalPlayerSelectionDialog(
            players = availableExternalPlayers,
            selectedPlayerId = settings.externalPlayerId,
            onPlayerSelected = { playerId ->
                PlayerSettingsRepository.setExternalPlayerId(playerId)
                showExternalPlayerAppDialog = false
            },
            onDismiss = { showExternalPlayerAppDialog = false },
        )
    }
}

@Composable
@OptIn(ExperimentalMaterial3Api::class)
private fun PlayerPreferenceDialog(
    isExternal: Boolean,
    canUseExternal: Boolean,
    onPreferenceSelected: (Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    DialogSurface(
        onDismissRequest = onDismiss,
        title = stringResource(Res.string.settings_playback_player_preference),
    ) {
        Text(
            text = stringResource(
                when {
                    !canUseExternal -> Res.string.settings_playback_external_player_install
                    else -> Res.string.settings_playback_external_player_description_desktop
                },
            ),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val internalSelected = !isExternal
            DialogOption(
                text = stringResource(Res.string.settings_playback_player_preference_internal),
                selected = internalSelected,
                onClick = { onPreferenceSelected(false) },
            )
            DialogOption(
                text = stringResource(Res.string.settings_playback_player_preference_external),
                selected = isExternal,
                enabled = canUseExternal,
                onClick = { onPreferenceSelected(true) },
            )
        }

        DialogButtons {
            DialogButton(
                text = stringResource(Res.string.action_done),
                onClick = onDismiss,
            )
        }
    }
}

@Composable
@OptIn(ExperimentalMaterial3Api::class)
private fun ExternalPlayerSelectionDialog(
    players: List<ExternalPlayerApp>,
    selectedPlayerId: String?,
    onPlayerSelected: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var invalidPlayer by remember { mutableStateOf(false) }
    DialogSurface(
        onDismissRequest = onDismiss,
        title = stringResource(Res.string.settings_playback_external_player_app),
    ) {
        if (players.isEmpty()) {
            Text(
                text = stringResource(Res.string.settings_playback_external_player_none_available),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            Column(
                modifier = Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                players.forEach { player ->
                    val isSelected = player.id == selectedPlayerId
                    DialogOption(
                        text = player.name,
                        description = if (player.supportsPlaybackOptions) null else {
                            stringResource(Res.string.settings_playback_external_player_basic)
                        },
                        selected = isSelected,
                        onClick = { onPlayerSelected(player.id) },
                    )
                }
            }
        }

        if (invalidPlayer) {
            Text(
                text = stringResource(Res.string.settings_playback_external_player_invalid),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
            )
        }

        DialogButtons {
            val title = stringResource(Res.string.settings_playback_external_player_custom)
            DialogButton(
                text = title,
                onClick = {
                    invalidPlayer = false
                    runCatching { ExternalPlayerPlatform.chooseCustomPlayer(title) }
                        .onSuccess { player -> player?.let { onPlayerSelected(it.id) } }
                        .onFailure { invalidPlayer = true }
                },
            )
            DialogButton(
                text = stringResource(Res.string.action_done),
                onClick = onDismiss,
            )
        }
    }
}
