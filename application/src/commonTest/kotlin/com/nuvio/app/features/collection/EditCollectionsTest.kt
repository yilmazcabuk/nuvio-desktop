package com.nuvio.app.features.collection

import kotlin.test.Test
import kotlin.test.assertEquals

class EditCollectionsTest {
    private data class Entry(override val id: String, override val title: String) : CollectionDefinition {
        override val folders = emptyList<FolderDefinition>()
    }

    @Test
    fun editsApplyProfileSettingsAndPreserveOrdering() {
        var current = listOf(Entry("a", "old"), Entry("b", "second"), Entry("a", "new"))
        var writes = 0
        val edit = EditCollections(
            load = { current },
            applySettings = { it.copy(title = it.title.uppercase()) },
            save = {
                current = it
                writes++
            },
        )
        edit.move(-1, 1)
        assertEquals(0, writes)
        edit.add(Entry("a", "first"))
        edit.update(Entry("b", "second"))
        assertEquals(listOf("FIRST", "SECOND"), current.map { it.title })
        edit.move(1, 0)
        assertEquals(listOf("b", "a"), current.map { it.id })
        edit.remove("a")
        assertEquals(listOf("b"), current.map { it.id })
        assertEquals(4, writes)
    }

    @Test
    fun importRejectsDuplicateAndMissingIds() {
        val entry = Entry("a", "Example")
        assertEquals(CollectionImportModelError.DuplicateCollectionId("a"), validateImportModel(listOf(entry, entry)))
        assertEquals(CollectionImportModelError.BlankCollectionId(1), validateImportModel(listOf(entry.copy(id = ""))))
    }
}
