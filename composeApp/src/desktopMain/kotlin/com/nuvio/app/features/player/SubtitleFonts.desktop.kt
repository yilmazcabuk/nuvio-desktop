package com.nuvio.app.features.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.awt.FileDialog
import javax.swing.SwingUtilities
import java.awt.Frame
import java.nio.file.Files
import java.nio.file.Path

@Composable
internal actual fun rememberSubtitleFontImporter(onResult: (Result<SubtitleFont>) -> Unit): () -> Unit {
    val scope = rememberCoroutineScope()
    val latestResult = rememberUpdatedState(onResult)
    return {
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    var picked: Path? = null
                    SwingUtilities.invokeAndWait {
                        val dialog = FileDialog(null as Frame?, "Import font", FileDialog.LOAD).apply {
                            setFilenameFilter { _, name -> name.lowercase().let { it.endsWith(".ttf") || it.endsWith(".otf") } }
                            isVisible = true
                        }
                        picked = dialog.file?.let { Path.of(dialog.directory, it) }
                    }
                    val path = picked ?: return@runCatching null
                    val name = path.fileName.toString()
                    require(Files.size(path) <= MaxSubtitleFontBytes)
                    SubtitleFonts.import(name, Files.readAllBytes(path))
                }
            }
            result.getOrNull()?.let { latestResult.value(Result.success(it)) }
                ?: result.exceptionOrNull()?.let { latestResult.value(Result.failure(it)) }
        }
    }
}
