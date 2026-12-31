package com.yiqiu.subjectivequiz.image

import com.yiqiu.subjectivequiz.model.DemoireMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreenDemoireMathTest {
    @Test
    fun hannWindowFiftyPercentOverlapSumsExactlyToOne() {
        val n = 256
        val half = n / 2
        val w = DemoireProfiles.hannWindow1D(n)
        assertEquals(n, w.size)
        for (i in 0 until half) {
            val sum = w[i] + w[i + half]
            assertEquals("OLA unity violated at i=$i", 1.0f, sum, 1e-5f)
        }
    }

    @Test
    fun chooseTileSizeScalesWithResolution() {
        assertEquals(128, DemoireProfiles.chooseTileSize(100, 120))
        assertEquals(256, DemoireProfiles.chooseTileSize(960, 1200))
        assertEquals(384, DemoireProfiles.chooseTileSize(2400, 1800))
    }

    @Test
    fun spectralExcessGainPreservesBelowThresholdAndSuppressesRidgesSmoothly() {
        assertEquals(1f, DemoireProfiles.spectralExcessGain(0.3f, threshold = 0.5f, beta = 5f, minGain = 0.12f), 1e-5f)
        val mild = DemoireProfiles.spectralExcessGain(0.75f, threshold = 0.5f, beta = 5f, minGain = 0.12f)
        val strong = DemoireProfiles.spectralExcessGain(1.4f, threshold = 0.5f, beta = 5f, minGain = 0.12f)
        val extreme = DemoireProfiles.spectralExcessGain(4.0f, threshold = 0.5f, beta = 5f, minGain = 0.12f)

        assertTrue("mild=$mild should be in (0.12, 1)", mild > 0.12f && mild < 1f)
        assertTrue("strong=$strong should be < mild=$mild", strong < mild)
        assertEquals(0.12f, extreme, 1e-5f)
    }

    @Test
    fun neutralChromaRetentionSuppressesWeakRainbowHazeAndPreservesVividInk() {
        val haze = DemoireProfiles.neutralChromaRetention(chromaMag = 6f, gateLow = 10f, gateHigh = 22f, pullStrength = 0.8f)
        val mid = DemoireProfiles.neutralChromaRetention(chromaMag = 16f, gateLow = 10f, gateHigh = 22f, pullStrength = 0.8f)
        val vivid = DemoireProfiles.neutralChromaRetention(chromaMag = 30f, gateLow = 10f, gateHigh = 22f, pullStrength = 0.8f)

        assertEquals(0.2f, haze, 1e-4f)
        assertTrue("mid=$mid", mid > haze && mid < 1f)
        assertEquals(1f, vivid, 1e-4f)
    }

    @Test
    fun sauvolaThresholdKeepsLowContrastMoireBackgroundWhiteAndTextBlack() {
        // Moiré-rippled white background: mean=244, std=8 -> threshold must be far below ripples (~225)
        val bgThresh = DemoireProfiles.sauvolaThreshold(localMean = 244f, localStd = 8f, k = 0.28f, cFloor = 18f)
        assertTrue("bgThresh=$bgThresh should stay well below 215", bgThresh < 200f)

        // High-contrast ink neighborhood: mean=185, std=68 -> dark stroke (40) is far below threshold
        val textThresh = DemoireProfiles.sauvolaThreshold(localMean = 185f, localStd = 68f, k = 0.28f, cFloor = 18f)
        assertTrue("textThresh=$textThresh should exceed dark ink 40", textThresh > 130f && textThresh <= 167f)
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
