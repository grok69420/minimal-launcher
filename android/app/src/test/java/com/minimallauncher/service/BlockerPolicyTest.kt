package com.minimallauncher.service

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BlockerPolicyTest {
    @Test
    fun pollsOnlyWhenScreenIsOnAndUnlocked() {
        assertTrue(BlockerPolicy.shouldPoll(screenInteractive = true, keyguardLocked = false))
        assertFalse(BlockerPolicy.shouldPoll(screenInteractive = true, keyguardLocked = true))
        assertFalse(BlockerPolicy.shouldPoll(screenInteractive = false, keyguardLocked = false))
        assertFalse(BlockerPolicy.shouldPoll(screenInteractive = false, keyguardLocked = true))
    }
}
