package com.minimallauncher

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.content.ContextCompat
import com.facebook.react.PackageList
import com.facebook.react.ReactApplication
import com.facebook.react.ReactHost
import com.facebook.react.ReactNativeApplicationEntryPoint.loadReactNative
import com.facebook.react.defaults.DefaultReactHost.getDefaultReactHost
import com.minimallauncher.modules.AppBlockerPackage
import com.minimallauncher.modules.InstalledAppsPackage
import com.minimallauncher.service.ClockGuard
import com.minimallauncher.service.LauncherConfig
import java.util.TimeZone

class MainApplication : Application(), ReactApplication {

    override val reactHost: ReactHost by lazy {
        getDefaultReactHost(
            context = applicationContext,
            packageList =
                PackageList(this).packages.apply {
                    add(InstalledAppsPackage())
                    add(AppBlockerPackage())
                },
        )
    }

    override fun onCreate() {
        super.onCreate()
        // The app is always dark, whatever the phone is set to. Otherwise the
        // navigation bar and system pop-ups would be light on a light phone.
        AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_YES)
        loadReactNative(this)
        // A protected system broadcast: it still reaches a not-exported receiver.
        ContextCompat.registerReceiver(
            this,
            clockReceiver,
            IntentFilter(Intent.ACTION_TIMEZONE_CHANGED).apply { addAction(Intent.ACTION_TIME_CHANGED) },
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
    }

    // The JS engine keeps the time zone it started with, and a launcher runs for
    // weeks: after a flight the clock and the modes would stay in the old zone.
    private val clockReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == Intent.ACTION_TIME_CHANGED) return ClockGuard.check(context)
            // Read the new zone, in case Android hasn't told this app's Java side yet.
            TimeZone.setDefault(null)
            val prefs = getSharedPreferences(LauncherConfig.PREFS_NAME, Context.MODE_PRIVATE)
            LauncherConfig.timeZoneChanged(prefs, System.currentTimeMillis())
            reload("time zone changed")
        }
    }

    /** Starts the JS side again, so it reads the time zone and the settings afresh. */
    fun reload(reason: String) {
        if (reactHost.currentReactContext != null) reactHost.reload(reason)
    }
}
