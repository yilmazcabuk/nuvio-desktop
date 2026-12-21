package com.nuvio.app.core.storage

import com.nuvio.app.core.network.ServerConfigurationStorage

internal actual object PlatformLocalAccountDataCleaner {
    actual fun wipe() {
        // Server selection belongs to this installation, not the signed-out account.
        val server = ServerConfigurationStorage.loadCustom()
        DesktopStorage.wipe()
        if (server != null) ServerConfigurationStorage.saveCustom(server)
    }
}
