package com.yiqiu.subjectivequiz.image

import com.yiqiu.subjectivequiz.model.DemoireMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreenDemoireMathTest {
    @Test
    fun gaussianNotchGainAttenuatesCenterAndRecoversSmoothly() {
        val center = DemoireProfiles.gaussianNotchGain(distSq = 0.0, sigma = 10.0, depth = 0.9f)
        val oneSigma = DemoireProfiles.gaussianNotchGain(distSq = 100.0, sigma = 10.0, depth = 0.9f)
        val far = DemoireProfiles.gaussianNotchGain(distSq = 1600.0, sigma = 10.0, depth = 0.9f)

        assertEquals(0.1f, center, 1e-4f)
        assertTrue("oneSigma=$oneSigma", oneSigma > center && oneSigma < far)
        assertTrue("far=$far", far > 0.999f)
    }

    @Test
    fun neutralChromaRetentionSuppressesWeakRainbowHazeAndPreservesVividInk() {
        val haze = DemoireProfiles.neutralChromaRetention(chromaMag = 6f, gateLow = 10f, gateHigh = 24f, pullStrength = 0.6f)
        val mid = DemoireProfiles.neutralChromaRetention(chromaMag = 17f, gateLow = 10f, gateHigh = 24f, pullStrength = 0.6f)
        val vivid = DemoireProfiles.neutralChromaRetention(chromaMag = 32f, gateLow = 10f, gateHigh = 24f, pullStrength = 0.6f)

        assertEquals(0.4f, haze, 1e-4f)
        assertTrue("mid=$mid", mid > haze && mid < 1f)
        assertEquals(1f, vivid, 1e-4f)
    }

    @Test
    fun selectIsolatedPeaksAppliesNmsAndRespectsMaxPeaks() {
        val candidates = listOf(
            SpectralPeak(50, 50, 3.0f),
            SpectralPeak(53, 52, 5.0f), // strongest in cluster 1
            SpectralPeak(54, 49, 4.0f),
            SpectralPeak(120, 40, 4.5f),
            SpectralPeak(200, 60, 2.2f)
        )
        val selected = DemoireProfiles.selectIsolatedPeaks(candidates, maxPeaks = 2, nmsRadius = 10)
        assertEquals(2, selected.size)
        assertEquals(SpectralPeak(53, 52, 5.0f), selected[0])
        assertEquals(SpectralPeak(120, 40, 4.5f), selected[1])
    }

    @Test
    fun demoireModeDefaultsSafelyForLegacyRecipes() {
        assertNull(DemoireProfiles.forMode(DemoireMode.OFF))
        assertEquals(DemoireMode.OFF, DemoireMode.fromNameOrDefault(null))
        assertEquals(DemoireMode.OFF, DemoireMode.fromNameOrDefault(""))
        assertEquals(DemoireMode.OFF, DemoireMode.fromNameOrDefault("UNKNOWN"))
        assertEquals(DemoireMode.STANDARD, DemoireMode.fromNameOrDefault("STANDARD"))
        assertEquals(DemoireMode.STRONG, DemoireMode.fromNameOrDefault("STRONG"))
    }
}
