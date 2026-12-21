package com.nuvio.app.core.ui

import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isBackPressed
import androidx.compose.ui.input.pointer.isForwardPressed
import androidx.compose.ui.input.pointer.pointerInput

/** Player surfaces intercept both side buttons before children. The app handles unconsumed back presses. */
internal fun Modifier.mouseNavigation(onBack: (() -> Unit)? = null): Modifier = pointerInput(onBack == null) {
    val intercept = onBack == null
    val pass = if (intercept) PointerEventPass.Initial else PointerEventPass.Main
    awaitPointerEventScope {
        var backDown = false
        var forwardDown = false
        while (true) {
            val event = awaitPointerEvent(pass)
            val back = event.buttons.isBackPressed && !backDown
            val forward = event.buttons.isForwardPressed && !forwardDown
            backDown = event.buttons.isBackPressed
            forwardDown = event.buttons.isForwardPressed
            if (event.type != PointerEventType.Press) continue
            if (intercept && (back || forward)) {
                event.changes.forEach { it.consume() }
            } else if (back && event.changes.none { it.isConsumed }) {
                event.changes.forEach { it.consume() }
                onBack?.invoke()
            }
        }
    }
}
