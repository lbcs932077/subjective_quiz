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
    private val topLevelEnvOpen = Regex(
        """\\begin\{(equation\*?|align\*?|alignat\*?|flalign\*?|gather\*?|multline\*?|eqnarray\*?)\}"""
    )
    private val tableDelimiterLine = Regex("""^\s*\|?\s*:?-{3,}:?\s*(?:\|\s*:?-{3,}:?\s*)+\|?\s*$""")

    /** Normalizes the supported math delimiter forms while preserving code spans and fences. */
    fun normalize(source: String): String {
        val unified = source.replace("\r\n", "\n").replace('\r', '\n')
        val normalized = buildString {
            val protected = codeMask(unified)
            var start = 0
            while (start < unified.length) {
                val code = protected[start]
                var end = start + 1
                while (end < unified.length && protected[end] == code) end++
                val part = unified.substring(start, end)
                append(if (code) part else normalizePlain(part, unified, start))
                start = end
            }
        }
        return escapePipesInMathTableRows(normalized)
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
        source.splitToSequence('\n').forEach { rawLine ->
            val line = rawLine.removeSuffix("\r")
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
            if (protect) for (i in offset until (offset + rawLine.length + 1).coerceAtMost(source.length)) protected[i] = true
            if (inFence && opening != null && opening[0] == fenceChar && opening.length >= fenceLength && tail.isBlank() && quoteDepth == fenceQuoteDepth) {
                fenceChar = null; paragraph = false
            } else if (startsFence) { fenceChar = opening!![0]; fenceLength = opening.length; fenceQuoteDepth = quoteDepth; paragraph = false }
            else if (!inFence) {
                indented = isIndented || (indented && line.isBlank())
                paragraph = !indented && line.isNotBlank() && !heading.containsMatchIn(line)
            }
            offset += rawLine.length + 1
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

    private fun findUnescaped(text: String, needle: String, startIndex: Int): Int {
        var at = text.indexOf(needle, startIndex)
        while (at >= 0 && escaped(text, at)) {
            at = text.indexOf(needle, at + needle.length)
        }
        return at
    }

    /**
     * Single left-to-right pass over non-code text handling \[...\], \(...\), $$...$$, $...$,
     * and bare top-level LaTeX display environments without delimiters colliding with each other.
     */
    private fun normalizePlain(text: String, source: String, sourceOffset: Int): String = buildString(text.length) {
        var index = 0
        while (index < text.length) {
            val ch = text[index]
            if (ch == '\\' && !escaped(text, index)) {
                // 1. Display brackets \[ ... \]
                if (text.startsWith("\\[", index)) {
                    val close = findUnescaped(text, "\\]", index + 2)
                    if (close > index + 2) {
                        val body = text.substring(index + 2, close)
                        append(displayMath(index, close + 1, body, source, sourceOffset))
                        index = close + 2
                        continue
                    }
                }
                // 2. Inline parens \( ... \)
                if (text.startsWith("\\(", index)) {
                    val close = findUnescaped(text, "\\)", index + 2)
                    if (close > index + 2) {
                        append("$$").append(text, index + 2, close).append("$$")
                        index = close + 2
                        continue
                    }
                }
                // 3. Bare top-level display math environment: \begin{align*}...\end{align*}
                if (text.startsWith("\\begin{", index)) {
                    val openMatch = topLevelEnvOpen.matchAt(text, index)
                    if (openMatch != null) {
                        val envName = openMatch.groupValues[1]
                        val endTag = "\\end{$envName}"
                        val close = findUnescaped(text, endTag, openMatch.range.last + 1)
                        if (close >= 0) {
                            val matchEnd = close + endTag.length - 1
                            val body = text.substring(index, matchEnd + 1)
                            append(displayMath(index, matchEnd, body, source, sourceOffset))
                            index = matchEnd + 1
                            continue
                        }
                    }
                }
                append(text[index++])
                continue
            }

            if (ch != '$' || escaped(text, index)) {
                append(text[index++])
                continue
            }

            // 4. Double dollar $$ ... $$
            if (index + 1 < text.length && text[index + 1] == '$') {
                val end = (index + 2 until text.length - 1).firstOrNull {
                    text[it] == '$' && text[it + 1] == '$' && !escaped(text, it)
                }
                if (end == null) {
                    append("\\$\\$")
                    index += 2
                } else {
                    val inner = text.substring(index + 2, end)
                    val at = sourceOffset + index
                    val lineStart = source.lastIndexOf('\n', at - 1) + 1
                    val before = source.substring(lineStart, at)
                    val after = sourceOffset + end + 2
                    val lineEnd = source.indexOf('\n', after).let { if (it < 0) source.length else it }
                    val trailing = source.substring(after, lineEnd)
                    val isAlreadyCanonicalBlock = inner.startsWith('\n') &&
                        inner.substringAfterLast('\n').let { tail -> tail == rawContainerPrefix(tail) } &&
                        before == rawContainerPrefix(before) &&
                        trailing.isBlank()
                    val isStandaloneSingleLine = !inner.contains('\n') && inner.isNotBlank() &&
                        before == rawContainerPrefix(before) && trailing.isBlank()
                    val isNonCanonicalMultiline = inner.contains('\n') && inner.isNotBlank() && !isAlreadyCanonicalBlock
                    if (isNonCanonicalMultiline || isStandaloneSingleLine) {
                        append(displayMath(index, end + 1, inner, source, sourceOffset))
                    } else {
                        append(text, index, end + 2)
                    }
                    index = end + 2
                }
                continue
            }

            // 5. Single dollar inline math $ ... $
            var end = index + 1
            while (end < text.length && text[end] != '\n') {
                if (text[end] == '$' && !escaped(text, end)) {
                    // Guard currency pairs like "价格 $5 到 $10" where the second $ is preceded
                    // by whitespace and immediately followed by a digit.
                    val likelyNextCurrency = end > index + 1 &&
                        text[end - 1].isWhitespace() &&
                        end + 1 < text.length &&
                        text[end + 1].isDigit()
                    if (!likelyNextCurrency) break
                }
                end++
            }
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

    /** The generated fences and lines must remain inside the opening Markdown containers. */
    private fun displayMath(
        matchStart: Int,
        matchEnd: Int,
        body: String,
        source: String,
        sourceOffset: Int
    ): String {
        val at = sourceOffset + matchStart
        val lineStart = source.lastIndexOf('\n', at - 1) + 1
        val before = source.substring(lineStart, at)
        val prefix = containerPrefix(before)
        val continuation = prefix.joinToString("")
        val lines = body.split('\n').mapIndexed { index, line ->
            // The first line starts after opening delimiter; following lines can carry quote/list syntax.
            if (index == 0) line else stripContainerPrefix(line, prefix)
        }.toMutableList()
        while (lines.isNotEmpty() && lines.first().isBlank()) lines.removeAt(0)
        while (lines.isNotEmpty() && lines.last().isBlank()) lines.removeAt(lines.lastIndex)
        val after = sourceOffset + matchEnd + 1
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

    /**
     * Inside Markdown GFM table rows, CommonMark splits cells on unescaped '|' before inline math
     * is parsed, and unescapes '\|' to '|'. Protect '|' inside inline math spans on table rows so
     * expressions like $|x|$, $P(A|B)$, and $\|x\|$ render intact inside table cells.
     */
    private fun escapePipesInMathTableRows(text: String): String {
        if (!text.contains('|') || !text.contains("$$")) return text
        val lines = text.split('\n')
        val isTableLine = BooleanArray(lines.size)
        for (i in 1 until lines.size) {
            if (tableDelimiterLine.matches(lines[i]) && lines[i - 1].contains('|')) {
                isTableLine[i - 1] = true
                isTableLine[i] = true
                var r = i + 1
                while (r < lines.size && lines[r].isNotBlank() && lines[r].contains('|')) {
                    isTableLine[r] = true
                    r++
                }
            }
        }
        if (isTableLine.none { it }) return text
        val protected = codeMask(text)
        var offset = 0
        return buildString(text.length) {
            lines.forEachIndexed { idx, line ->
                if (idx > 0) append('\n')
                if (isTableLine[idx] && !tableDelimiterLine.matches(line) && line.contains("$$")) {
                    append(escapeMathPipesOnLine(line, protected, offset))
                } else {
                    append(line)
                }
                offset += line.length + 1
            }
        }
    }

    private fun escapeMathPipesOnLine(line: String, code: BooleanArray, lineOffset: Int): String = buildString(line.length) {
        var i = 0
        while (i < line.length) {
            val global = lineOffset + i
            if (global < code.size && code[global]) {
                append(line[i++])
                continue
            }
            if (i + 1 < line.length && line[i] == '$' && line[i + 1] == '$' && !escaped(line, i)) {
                val close = (i + 2 until line.length - 1).firstOrNull { pos ->
                    val g = lineOffset + pos
                    (g >= code.size || !code[g]) && line[pos] == '$' && line[pos + 1] == '$' && !escaped(line, pos)
                }
                if (close != null) {
                    append("$$")
                    var k = i + 2
                    while (k < close) {
                        if (line[k] == '\\' && k + 1 < close && line[k + 1] == '|') {
                            // CommonMark table parser unescapes '\|' to '|', losing LaTeX norm delimiters.
                            append("\\Vert ")
                            k += 2
                        } else if (line[k] == '|') {
                            // Escape raw '|' so GFM table cell splitter keeps it inside the cell and restores '|'.
                            append("\\|")
                            k++
                        } else {
                            append(line[k++])
                        }
                    }
                    append("$$")
                    i = close + 2
                    continue
                }
            }
            append(line[i++])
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
