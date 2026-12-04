package com.yiqiu.subjectivequiz.ui

import org.commonmark.node.AbstractVisitor
import org.commonmark.node.Image
import org.commonmark.parser.Parser

object MathMarkdown {
    // Closing fences may be longer than opening fences. Backtick spans must use
    // exactly the same delimiter length; a regex backreference alone allows prefixes.
    private val fence = Regex("^ {0,3}(`{3,}|~{3,})(.*)$")
    private val heading = Regex("^ {0,3}#{1,6} ")
    private val quotePrefix = Regex("^(?: {0,3}>[ \\t]?)+")
    private val listPrefix = Regex("^( *)(?:[-*+] |[0-9]+[.)] )")
    private val displayBracket = Regex("""\\\[(.+?)\\\]""", RegexOption.DOT_MATCHES_ALL)
    private val inlineParen = Regex("""\\\((.+?)\\\)""", RegexOption.DOT_MATCHES_ALL)

    /** Normalizes the four supported math delimiter forms while preserving code spans and fences. */
    fun normalize(source: String): String = buildString {
        val protected = codeMask(source)
        var start = 0
        while (start < source.length) {
            val code = protected[start]
            var end = start + 1
            while (end < source.length && protected[end] == code) end++
            val part = source.substring(start, end)
            append(if (code) part else normalizePlain(part, source, start))
            start = end
        }
    }

    /** Code ranges are shared with the permissive strong-emphasis renderer. */
    internal fun codeMask(source: String): BooleanArray {
        val protected = BooleanArray(source.length)
        var fenceChar: Char? = null
        var fenceLength = 0
        var fenceQuoteDepth = 0
        var listIndent: Int? = null
        var indented = false
        var paragraph = false
        var offset = 0
        source.splitToSequence('\n').forEach { line ->
            val quote = quotePrefix.find(line)?.value.orEmpty()
            val quoteDepth = quote.count { it == '>' }
            if (fenceChar != null && fenceQuoteDepth > quoteDepth) { fenceChar = null; paragraph = false }
            val body = if (fenceChar != null && fenceQuoteDepth == 0) line else line.removePrefix(quote)
            val list = listPrefix.find(body)
            val indentation = body.takeWhile { it == ' ' }.length
            if (list != null) listIndent = list.value.length
            else if (body.isNotBlank() && indentation < (listIndent ?: 0)) listIndent = null
            val candidate = fence.find(body)
            val opening = candidate?.groupValues?.get(1)
            val tail = candidate?.groupValues?.get(2).orEmpty()
            val inFence = fenceChar != null
            val startsFence = !inFence && opening != null && (opening[0] != '`' || '`' !in tail)
            val isIndented = (indentation >= (listIndent ?: 0) + 4 || body.startsWith('\t')) && (indented || !paragraph)
            val protect = inFence || startsFence || isIndented || (indented && line.isBlank())
            if (protect) for (i in offset until (offset + line.length + 1).coerceAtMost(source.length)) protected[i] = true
            if (inFence && opening != null && opening[0] == fenceChar && opening.length >= fenceLength && tail.isBlank() && quoteDepth == fenceQuoteDepth) {
                fenceChar = null; paragraph = false
            } else if (startsFence) { fenceChar = opening!![0]; fenceLength = opening.length; fenceQuoteDepth = quoteDepth; paragraph = false }
            else if (!inFence) {
                indented = isIndented || (indented && line.isBlank())
                paragraph = !indented && line.isNotBlank() && !heading.containsMatchIn(line)
            }
            offset += line.length + 1
        }
        var index = 0
        while (index < source.length) {
            if (protected[index] || source[index] != '`' || escaped(source, index)) { index++; continue }
            val start = index
            while (index < source.length && source[index] == '`') index++
            val length = index - start
            var end = index
            while (end < source.length && !protected[end]) {
                if (source[end] == '\n') {
                    var after = end + 1
                    while (after < source.length && source[after] in " \t\r") after++
                    if (after < source.length && source[after] == '\n') break
                }
                if (source[end] != '`') { end++; continue }
                val runStart = end
                while (end < source.length && source[end] == '`') end++
                if (end - runStart == length) {
                    for (i in start until end) protected[i] = true
                    index = end
                    break
                }
            }
        }
        return protected
    }

    private fun escaped(text: String, index: Int): Boolean {
        var before = index - 1
        while (before >= 0 && text[before] == '\\') before--
        return (index - 1 - before) % 2 != 0
    }

    private fun normalizePlain(text: String, source: String, sourceOffset: Int): String = normalizeInlineDollars(text
        .replace(displayBracket) { match ->
            if (escaped(text, match.range.first)) match.value
            else displayMath(match, source, sourceOffset)
        }
        .let { brackets -> brackets.replace(inlineParen) { if (escaped(brackets, it.range.first)) it.value else "\$\$${it.groupValues[1]}\$\$" } })

    /** The generated fences and lines must remain inside the opening Markdown containers. */
    private fun displayMath(match: MatchResult, source: String, sourceOffset: Int): String {
        val at = sourceOffset + match.range.first
        val lineStart = source.lastIndexOf('\n', at - 1) + 1
        val before = source.substring(lineStart, at)
        val prefix = containerPrefix(before)
        val continuation = prefix.joinToString("")
        val lines = match.groupValues[1].split('\n').mapIndexed { index, line ->
            // The first line starts after \\[; following lines can carry quote/list syntax.
            if (index == 0) line else stripContainerPrefix(line, prefix)
        }.toMutableList()
        while (lines.isNotEmpty() && lines.first().isBlank()) lines.removeAt(0)
        while (lines.isNotEmpty() && lines.last().isBlank()) lines.removeAt(lines.lastIndex)
        val after = sourceOffset + match.range.last + 1
        val lineEnd = source.indexOf('\n', after).let { if (it < 0) source.length else it }
        val trailingText = source.substring(after, lineEnd).isNotBlank()
        return buildString {
            if (before != rawContainerPrefix(before)) append('\n').append(continuation)
            append("$$\n")
            lines.forEach { append(continuation).append(it).append('\n') }
            append(continuation).append("$$")
            if (trailingText) append('\n').append(continuation)
        }
    }

    private val containerToken = Regex("""(?:[ \t]+|>[ \t]?|(?:[-*+]|[0-9]+[.)])[ \t]+)""")

    private fun rawContainerPrefix(line: String): String {
        var end = 0
        while (end < line.length) {
            val match = containerToken.find(line, end)?.takeIf { it.range.first == end } ?: break
            end = match.range.last + 1
        }
        return line.substring(0, end)
    }

    private fun containerPrefix(line: String): List<String> {
        val raw = rawContainerPrefix(line)
        return containerToken.findAll(raw).map { token ->
            val value = token.value
            if (value.first() in "-+*0123456789") " ".repeat(value.length) else value
        }.toList()
    }

    private fun stripContainerPrefix(line: String, prefix: List<String>): String {
        var at = 0
        for (part in prefix) {
            if (part.startsWith('>')) {
                var quote = at
                while (quote < line.length && quote - at < 3 && line[quote] == ' ') quote++
                if (quote >= line.length || line[quote] != '>') break
                at = quote + 1
                if (at < line.length && line[at] in " \t") at++
            } else {
                var count = 0
                while (at < line.length && count < part.length && line[at] in " \t") { at++; count++ }
            }
        }
        return line.substring(at)
    }

    private fun normalizeInlineDollars(text: String): String = buildString {
        fun escaped(index: Int): Boolean {
            var backslashes = 0
            var before = index - 1
            while (before >= 0 && text[before] == '\\') { backslashes++; before-- }
            return backslashes % 2 != 0
        }
        var index = 0
        while (index < text.length) {
            if (text[index] != '$' || escaped(index)) {
                append(text[index++])
                continue
            }
            if (index + 1 < text.length && text[index + 1] == '$') {
                val end = (index + 2 until text.length - 1).firstOrNull {
                    text[it] == '$' && text[it + 1] == '$' && !escaped(it)
                }
                if (end == null) { append("\\$\\$"); index += 2 }
                else { append(text, index, end + 2); index = end + 2 }
                continue
            }
            var end = index + 1
            while (end < text.length && text[end] != '\n' && (text[end] != '$' || escaped(end))) end++
            val closing = end < text.length && text[end] == '$'
            if (!closing || end == index + 1) {
                append(text[index++])
            } else {
                append("$$").append(text, index + 1, end).append("$$")
                index = end + 1
                // Two source formulas can touch: $a$$b$. Keep their rendered spans separate.
                if (index < text.length && text[index] == '$') append(' ')
            }
        }
    }

    fun containsForbiddenImage(text: String): Boolean {
        var found = false
        Parser.builder().build().parse(text).accept(object : AbstractVisitor() {
            override fun visit(image: Image) { found = true }
        })
        return found
    }

}

