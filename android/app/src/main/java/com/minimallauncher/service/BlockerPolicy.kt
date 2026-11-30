package com.minimallauncher.service

/** When the blocker needs to watch the foreground app. Pure, so it is unit tested. */
object BlockerPolicy {
    /**
     * Only while the screen is on: no app can be opened with it off. Not
     * gated on the lock screen, because apps (camera, or any app using
     * showWhenLocked) can run on top of it.
     */
    fun shouldPoll(screenInteractive: Boolean): Boolean = screenInteractive
}
