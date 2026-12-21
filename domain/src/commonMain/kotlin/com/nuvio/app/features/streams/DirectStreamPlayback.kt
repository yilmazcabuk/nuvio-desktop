package com.nuvio.app.features.streams

fun isRegexSelectionConfigured(regexPattern: String): Boolean {
    val pattern = regexPattern.trim()
    if (pattern.isEmpty() || !pattern.any { it.isLetterOrDigit() }) return false
    return runCatching { Regex(pattern, RegexOption.IGNORE_CASE) }.isSuccess
}

fun shouldStartDirectPlayback(
    manualSelection: Boolean,
    mode: StreamAutoPlayMode,
    regex: String,
    persistedBingeGroup: String?,
): Boolean = !manualSelection && when (mode) {
    StreamAutoPlayMode.MANUAL -> persistedBingeGroup != null
    StreamAutoPlayMode.FIRST_STREAM -> true
    StreamAutoPlayMode.REGEX_MATCH -> isRegexSelectionConfigured(regex)
}
