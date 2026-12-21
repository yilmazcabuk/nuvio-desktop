package com.nuvio.app.core.ui

import android.graphics.Canvas as AndroidCanvas
import android.graphics.Paint as AndroidPaint
import android.os.Build
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.nativeCanvas

internal actual val supportsAshVertices: Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q

internal actual class AshVertexPainter actual constructor() {
    private val paint = AndroidPaint()

    actual fun draw(scope: DrawScope, vertices: AshVertices, count: Int) {
        scope.drawContext.canvas.nativeCanvas.drawVertices(
            AndroidCanvas.VertexMode.TRIANGLES,
            count * 12,
            vertices.positions,
            0,
            null,
            0,
            vertices.vertexColors,
            0,
            null,
            0,
            0,
            paint,
        )
    }
}
