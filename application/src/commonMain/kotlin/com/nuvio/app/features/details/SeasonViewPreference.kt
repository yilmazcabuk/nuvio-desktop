package com.nuvio.app.features.details

class SeasonViewPreference(
    private val read: () -> SeasonViewMode?,
    private val save: (SeasonViewMode) -> Unit,
) {
    fun current(): SeasonViewMode = read() ?: SeasonViewMode.Posters

    fun toggle(current: SeasonViewMode): SeasonViewMode = current.toggled().also(save)
}
