package com.yiqiu.subjectivequiz.ui

import org.commonmark.node.Node
import org.commonmark.node.StrongEmphasis
import org.commonmark.node.Text

/** Accept paired ** around Chinese text, including a space before the closing marker.
 * Code, escaped stars, math, link destinations and unmatched/triple delimiters keep their original meaning.
 * Only the rendering input is changed; editor/copy/backup source remains untouched.
 */
internal object StrongMarkdown {
    private val thematicBreak = Regex("""^ {0,3}(?:([-*_])\s*){3,}$""")

    class Prepared(val source: String, private val open: String, private val close: String) {
        fun applyTo(root: Node) {
            fun visit(parent: Node) {
                var child = parent.firstChild
                while (child != null) { val next = child.next; visit(child); child = next }
                val pieces = mutableListOf<Node>()
                child = parent.firstChild
                while (child != null) {
                    val next = child.next
                    if (child is Text && (child.literal.contains(open) || child.literal.contains(close))) {
                        val literal = child.literal
                        var at = 0
                        while (at < literal.length) {
                            val a = literal.indexOf(open, at).takeIf { it >= 0 } ?: Int.MAX_VALUE
                            val b = literal.indexOf(close, at).takeIf { it >= 0 } ?: Int.MAX_VALUE
                            val found = minOf(a, b)
                            if (found == Int.MAX_VALUE) { pieces += Text(literal.substring(at)); break }
                            if (found > at) pieces += Text(literal.substring(at, found))
                            val token = if (a < b) open else close
                            pieces += Text(token); at = found + token.length
                        }
                    } else pieces += child
                    child.unlink(); child = next
                }
                var at = 0
                while (at < pieces.size) {
                    val node = pieces[at]
                    if (node is Text && node.literal == open) {
                        val end = (at + 1 until pieces.size).firstOrNull { (pieces[it] as? Text)?.literal == close }
                        if (end != null) {
                            val strong = StrongEmphasis("**")
                            for (i in at + 1 until end) strong.appendChild(pieces[i])
                            parent.appendChild(strong); at = end + 1; continue
                        }
                    }
                    if (node is Text) node.literal = node.literal.replace(open, "**").replace(close, "**")
                    parent.appendChild(node); at++
                }
            }
            visit(root)
        }
    }

    fun prepare(source: String): Prepared {
        var token = "\uE000"
        while (source.contains(token)) token += "\uE000"
        val open = "${token}s${token}"; val close = "${token}e${token}"
        val code = MathMarkdown.codeMask(source)
        val replacements = mutableMapOf<Int, String>()
        var opening: Int? = null
        var at = 0
        fun escaped(index: Int): Boolean {
            var n = index - 1
            while (n >= 0 && source[n] == '\\') n--
            return (index - n - 1) % 2 == 1
        }
        while (at < source.length) {
            if (source[at] == '\n') {
                var next = at + 1
                while (next < source.length && source[next] in " \t\r") next++
                if (next < source.length && source[next] == '\n') {
                    opening = null
                } else if (next < source.length) {
                    val lineEnd = source.indexOf('\n', next).let { if (it < 0) source.length else it }
                    val nextLine = source.substring(next, lineEnd)
                    if (nextLine.startsWith("#") || nextLine.startsWith("```") || nextLine.startsWith("~~~") ||
                        nextLine.trim() == "$$" || thematicBreak.matches(nextLine)
                    ) {
                        opening = null
                    }
                }
            }
            if (code[at] || escaped(at)) { at++; continue }
            // Protect Markdown link destinations so ** inside URLs is never altered.
            if (source.startsWith("](", at)) {
                var end = at + 2
                var depth = 1
                while (end < source.length && depth > 0 && source[end] != '\n') {
                    if (!escaped(end)) {
                        if (source[end] == '(') depth++
                        else if (source[end] == ')') depth--
                    }
                    end++
                }
                at = end
                continue
            }
            // MathMarkdown has already normalized all formulas to paired dollars.
            if (source.startsWith("$$", at)) {
                var search = at + 2
                var end = -1
                while (search < source.length - 1) {
                    if (source[search] == '$' && source[search + 1] == '$' && !escaped(search)) {
                        end = search; break
                    }
                    search++
                }
                if (end >= 0) {
                    // Display math spanning lines is a block boundary; clear dangling opening markers.
                    if (source.substring(at + 2, end).contains('\n')) opening = null
                    at = end + 2
                    continue
                }
            }
            if (source[at] != '*') { at++; continue }
            val start = at
            while (at < source.length && source[at] == '*') at++
            if (at - start != 2) continue
            val before = opening
            if (before == null) opening = start
            else {
                if (source.substring(before + 2, start).isNotBlank()) {
                    replacements[before] = open; replacements[start] = close
                }
                opening = null
            }
        }
        val prepared = buildString {
            at = 0
            while (at < source.length) {
                val replacement = replacements[at]
                if (replacement != null) { append(replacement); at += 2 } else append(source[at++])
            }
        }
        return Prepared(prepared, open, close)
    }
}
