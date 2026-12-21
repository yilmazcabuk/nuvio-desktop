package com.nuvio.app.features.collection

import com.nuvio.app.features.home.MetaPreview
import kotlin.test.Test
import kotlin.test.assertEquals

class MergeFolderItemsTest {
    @Test
    fun interleavesSourcesAndKeepsFirstVersionOfDuplicates() {
        val a = MetaPreview("a", "movie", "First")
        val b = MetaPreview("b", "movie", "Second")
        val c = MetaPreview("c", "movie", "Third")
        val d = MetaPreview("d", "movie", "Fourth")
        val merged = mergeFolderItems(listOf(listOf(a, c, d), emptyList(), listOf(b, a.copy(name = "Other"))))
        assertEquals(listOf(a, b, c, d), merged)
    }
}
