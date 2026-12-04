package com.yiqiu.subjectivequiz.ui

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import org.junit.Assert.assertEquals
import org.junit.Test

class MarkdownEditsTest {
    @Test fun headingFormatsTheCaretLineInsteadOfAppending() {
        val result = MarkdownEdits.apply(TextFieldValue("第一行\n第二行", TextRange(5)), MarkdownAction.HEADING)
        assertEquals("第一行\n# 第二行", result.text)
        assertEquals(TextRange(7), result.selection)
    }

    @Test fun linkShortcutFollowsHeading() {
        assertEquals(listOf("分割线", "标题", "链接", "粗体"), MarkdownAction.entries.take(4).map { it.label })
    }

    @Test fun linkAtCaretInsertsMarkdownAndSelectsTheLabel() {
        val result = MarkdownEdits.apply(TextFieldValue("前后", TextRange(1)), MarkdownAction.LINK)
        assertEquals("前[链接文字](https://)后", result.text)
        assertEquals(TextRange(2, 6), result.selection)
    }

    @Test fun linkWrapsSelectedTextAndSelectsTheUrl() {
        val result = MarkdownEdits.apply(TextFieldValue("前后", TextRange(0, 2)), MarkdownAction.LINK)
        assertEquals("[前后](https://)", result.text)
        assertEquals(TextRange(5, 13), result.selection)
    }

    @Test fun italicInsertsAtCaretAndSelectsPlaceholder() {
        val result = MarkdownEdits.apply(TextFieldValue("前后", TextRange(1)), MarkdownAction.ITALIC)
        assertEquals("前*斜体*后", result.text)
        assertEquals(TextRange(2, 4), result.selection)
    }

    @Test fun inlineFormatWrapsTheSelectedText() {
        val result = MarkdownEdits.apply(TextFieldValue("前后", TextRange(0, 2)), MarkdownAction.BOLD)
        assertEquals("**前后**", result.text)
        assertEquals(TextRange(2, 4), result.selection)
    }

    @Test fun quoteFormatsAllSelectedLinesWithoutTouchingTheNextLine() {
        val result = MarkdownEdits.apply(TextFieldValue("甲\n乙\n丙", TextRange(0, 4)), MarkdownAction.QUOTE)
        assertEquals("> 甲\n> 乙\n丙", result.text)
        assertEquals(TextRange(2, 8), result.selection)
    }

    @Test fun listAndMathUseTheCurrentCaret() {
        val list = MarkdownEdits.apply(TextFieldValue("甲\n乙", TextRange(3)), MarkdownAction.LIST)
        assertEquals("甲\n- 乙", list.text)
        val math = MarkdownEdits.apply(TextFieldValue("前后", TextRange(1)), MarkdownAction.MATH)
        assertEquals("前\$\$x^2\$\$后", math.text)
        assertEquals(TextRange(3, 6), math.selection)
    }
    @Test fun dividerStartsANewParagraphAtCaret() {
        val result = MarkdownEdits.apply(TextFieldValue("甲乙", TextRange(1)), MarkdownAction.DIVIDER)
        assertEquals("甲\n\n---\n\n乙", result.text)
        assertEquals(TextRange(8), result.selection)
    }

    @Test fun dividerInEmptyEditorLeavesCaretOnTheNextParagraph() {
        val result = MarkdownEdits.apply(TextFieldValue(""), MarkdownAction.DIVIDER)
        assertEquals("---\n\n", result.text)
        assertEquals(TextRange(5), result.selection)
    }

    @Test fun dividerReusesExistingParagraphSpacing() {
        val result = MarkdownEdits.apply(TextFieldValue("甲\n\n乙", TextRange(3)), MarkdownAction.DIVIDER)
        assertEquals("甲\n\n---\n\n乙", result.text)
        assertEquals(TextRange(8), result.selection)
        val beforeNewline = MarkdownEdits.apply(TextFieldValue("甲\n\n乙", TextRange(1)), MarkdownAction.DIVIDER)
        assertEquals("甲\n\n---\n\n乙", beforeNewline.text)
        assertEquals(TextRange(8), beforeNewline.selection)
    }

    @Test fun dividerDoesNotDeleteSelectedContentOrMistakeAnEarlierNewlineForSpacing() {
        val result = MarkdownEdits.apply(TextFieldValue("前\n甲乙", TextRange(3, 4)), MarkdownAction.DIVIDER)
        assertEquals("前\n甲\n\n---\n\n乙", result.text)
        assertEquals(TextRange(10), result.selection)
    }
}
