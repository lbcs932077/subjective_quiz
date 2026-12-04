package com.yiqiu.subjectivequiz.ui

import org.junit.Assert.*
import org.junit.Test

class MathMarkdownTest {
    @Test fun displayMathKeepsQuotePrefixesAndRealGreaterThanOperators() {
        val source = "> 前文\n> \\[\n> (A \\times C) - (B \\times D) > 0\n> \\]\n> 后文"
        assertEquals("> 前文\n> $$\n> (A \\times C) - (B \\times D) > 0\n> $$\n> 后文", MathMarkdown.normalize(source))
        // The second > is formula content; only the enclosing quote prefix is stripped.
        assertEquals("> $$\n> > x\n> $$", MathMarkdown.normalize("> \\[\n> > x\n> \\]"))
    }

    @Test fun inlineDisplayMathGeneratedLinesKeepNestedQuoteAndTrailingText() {
        assertEquals("> > 前文 \n> > $$\n> > x > y\n> > $$\n> > 后文",
            MathMarkdown.normalize("> > 前文 \\[x > y\\]后文"))
        val withCode = MathMarkdown.normalize("> `\\[literal\\]` 与 \\[x\\]后文")
        assertTrue(withCode.contains("`\\[literal\\]`"))
        assertTrue(withCode.contains("\n> $$\n> x\n> $$\n> 后文"))
    }

    @Test fun displayMathKeepsListContinuationAndQuoteInsideList() {
        assertEquals("- 元素\n\n  $$\n  x > y\n  $$\n  后文",
            MathMarkdown.normalize("- 元素\n\n  \\[\n  x > y\n  \\]\n  后文"))
        assertEquals("1. > $$\n   > x > y\n   > $$\n   > 后文",
            MathMarkdown.normalize("1. > \\[x > y\\]\n   > 后文"))
    }

    @Test fun quoteFencedCodeAndExistingQuotedDollarsRemainLiteral() {
        val code = "> ```latex\n> \\[x > y\\]\n> \$x\$\n> ```"
        assertEquals(code, MathMarkdown.normalize(code))
        val display = "> $$\n> x > y\n> $$"
        assertEquals(display, MathMarkdown.normalize(display))
    }

    @Test fun quotedFencesProtectCodeAndCannotSwallowFollowingParagraphs() {
        val code = "> ```text\n> \$price\$\n> ````"
        assertEquals("$code\n\n\$\$x\$\$", MathMarkdown.normalize("$code\n\n\$x\$"))
        assertEquals("`未闭合\n\n\$\$x\$\$\n\n`后文", MathMarkdown.normalize("`未闭合\n\n\$x\$\n\n`后文"))
    }

    @Test fun listContinuationKeepsMathInsteadOfTreatingItAsIndentedCode() {
        assertEquals("- 元素\n\n    \$\$A\$\$", MathMarkdown.normalize("- 元素\n\n    \$A\$"))
    }
    @Test fun codeFencesAllowLongerClosingDelimiterAndMathAfterwards() {
        assertEquals("```text\n\$x\$\n````\n\$\$y\$\$", MathMarkdown.normalize("```text\n\$x\$\n````\n\$y\$"))
    }

    @Test fun inlineCodeDelimitersMustMatchExactly() {
        assertEquals("`literal `` \$x\$ ` 与 \$\$y\$\$", MathMarkdown.normalize("`literal `` \$x\$ ` 与 \$y\$"))
        assertEquals("``literal ` \$x\$`` 与 \$\$y\$\$", MathMarkdown.normalize("``literal ` \$x\$`` 与 \$y\$"))
        assertEquals("`未闭合 \$\$x\$\$", MathMarkdown.normalize("`未闭合 \$x\$"))
    }

    @Test fun indentedCodeAndEscapedDelimitersAreNotFormulas() {
        assertEquals("    \$price\$ \\(literal\\)\n\n\$\$x\$\$", MathMarkdown.normalize("    \$price\$ \\(literal\\)\n\n\$x\$"))
        val escaped = "\\\\(literal\\\\)"
        assertEquals(escaped, MathMarkdown.normalize(escaped))
    }

    @Test fun imageValidationRecognizesReferencesButIgnoresCodeAndEscapes() {
        assertTrue(MathMarkdown.containsForbiddenImage("![题面][scan]\n\n[scan]: photo.jpg"))
        assertFalse(MathMarkdown.containsForbiddenImage("`![示例](photo.jpg)`"))
        assertFalse(MathMarkdown.containsForbiddenImage("\\![示例](photo.jpg)"))
    }

    @Test fun normalizesSupportedMathAndSkipsCode() {
        val input="行内 \$x+1\$ 与 \\(y\\)\n\n`price = \$5`\n```kotlin\nval x = \"\$raw\"\n```\n\\[z^2\\]"
        val out=MathMarkdown.normalize(input)
        assertTrue(out.contains("\$\$x+1\$\$"));assertTrue(out.contains("\$\$y\$\$"));assertTrue(out.contains("`price = \$5`"));assertTrue(out.contains("\$raw"));assertTrue(out.contains("z^2"))
    }
    @Test fun detectsMarkdownImageSyntax() { assertTrue(MathMarkdown.containsForbiddenImage("![x](https://x/y.png)"));assertFalse(MathMarkdown.containsForbiddenImage("[link](https://x)")) }
    @Test fun preservesTildeFencesMultipleBackticksAndUnclosedFences() {
        listOf("~~~text\n\$x\$\n~~~", "``code ` \$x\$``", "```kotlin\n\$x\$").forEach {
            assertEquals(it, MathMarkdown.normalize(it))
        }
    }
    @Test fun normalizesMathAfterFencedCode() {
        assertEquals("~~~\n\$x\$\n~~~\n\$\$y\$\$", MathMarkdown.normalize("~~~\n\$x\$\n~~~\n\$y\$"))
    }

    @Test fun keepsAdjacentInlineFormulasSeparate() {
        assertEquals(
            "四、个数规律：\$\$2^n\$\$ \$\$A\$\$有几个元素，子集就有\$\$2^{\\text{元素个数}}\$\$个。",
            MathMarkdown.normalize("四、个数规律：\$2^n\$\$A\$有几个元素，子集就有\$2^{\\text{元素个数}}\$个。")
        )
        assertEquals(
            "则\$\$A\\cup B=(\\quad)\$\$ \$\$A\\cap B=(\\quad)\$\$，\$\$P(A)=(\\quad)\$\$。",
            MathMarkdown.normalize("则\$A\\cup B=(\\quad)\$\$A\\cap B=(\\quad)\$，\$P(A)=(\\quad)\$。")
        )
    }

    @Test fun preservesExistingDoubleDollarAndEscapedCurrency() {
        assertEquals("\$\$x^2\$\$ 与 \\$5，还有 \$\$y\$\$", MathMarkdown.normalize("\$\$x^2\$\$ 与 \\$5，还有 \$y\$"))
    }
    @Test fun unmatchedDisplayDollarsAreLiteralAndCannotOpenAnUnboundedBlock() {
        assertEquals("\\$\\$\n没闭合\n\n后续段落", MathMarkdown.normalize("$$\n没闭合\n\n后续段落"))
    }
}
