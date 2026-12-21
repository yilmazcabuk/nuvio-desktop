package com.nuvio.app.core.storage

import android.content.Context
import android.content.SharedPreferences

internal actual class PlatformPreferences actual constructor(private val name: String) {
    internal var preferences: SharedPreferences? = null
        private set

    fun initialize(context: Context) {
        preferences = context.getSharedPreferences(name, Context.MODE_PRIVATE)
    }

    actual val isInitialized: Boolean get() = preferences != null

    actual fun commitString(key: String, value: String?) {
        preferences?.edit()?.putString(key, value)?.commit()
    }

    actual fun getString(key: String): String? = preferences?.getString(key, null)
    actual fun getBoolean(key: String): Boolean? = preferences?.takeIf { it.contains(key) }?.getBoolean(key, false)
    actual fun getInt(key: String): Int? = preferences?.takeIf { it.contains(key) }?.getInt(key, 0)
    actual fun getFloat(key: String): Float? = preferences?.takeIf { it.contains(key) }?.getFloat(key, 0f)
    actual fun getStringSet(key: String): Set<String>? = preferences?.getStringSet(key, null)

    actual fun putString(key: String, value: String?) = edit { putString(key, value) }
    actual fun putBoolean(key: String, value: Boolean) = edit { putBoolean(key, value) }
    actual fun putInt(key: String, value: Int) = edit { putInt(key, value) }
    actual fun putFloat(key: String, value: Float) = edit { putFloat(key, value) }
    actual fun putStringSet(key: String, values: Set<String>) = edit { putStringSet(key, values) }
    actual fun remove(key: String) = edit { remove(key) }
    actual fun removeAll(keys: Iterable<String>) = edit { keys.forEach { remove(it) } }

    private inline fun edit(block: SharedPreferences.Editor.() -> Unit) {
        preferences?.edit()?.apply(block)?.apply()
    }
}

internal actual abstract class PreferenceStorage actual constructor(
    name: String,
    private vararg val additional: PlatformPreferences,
) {
    protected actual val store = PlatformPreferences(name)

    fun initialize(context: Context) {
        store.initialize(context)
        additional.forEach { it.initialize(context) }
        onInitialized()
    }

    protected actual open fun onInitialized() = Unit
}
