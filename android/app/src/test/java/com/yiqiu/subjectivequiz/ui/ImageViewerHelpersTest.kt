package com.yiqiu.subjectivequiz.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class ImageViewerHelpersTest {
    @Test
    fun normalizeViewerRotationWrapsIntoQuarterTurns() {
        assertEquals(0, normalizeViewerRotation(0))
        assertEquals(90, normalizeViewerRotation(90))
        assertEquals(0, normalizeViewerRotation(360))
        assertEquals(270, normalizeViewerRotation(-90))
        assertEquals(180, normalizeViewerRotation(540))
    }

    @Test
    fun formatViewerZoomLabelFormatsSingleDecimal() {
        assertEquals("1.0×", formatViewerZoomLabel(1f))
        assertEquals("2.5×", formatViewerZoomLabel(2.49f))
        assertEquals("0.1×", formatViewerZoomLabel(0f))
    }

    @Test
    fun formatViewerImageMetaCombinesDimensionsSizeAndFilter() {
        assertEquals(
            "1920 × 2560 · 1.50 MB · 清晰文档",
            formatViewerImageMeta(1920, 2560, 1572864L, "清晰文档")
        )
        assertEquals(
            "800 × 600 · 48 KB",
            formatViewerImageMeta(800, 600, 49152L, null)
        )
        assertEquals(
            "原始照片",
            formatViewerImageMeta(0, 0, 0L, "原始照片")
        )
    }
}
