package com.nuvio.app.core.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.painter.Painter

@Composable
actual fun appIconPainter(icon: AppIconResource): Painter = sharedAppIconPainter(icon)
