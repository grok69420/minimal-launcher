package com.minimallauncher

import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.os.Build
import android.os.Bundle
import com.facebook.react.ReactActivity
import com.facebook.react.ReactActivityDelegate
import com.facebook.react.defaults.DefaultNewArchitectureEntryPoint.fabricEnabled
import com.facebook.react.defaults.DefaultReactActivityDelegate
import com.minimallauncher.service.AppBlockerService
import com.minimallauncher.service.LauncherConfig
import org.json.JSONObject

class MainActivity : ReactActivity() {

    override fun getMainComponentName(): String = "MinimalLauncher"

    override fun createReactActivityDelegate(): ReactActivityDelegate =
        DefaultReactActivityDelegate(this, mainComponentName, fabricEnabled)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Apply the saved rotation choice before JS loads, so the first frame
        // is already the right way up.
        val raw = getSharedPreferences(LauncherConfig.PREFS_NAME, Context.MODE_PRIVATE)
            .getString(LauncherConfig.SETTINGS_KEY, null)
        val rotation = runCatching { JSONObject(raw ?: "{}").optString("rotation") }.getOrNull()
        requestedOrientation = orientationFor(rotation)
        val serviceIntent = Intent(this, AppBlockerService::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(serviceIntent)
        } else {
            startService(serviceIntent)
        }
    }

    // Back goes to JS first (App.js sends every screen home). Only when JS
    // does not handle it does React Native call this; a launcher must never
    // exit, so do nothing. Overriding onBackPressed() instead would stop JS
    // from ever seeing the back button.
    override fun invokeDefaultOnBackPressed() {}

    // Home pressed while the launcher is already open (launchMode is
    // singleTask, so the Home intent arrives here). Tell JS to go back to
    // the home screen.
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (isHomeIntent(intent)) {
            reactHost?.currentReactContext?.emitDeviceEvent(HOME_PRESSED_EVENT)
        }
    }

    companion object {
        const val HOME_PRESSED_EVENT = "launcherHomePressed"

        /**
         * "phone" follows the phone's auto-rotate switch, "always" turns with
         * the phone even when auto-rotate is off, "portrait" never turns.
         */
        fun orientationFor(rotation: String?): Int = when (rotation) {
            "always" -> ActivityInfo.SCREEN_ORIENTATION_SENSOR
            "portrait" -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            else -> ActivityInfo.SCREEN_ORIENTATION_USER
        }

        fun isHomeIntent(intent: Intent?): Boolean =
            intent?.action == Intent.ACTION_MAIN &&
                intent.hasCategory(Intent.CATEGORY_HOME)
    }
}
