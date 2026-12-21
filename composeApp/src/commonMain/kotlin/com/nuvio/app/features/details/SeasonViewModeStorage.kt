package com.nuvio.app.features.details

internal expect object SeasonViewModeStorage {
    fun load(): SeasonViewMode?
    fun save(mode: SeasonViewMode)
}

internal val seasonViewPreference = SeasonViewPreference(
    read = SeasonViewModeStorage::load,
    save = SeasonViewModeStorage::save,
)
