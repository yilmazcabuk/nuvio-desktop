package com.nuvio.app.core.storage

/** Resolve the active profile on each operation, including after a profile switch. */
internal abstract class ProfilePreferences(name: String, vararg additional: PlatformPreferences) :
    PreferenceStorage(name, *additional) {
    protected fun loadString(key: String): String? = store.getString(ProfileScopedKey.of(key))
    protected fun saveString(key: String, value: String) = store.putString(ProfileScopedKey.of(key), value)
    protected fun loadBoolean(key: String): Boolean? = store.getBoolean(ProfileScopedKey.of(key))
    protected fun saveBoolean(key: String, value: Boolean) = store.putBoolean(ProfileScopedKey.of(key), value)
    protected fun loadInt(key: String): Int? = store.getInt(ProfileScopedKey.of(key))
    protected fun saveInt(key: String, value: Int) = store.putInt(ProfileScopedKey.of(key), value)
}

internal abstract class ProfilePayloadStorage(
    name: String,
    private val payloadKey: String,
) : ProfilePreferences(name) {
    fun loadPayload(): String? = loadString(payloadKey)
    fun savePayload(payload: String) = saveString(payloadKey, payload)
}
