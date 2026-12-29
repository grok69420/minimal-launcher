package com.abhi.politico.data

import android.content.Context
import android.util.AtomicFile
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileNotFoundException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

data class ContentState(
    val ready: Boolean = false,          // the phone's own copy has been looked at
    val hasKey: Boolean = false,
    val edition: Edition? = null,
    val checking: Boolean = false,
    val problem: String? = null,         // why the last check brought nothing, in words for the reader
    val lastCheck: Long = 0L,            // the last check that got an answer
    val codeRefused: Boolean = false,
)

/**
 * News is kept on the phone still locked, and opened in memory. A download replaces it only after the signature,
 * the edition number and the lock have all been checked; otherwise the old copy stays.
 */
class ContentStore(private val context: Context) {
    private val file = AtomicFile(File(context.filesDir, "content.bin"))
    private val prefs = context.getSharedPreferences("sync", Context.MODE_PRIVATE)
    private val lock = Mutex()
    private val _state = MutableStateFlow(ContentState(lastCheck = prefs.getLong("lastCheck", 0L)))
    val state: StateFlow<ContentState> = _state.asStateFlow()

    private val signer by lazy { Origin.KEY.takeIf { it.isNotBlank() }?.let(Locked::publicKey) }

    suspend fun load() = withContext(Dispatchers.IO) {
        lock.withLock {
            if (_state.value.ready) return@withLock
            val key = KeyVault.get()
            val ed = if (key == null) null else runCatching {
                if (file.baseFile.exists()) Locked.open(Locked.check(file.readFully(), signer!!), key) else null
            }.onFailure { Log.w(TAG, "stored copy did not open: ${it.javaClass.simpleName}") }.getOrNull()
            Log.i(TAG, "loaded rev=${ed?.rev} key=${key != null}")
            _state.update { it.copy(ready = true, hasKey = key != null, edition = ed) }
        }
    }

    /** Keeps the code's key on the phone and fetches the news with it. The code itself is not kept. */
    suspend fun enter(code: String) = withContext(Dispatchers.IO) {
        val saved = lock.withLock {
            runCatching { KeyVault.put(ReaderCode.key(code)) }.isSuccess.also { ok ->
                _state.update {
                    if (ok) it.copy(checking = true, codeRefused = false, problem = null)
                    else it.copy(problem = "The phone could not store the code. Restart the phone and enter it again.")
                }
            }
        }
        if (saved) {
            refresh(force = true)
            // The code screen stays until the answer is in, so a refused code can be corrected where it was typed.
            if (!_state.value.codeRefused) _state.update { it.copy(hasKey = true) }
        }
    }

    suspend fun forgetCode() = withContext(Dispatchers.IO) {
        lock.withLock {
            KeyVault.clear(); file.delete(); prefs.edit().clear().apply()
            _state.value = ContentState(ready = true)
        }
    }

    suspend fun refresh(force: Boolean) = withContext(Dispatchers.IO) {
        lock.withLock {
            val s = _state.value
            val key = KeyVault.get() ?: return@withLock
            val now = System.currentTimeMillis()
            if (!force && s.edition != null && now - s.lastCheck in 0 until MIN_GAP_MS) return@withLock
            _state.update { it.copy(checking = true) }
            val got = runCatching { fetch(key) }
            val why = got.exceptionOrNull()
            if (why == null) prefs.edit().putLong("lastCheck", now).apply()
            else Log.i(TAG, "refresh: ${why.javaClass.simpleName}")
            if (why is WrongCode && _state.value.edition == null) {
                KeyVault.clear()
                _state.update { it.copy(checking = false, hasKey = false, codeRefused = true, problem = null) }
                return@withLock
            }
            _state.update {
                it.copy(checking = false, problem = why?.let(::explain), edition = got.getOrNull() ?: it.edition,
                    lastCheck = if (why == null) now else it.lastCheck)
            }
        }
    }

    /** The newer edition, or null if the phone already has the latest. */
    private fun fetch(key: javax.crypto.SecretKey): Edition? {
        val signer = signer ?: throw FileNotFoundException("no key yet")
        val blob = Origin.fetch(context, MAX_BYTES)
        val c = Locked.check(blob, signer)
        val have = maxOf(_state.value.edition?.rev ?: 0, prefs.getLong("rev", 0))
        if (c.rev < have) throw BadFile("older edition")
        if (c.rev == have && _state.value.edition != null) { Log.i(TAG, "refresh: up to date rev=$have"); return null }
        val ed = Locked.open(c, key)
        val out = file.startWrite()
        try { out.write(blob); file.finishWrite(out) } catch (e: Exception) { file.failWrite(out); throw e }
        prefs.edit().putLong("rev", c.rev).apply()
        Log.i(TAG, "refresh: installed rev=${c.rev}")
        return ed
    }

    private fun explain(e: Throwable): String = when (e) {
        is UnknownHostException, is ConnectException -> "No internet connection. Connect, then check again."
        is SocketTimeoutException -> "The news file took too long to arrive. Check again in a few minutes."
        is FileNotFoundException -> "No news has been put online yet. It arrives after the first daily run on the laptop."
        is BadSignature -> "The news file was not signed by your laptop, so it was refused."
        is WrongCode -> "The new file was locked with a different code. Enter the new code in Settings."
        is BadFile -> "The news file could not be read, so it was refused."
        else -> "The news file did not arrive. Check again in a few minutes."
    }

    companion object {
        const val TAG = "Politico"
        private const val MAX_BYTES = 15 * 1024 * 1024
        private const val MIN_GAP_MS = 20 * 60 * 1000L
    }
}
