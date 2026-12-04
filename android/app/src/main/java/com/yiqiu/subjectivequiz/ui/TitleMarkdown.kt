package com.yiqiu.subjectivequiz.ui

/** A display adapter only: the authored title remains the editor/clipboard/storage source. */
internal object TitleMarkdown {
    data class Prepared(val source: String, val markdown: String, val inferred: List<String>)
    private data class Token(val end: Int, val command: Boolean = false, val valid: Boolean = true)

    private val commands = ("notin in ni owns times div cdot cdots ldots dots vdots ddots pm mp le leq ge geq ne neq " +
        "equiv approx sim simeq cong propto subset subseteq supset supseteq subsetneq supsetneq cap cup setminus emptyset varnothing " +
        "forall exists nexists neg lnot land lor wedge vee implies impliedby iff to rightarrow leftarrow leftrightarrow " +
        "Rightarrow Leftarrow Leftrightarrow mapsto xrightarrow xleftarrow infty partial nabla sum prod int iint iiint oint " +
        "lim min max sup inf sin cos tan cot sec csc arcsin arccos arctan sinh cosh tanh log ln exp det gcd lcm " +
        "alpha beta gamma delta epsilon varepsilon zeta eta theta vartheta iota kappa lambda mu nu xi " +
        "pi varpi rho varrho sigma varsigma tau upsilon phi varphi chi psi omega " +
        "Gamma Delta Theta Lambda Xi Pi Sigma Upsilon Phi Psi Omega " +
        "frac dfrac tfrac cfrac binom dbinom tbinom sqrt text textbf textit textrm textnormal operatorname " +
        "mathrm mathbf mathit mathbb mathcal mathfrak mathsf mathtt boldsymbol bm pmb boxed " +
        "overline underline overbrace underbrace vec hat widehat bar tilde widetilde dot ddot " +
        "overset underset stackrel left right langle rangle lvert rvert lVert rVert vert Vert big Big bigg Bigg " +
        "quad qquad space angle degree ell Re Im because therefore perp parallel oplus otimes circ coloneqq qed").split(' ').toSet()
    private val arguments = mapOf("frac" to 2, "dfrac" to 2, "tfrac" to 2, "cfrac" to 2,
        "binom" to 2, "dbinom" to 2, "tbinom" to 2, "overset" to 2, "underset" to 2, "stackrel" to 2,
        "sqrt" to 1, "text" to 1, "textbf" to 1, "textit" to 1, "textrm" to 1, "textnormal" to 1,
        "operatorname" to 1, "mathrm" to 1, "mathbf" to 1, "mathit" to 1, "boldsymbol" to 1, "bm" to 1, "pmb" to 1,
        "mathbb" to 1, "mathcal" to 1, "mathfrak" to 1, "mathsf" to 1, "mathtt" to 1, "boxed" to 1,
        "overline" to 1, "underline" to 1, "overbrace" to 1, "underbrace" to 1, "vec" to 1, "hat" to 1, "widehat" to 1,
        "bar" to 1, "tilde" to 1, "widetilde" to 1, "dot" to 1, "ddot" to 1, "xrightarrow" to 1, "xleftarrow" to 1)
    private val commandPattern = Regex("""\\([A-Za-z]+)""")
    private val locations = Regex("""(?i)(?:[A-Z]:[\\/]|\\\\|https?://|file://|mailto:)[^\s]+""")
    private val fences = Regex("""(?m)^[ \t]*(?:>[ \t]?)*(?:[-*+] |[0-9]+[.)] )?(`{3,}|~{3,})([^\n]*)$""")

    fun prepare(source: String): Prepared {
        val protected = protected(source)
        val ranges = mutableListOf<IntRange>()
        var index = 0
        while (index < source.length) {
            if (protected[index]) { index++; continue }
            val first = token(source, index, protected)
            if (first == null) {
                if (source[index].isAsciiLetter()) while (index < source.length && source[index].isAsciiLetter() && !protected[index]) index++
                else index++
                continue
            }
            val start = index
            var knownCommand = false
            var valid = true
            while (index < source.length && !protected[index]) {
                val next = token(source, index, protected) ?: break
                knownCommand = knownCommand || next.command
                valid = valid && next.valid
                index = next.end
            }
            var a = start; var b = index
            while (a < b && source[a].isWhitespace()) a++
            while (b > a && source[b - 1].isWhitespace()) b--
            // An outer Markdown emphasis marker belongs to the title, not to TeX.
            while (a < b && source[a] == '_') a++
            while (b > a && source[b - 1] == '_') b--
            if (a < b && knownCommand && valid && balanced(source.substring(a, b))) ranges += a until b
            if (index == start) index++
        }
        val inferred = ranges.map { source.substring(it) }
        val markdown = buildString {
            var at = 0
            ranges.forEach { range ->
                append(source, at, range.first)
                append("\\(").append(source.substring(range)).append("\\)")
                at = range.last + 1
            }
            append(source, at, source.length)
        }
        return Prepared(source, markdown, inferred)
    }

    private fun token(source: String, at: Int, protected: BooleanArray): Token? {
        val char = source[at]
        if (char == '\\') {
            if (at + 1 >= source.length || protected[at + 1]) return Token(at + 1, valid = false)
            if (!source[at + 1].isAsciiLetter()) return if (source[at + 1] in ",;! {}|%") Token(at + 2) else null
            var end = at + 1
            while (end < source.length && source[end].isAsciiLetter() && !protected[end]) end++
            val name = source.substring(at + 1, end)
            if (name !in commands) return Token(end, valid = false)
            var valid = true
            if (name == "sqrt") {
                var next = end
                while (next < source.length && source[next] == ' ') next++
                if (next < source.length && source[next] == '[') {
                    val group = groupEnd(source, next, protected)
                    if (group == null) return Token(source.length, command = true, valid = false)
                    if (commandPattern.findAll(source.substring(next, group)).any { it.groupValues[1] !in commands }) valid = false
                    end = group
                }
            }
            repeat(arguments[name] ?: 0) {
                var next = end
                while (next < source.length && source[next] in " \t") next++
                val group = if (next < source.length && source[next] == '{') groupEnd(source, next, protected) else null
                if (group == null) valid = false
                else {
                    val body = source.substring(next, group)
                    if (commandPattern.findAll(body).any { it.groupValues[1] !in commands }) valid = false
                    end = group
                }
            }
            return Token(end, command = true, valid = valid)
        }
        if (char == '{') {
            val end = groupEnd(source, at, protected) ?: return Token(source.length, valid = false)
            val nested = commandPattern.findAll(source.substring(at, end)).toList()
            return Token(end, command = nested.any { it.groupValues[1] in commands }, valid = nested.all { it.groupValues[1] in commands })
        }
        if (char.isAsciiLetter()) {
            var end = at + 1
            while (end < source.length && source[end].isAsciiLetter() && !protected[end]) end++
            // Multi-letter prose is deliberately outside the inferred mathematical run.
            return if (end == at + 1) Token(end) else null
        }
        if (char.isDigit() || char in " \t(){}[],.+-=/<>^_|:∈∉×÷≤≥≠∞∪∩") return Token(at + 1)
        return null
    }

    private fun Char.isAsciiLetter() = this in 'a'..'z' || this in 'A'..'Z'

    private fun groupEnd(source: String, at: Int, protected: BooleanArray): Int? {
        val opening = source[at]; val closing = if (opening == '[') ']' else '}'
        var depth = 0
        for (index in at until source.length) {
            if (protected[index] || source[index] == '\n') return null
            if (source[index] == opening && !escaped(source, index)) depth++
            if (source[index] == closing && !escaped(source, index) && --depth == 0) return index + 1
        }
        return null
    }

    private fun balanced(text: String): Boolean {
        val stack = mutableListOf<Char>()
        text.forEachIndexed { index, char ->
            if (!escaped(text, index)) when (char) {
                '(', '[', '{' -> stack += char
                ')', ']', '}' -> {
                    val opening = when (char) { ')' -> '('; ']' -> '['; else -> '{' }
                    if (stack.lastOrNull() != opening) return false
                    stack.removeAt(stack.lastIndex)
                }
            }
        }
        return stack.isEmpty()
    }

    private fun escaped(source: String, at: Int): Boolean {
        var index = at - 1
        while (index >= 0 && source[index] == '\\') index--
        return (at - 1 - index) % 2 == 1
    }

    private fun protected(source: String): BooleanArray {
        val result = BooleanArray(source.length)
        fun mark(a: Int, b: Int) { for (index in a until b.coerceAtMost(source.length)) result[index] = true }
        locations.findAll(source).forEach { mark(it.range.first, it.range.last + 1) }
        var fenceStart: Int? = null
        var fenceChar = ' '
        var fenceLength = 0
        fences.findAll(source).forEach { match ->
            val delimiter = match.groupValues[1]
            if (fenceStart == null) {
                fenceStart = match.range.first; fenceChar = delimiter.first(); fenceLength = delimiter.length
            } else if (delimiter.first() == fenceChar && delimiter.length >= fenceLength && match.groupValues[2].isBlank()) {
                mark(fenceStart!!, match.range.last + 1); fenceStart = null
            }
        }
        fenceStart?.let { mark(it, source.length) }
        var index = 0
        while (index < source.length) {
            if (result[index]) { index++; continue }
            if (source[index] == '`' && !escaped(source, index)) {
                val start = index
                while (index < source.length && source[index] == '`') index++
                val count = index - start
                var end = index
                var matched = false
                while (end < source.length) {
                    if (source[end] != '`') { end++; continue }
                    val run = end
                    while (end < source.length && source[end] == '`') end++
                    if (end - run == count) { matched = true; break }
                }
                mark(start, if (matched) end else source.length)
                index = if (matched) end else source.length
                continue
            }
            val opening = when {
                source.startsWith("\\(", index) && !escaped(source, index) -> "\\(" to "\\)"
                source.startsWith("\\[", index) && !escaped(source, index) -> "\\[" to "\\]"
                source[index] == '$' && !escaped(source, index) -> if (source.startsWith("$$", index)) "$$" to "$$" else "$" to "$"
                else -> null
            }
            if (opening != null) {
                var end = source.indexOf(opening.second, index + opening.first.length)
                while (end >= 0 && escaped(source, end)) end = source.indexOf(opening.second, end + opening.second.length)
                // A lone currency dollar is ordinary text; commands after it can still be inferred.
                if (end >= 0) { end += opening.second.length; mark(index, end); index = end; continue }
                if (opening.first.startsWith('\\')) { mark(index, source.length); break }
            }
            if (source.startsWith("](", index)) {
                // Render the visible link label, while keeping its brackets/destination intact.
                val labelStart = source.lastIndexOf('[', index)
                if (labelStart >= 0 && !escaped(source, labelStart)) mark(labelStart, labelStart + 1)
                var end = index + 2; var depth = 1
                while (end < source.length && depth > 0) {
                    if (!escaped(source, end)) { if (source[end] == '(') depth++; if (source[end] == ')') depth-- }
                    end++
                }
                mark(index, end); index = end; continue
            }
            index++
        }
        return result
    }
}
