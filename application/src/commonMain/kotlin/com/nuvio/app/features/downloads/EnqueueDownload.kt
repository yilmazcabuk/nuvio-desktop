package com.nuvio.app.features.downloads

/** Stop the previous transfer and remove its files before publishing a replacement. */
fun <T : DownloadEntry> enqueueDownload(
    items: List<T>,
    logicalKey: String,
    cancel: (String) -> Unit,
    removeFiles: (T) -> Unit,
    create: () -> T,
    publish: (List<T>) -> Unit,
    persist: () -> Unit,
    begin: (String) -> Unit,
): DownloadEnqueueResult {
    val current = items.toMutableList()
    val existing = current.firstOrNull { it.logicalContentKey == logicalKey }
    if (existing != null) {
        cancel(existing.id)
        removeFiles(existing)
        current.removeAll { it.id == existing.id }
    }
    val item = create()
    current.add(0, item)
    publish(current)
    persist()
    begin(item.id)
    return if (existing != null) DownloadEnqueueResult.Replaced else DownloadEnqueueResult.Started
}
