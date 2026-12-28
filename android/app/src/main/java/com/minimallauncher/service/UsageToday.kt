package com.minimallauncher.service

import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import java.util.Calendar

/** How long each app was in front since midnight. Reads a day of events: never call it on the main thread. */
object UsageToday {
    // Reads from before midnight too, so an app that was opened then and never
    // left still counts from midnight on.
    private const val BEFORE_MIDNIGHT_MS = 3 * 60 * 60_000L

    fun midnight(now: Long): Long = Calendar.getInstance().apply {
        timeInMillis = now
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    fun read(manager: UsageStatsManager, now: Long): Map<String, Long> {
        val midnight = midnight(now)
        val events = manager.queryEvents(midnight - BEFORE_MIDNIGHT_MS, now)
        val event = UsageEvents.Event()
        val steps = mutableListOf<FocusRules.UsageStep>()
        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            val kind = when (event.eventType) {
                UsageEvents.Event.ACTIVITY_RESUMED -> FocusRules.RESUMED
                UsageEvents.Event.ACTIVITY_PAUSED -> FocusRules.PAUSED
                UsageEvents.Event.ACTIVITY_STOPPED -> FocusRules.STOPPED
                UsageEvents.Event.SCREEN_NON_INTERACTIVE,
                UsageEvents.Event.DEVICE_SHUTDOWN -> FocusRules.OFF
                else -> continue
            }
            steps.add(FocusRules.UsageStep(event.timeStamp, kind, event.packageName.orEmpty(), event.className.orEmpty()))
        }
        return FocusRules.timeInFront(steps, midnight, now)
    }
}
