package com.nuvio.app.features.player

interface SubtitleFontStore {
    fun installed(): List<SubtitleFont>
    fun saveIndex(fonts: List<SubtitleFont>)
    fun read(id: String): ByteArray?
    fun write(id: String, bytes: ByteArray)
    fun canRender(id: String): Boolean
    fun remove(id: String)
}

class ManageSubtitleFonts(
    private val store: SubtitleFontStore,
    private val nextId: () -> String,
) {
    fun installed(): List<SubtitleFont> = store.installed()

    fun import(name: String, bytes: ByteArray): SubtitleFont {
        require(isSupportedSubtitleFont(name, bytes))
        val fonts = installed()
        fonts.firstOrNull { store.read(it.id)?.contentEquals(bytes) == true }?.let { return it }
        val font = SubtitleFont(nextId(), name.substringBeforeLast('.').take(80))
        store.write(font.id, bytes)
        try {
            require(store.canRender(font.id))
            store.saveIndex(fonts + font)
        } catch (error: Exception) {
            store.remove(font.id)
            throw error
        }
        return font
    }

    fun remove(id: String) {
        store.saveIndex(installed().filterNot { it.id == id })
        store.remove(id)
    }
}
