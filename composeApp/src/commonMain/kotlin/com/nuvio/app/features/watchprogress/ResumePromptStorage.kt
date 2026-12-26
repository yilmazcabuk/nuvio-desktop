package com.nuvio.app.features.watchprogress

import com.nuvio.app.core.storage.PreferenceStorage

internal object ResumePromptStorage : PreferenceStorage("nuvio_resume_prompt"), ResumePromptStore {
    override fun loadWasInPlayer(): Boolean =
        store.getBoolean("was_in_player") ?: false

    override fun saveWasInPlayer(value: Boolean) {
        store.putBoolean("was_in_player", value)
    }

    override fun loadLastPlayerVideoId(): String? =
        store.getString("last_player_video_id")

    override fun saveLastPlayerVideoId(videoId: String?) {
        store.putString("last_player_video_id", videoId?.takeIf(String::isNotBlank))
    }
}
