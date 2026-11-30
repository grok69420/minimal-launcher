package com.minimallauncher

import android.content.Intent
import android.os.Build
import android.os.Bundle
import com.facebook.react.ReactActivity
import com.facebook.react.ReactActivityDelegate
import com.facebook.react.defaults.DefaultNewArchitectureEntryPoint.fabricEnabled
import com.facebook.react.defaults.DefaultReactActivityDelegate
import com.minimallauncher.service.AppBlockerService

class MainActivity : ReactActivity() {

    override fun getMainComponentName(): String = "MinimalLauncher"

    override fun createReactActivityDelegate(): ReactActivityDelegate =
        DefaultReactActivityDelegate(this, mainComponentName, fabricEnabled)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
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
}
