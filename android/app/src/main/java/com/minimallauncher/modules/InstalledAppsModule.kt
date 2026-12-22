package com.minimallauncher.modules

import android.content.ComponentName
import android.content.pm.LauncherActivityInfo
import android.content.pm.LauncherApps
import android.os.Build
import android.os.LocaleList
import android.os.Process
import android.os.UserManager
import com.facebook.react.bridge.Arguments
import com.facebook.react.bridge.Promise
import com.facebook.react.bridge.ReactApplicationContext
import com.facebook.react.bridge.ReactContextBaseJavaModule
import com.facebook.react.bridge.ReactMethod
import com.minimallauncher.service.EssentialApps
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException

class InstalledAppsModule(reactContext: ReactApplicationContext) :
    ReactContextBaseJavaModule(reactContext) {

    override fun getName(): String = "InstalledAppsModule"

    // Reading every app's name takes a while. All native modules share one
    // thread, so doing it there would hold up saved settings at startup and
    // opening an app. One thread, so a second request finds the names ready.
    private val worker = Executors.newSingleThreadExecutor()

    override fun invalidate() {
        worker.shutdown()
        super.invalidate()
    }

    // App names already read, by profile and activity. Each name is a lookup in
    // that app's own files, so it is read again only when the app changed (an
    // update moves its files) or the phone's language did.
    private class Label(val source: String?, val text: String)
    private var labels = HashMap<String, Label>()
    private var labelLocales: LocaleList? = null

    private fun labelOf(info: LauncherActivityInfo, key: String, next: HashMap<String, Label>): String {
        val source = info.applicationInfo.sourceDir
        val label = labels[key]?.takeIf { it.source == source } ?: Label(source, info.label.toString())
        next[key] = label
        return label.text
    }

    /**
     * Apps from every profile on the phone: the user's own and a work
     * profile if there is one. Work apps carry work=true and the profile's
     * serial number in user.
     */
    @ReactMethod
    fun getInstalledApps(promise: Promise) {
        try {
            worker.execute { readInstalledApps(promise) }
        } catch (e: RejectedExecutionException) {
            promise.reject("ERR_APPS", e)
        }
    }

    private fun readInstalledApps(promise: Promise) {
        try {
            val apps = launcherApps() ?: throw IllegalStateException("No LauncherApps")
            val users = reactApplicationContext.getSystemService(UserManager::class.java)
            val me = Process.myUserHandle()
            val myPackage = reactApplicationContext.packageName
            val profiles = users?.userProfiles ?: listOf(me)
            val always = EssentialApps.alwaysAllowed(reactApplicationContext)
            val locales = reactApplicationContext.resources.configuration.locales
            if (locales != labelLocales) {
                labels.clear()
                labelLocales = locales
            }
            val nextLabels = HashMap<String, Label>()
            val result = Arguments.createArray()
            for (user in profiles) {
                val work = user != me
                val serial = users?.getSerialNumberForUser(user) ?: 0L
                val seen = HashSet<String>()
                for (info in apps.getActivityList(null, user)) {
                    val packageName = info.componentName.packageName
                    if (!work && packageName == myPackage) continue
                    if (!seen.add(packageName)) continue
                    result.pushMap(
                        Arguments.createMap().apply {
                            putString("packageName", packageName)
                            putString("appName", labelOf(info, "$serial/${info.componentName.flattenToString()}", nextLabels))
                            putString("className", info.componentName.className)
                            // Stays open in "Essential apps only" (calls, alarms, settings).
                            if (packageName in always) putBoolean("always", true)
                            if (work) {
                                putBoolean("work", true)
                                putDouble("user", serial.toDouble())
                            }
                        },
                    )
                }
            }
            // Forgets apps that were removed.
            labels = nextLabels
            promise.resolve(result)
        } catch (e: Exception) {
            promise.reject("ERR_APPS", e)
        }
    }

    /** Opens an app in another profile (the work profile). */
    @ReactMethod
    fun launchProfileApp(packageName: String, className: String, serial: Double, promise: Promise) {
        try {
            val users = reactApplicationContext.getSystemService(UserManager::class.java)
            val user = users?.getUserForSerialNumber(serial.toLong())
                ?: return promise.reject("ERR_LAUNCH", "Profile not found")
            launcherApps()?.startMainActivity(ComponentName(packageName, className), user, null, null)
            promise.resolve(null)
        } catch (e: Exception) {
            promise.reject("ERR_LAUNCH", e)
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
