package com.nuvio.app.features.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import androidx.compose.ui.text.font.FontFamily
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun rememberSubtitleLineHeightEm(id: String): Float? =
    produceState<Float?>(null, id) {
        value = withContext(Dispatchers.Default) { resolveSubtitleLineHeight(id) }
    }.value

@Composable
internal fun rememberSubtitleFontFamily(id: String): FontFamily =
    produceState<FontFamily>(FontFamily.SansSerif, id) {
        value = withContext(Dispatchers.Default) { resolveSubtitleFamily(id) }
    }.value

@Composable
internal expect fun rememberSubtitleFontImporter(onResult: (Result<SubtitleFont>) -> Unit): () -> Unit
