package com.abhi.politico

import android.app.Application
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import com.abhi.politico.data.Connectivity
import com.abhi.politico.data.ContentStore
import com.abhi.politico.data.SavedStore
import com.abhi.politico.data.Settings
import com.abhi.politico.data.Updater
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch

/** The phone's own copy opens first; the network only ever replaces it with something newer. */
class PoliticoApp : Application() {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val content by lazy { ContentStore(this) }
    val settings by lazy { Settings(this) }
    val saved by lazy { SavedStore(this) }
    val updater by lazy { Updater(this) }
    private val connectivity by lazy { Connectivity(this) }

    override fun onCreate() {
        super.onCreate()
        scope.launch(Dispatchers.IO) { saved.load() }
        scope.launch { connectivity.online.drop(1).filter { it }.collect { refresh(true) } }
        ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) = refresh(false)
        })
    }

    fun refresh(force: Boolean) {
        scope.launch { content.load(); content.refresh(force) }
        scope.launch { updater.check() }
    }
    fun enterCode(code: String) { scope.launch { content.enter(code) } }
    fun forgetCode() { scope.launch { content.forgetCode() } }
}
