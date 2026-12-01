package com.minimallauncher.modules

import android.content.Intent
import android.content.pm.LauncherApps
import android.os.Build
import android.os.Process
import com.facebook.react.bridge.Arguments
import com.facebook.react.bridge.Promise
import com.facebook.react.bridge.ReactApplicationContext
import com.facebook.react.bridge.ReactContextBaseJavaModule
import com.facebook.react.bridge.ReactMethod

class InstalledAppsModule(reactContext: ReactApplicationContext) :
    ReactContextBaseJavaModule(reactContext) {

    override fun getName(): String = "InstalledAppsModule"

    @ReactMethod
    fun getInstalledApps(promise: Promise) {
        try {
            val pm = reactApplicationContext.packageManager
            val intent = Intent(Intent.ACTION_MAIN, null).apply {
                addCategory(Intent.CATEGORY_LAUNCHER)
            }
            val resolvedApps = pm.queryIntentActivities(intent, 0)
            val myPackage = reactApplicationContext.packageName
            val result = Arguments.createArray()

            for (info in resolvedApps) {
                val packageName = info.activityInfo.packageName
                if (packageName == myPackage) continue

                val app = Arguments.createMap().apply {
                    putString("packageName", packageName)
                    putString("appName", info.loadLabel(pm).toString())
                }
                result.pushMap(app)
            }
            promise.resolve(result)
        } catch (e: Exception) {
            promise.reject("ERR_APPS", e)
        }
    }

    // ---- App shortcuts ("New chat", "Navigate home" and so on) -------------
    // Android only shares them with the default launcher, so this resolves an
    // empty list until the user makes this app their home app.

    private fun launcherApps(): LauncherApps? =
        reactApplicationContext.getSystemService(LauncherApps::class.java)

    @ReactMethod
    fun getShortcuts(packageName: String, promise: Promise) {
        val result = Arguments.createArray()
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N_MR1) {
            promise.resolve(result)
            return
        }
        try {
            val apps = launcherApps()
            if (apps == null || !apps.hasShortcutHostPermission()) {
                promise.resolve(result)
                return
            }
            val query = LauncherApps.ShortcutQuery()
                .setPackage(packageName)
                .setQueryFlags(
                    LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC or
                        LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST or
                        LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED,
                )
            val shortcuts = apps.getShortcuts(query, Process.myUserHandle()) ?: emptyList()
            shortcuts
                .filter { it.isEnabled }
                .distinctBy { it.id }
                .sortedBy { it.rank }
                .take(MAX_SHORTCUTS)
                .forEach {
                    val label = (it.shortLabel ?: it.longLabel ?: "").toString()
                    if (label.isNotBlank()) {
                        result.pushMap(
                            Arguments.createMap().apply {
                                putString("id", it.id)
                                putString("label", label)
                            },
                        )
                    }
                }
            promise.resolve(result)
        } catch (e: Exception) {
            // SecurityException or IllegalStateException (user locked):
            // no shortcuts rather than an error.
            promise.resolve(result)
        }
    }

    @ReactMethod
    fun startShortcut(packageName: String, id: String, promise: Promise) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N_MR1) {
            promise.reject("ERR_SHORTCUT", "Shortcuts need Android 7.1")
            return
        }
        try {
            launcherApps()?.startShortcut(packageName, id, null, null, Process.myUserHandle())
            promise.resolve(null)
        } catch (e: Exception) {
            promise.reject("ERR_SHORTCUT", e)
        }
    }

    companion object {
        private const val MAX_SHORTCUTS = 5
    }
}
