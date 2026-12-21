package com.nuvio.app.core.build

object AppVersionPolicy {
    private val desktop = appDistribution == AppDistribution.DESKTOP
    val displayVersionName = if (desktop) AppVersionConfig.DESKTOP_VERSION_NAME else AppVersionConfig.VERSION_NAME
    val displayVersionCode = if (desktop) AppVersionConfig.DESKTOP_VERSION_CODE else AppVersionConfig.VERSION_CODE
    val basedOnVersionName = AppVersionConfig.VERSION_NAME.takeIf { desktop && it != displayVersionName }
    val userAgentAppName = if (desktop) "NuvioDesktop" else "NuvioMobile"
}
