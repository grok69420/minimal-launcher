package com.minimallauncher.ui

import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.pm.LauncherApps
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.os.Process
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Test
import org.junit.runner.RunWith

/** Temporary: times the work the speed fixes move or save. */
@RunWith(AndroidJUnit4::class)
class SpeedProbeTest {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val context = inst.targetContext

    private fun shell(cmd: String) =
        ParcelFileDescriptor.AutoCloseInputStream(inst.uiAutomation.executeShellCommand(cmd)).bufferedReader().use { it.readText() }

    private fun ms(block: () -> Unit): Double {
        val t = SystemClock.elapsedRealtimeNanos()
        block()
        return Math.round((SystemClock.elapsedRealtimeNanos() - t) / 1e4) / 100.0
    }

    private fun report(text: String) = inst.sendStatus(0, Bundle().apply { putString("PROBE", text) })

    @Test
    fun probe() {
        val apps = context.getSystemService(LauncherApps::class.java)
        repeat(3) { i ->
            var n = 0
            val list = ms { n = apps.getActivityList(null, Process.myUserHandle()).size }
            val all = ms { apps.getActivityList(null, Process.myUserHandle()).forEach { it.label.toString() } }
            report("round $i: $n apps, list only $list ms, list and names $all ms")
        }
        shell("appops set ${context.packageName} GET_USAGE_STATS allow")
        repeat(6) {
            shell("am start -W -a android.settings.SETTINGS")
            shell("am start -W -n ${context.packageName}/com.minimallauncher.MainActivity")
        }
        val usage = context.getSystemService(UsageStatsManager::class.java)
        val times = mutableListOf<Double>()
        var events = 0
        repeat(40) {
            inst.runOnMainSync {
                times += ms {
                    events = 0
                    val now = System.currentTimeMillis()
                    val found = usage.queryEvents(now - 60_000, now)
                    val event = UsageEvents.Event()
                    while (found.hasNextEvent()) { found.getNextEvent(event); events++ }
                }
            }
            SystemClock.sleep(100)
        }
        times.sort()
        report("usage query on the main thread, $events events: median ${times[20]} ms, slowest ${times.last()} ms")
    }
}
