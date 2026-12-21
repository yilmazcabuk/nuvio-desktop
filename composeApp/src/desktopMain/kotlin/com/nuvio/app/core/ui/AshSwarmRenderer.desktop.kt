package com.nuvio.app.core.ui

import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.nativeCanvas
import org.jetbrains.skia.BlendMode
import org.jetbrains.skia.Paint
import org.jetbrains.skia.VertexMode

internal actual val supportsAshVertices: Boolean = true

internal actual class AshVertexPainter actual constructor() {
    private val paint = Paint()

    actual fun draw(scope: DrawScope, vertices: AshVertices, count: Int) {
        scope.drawContext.canvas.nativeCanvas.drawVertices(
            vertexMode = VertexMode.TRIANGLES,
            positions = vertices.positions,
            colors = vertices.vertexColors,
            texCoords = null,
            indices = null,
            blendMode = BlendMode.DST,
            paint = paint,
        )
    }
}
