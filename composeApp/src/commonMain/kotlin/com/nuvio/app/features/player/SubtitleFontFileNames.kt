package com.nuvio.app.features.player

internal object SubtitleFontFileNames {
    const val DIRECTORY = "subtitle-fonts"
    const val INDEX = "fonts.json"
    private val customId = Regex("custom-[a-f0-9-]{36}")

    fun isCustomId(id: String): Boolean = customId.matches(id)

    fun validate(name: String) {
        require(name == INDEX || isCustomId(name))
    }
}
