package com.minimallauncher.service

import android.content.SharedPreferences

/** Saved values in memory, so the code that reads and writes them runs without a phone. */
class FakePrefs(vararg start: Pair<String, Any?>) : SharedPreferences {
    private val values = HashMap<String, Any?>(start.toMap())

    override fun getAll() = HashMap(values)
    override fun getString(key: String?, default: String?) = values[key] as String? ?: default
    @Suppress("UNCHECKED_CAST")
    override fun getStringSet(key: String?, default: Set<String>?) = values[key] as Set<String>? ?: default
    override fun getInt(key: String?, default: Int) = values[key] as Int? ?: default
    override fun getLong(key: String?, default: Long) = values[key] as Long? ?: default
    override fun getFloat(key: String?, default: Float) = values[key] as Float? ?: default
    override fun getBoolean(key: String?, default: Boolean) = values[key] as Boolean? ?: default
    override fun contains(key: String?) = key in values
    override fun registerOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
    override fun unregisterOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit

    override fun edit() = object : SharedPreferences.Editor {
        private val changes = mutableListOf<() -> Unit>()
        private fun put(key: String?, value: Any?) = apply {
            changes += { if (value == null) values.remove(key) else values[key!!] = value }
        }
        override fun putString(key: String?, value: String?) = put(key, value)
        override fun putStringSet(key: String?, value: Set<String>?) = put(key, value)
        override fun putInt(key: String?, value: Int) = put(key, value)
        override fun putLong(key: String?, value: Long) = put(key, value)
        override fun putFloat(key: String?, value: Float) = put(key, value)
        override fun putBoolean(key: String?, value: Boolean) = put(key, value)
        override fun remove(key: String?) = put(key, null)
        override fun clear() = apply { changes += { values.clear() } }
        override fun commit(): Boolean {
            changes.forEach { it() }
            return true
        }
        override fun apply() {
            commit()
        }
    }
}
