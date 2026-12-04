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
    @Test fun adaptsUnsupportedEnvironmentsAndCommands() {
        assertEquals("\\begin{align}a &= 1\\\\ b &= 2\\end{align}",
            formulaDrawingSource("\\begin{align*}a &= 1\\\\ b &= 2\\end{align*}"))
        assertEquals("x^2 = 1", formulaDrawingSource("\\begin{equation*}x^2 = 1\\end{equation*}"))
        assertEquals("\\begin{cases}1 & x>0\\end{cases}",
            formulaDrawingSource("\\begin{dcases}1 & x>0\\end{dcases}"))
        assertEquals("\\begin{bmatrix}1 & 2\\end{bmatrix}",
            formulaDrawingSource("\\begin{bmatrix*}[r]1 & 2\\end{bmatrix*}"))
        assertEquals("\\boldsymbol{v} := | x| + \\operatorname{lcm}(a,b) \\blacksquare",
            formulaDrawingSource("\\bm{v} \\coloneqq \\lvert x\\rvert + \\lcm(a,b) \\qed"))
        assertEquals("a + b \\quad (\\text{1})",
            formulaDrawingSource("a + b \\label{eq:1}\\notag\\nonumber\\tag{1}"))
        assertEquals("x + \\textcolor{red}{y} + \\textcolor{blue}{z}",
            formulaDrawingSource("\\cancel{x} + \\color{red}{y} + {\\color{blue} z}"))
    }
    @Test fun adaptsUnicodeMathGlyphsWithoutTouchingChineseTextGroups() {
        assertEquals("\\alpha \\le \\beta \\land \\gamma \\in A + \\text{（说明：a=b）}",
            formulaDrawingSource("α≤β∧γ∈A ＋ \\text{（说明：a=b）}"))
    }
}
