package com.abhi.politico.data

import android.content.Context
import android.util.AtomicFile
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import java.io.File

enum class Shade(val label: String) { Phone("Same as phone"), Day("Day"), Night("Night") }
enum class TextSize(val label: String, val scale: Float) { Small("Small", .88f), Normal("Normal", 1f), Large("Large", 1.15f), Largest("Largest", 1.35f) }

class Settings(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val _shade = MutableStateFlow(Shade.entries.firstOrNull { it.name == prefs.getString("shade", null) } ?: Shade.Phone)
    private val _size = MutableStateFlow(TextSize.entries.firstOrNull { it.name == prefs.getString("size", null) } ?: TextSize.Normal)
    val shade: StateFlow<Shade> = _shade.asStateFlow()
    val size: StateFlow<TextSize> = _size.asStateFlow()
    fun set(v: Shade) { _shade.value = v; prefs.edit().putString("shade", v.name).apply() }
    fun set(v: TextSize) { _size.value = v; prefs.edit().putString("size", v.name).apply() }
}

@Serializable data class SavedArticle(val at: Long, val article: Article)

/** Saved articles are kept whole, because the daily file drops anything older than 60 days. */
class SavedStore(context: Context) {
    private val file = AtomicFile(File(context.filesDir, "saved.json"))
    private val type = ListSerializer(SavedArticle.serializer())
    private val _state = MutableStateFlow<List<SavedArticle>>(emptyList())
    val state: StateFlow<List<SavedArticle>> = _state.asStateFlow()

    @Synchronized fun load() {
        _state.value = runCatching { Edition.json.decodeFromString(type, file.readFully().decodeToString()) }.getOrDefault(emptyList())
    }
    @Synchronized fun toggle(a: Article) {
        val now = _state.value
        val next = if (now.any { it.article.id == a.id }) now.filter { it.article.id != a.id } else listOf(SavedArticle(System.currentTimeMillis(), a)) + now
        val out = file.startWrite()
        try { out.write(Edition.json.encodeToString(type, next).encodeToByteArray()); file.finishWrite(out); _state.value = next }
        catch (e: Exception) { file.failWrite(out); Log.w(ContentStore.TAG, "could not save: ${e.javaClass.simpleName}") }
    }
}
