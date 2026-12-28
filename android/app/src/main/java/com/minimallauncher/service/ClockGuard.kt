package com.minimallauncher.service

import android.content.Context
import android.os.SystemClock
import android.provider.Settings
import com.minimallauncher.MainApplication
import com.minimallauncher.security.PinSecurity

/**
 * Focus timers, timed blocks, picked strict modes and PIN waits are saved with the phone's clock, so
 * they survive a restart. When that clock is changed this moves them along, so
 * setting it forward ends none of them early and setting it back revives none.
 */
object ClockGuard {
    private const val KEY = "clockBase"

    /** Changes on every reboot; null where unavailable. */
    fun bootCount(context: Context): Int? =
        Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, -1).takeIf { it >= 0 }

    @Synchronized
    fun check(context: Context) {
        val prefs = context.getSharedPreferences(LauncherConfig.PREFS_NAME, Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        // When this boot began, by the phone's clock. Only a clock change moves it.
        val base = now - SystemClock.elapsedRealtime()
        val boot = bootCount(context) ?: -1
        val saved = prefs.getString(KEY, null)?.split('|')?.mapNotNull { it.toLongOrNull() }
        if (saved?.size != 2 || saved[0] != boot.toLong()) {
            prefs.edit().putString(KEY, "$boot|$base").apply()
            return
        }
        val moved = base - saved[1]
        if (!FocusRules.clockMoved(moved, 0)) return
        val edit = prefs.edit().putString(KEY, "$boot|$base")
        val focus = LauncherConfig.focusUntil(prefs)
        if (focus != 0L) {
            val until = FocusRules.moveDeadline(focus, moved, now)
            edit.putLong(LauncherConfig.FOCUS_UNTIL_KEY, until)
            if (until > now) FocusTimerEnd.schedule(context, until)
        }
        val temp = FocusRules.decodeTemp(prefs.getStringSet(LauncherConfig.TEMP_BLOCKS_KEY, null))
            .mapValues { FocusRules.moveDeadline(it.value, moved, now) }
        edit.putStringSet(LauncherConfig.TEMP_BLOCKS_KEY, FocusRules.encodeTemp(FocusRules.activeTemp(temp, now)))
        for (key in listOf(PinSecurity.LOCK_KEY, PinSecurity.RESET_KEY)) {
            val lock = PinSecurity.decodeLock(prefs.getString(key, null)) ?: continue
            // Started "later" than the old clock said: the old clock was the wrong one.
            if (lock.wallStart > now - moved) continue
            edit.putString(key, PinSecurity.encodeLock(lock.copy(wallStart = lock.wallStart + moved)))
        }
        // Other picked modes end when the schedule says, whatever the clock did.
        val config = LauncherConfig.read(prefs)
        val strictPick = config.pickedMode in config.strictModes && config.pickedUntil > now - moved
        if (strictPick) LauncherConfig.movePick(prefs, edit, FocusRules.moveDeadline(config.pickedUntil, moved, now))
        edit.apply()
        if (strictPick) (context.applicationContext as? MainApplication)?.reload("clock changed")
    }
}
