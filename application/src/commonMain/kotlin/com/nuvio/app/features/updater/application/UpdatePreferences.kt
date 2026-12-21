package com.nuvio.app.features.updater.application

import com.nuvio.app.features.updater.domain.UpdateChannel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

interface UpdatePreferenceStore {
    fun savedChannel(): UpdateChannel?
    fun saveChannel(channel: UpdateChannel)
    var ignoredTag: String?
}

class UpdatePreferences(
    private val store: UpdatePreferenceStore,
    installedVersion: String,
    private val singleChannel: Boolean,
    supported: Boolean,
) {
    private val selected: MutableStateFlow<UpdateChannel>
    val channel: StateFlow<UpdateChannel>
    val ignoredTag: String? get() = store.ignoredTag

    init {
        val stored = store.savedChannel()
        val initial = resolveChannel(stored ?: UpdateChannel.defaultForVersion(installedVersion))
        if (supported && stored != initial) store.saveChannel(initial)
        selected = MutableStateFlow(initial)
        channel = selected.asStateFlow()
    }

    fun ignore(tag: String) {
        store.ignoredTag = tag
    }

    fun setChannel(channel: UpdateChannel) {
        val next = resolveChannel(channel)
        if (selected.value == next) return
        store.saveChannel(next)
        store.ignoredTag = null
        selected.value = next
    }

    private fun resolveChannel(requested: UpdateChannel): UpdateChannel =
        if (singleChannel) UpdateChannel.ALL_RELEASES else requested
}
