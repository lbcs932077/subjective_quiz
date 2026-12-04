package com.yiqiu.subjectivequiz.ui

import org.commonmark.node.*
import org.commonmark.parser.Parser
import org.junit.Assert.*
import org.junit.Test

class StrongMarkdownTest {
    private fun nodes(source: String): List<Node> {
        val prepared = StrongMarkdown.prepare(source)
        val root = Parser.builder().build().parse(prepared.source)
        prepared.applyTo(root)
        fun all(node: Node): List<Node> {
            val items = mutableListOf<Node>(node)
            var child = node.firstChild
            while (child != null) { items += all(child); child = child.next }
            return items
        }
        return all(root)
    }
    @Test fun screenshotTextWithClosingWhitespaceRendersChineseStrongAndKeepsTheRest() {
        val text = "这里需要纠正一个误会：**小数点不是阶码为负才出现的，尾数从一开始就是小数。 **尾数字段放在隐含小数点的右边。"
        val nodes = nodes(text)
        assertEquals(1, nodes.filterIsInstance<StrongEmphasis>().size)
        assertEquals(text.replace("**", ""), nodes.filterIsInstance<Text>().joinToString("") { it.literal })
    }
    @Test fun codeEscapesUnmatchedMarkersAndSeparateParagraphsKeepTheirMeaning() {
        for (text in listOf("`**代码 **`", "```\n**代码 **\n```", "\\**原文 **", "**未闭合", "**跨段\n\n内容**"))
            assertTrue(text, nodes(text).none { it is StrongEmphasis })
    }
    @Test fun strongWrapsInlineCodeLinksAndChinesePunctuationAndKeepsItalic() {
        val nodes = nodes("**知识：`code` 与 [链接](https://example.com)，*斜体*。 **后续")
        assertEquals(1, nodes.filterIsInstance<StrongEmphasis>().size)
        assertEquals(1, nodes.filterIsInstance<Code>().size)
        assertEquals(1, nodes.filterIsInstance<Link>().size)
        assertEquals(1, nodes.filterIsInstance<Emphasis>().size)
        assertFalse(nodes.filterIsInstance<Text>().any { it.literal.contains("\uE000") })
    }
    @Test fun preservesDoubleStarsInsideLinkUrlsAndResetsAcrossBlocks() {
        val withUrl = "[说明](https://example.com/**a**/**b**) 与 **重点**"
        val parsedUrl = nodes(withUrl)
        assertEquals(1, parsedUrl.filterIsInstance<StrongEmphasis>().size)
        assertEquals("https://example.com/**a**/**b**", parsedUrl.filterIsInstance<Link>().single().destination)
        val crossHeading = "**未闭合\n# 标题\n内容**"
        assertTrue(nodes(crossHeading).none { it is StrongEmphasis })
    }
}
