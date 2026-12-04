package com.yiqiu.subjectivequiz.ui

import android.content.Context
import android.text.Spanned
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MarkdownDocumentTest {
    @Test fun chineseStrongWithClosingWhitespaceRendersSpansAndFormulasWithoutChangingSource() = runBlocking {
        val source = "这里需要纠正一个误会：**小数点不是阶码为负才出现的，尾数从一开始就是小数。 **尾数字段放在隐含小数点的右边。\n\n**数值 \\(1.5\\) 也是小数。 **后文\n\n`**代码 **`"
        val doc = renderer().document(source, 600)
        val parts = leaves(doc.blocks)
        val body = parts.map { it.text }.filterIsInstance<Spanned>()
        val bold = body.flatMap { text -> text.getSpans(0, text.length, Any::class.java).filter { it.javaClass.simpleName == "StrongEmphasisSpan" } }
        assertEquals(2, bold.size)
        assertTrue(body.any { it.getSpans(0, it.length, FormulaSpan::class.java).isNotEmpty() })
        assertFalse(parts.first().text.contains("**"))
        assertTrue(parts.any { it.text.contains("**代码 **") })
        assertEquals(source, doc.source)
    }
    @Test fun unicodeMicroGlyphMatchesTheNamedMuSymbolPixels() = runBlocking {
        val r=renderer()
        suspend fun bitmap(source:String):android.graphics.Bitmap {
            val doc=r.document("\\[$source\\]",600)
            val block=leaves(doc.blocks).single { it.kind==MarkdownKind.FORMULA }
            val span=(block.text as Spanned).getSpans(0,block.text.length,FormulaSpan::class.java).single()
            val drawable=span.formula
            return android.graphics.Bitmap.createBitmap(drawable.intrinsicWidth,drawable.intrinsicHeight,android.graphics.Bitmap.Config.ARGB_8888).also {
                drawable.setBounds(0,0,it.width,it.height);drawable.draw(android.graphics.Canvas(it))
            }
        }
        val expected=bitmap("1{\\mu}\\text{s}")
        try {
            for (symbol in listOf("μ","µ")) {
                val actual=bitmap("1\\text{${symbol}s}")
                try { assertTrue("Micro must draw as mu, never as a fallback/euro glyph",expected.sameAs(actual)) }
                finally { actual.recycle() }
            }
        } finally { expected.recycle() }
    }
    @Test fun exactUserMicrosecondsMarkdownPreservesTableAndRendersEveryEquation() = runBlocking {
        val source = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().context.assets.open("microseconds205.md").bufferedReader().use { it.readText() }
        val doc = renderer().document(source,600)
        val table = doc.blocks.single { it.kind == MarkdownKind.TABLE }
        assertEquals(5,table.rows.size)
        val tableSpans = table.rows.flatten().sumOf { (it as? Spanned)?.getSpans(0,it.length,FormulaSpan::class.java)?.size ?: 0 }
        assertEquals(4,tableSpans)
        val parts = leaves(doc.blocks)
        val spans = parts.flatMap { (it.text as? Spanned)?.getSpans(0,it.text.length,FormulaSpan::class.java)?.toList().orEmpty() }
        assertEquals(3,spans.size)
        assertTrue(spans.any { it.source.contains("μs") })
        assertTrue(parts.any { it.text.contains("十亿分之一秒") })
        assertFalse(parts.any { it.text.contains("\\[") || it.text.contains("\\]") })
        assertEquals(source,doc.source)
    }
    @Test fun microsecondUnitsRenderInsideConsecutiveListEquations() = runBlocking {
        val equations = listOf("1\\text{ms}=10^{-3}\\text{s}=0.001\\text{s}",
            "1\\text{μs}=10^{-6}\\text{s}=0.000001\\text{s}",
            "1\\text{µs}=10^{-6}\\text{s}=0.000001\\text{s}",
            "1\\text{ns}=10^{-9}\\text{s}=0.000000001\\text{s}")
        for (indent in listOf("", "  ")) {
            val source = (if (indent.isNotEmpty()) "- **时间举例**：\n\n" else "") +
                equations.joinToString("\n\n") { "$indent\\[\n$indent$it\n$indent\\]" }
            val doc = renderer().document(source, 600)
            val spans = leaves(doc.blocks).flatMap { (it.text as? Spanned)?.getSpans(0,it.text.length,FormulaSpan::class.java)?.toList().orEmpty() }
            assertEquals("Every unit must render; raw output: ${leaves(doc.blocks).map { it.text }}", equations.size, spans.size)
            assertEquals(source, doc.source)
        }
    }
    private fun leaves(blocks: List<MarkdownBlock>): List<MarkdownBlock> = blocks.flatMap {
        if (it.children.isEmpty()) listOf(it) else leaves(it.children)
    }

    @Test fun displayEquationStaysInsideQuoteWithBeforeAndAfterText() = runBlocking {
        val source = "> 前文\n> \\[\n> x > y\n> \\]\n> 后文\n\n引用外"
        val doc = renderer().document(source, 300)
        assertEquals(listOf(MarkdownKind.QUOTE, MarkdownKind.BODY), doc.blocks.map { it.kind })
        val quote = doc.blocks.first()
        assertEquals(listOf(MarkdownKind.BODY, MarkdownKind.FORMULA, MarkdownKind.BODY), quote.children.map { it.kind })
        assertEquals("前文", quote.children.first().text.toString())
        assertEquals("后文", quote.children.last().text.toString())
        val formula = quote.children[1].text as Spanned
        assertEquals("x > y", formula.getSpans(0, formula.length, FormulaSpan::class.java).single().source.trim())
        assertEquals(source, doc.source)
    }

    @Test fun nestedQuoteKeepsWideInlineEquationInItsOwnContainer() = runBlocking {
        val latex = (1..25).joinToString("+") { "x_{$it}" }
        val source = "> 外层\n>\n> > 前文\$$latex\$后文\n>\n> 结尾"
        val doc = renderer().document(source, 300)
        val outer = doc.blocks.single()
        assertEquals(MarkdownKind.QUOTE, outer.kind)
        val inner = outer.children.single { it.kind == MarkdownKind.QUOTE }
        assertEquals(listOf(MarkdownKind.BODY, MarkdownKind.FORMULA, MarkdownKind.BODY), inner.children.map { it.kind })
        assertEquals("前文", inner.children.first().text.toString())
        assertEquals("后文", inner.children.last().text.toString())
        assertTrue(leaves(doc.blocks).any { it.text.contains("结尾") })
        assertEquals(source, doc.source)
    }

    @Test fun extractedListEquationKeepsIndentWithoutRepeatingItemNumber() = runBlocking {
        val latex = (1..25).joinToString("+") { "x_{$it}" }
        val doc = renderer().document("1. 前文\$$latex\$后文\n2. 下一题", 300)
        val list = doc.blocks.single()
        assertEquals(MarkdownKind.LIST, list.kind)
        assertEquals(listOf(MarkdownKind.LIST, MarkdownKind.FORMULA, MarkdownKind.LIST), list.children.map { it.kind })
        assertTrue(list.children[1].margins.sumOf { it.widthPx } > 0)
        val markers = leaves(doc.blocks).sumOf { block ->
            (block.text as? Spanned)?.getSpans(0, block.text.length, io.noties.markwon.core.spans.OrderedListItemSpan::class.java)?.size ?: 0
        }
        assertEquals("Only the two actual list items should draw a number", 2, markers)
        val continuation = list.children.last().text as Spanned
        assertTrue(continuation.getSpans(0, continuation.length, android.text.style.LeadingMarginSpan.Standard::class.java).isNotEmpty())
        assertTrue(continuation.contains("后文"))
        assertTrue(continuation.contains("下一题"))
    }

    @Test fun displayEquationInQuotedListRetainsBothLeadingMargins() = runBlocking {
        val source = "- > 前文\n  > $$\n  > x > y\n  > $$\n  > 后文"
        val doc = renderer().document(source, 300)
        val formula = leaves(doc.blocks).single { it.kind == MarkdownKind.FORMULA }
        assertTrue(formula.margins.any { it.quote })
        assertTrue(formula.margins.any { !it.quote })
        val span = (formula.text as Spanned).getSpans(0, formula.text.length, FormulaSpan::class.java).single()
        assertEquals("x > y", span.source.trim())
        assertTrue(leaves(doc.blocks).any { it.text.contains("后文") })
    }

    @Test fun tableCellsKeepFormulasLinksAndEmphasis() = runBlocking {
        val doc = renderer().document("| 集合 | 说明 |\n| --- | --- |\n| \$A\$ | **幂集**与[链接](https://example.com)及`\$5` |", 300)
        val row = doc.blocks.single().rows.last()
        assertEquals(1, (row[0] as Spanned).getSpans(0, row[0].length, FormulaSpan::class.java).size)
        assertTrue(row[1].contains("幂集"))
        assertTrue(row[1].contains("\$5"))
        assertEquals(1, (row[1] as Spanned).getSpans(0, row[1].length, android.text.style.URLSpan::class.java).size)
        assertTrue((row[1] as Spanned).getSpans(0, row[1].length, io.noties.markwon.core.spans.StrongEmphasisSpan::class.java).isNotEmpty())
    }

    @Test fun indentedCodeDoesNotChangeMathLikeText() = runBlocking {
        val doc = renderer().document("    \$price\$ \\(code\\)\n\n正文 \$x\$", 300)
        assertEquals("\$price\$ \\(code\\)", doc.blocks.first().text.toString())
        assertEquals(MarkdownKind.CODE, doc.blocks.first().kind)
        assertEquals(1, (doc.blocks.last().text as Spanned).getSpans(0, doc.blocks.last().text.length, FormulaSpan::class.java).size)
    }
    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private fun renderer() = MarkdownRenderer(context, MarkdownStyle(32f, 2f, android.graphics.Color.BLACK, android.graphics.Color.MAGENTA, android.graphics.Color.LTGRAY))

    @Test fun parsesMixedBlocksWithoutChangingSourceOrCodeDollars() = runBlocking {
        val source = "# 离散数学\n\n第一行\n第二行\n\n- 元素\n  - 子集\n\n> 引用与 **强调**\n\n\\[2^n\\]\n\n| 集合 | 子集数 |\n| :--- | ---: |\n| A | 4 |\n\n```kotlin\n    val price = \"\$5\"\n```\n\n---\n\n结尾"
        val doc = renderer().document(source, 600)
        assertEquals(source, doc.source)
        assertEquals(listOf(MarkdownKind.HEADING, MarkdownKind.BODY, MarkdownKind.LIST, MarkdownKind.QUOTE, MarkdownKind.FORMULA, MarkdownKind.TABLE, MarkdownKind.CODE, MarkdownKind.DIVIDER, MarkdownKind.BODY), doc.blocks.map { it.kind })
        assertEquals("第一行\n第二行", doc.blocks[1].text.toString())
        assertEquals("    val price = \"\$5\"", doc.blocks.single { it.kind == MarkdownKind.CODE }.text.toString())
        val table = doc.blocks.single { it.kind == MarkdownKind.TABLE }
        assertEquals(listOf("集合", "子集数"), table.rows.first().map { it.toString() })
        assertEquals(listOf("A", "4"), table.rows.last().map { it.toString() })
    }

    @Test fun adjacentFormulasFromUserSourceStaySeparateAndReadable() = runBlocking {
        val source = "四、个数规律：\$2^n\$\$A\$有几个元素，子集就有\$2^{\\text{元素个数}}\$个。\n为什么？把每个元素想成一盏灯。\$n\$次二选一，共\$2\\times2\\times\\cdots\\times2=2^n\$种。"
        val doc = renderer().document(source, 600)
        val spans = doc.blocks.flatMap { block -> (block.text as? Spanned)?.let { it.getSpans(0, it.length, FormulaSpan::class.java).toList() }.orEmpty() }
        assertEquals(5, spans.size)
        assertTrue(doc.blocks.any { it.text.contains("为什么？") })
        assertTrue(spans.all { it.formula.intrinsicHeight > 0 && it.formula.intrinsicWidth > 0 })
    }

    @Test fun oversizedInlineFormulaBecomesScrollableBlockInOriginalOrder() = runBlocking {
        val latex = (1..25).joinToString("+") { "x_{$it}" }
        val source = "前文\$$latex\$后文"
        val doc = renderer().document(source, 300)
        assertEquals(listOf(MarkdownKind.BODY, MarkdownKind.FORMULA, MarkdownKind.BODY), doc.blocks.map { it.kind })
        assertEquals("前文", doc.blocks.first().text.toString())
        assertEquals("后文", doc.blocks.last().text.toString())
        val formula = doc.blocks[1].text as Spanned
        assertTrue(formula.getSpans(0, formula.length, FormulaSpan::class.java).single().formula.intrinsicWidth > 300)
        assertEquals(source, doc.source)
    }

    @Test fun formulaErrorsAndUnclosedDisplayCannotSwallowFollowingParagraph() = runBlocking {
        val renderer = renderer()
        val doc = renderer.document("坏公式：\$\\notARealCommand{\$\n\n后续内容正常。\n\n$$\n没有闭合\n\n末尾标记", 600)
        val output = doc.blocks.joinToString("\n") { it.text.toString() }
        assertTrue("Invalid formula should be literal: $output", output.contains("\\notARealCommand{"))
        assertTrue(output.contains("后续内容正常。"))
        assertTrue(output.contains("末尾标记"))
        assertTrue(doc.blocks.last().kind != MarkdownKind.FORMULA)
    }

    @Test fun cachedDocumentIsReusedForSameTextStyleAndViewport() = runBlocking {
        val renderer = renderer()
        val source = "# 标题\n\n正文 \$x^2\$"
        val first = renderer.document(source, 600)
        assertSame(first, renderer.document(source, 600))
        assertEquals(1, renderer.parseCount)
        renderer.document("新的正文", 600)
        assertEquals(2, renderer.parseCount)
        assertSame(first, renderer.document(source, 600))
    }
    @Test fun allFourDelimitersRenderAndCodeContentsRemainLiteral() = runBlocking {
        val source = "行内 \$x_1\$ 和 \$\$x_2\$\$ 以及 \\(x_3\\)\n\n\\[x_4\\]\n\n```text\n\$price\$ \\(code\\)\n```"
        val doc = renderer().document(source, 600)
        assertEquals(4, doc.blocks.sumOf { (it.text as? Spanned)?.getSpans(0, it.text.length, FormulaSpan::class.java)?.size ?: 0 })
        assertEquals("\$price\$ \\(code\\)", doc.blocks.single { it.kind == MarkdownKind.CODE }.text.toString())
    }

}
