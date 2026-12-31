package com.yiqiu.subjectivequiz.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BottomNavCollapseControllerTest {
    @Test
    fun downwardScrollCollapsesAfterThresholdAndUpwardScrollReleases() {
        val controller = BottomNavCollapseController()
        assertFalse(controller.collapsed)

        // Small downward scroll below 26px hysteresis does not flicker
        assertFalse(controller.onVerticalScroll(consumedY = -12f, collapseThresholdPx = 26f, releaseThresholdPx = 18f))
        assertFalse(controller.collapsed)

        // Continued downward scroll crosses threshold and collapses
        assertTrue(controller.onVerticalScroll(consumedY = -16f, collapseThresholdPx = 26f, releaseThresholdPx = 18f))
        assertTrue(controller.collapsed)

        // Brief upward jitter below 18px does not prematurely release
        assertFalse(controller.onVerticalScroll(consumedY = 8f, collapseThresholdPx = 26f, releaseThresholdPx = 18f))
        assertTrue(controller.collapsed)

        // Direction reversal resets upward accumulator cleanly
        assertFalse(controller.onVerticalScroll(consumedY = -5f, collapseThresholdPx = 26f, releaseThresholdPx = 18f))
        assertFalse(controller.onVerticalScroll(consumedY = 12f, collapseThresholdPx = 26f, releaseThresholdPx = 18f))
        assertTrue(controller.collapsed)

        // Upward scroll crossing threshold releases the bar
        assertTrue(controller.onVerticalScroll(consumedY = 10f, collapseThresholdPx = 26f, releaseThresholdPx = 18f))
        assertFalse(controller.collapsed)
    }

    @Test
    fun directCollapseAndReleaseAreIdempotent() {
        val controller = BottomNavCollapseController()
        assertTrue(controller.collapse())
        assertTrue(controller.collapsed)
        assertFalse(controller.collapse())

        assertTrue(controller.release())
        assertFalse(controller.collapsed)
        assertFalse(controller.release())
    }
}
