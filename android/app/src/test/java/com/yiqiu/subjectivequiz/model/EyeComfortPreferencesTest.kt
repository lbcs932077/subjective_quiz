package com.yiqiu.subjectivequiz.model

import org.junit.Assert.*
import org.junit.Test

class EyeComfortPreferencesTest {
    @Test fun disabledIsIdentityEvenWithSavedStrongSettings() {
        assertArrayEquals(floatArrayOf(1f, 1f, 1f), EyeComfortPreferences(false, 100, 30).channelGains(), 0f)
        val matrix = EyeComfortPreferences().colorMatrix()
        assertEquals(20, matrix.size)
        assertEquals(1f, matrix[18], 0f)
        listOf(0, 6, 12).forEach { assertEquals(1f, matrix[it], 0f) }
        matrix.indices.filter { it !in listOf(0, 6, 12, 18) }.forEach { assertEquals(0f, matrix[it], 0f) }
    }
    @Test fun allSettingsAttenuateChannelsAndPreserveAlphaAndBlack() {
        (0..100 step 5).forEach { warmth -> (0..30 step 5).forEach { dimming ->
            val gains = EyeComfortPreferences(true, warmth, dimming).channelGains()
            assertTrue(gains.all { it in .19f..1f })
            assertTrue(gains[2] <= gains[1] && gains[1] <= gains[0])
            val matrix = EyeComfortPreferences(true, warmth, dimming).colorMatrix()
            listOf(4, 9, 14, 19).forEach { assertEquals(0f, matrix[it], 0f) }
            assertEquals(1f, matrix[18], 0f)
        } }
    }
    @Test fun strongerWarmthMonotonicallyReducesBlueAndDimmingReducesEveryChannel() {
        var previous = 1f
        (0..100).forEach {
            val blue = EyeComfortPreferences(true, it, 0).channelGains()[2]
            assertTrue(blue <= previous); previous = blue
        }
        assertEquals(.576f, EyeComfortPreferences(true).channelGains()[2], .0001f)
        val bright = EyeComfortPreferences(true, 50, 0).channelGains()
        val dim = EyeComfortPreferences(true, 50, 30).channelGains()
        bright.indices.forEach { assertEquals(bright[it] * .7f, dim[it], .0001f) }
    }
    @Test fun invalidSettingsAreRejected() {
        listOf({ EyeComfortPreferences(warmth = -1) }, { EyeComfortPreferences(warmth = 101) },
            { EyeComfortPreferences(dimming = -1) }, { EyeComfortPreferences(dimming = 31) }).forEach { factory ->
            try { factory(); fail("Invalid settings accepted") } catch (_: IllegalArgumentException) { }
        }
    }
}
