package com.minimallauncher.service

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.Settings

/**
 * Turns Android's colour-correction filter to monochrome. Needs
 * WRITE_SECURE_SETTINGS, which only a computer can grant (adb), once.
 */
object Grayscale {
    private const val ENABLED = "accessibility_display_daltonizer_enabled"
    private const val MODE = "accessibility_display_daltonizer"
    private const val MONOCHROME = 0

    fun canWrite(context: Context): Boolean =
        context.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) == PackageManager.PERMISSION_GRANTED

    fun isOn(context: Context): Boolean =
        Settings.Secure.getInt(context.contentResolver, ENABLED, 0) == 1 &&
            Settings.Secure.getInt(context.contentResolver, MODE, -1) == MONOCHROME

    /** False if it could not be changed. */
    fun set(context: Context, on: Boolean): Boolean {
        if (!canWrite(context)) return false
        return try {
            val cr = context.contentResolver
            if (on) Settings.Secure.putInt(cr, MODE, MONOCHROME)
            Settings.Secure.putInt(cr, ENABLED, if (on) 1 else 0)
            true
        } catch (e: SecurityException) {
            false
        }
    }

    /** Whether the filter should be on for this app and setting. Pure. */
    fun wanted(mode: String, grayApps: Set<String>, foreground: String?): Boolean? = when (mode) {
        "always" -> true
        "apps" -> foreground != null && foreground in grayApps
        else -> null // leave it as the user set it
    }
}
