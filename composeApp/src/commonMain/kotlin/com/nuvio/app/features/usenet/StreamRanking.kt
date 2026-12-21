package com.nuvio.app.features.usenet

/** Whether [value] compiles as a bounded-time pattern: no lookaround or backreferences. */
internal expect fun isValidRankingPattern(value: String): Boolean

internal fun StreamRankingCondition.validate() = validate(::isValidRankingPattern)
internal fun StreamRankingRule.validate() = validate(::isValidRankingPattern)
internal fun StreamRankingProfile.validate() = validate(::isValidRankingPattern)
internal fun StreamRankingSettings.validate() = validate(::isValidRankingPattern)
