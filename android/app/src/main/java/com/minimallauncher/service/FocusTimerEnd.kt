package com.minimallauncher.service

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat

/**
 * Tells the user that a focus session is over. The blocker only looks while the
 * screen is on, and a phone is often face down during a session, so an alarm
 * wakes the phone for it.
 */
object FocusTimerEnd {
    private const val CHANNEL_ID = "launcher_focus_done"
    private const val NOTIFICATION_ID = 2

    private fun alarm(context: Context): PendingIntent = PendingIntent.getBroadcast(
        context,
        0,
        Intent(context, FocusTimerEndReceiver::class.java),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    // Exact alarms need no permission once the user lets the app ignore battery
    // optimization, which setup asks for. Without that Android may be some minutes late.
    @SuppressLint("ScheduleExactAlarm", "MissingPermission")
    fun schedule(context: Context, until: Long) {
        val alarms = context.getSystemService(AlarmManager::class.java) ?: return
        val exact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarms.canScheduleExactAlarms()
        try {
            if (exact) {
                alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, until, alarm(context))
                return
            }
        } catch (_: SecurityException) {
            // Taken away meanwhile.
        }
        alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, until, alarm(context))
    }

    fun cancel(context: Context) {
        context.getSystemService(AlarmManager::class.java)?.cancel(alarm(context))
    }

    fun createChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val channel = NotificationChannel(CHANNEL_ID, "Focus timer", NotificationManager.IMPORTANCE_DEFAULT).apply {
            description = "Tells you when a focus session ends"
        }
        context.getSystemService(NotificationManager::class.java)?.createNotificationChannel(channel)
    }

    /** Shows the message once, if the timer has ended and it wasn't shown yet. */
    fun notifyIfDone(context: Context, now: Long) {
        val prefs = context.getSharedPreferences(LauncherConfig.PREFS_NAME, Context.MODE_PRIVATE)
        val until = LauncherConfig.focusUntil(prefs)
        if (until == 0L || until > now || prefs.getBoolean(LauncherConfig.FOCUS_NOTIFIED_KEY, true)) return
        prefs.edit().putBoolean(LauncherConfig.FOCUS_NOTIFIED_KEY, true).apply()
        createChannel(context)
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setContentTitle("Focus session done")
            .setContentText("Nice work. Take a short break.")
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()
        try {
            context.getSystemService(NotificationManager::class.java)?.notify(NOTIFICATION_ID, notification)
        } catch (e: SecurityException) {
            // notifications not allowed
        }
    }
}

class FocusTimerEndReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        // Setting the clock forward can set off the alarm early.
        ClockGuard.check(context)
        FocusTimerEnd.notifyIfDone(context, System.currentTimeMillis())
    }
}
