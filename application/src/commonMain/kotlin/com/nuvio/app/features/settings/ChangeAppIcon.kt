package com.nuvio.app.features.settings

import com.nuvio.app.features.membership.MemberAccess
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.update

data class AppIconSettingsState(
    val selected: AppIconOption = AppIconOption.ORIGINAL,
    val pending: AppIconOption? = null,
    val changeFailed: Boolean = false,
)

class ChangeAppIcon(
    private val activate: suspend (String?) -> Boolean,
    private val save: (String) -> Unit,
) {
    private val _state = MutableStateFlow(AppIconSettingsState())
    val state: StateFlow<AppIconSettingsState> = _state.asStateFlow()

    fun restore(savedKey: String?, currentIconName: () -> String?) {
        val savedIcon = AppIconOption.entries.firstOrNull { it.key == savedKey }
        val selected = savedIcon ?: AppIconOption.fromPlatformName(currentIconName())
        if (savedIcon == null && selected != AppIconOption.ORIGINAL) {
            save(selected.key)
        }
        _state.value = AppIconSettingsState(selected = selected)
    }

    suspend fun select(icon: AppIconOption) {
        val current = _state.value
        if (current.pending != null || current.selected == icon) return

        if (!_state.compareAndSet(current, current.copy(pending = icon, changeFailed = false))) return

        val changed = try {
            activate(icon.platformName)
        } catch (cancelled: CancellationException) {
            _state.value = current
            throw cancelled
        } catch (_: Exception) {
            false
        }
        _state.value = if (changed) {
            save(icon.key)
            AppIconSettingsState(selected = icon)
        } else {
            current.copy(changeFailed = true)
        }
    }

    fun clearFailure() {
        _state.update { it.copy(changeFailed = false) }
    }

    suspend fun observeAccess(
        verified: StateFlow<MemberAccess?>,
        awaitSafeChange: suspend () -> Unit,
    ) {
        // A pending platform activation can finish after access changes. Check the
        // settled selection, and don't loop on a failed attempt to restore the original.
        combine(verified, state) { access, icon ->
            if (icon.pending == null) access to icon.selected else null
        }.filterNotNull().distinctUntilChanged().collect { (access, selected) ->
            val entitlement = selected.entitlement ?: return@collect
            if (access?.entitlements?.includes(entitlement) != false) return@collect
            awaitSafeChange()
            if (state.value.selected == selected && verified.value?.entitlements?.includes(entitlement) == false) {
                select(AppIconOption.ORIGINAL)
            }
        }
    }
}
