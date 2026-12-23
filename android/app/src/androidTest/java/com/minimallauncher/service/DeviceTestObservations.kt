package com.minimallauncher.service

import android.app.Instrumentation
import android.app.UiAutomation
import android.content.Context
import android.graphics.Bitmap
import android.os.SystemClock
import android.util.Log
import android.view.InputDevice
import android.view.MotionEvent
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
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

/** The blocker's window (titled with the bare package name) in a window dump, or null. */
internal fun overlayWindow(dump: String, pkg: String): String? =
    dump.split(Regex("""\n\s*Window #\d+ """))
        .firstOrNull { it.lineSequence().first().trimEnd().endsWith(" $pkg}:") }

internal fun testApp(context: Context, except: Set<String> = emptySet()): String =
    listOf(
        "com.google.android.calculator", "com.android.calculator2",
        "com.google.android.deskclock", "com.android.deskclock",
        "com.google.android.contacts", "com.android.contacts", "com.android.chrome",
    ).firstOrNull { it !in except && context.packageManager.getLaunchIntentForPackage(it) != null }
        ?: error("No supported test app is installed on this device.")

internal fun saveDeviceScreenshot(ui: UiAutomation, context: Context, tag: String, test: String) {
    runCatching {
        val directory = context.getExternalFilesDir("qa") ?: return
        val screenshot = ui.takeScreenshot() ?: return
        try {
            File(directory, "${tag}_${test}.jpg").outputStream().use {
                screenshot.compress(Bitmap.CompressFormat.JPEG, 85, it)
            }
        } finally {
            screenshot.recycle()
        }
    }.onFailure { Log.w(tag, "Could not save a failure screenshot", it) }
}

/** One step of a finger: a MotionEvent action, where, and how long after the first step. */
internal class Touch(val action: Int, val x: Float, val y: Float, val atMs: Long)

/**
 * Gives touches straight to the app's window, with exact times. Android's
 * injectInputEvent waits up to 5 seconds, before a finger goes down and after it
 * lifts, for every window animation on the phone to end. A double tap then
 * arrives as two single taps, whatever its "sync" argument says.
 */
internal fun touchApp(instrumentation: Instrumentation, vararg touches: Touch) {
    val start = SystemClock.uptimeMillis()
    var down = start
    for (touch in touches) {
        val at = start + touch.atMs
        if (touch.action == MotionEvent.ACTION_DOWN) down = at
        SystemClock.sleep(maxOf(0, at - SystemClock.uptimeMillis()))
        val event = MotionEvent.obtain(down, at, touch.action, touch.x, touch.y, 0)
        event.source = InputDevice.SOURCE_TOUCHSCREEN
        instrumentation.runOnMainSync {
            ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED).single()
                .dispatchTouchEvent(event)
        }
        event.recycle()
    }
}

/** Marks the phone as set up, so the first-run guide stays out of the way. */
internal fun skipGuide(context: Context) {
    val prefs = context.getSharedPreferences("AppBlocker", Context.MODE_PRIVATE)
    if (!prefs.contains("setting.launcher")) prefs.edit().putString("setting.launcher", "{}").commit()
}
