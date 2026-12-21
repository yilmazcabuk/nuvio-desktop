package com.nuvio.app.features.audiosync

import co.touchlab.kermit.Logger
import com.nuvio.app.core.storage.DesktopStorage
import com.nuvio.app.features.audiosync.asr.AsrModelFiles
import com.nuvio.app.features.audiosync.asr.downloadJvmSpeechModel
import com.nuvio.app.features.audiosync.asr.isComplete
import com.nuvio.app.features.audiosync.asr.provider
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

internal object DesktopAsrModel {
    class RecognizerFiles(
        val encoder: String,
        val decoder: String,
        val joiner: String,
        val tokens: String,
        val provider: String,
    )

    private val log = Logger.withTag("NuvioAsrModel")
    private val downloading = AtomicBoolean(false)

    fun initialize() {
        SubtitleSyncStatus.modelActions = object : SpeechModelActions {
            override fun download() {
                startAudioSyncThread("NuvioAsrModelDownload") { downloadModel() }
            }

            override fun delete() {
                if (downloading.get()) return
                ortDirectory().deleteRecursively()
                onnxDirectory().deleteRecursively()
                publish()
            }
        }
        publish()
    }

    fun isReady(): Boolean = readyDirectory() != null

    fun recognizerFiles(): RecognizerFiles? {
        val (directory, format) = readyDirectory() ?: return null
        return RecognizerFiles(
            encoder = File(directory, "encoder.int8.${format.extension}").absolutePath,
            decoder = File(directory, "decoder.int8.${format.extension}").absolutePath,
            joiner = File(directory, "joiner.int8.${format.extension}").absolutePath,
            tokens = File(directory, AsrModelFiles.TOKENS).absolutePath,
            provider = AsrModelFiles.provider(directory, format),
        )
    }

    private fun baseDirectory(): File = DesktopStorage.rootDir.resolve("audiosync/asr").toFile()

    private fun ortDirectory(): File = File(baseDirectory(), AsrModelFiles.ORT_VERSION)

    private fun onnxDirectory(): File = File(baseDirectory(), AsrModelFiles.ONNX_VERSION)

    private fun readyDirectory(): Pair<File, AsrModelFiles.Format>? {
        ortDirectory().takeIf { AsrModelFiles.isComplete(it, AsrModelFiles.optimized) }?.let { return it to AsrModelFiles.Format.ORT }
        onnxDirectory().takeIf { AsrModelFiles.isComplete(it, AsrModelFiles.legacy) }?.let { return it to AsrModelFiles.Format.ONNX }
        return null
    }

    private fun publish(progress: Float = 0f, error: String? = null) {
        SubtitleSyncStatus.publishSpeechModel(
            SpeechModelState(
                supported = true,
                sizeMb = AsrModelFiles.DOWNLOAD_MB,
                downloaded = isReady(),
                downloading = downloading.get(),
                progress = progress,
                error = error,
            ),
        )
    }

    private fun downloadModel() {
        if (isReady()) {
            publish()
            return
        }
        if (!downloading.compareAndSet(false, true)) return
        var error: String? = null
        try {
            publish()
            error = downloadJvmSpeechModel(
                ortDirectory(), onnxDirectory(),
                replaceExisting = true,
                warn = { message -> log.w { message } },
                progress = { publish(progress = it) },
            )
        } finally {
            downloading.set(false)
            publish(error = error)
        }
    }
}
