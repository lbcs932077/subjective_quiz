package com.yiqiu.subjectivequiz.ui

import org.junit.Assert.*
import org.junit.Test

class FormulaGlyphsTest {
    @Test fun microsecondTextUsesNamedGreekSymbolOutsideRomanUnitText() {
        assertEquals("1{\\mu}\\text{s}=10^{-6}\\text{s}",formulaDrawingSource("1\\text{μs}=10^{-6}\\text{s}"))
        assertEquals("1{\\mu}\\text{s}",formulaDrawingSource("1\\text{µs}"))
    }
    @Test fun preservesTextOnBothSidesAndHandlesDirectMathGlyphs() {
        assertEquals("\\mathrm{a}{\\mu}\\mathrm{s}",formulaDrawingSource("\\mathrm{aμs}"))
        assertEquals("{\\mu}+{\\mu}",formulaDrawingSource("μ+µ"))
    }
    @Test fun ordinaryCommandsAndUnitsAreUnchanged() {
        val source="\\mu+\\text{ms}+\\frac{x}{y}+\\text{秒}"
        assertEquals(source,formulaDrawingSource(source))
    }
}
