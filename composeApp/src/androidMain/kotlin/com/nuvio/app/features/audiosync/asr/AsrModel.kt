package com.nuvio.app.features.audiosync.asr

import android.content.Context
import android.net.ConnectivityManager
import com.nuvio.app.features.audiosync.SpeechModelActions
import com.nuvio.app.features.audiosync.SpeechModelState
import com.nuvio.app.features.audiosync.SubtitleSyncStatus
import com.nuvio.app.features.audiosync.SyncLog
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

/**
 * The English recognition model (about 74 MB), kept in app storage. It is only ever downloaded
 * when the user selects Download in Settings; playback never fetches it.
 * Progress and errors are published to [SubtitleSyncStatus.speechModel].
 *
 * A pre-optimized ORT conversion, which loads faster, comes from Nuvio's mirror at [AsrModelFiles.ORT_DOWNLOAD].
 * When it cannot be fetched, the original ONNX files come from the upstream k2-fsa repository,
 * pinned to a commit. Every file of either format is pinned by size and SHA-256 in
 * [AsrModelFiles], so the host does not have to be trusted.
 */
object AsrModel {
    const val TOKENS = AsrModelFiles.TOKENS
    const val DOWNLOAD_MB = AsrModelFiles.DOWNLOAD_MB

    private const val ONNX_VERSION = AsrModelFiles.ONNX_VERSION
    private const val ORT_VERSION = AsrModelFiles.ORT_VERSION

    private val downloading = AtomicBoolean(false)

    @Volatile
    private var appContext: Context? = null

    /** Registers the Settings actions and publishes the current state. Call once at app start. */
    fun initialize(context: Context) {
        appContext = context.applicationContext
        SubtitleSyncStatus.modelActions = object : SpeechModelActions {
            override fun download() {
                val ctx = appContext ?: return
                Thread({ download(ctx) }, "NuvioAsrModelDownload").apply { isDaemon = true }.start()
            }

            override fun delete() {
                val ctx = appContext ?: return
                if (downloading.get()) return
                ortDirectory(ctx).deleteRecursively()
                onnxDirectory(ctx).deleteRecursively()
                publish(ctx)
            }
        }
        publish(context)
    }

    private fun ortDirectory(context: Context): File = File(context.filesDir, "audiosync/asr/$ORT_VERSION")

    private fun onnxDirectory(context: Context): File = File(context.filesDir, "audiosync/asr/$ONNX_VERSION")

    /** The complete model to load: the ORT one when present, otherwise the ONNX one. */
    fun directory(context: Context): File {
        val ort = ortDirectory(context)
        if (AsrModelFiles.isComplete(ort, AsrModelFiles.optimized)) return ort
        return onnxDirectory(context).takeIf { AsrModelFiles.isComplete(it, AsrModelFiles.legacy) } ?: ort
    }

    fun isReady(context: Context): Boolean =
        AsrModelFiles.isComplete(ortDirectory(context), AsrModelFiles.optimized) ||
            AsrModelFiles.isComplete(onnxDirectory(context), AsrModelFiles.legacy)

    fun isUnmetered(context: Context): Boolean {
        val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        return !manager.isActiveNetworkMetered
    }

    private fun publish(context: Context, progress: Float = 0f, error: String? = null) {
        SubtitleSyncStatus.publishSpeechModel(
            SpeechModelState(
                supported = true,
                sizeMb = DOWNLOAD_MB,
                downloaded = isReady(context),
                downloading = downloading.get(),
                progress = progress,
                error = error,
            ),
        )
    }

    /**
     * Downloads missing files. Blocking; call from a background thread. Returns true when the model
     * is ready afterwards.
     */
    @Synchronized
    fun download(context: Context): Boolean {
        if (isReady(context)) {
            publish(context)
            return true
        }
        if (!downloading.compareAndSet(false, true)) return false
        var error: String? = null
        try {
            publish(context)
            error = downloadJvmSpeechModel(
                ortDirectory(context), onnxDirectory(context),
                replaceExisting = false,
                warn = { SyncLog.w(it) },
                progress = { publish(context, progress = it) },
            )
            return error == null
        } finally {
            downloading.set(false)
            publish(context, error = error)
        }
    }
}
