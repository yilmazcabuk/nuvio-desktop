package com.nuvio.app.core.ui

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertTrue

class ArtworkBuffersTest {
    @Test
    fun shrinkingSwarmErasesInactiveTrianglesAndKeepsVertexColors() {
        val vertices = AshVertices(maxGrains = 2)
        val colors = intArrayOf(0x77112233, 0x44223311)
        fun draw(count: Int) = vertices.update(
            count = count,
            centersX = floatArrayOf(3f, 8f),
            centersY = floatArrayOf(4f, 9f),
            halfWidths = floatArrayOf(2f, 2f),
            halfHeights = floatArrayOf(1f, 1f),
            colors = colors,
        )

        draw(2)
        assertContentEquals(
            floatArrayOf(1f, 3f, 5f, 3f, 1f, 5f, 5f, 3f, 5f, 5f, 1f, 5f),
            vertices.positions.copyOfRange(0, 12),
        )
        assertContentEquals(IntArray(12) { colors[it / 6] }, vertices.vertexColors)
        draw(1)
        assertTrue(vertices.positions.drop(12).all { it == 0f })
        assertContentEquals(IntArray(12) { if (it < 6) colors.first() else 0 }, vertices.vertexColors)
        draw(0)
        assertTrue(vertices.positions.all { it == 0f })
        assertTrue(vertices.vertexColors.all { it == 0 })
    }

    @Test
    fun rgbaAndPackedBackdropBlursAgreeForTranslucentPixels() {
        val argb = intArrayOf(0x20123456, 0xFFA0B0C0.toInt(), 0x00ABCDEF, 0x80000000.toInt())
        fun rgbaBytes() = ByteArray(argb.size * 4) { index ->
            val shift = when (index % 4) {
                0 -> 16
                1 -> 8
                2 -> 0
                else -> 24
            }
            (argb[index / 4] ushr shift).toByte()
        }
        val rgba = rgbaBytes()
        blurBackdropPixels(argb, 2, 2)
        blurBackdropRgba(rgba, 2, 2)
        assertContentEquals(rgbaBytes(), rgba)
    }
}
