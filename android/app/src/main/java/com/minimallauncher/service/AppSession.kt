package com.minimallauncher.service

/**
 * Time spent in the app in front, for its time reminder. Takes times from a
 * clock the user can't change, and leaves out time with the screen off.
 */
class AppSession {
    private var start: Long? = null
    private var offSince: Long? = null

    var limitMs = 0L
        private set

    fun reset() {
        start = null
        offSince = null
        limitMs = 0L
    }

    /** Starts the time the first time it is asked, with [limitMs] to go. */
    fun elapsed(now: Long, limitMs: Long): Long {
        val from = start ?: now.also {
            start = it
            this.limitMs = limitMs
        }
        return now - from
    }

    /** Gives [extraMs] more from now on, however long the reminder was left open. */
    fun extend(now: Long, extraMs: Long) {
        start?.let { limitMs = now - it + extraMs }
    }

    fun screenOff(now: Long) {
        if (offSince == null) offSince = now
    }

    fun screenOn(now: Long) {
        val since = offSince ?: return
        start = start?.plus(now - since)
        offSince = null
    }
}
