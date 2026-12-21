package com.nuvio.app.core.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope

internal expect val supportsAshVertices: Boolean
internal val ashSwarmMaxGrainBudget: Int = if (supportsAshVertices) 26_000 else 15_000

internal expect class AshVertexPainter() {
    fun draw(scope: DrawScope, vertices: AshVertices, count: Int)
}

internal class AshSwarmRenderer(maxGrains: Int) {
    private val vertices = if (supportsAshVertices) AshVertices(maxGrains) else null
    private val painter = AshVertexPainter()

    fun draw(
        scope: DrawScope,
        count: Int,
        centersX: FloatArray,
        centersY: FloatArray,
        halfWidths: FloatArray,
        halfHeights: FloatArray,
        colors: IntArray,
    ) {
        if (vertices == null) {
            drawUnbatched(scope, count, centersX, centersY, halfWidths, halfHeights, colors)
            return
        }
        vertices.update(count, centersX, centersY, halfWidths, halfHeights, colors)
        if (count > 0) painter.draw(scope, vertices, count)
    }

    private fun drawUnbatched(
        scope: DrawScope,
        count: Int,
        centersX: FloatArray,
        centersY: FloatArray,
        halfWidths: FloatArray,
        halfHeights: FloatArray,
        colors: IntArray,
    ) {
        for (i in 0 until count) {
            val hw = halfWidths[i]
            val hh = halfHeights[i]
            scope.drawRect(
                color = Color(colors[i]),
                topLeft = Offset(centersX[i] - hw, centersY[i] - hh),
                size = Size(hw * 2f, hh * 2f),
            )
        }
    }
}

/** Two triangles per grain. Reuse the arrays for every frame of the disintegration effect. */
internal class AshVertices(maxGrains: Int) {
    val positions = FloatArray(maxGrains * 12)
    val vertexColors = IntArray(maxGrains * 6)
    private var lastVertexCount = 0

    fun update(
        count: Int,
        centersX: FloatArray,
        centersY: FloatArray,
        halfWidths: FloatArray,
        halfHeights: FloatArray,
        colors: IntArray,
    ) {
        var pi = 0
        var ci = 0
        for (i in 0 until count) {
            val x0 = centersX[i] - halfWidths[i]
            val x1 = centersX[i] + halfWidths[i]
            val y0 = centersY[i] - halfHeights[i]
            val y1 = centersY[i] + halfHeights[i]
            positions[pi++] = x0
            positions[pi++] = y0
            positions[pi++] = x1
            positions[pi++] = y0
            positions[pi++] = x0
            positions[pi++] = y1
            positions[pi++] = x1
            positions[pi++] = y0
            positions[pi++] = x1
            positions[pi++] = y1
            positions[pi++] = x0
            positions[pi++] = y1
            val c = colors[i]
            vertexColors[ci++] = c
            vertexColors[ci++] = c
            vertexColors[ci++] = c
            vertexColors[ci++] = c
            vertexColors[ci++] = c
            vertexColors[ci++] = c
        }
        val vertexCount = count * 6
        // Skia draws the full buffer, so clear grains that disappeared since the last frame.
        if (vertexCount < lastVertexCount) {
            positions.fill(0f, fromIndex = vertexCount * 2, toIndex = lastVertexCount * 2)
            vertexColors.fill(0, fromIndex = vertexCount, toIndex = lastVertexCount)
        }
        lastVertexCount = vertexCount
    }
}
