package com.nuvio.app.features.watchprogress

import com.nuvio.app.core.storage.PreferenceStorage
import com.nuvio.app.core.storage.ProfileScopedKey
import com.nuvio.app.isDesktop
import com.nuvio.app.isIos

internal object ResumePromptStorage : PreferenceStorage("nuvio_resume_prompt"), ResumePromptStore {
    private fun key(name: String): String = when {
        isDesktop -> name
        isIos -> ProfileScopedKey.of("nuvio_resume_prompt_$name")
        else -> ProfileScopedKey.of(name)
    }

    override fun loadWasInPlayer(): Boolean =
        store.getBoolean(key("was_in_player")) ?: false

    override fun saveWasInPlayer(value: Boolean) {
        store.putBoolean(key("was_in_player"), value)
    }

    override fun loadLastPlayerVideoId(): String? =
        store.getString(key("last_player_video_id"))

    override fun saveLastPlayerVideoId(videoId: String?) {
        store.putString(key("last_player_video_id"), videoId?.takeIf { !isDesktop || it.isNotBlank() })
    }
}
