package com.minimallauncher.service

/** When the blocker needs to watch the foreground app. Pure, so it is unit tested. */
object BlockerPolicy {
    /** Only while the screen is on and unlocked: no app can be opened otherwise. */
    fun shouldPoll(screenInteractive: Boolean, keyguardLocked: Boolean): Boolean =
        screenInteractive && !keyguardLocked
}
