package com.nuvio.app.core.sync

import com.nuvio.app.core.storage.PreferenceStorage

internal object SyncClientIdentityStorage : PreferenceStorage("nuvio_sync_client_identity") {
    fun loadClientId(): String? =
        store.getString("client_instance_id")

    fun saveClientId(clientId: String) {
        store.putString("client_instance_id", clientId)
    }
}
