package com.minimallauncher

import android.app.Application
import androidx.appcompat.app.AppCompatDelegate
import com.facebook.react.PackageList
import com.facebook.react.ReactApplication
import com.facebook.react.ReactHost
import com.facebook.react.ReactNativeApplicationEntryPoint.loadReactNative
import com.facebook.react.defaults.DefaultReactHost.getDefaultReactHost
import com.minimallauncher.modules.AppBlockerPackage
import com.minimallauncher.modules.InstalledAppsPackage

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
    }
}
