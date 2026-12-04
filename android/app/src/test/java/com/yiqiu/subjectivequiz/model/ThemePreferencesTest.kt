package com.yiqiu.subjectivequiz.model

import org.junit.Assert.*
import org.junit.Test

class ThemePreferencesTest {
    @Test fun defaultAndHexRoundTrip() {
        assertEquals("#6750A4", ThemePreferences().seedHex)
        assertEquals(ThemePreferences(), ThemePreferences.fromHex(" #6750a4 "))
        assertEquals("#00FFFF", ThemePreferences.fromHex("00ffff").seedHex)
    }
    @Test fun invalidAndAbsentUseDefault() {
        listOf(null, "", "#fff", "#00112233", "1234567", "#GG0011", "invalid").forEach {
            assertNull(parseThemeSeed(it)); assertEquals(ThemePreferences(), ThemePreferences.fromHex(it))
        }
    }
    @Test fun presetsAndExtremesRemainOpaque() {
        (THEME_PRESETS.map { it.seedColor } + listOf(0xFF000000.toInt(), 0xFFFFFFFF.toInt())).forEach {
            assertEquals(255, it ushr 24)
            assertEquals(it, ThemePreferences.fromHex(ThemePreferences(it).seedHex).seedColor)
        }
        assertEquals(6, THEME_PRESETS.map { it.seedColor }.distinct().size)
    }
}
