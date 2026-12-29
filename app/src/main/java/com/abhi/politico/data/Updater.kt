package com.abhi.politico.data

import android.content.Context
import android.util.Log
import com.abhi.politico.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** Says when a newer build is on the download page. The app never downloads or installs an APK itself. */
class Updater(context: Context) {
    private val prefs = context.getSharedPreferences("update", Context.MODE_PRIVATE)
    private val _newer = MutableStateFlow(prefs.getInt("available", 0) > BuildConfig.VERSION_CODE)
    val newer: StateFlow<Boolean> = _newer.asStateFlow()

    suspend fun check() = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        if (now - prefs.getLong("lastCheck", 0) in 0 until 6 * 3600_000L) return@withContext
        runCatching {
            val body = Net.get(BuildConfig.RELEASE_API, 256 * 1024, "application/vnd.github+json").decodeToString()
            val notes = Edition.json.parseToJsonElement(body).jsonObject["body"]?.jsonPrimitive?.content.orEmpty()
            val latest = Regex("versionCode:\\s*(\\d+)").find(notes)?.groupValues?.get(1)?.toIntOrNull() ?: 0
            prefs.edit().putLong("lastCheck", now).putInt("available", latest).apply()
            _newer.value = latest > BuildConfig.VERSION_CODE
        }.onFailure { Log.i(ContentStore.TAG, "version check: ${it.javaClass.simpleName}") }
        Unit
    }
}
