package com.minimallauncher.service

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BlockerPolicyTest {
    @Test
    fun pollsWheneverTheScreenIsOnEvenOnTheLockScreen() {
        assertTrue(BlockerPolicy.shouldPoll(screenInteractive = true))
        assertFalse(BlockerPolicy.shouldPoll(screenInteractive = false))
    }
}
