package com.nuvio.app.core.storage

import platform.Foundation.NSUserDefaults

// All of these preferences historically share the standard defaults domain.
internal actual class PlatformPreferences actual constructor(name: String) {
    private val defaults = NSUserDefaults.standardUserDefaults

    actual val isInitialized: Boolean = true
    actual fun commitString(key: String, value: String?) = putString(key, value)
    actual fun getString(key: String): String? = defaults.stringForKey(key)
    actual fun putString(key: String, value: String?) {
        if (value == null) remove(key) else defaults.setObject(value, forKey = key)
    }

    actual fun getBoolean(key: String): Boolean? =
        if (defaults.objectForKey(key) != null) defaults.boolForKey(key) else null

    actual fun putBoolean(key: String, value: Boolean) = defaults.setBool(value, forKey = key)

    actual fun getInt(key: String): Int? =
        if (defaults.objectForKey(key) != null) defaults.integerForKey(key).toInt() else null

    actual fun putInt(key: String, value: Int) = defaults.setInteger(value.toLong(), forKey = key)

    actual fun getFloat(key: String): Float? =
        if (defaults.objectForKey(key) != null) defaults.floatForKey(key) else null

    actual fun putFloat(key: String, value: Float) = defaults.setFloat(value, forKey = key)

    @Suppress("UNCHECKED_CAST")
    actual fun getStringSet(key: String): Set<String>? = (defaults.arrayForKey(key) as? List<String>)?.toSet()

    actual fun putStringSet(key: String, values: Set<String>) = defaults.setObject(values.toList(), forKey = key)
    actual fun remove(key: String) = defaults.removeObjectForKey(key)
    actual fun removeAll(keys: Iterable<String>) = keys.forEach(::remove)
}

internal actual abstract class PreferenceStorage actual constructor(name: String, vararg additional: PlatformPreferences) {
    protected actual val store = PlatformPreferences(name)
    protected actual open fun onInitialized() = Unit
}
