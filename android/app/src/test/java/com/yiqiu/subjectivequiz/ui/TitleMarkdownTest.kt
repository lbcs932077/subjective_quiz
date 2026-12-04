package com.yiqiu.subjectivequiz.ui

import org.junit.Assert.*
import org.junit.Test

class TitleMarkdownTest {
    @Test fun screenshotLegacyFormulaRetainsChineseAndAuthoredSource() {
        val source = "(x,y)\\notin B\\times D 翻译"
        val prepared = TitleMarkdown.prepare(source)
        assertEquals("\\((x,y)\\notin B\\times D\\) 翻译", prepared.markdown)
        assertEquals(listOf("(x,y)\\notin B\\times D"), prepared.inferred)
        assertEquals(source, prepared.source)
    }

    @Test fun markdownEmphasisAndEnglishProseRemainOutsideTheFormula() {
        val source = "# **Proof (x,y)\\notin B\\times D translation** 与 _x\\in A_"
        assertEquals("# **Proof \\((x,y)\\notin B\\times D\\) translation** 与 _\\(x\\in A\\)_",
            TitleMarkdown.prepare(source).markdown)
    }

    @Test fun existingDelimitedMathAndCodeAreNeverWrappedAgain() {
        val source = "\$x\\in A\$、\$\$y\\notin B\$\$、\\(z\\times D\\)、\\[a\\in C\\] `x\\notin A`"
        assertEquals(source, TitleMarkdown.prepare(source).markdown)
        assertTrue(TitleMarkdown.prepare(source).inferred.isEmpty())
        val fence = "```latex\nx\\notin A\n```"
        assertEquals(fence, TitleMarkdown.prepare(fence).markdown)
        val tildeFence = "~~~latex\nx\\notin A\n~~~~\n后文 x\\in B"
        assertEquals("~~~latex\nx\\notin A\n~~~~\n后文 \\(x\\in B\\)", TitleMarkdown.prepare(tildeFence).markdown)
    }

    @Test fun locationsUnknownCommandsAndUnbalancedExpressionsStayLiteral() {
        listOf("C:\\times\\notin.txt", "\\\\server\\in\\notes", "https://example.test/\\notin",
            "x\\unknown A", "x\\notin\\unknown A", "(x,y\\notin A", "\\frac{x}{y", "\\frac{x} 翻译", "\\text{未闭合").forEach { source ->
            assertEquals(source, TitleMarkdown.prepare(source).markdown)
        }
    }

    @Test fun nestedArgumentsAndChineseTextInsideTexAreRetained() {
        val source = "知识 \\frac{x_{1}}{\\sqrt{y}}\\notin A 与 \\text{中文{说明}}\\in B 翻译"
        assertEquals("知识 \\(\\frac{x_{1}}{\\sqrt{y}}\\notin A\\) 与 \\(\\text{中文{说明}}\\in B\\) 翻译",
            TitleMarkdown.prepare(source).markdown)
        assertEquals("\\(x_{ij}\\notin A\\) 翻译", TitleMarkdown.prepare("x_{ij}\\notin A 翻译").markdown)
    }

    @Test fun linkLabelsRenderMathWithoutChangingDestinationOrPlainAlgebra() {
        val source = "[x\\notin A](https://example.test/\\times)；x^2、A-B、价格 \$5"
        assertEquals("[\\(x\\notin A\\)](https://example.test/\\times)；x^2、A-B、价格 \$5",
            TitleMarkdown.prepare(source).markdown)
    }
}
