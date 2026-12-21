package com.nuvio.app.core.storage

internal actual class PlatformPreferences actual constructor(name: String) {
    private val delegate = DesktopStorage.store(name)

    actual val isInitialized: Boolean = true
    actual fun commitString(key: String, value: String?) = putString(key, value)
    actual fun getString(key: String) = delegate.getString(key)
    actual fun putString(key: String, value: String?) = delegate.putString(key, value)
    actual fun getBoolean(key: String) = delegate.getBoolean(key)
    actual fun putBoolean(key: String, value: Boolean) = delegate.putBoolean(key, value)
    actual fun getInt(key: String) = delegate.getInt(key)
    actual fun putInt(key: String, value: Int) = delegate.putInt(key, value)
    actual fun getFloat(key: String) = delegate.getFloat(key)
    actual fun putFloat(key: String, value: Float) = delegate.putFloat(key, value)
    actual fun getStringSet(key: String) = delegate.getStringSet(key)
    actual fun putStringSet(key: String, values: Set<String>) = delegate.putStringSet(key, values)
    actual fun remove(key: String) = delegate.remove(key)
    actual fun removeAll(keys: Iterable<String>) = delegate.removeAll(keys)
}

internal actual abstract class PreferenceStorage actual constructor(name: String, vararg additional: PlatformPreferences) {
    protected actual val store = PlatformPreferences(name)
    protected actual open fun onInitialized() = Unit
}
