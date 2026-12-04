package com.yiqiu.subjectivequiz.ui

import org.junit.Assert.*
import org.junit.Test

class EffectsPolicyTest {
    @Test fun nativeGlassRequiresAndroid13AndNormalMemory() {
        assertFalse(EffectsPolicy(32, false, true).nativeGlass)
        assertFalse(EffectsPolicy(34, true, true).nativeGlass)
        assertTrue(EffectsPolicy(33, false, true).nativeGlass)
    }
    @Test fun disabledAnimationsAndLowMemorySwitchImmediately() {
        assertEquals(0, EffectsPolicy(34, false, false).duration(260))
        assertEquals(0, EffectsPolicy(34, true, true).duration(200))
        assertEquals(120, EffectsPolicy(34, false, true).duration(120))
    }
}
