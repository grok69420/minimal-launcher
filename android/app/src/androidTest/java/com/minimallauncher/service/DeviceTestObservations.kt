package com.minimallauncher.service

import android.app.UiAutomation
import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import java.io.File

private val foregroundPackagePattern = Regex("""\bu\d+ ([\w.]+)/""")

internal fun foregroundPackage(dump: String): String? {
    val records = dump.lineSequence().filter {
        "topResumedActivity" in it || "mResumedActivity" in it
    }.toList()
    return sequenceOf("topResumedActivity", "mResumedActivity")
        .mapNotNull { field ->
            records.asSequence().filter { field in it }
                .mapNotNull { foregroundPackagePattern.find(it)?.groupValues?.get(1) }
                .firstOrNull()
        }.firstOrNull()
}

internal fun testApp(context: Context): String =
    listOf(
        "com.google.android.calculator", "com.android.calculator2",
        "com.google.android.deskclock", "com.android.deskclock",
        "com.google.android.contacts", "com.android.contacts", "com.android.chrome",
    ).firstOrNull { context.packageManager.getLaunchIntentForPackage(it) != null }
        ?: error("No supported test app is installed on this device.")

internal fun saveDeviceScreenshot(ui: UiAutomation, context: Context, tag: String, test: String) {
    runCatching {
        val directory = context.getExternalFilesDir("qa") ?: return
        val screenshot = ui.takeScreenshot() ?: return
        try {
            File(directory, "${tag}_${test}.png").outputStream().use {
                screenshot.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
        } finally {
            screenshot.recycle()
        }
    }.onFailure { Log.w(tag, "Could not save a failure screenshot", it) }
}

/** Marks the phone as set up, so the first-run guide stays out of the way. */
internal fun skipGuide(context: Context) {
    val prefs = context.getSharedPreferences("AppBlocker", Context.MODE_PRIVATE)
    if (!prefs.contains("setting.launcher")) prefs.edit().putString("setting.launcher", "{}").commit()
}
