package com.nuvio.app.features.audiosync.asr

internal fun downloadSpeechModel(
    onFallback: (String) -> Unit = {},
    download: (AsrModelFiles.Format, List<AsrModelFiles.Asset>, (String) -> String) -> String?,
): String? = installSpeechModel(
    optimized = AsrModelFiles.ORT_DOWNLOAD?.let { host ->
        { download(AsrModelFiles.Format.ORT, AsrModelFiles.optimized) { host + it } }
    },
    fallback = {
        download(AsrModelFiles.Format.ONNX, AsrModelFiles.legacy) { name ->
            AsrModelFiles.ONNX_DOWNLOAD + AsrModelFiles.ONNX_UPSTREAM_NAMES.getValue(name)
        }
    },
    onFallback = onFallback,
)
