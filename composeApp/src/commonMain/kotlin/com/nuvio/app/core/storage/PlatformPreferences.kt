package com.nuvio.app.core.storage

/**
 * Typed access to an existing native preference store. Callers own the keys,
 * including profile scoping. Missing values stay null even for primitive types.
 */
internal expect class PlatformPreferences(name: String) {
    val isInitialized: Boolean
    fun getString(key: String): String?
    fun commitString(key: String, value: String?)
    fun putString(key: String, value: String?)
    fun getBoolean(key: String): Boolean?
    fun putBoolean(key: String, value: Boolean)
    fun getInt(key: String): Int?
    fun putInt(key: String, value: Int)
    fun getFloat(key: String): Float?
    fun putFloat(key: String, value: Float)
    fun getStringSet(key: String): Set<String>?
    fun putStringSet(key: String, values: Set<String>)
    fun remove(key: String)
    fun removeAll(keys: Iterable<String>)
}

/** Android binds each store to its Context at startup or when a worker runs. */
internal expect abstract class PreferenceStorage(name: String, vararg additional: PlatformPreferences) {
    protected val store: PlatformPreferences
    protected open fun onInitialized()
}
