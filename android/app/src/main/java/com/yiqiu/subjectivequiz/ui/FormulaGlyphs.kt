package com.yiqiu.subjectivequiz.ui

/**
 * Adapt unsupported LaTeX environments, macros, and Unicode glyphs only at the
 * JLaTeXMath drawing boundary. Stored Markdown, FormulaSpan.source, and copied
 * source always remain intact.
 */
internal fun formulaDrawingSource(latex: String): String {
    var result = latex.replace("\r\n", "\n").replace('\r', '\n')
    result = normalizeEnvironments(result)
    result = normalizeCommands(result)
    result = normalizeMicroAndUnicode(result)
    return result
}

private val starredEnvs = Regex("""\\(begin|end)\{(align|alignat|flalign|gather|multline|eqnarray)\*\}""")
private val equationEnv = Regex("""\\(?:begin|end)\{equation\*?\}""")
private val dcasesEnv = Regex("""\\(begin|end)\{dcases\}""")
private val subarrayEnv = Regex("""\\(begin|end)\{subarray\}""")
private val starredMatrixBegin = Regex("""\\begin\{(p|b|B|v|V)matrix\*\}(?:\[[lcr]\])?""")
private val starredMatrixEnd = Regex("""\\end\{(p|b|B|v|V)matrix\*\}""")
private val rcasesBegin = Regex("""\\begin\{rcases\}""")
private val rcasesEnd = Regex("""\\end\{rcases\}""")

private fun normalizeEnvironments(source: String): String = source
    .replace(starredEnvs) { "\\${it.groupValues[1]}{${it.groupValues[2]}}" }
    .replace(equationEnv, "")
    .replace(dcasesEnv) { "\\${it.groupValues[1]}{cases}" }
    .replace(subarrayEnv) { "\\${it.groupValues[1]}{array}" }
    .replace(starredMatrixBegin) { "\\begin{${it.groupValues[1]}matrix}" }
    .replace(starredMatrixEnd) { "\\end{${it.groupValues[1]}matrix}" }
    .replace(rcasesBegin, """\\left.\\begin{array}{ll}""")
    .replace(rcasesEnd, """\\end{array}\\right\\}""")

private val stripNoArgCommands = Regex("""\\(?:notag|nonumber)(?![A-Za-z])""")
private val simpleCommandAliases = listOf(
    Regex("""\\(?:bm|pmb)(?![A-Za-z])""") to """\boldsymbol""",
    Regex("""\\textnormal(?![A-Za-z])""") to """\textrm""",
    Regex("""\\(?:lvert|rvert)(?![A-Za-z])""") to "|",
    Regex("""\\coloneqq(?![A-Za-z])""") to ":=",
    Regex("""\\eqqcolon(?![A-Za-z])""") to "=:",
    Regex("""\\lcm(?![A-Za-z])""") to """\operatorname{lcm}""",
    Regex("""\\qed(?![A-Za-z])""") to """\blacksquare""",
    Regex("""\\enspace(?![A-Za-z])""") to """\ """,
    Regex("""\\ohm(?![A-Za-z])""") to """\Omega""",
    Regex("""\\angstrom(?![A-Za-z])""") to """\mathrm{\mathring{A}}"""
)

private fun normalizeCommands(source: String): String {
    var result = source.replace(stripNoArgCommands, "")
    result = replaceBraceCommand(result, "label") { _, _ -> "" }
    result = replaceBraceCommand(result, "tag") { starred, body ->
        if (starred) "\\quad \\text{$body}" else "\\quad (\\text{$body})"
    }
    result = replaceBraceCommand(result, "cancel") { _, body -> body }
    result = replaceBraceCommand(result, "bcancel") { _, body -> body }
    result = replaceBraceCommand(result, "xcancel") { _, body -> body }
    result = normalizeColorCommand(result)
    for ((pattern, replacement) in simpleCommandAliases) {
        result = result.replace(pattern) { replacement }
    }
    return result
}

private fun replaceBraceCommand(
    source: String,
    name: String,
    transform: (starred: Boolean, body: String) -> String
): String {
    val needle = "\\$name"
    if (!source.contains(needle)) return source
    return buildString(source.length) {
        var i = 0
        while (i < source.length) {
            if (source.startsWith(needle, i) && !isEscaped(source, i)) {
                var next = i + needle.length
                val starred = next < source.length && source[next] == '*'
                if (starred) next++
                if (!starred && next < source.length && source[next].isLetter()) {
                    append(source[i++])
                    continue
                }
                while (next < source.length && source[next] in " \t") next++
                if (next < source.length && source[next] == '{') {
                    val end = findMatchingBrace(source, next)
                    if (end != null) {
                        append(transform(starred, source.substring(next + 1, end - 1)))
                        i = end
                        continue
                    }
                }
            }
            append(source[i++])
        }
    }
}

/**
 * JLaTeXMath 0.2.0 supports \textcolor{color}{body}, not MathJax/KaTeX \color{color}{body}
 * or {\color{color} body}. Convert both forms safely.
 */
private fun normalizeColorCommand(source: String): String {
    if (!source.contains("\\color")) return source
    return buildString(source.length) {
        var i = 0
        while (i < source.length) {
            // Form 1: {\color{red} expr}
            if (source[i] == '{' && !isEscaped(source, i)) {
                var afterBrace = i + 1
                while (afterBrace < source.length && source[afterBrace] in " \t") afterBrace++
                if (source.startsWith("\\color", afterBrace) &&
                    (afterBrace + 6 >= source.length || !source[afterBrace + 6].isLetter())
                ) {
                    var argStart = afterBrace + 6
                    while (argStart < source.length && source[argStart] in " \t") argStart++
                    val colorEnd = if (argStart < source.length && source[argStart] == '{') findMatchingBrace(source, argStart) else null
                    val outerEnd = findMatchingBrace(source, i)
                    if (colorEnd != null && outerEnd != null && colorEnd < outerEnd) {
                        val color = source.substring(argStart + 1, colorEnd - 1).trim()
                        val body = source.substring(colorEnd, outerEnd - 1).trimStart()
                        append("\\textcolor{").append(color).append("}{").append(body).append('}')
                        i = outerEnd
                        continue
                    }
                }
            }
            // Form 2: \color{red}{expr}
            if (source.startsWith("\\color", i) && !isEscaped(source, i) &&
                (i + 6 >= source.length || !source[i + 6].isLetter())
            ) {
                var arg1 = i + 6
                while (arg1 < source.length && source[arg1] in " \t") arg1++
                val colorEnd = if (arg1 < source.length && source[arg1] == '{') findMatchingBrace(source, arg1) else null
                if (colorEnd != null) {
                    var arg2 = colorEnd
                    while (arg2 < source.length && source[arg2] in " \t") arg2++
                    val bodyEnd = if (arg2 < source.length && source[arg2] == '{') findMatchingBrace(source, arg2) else null
                    if (bodyEnd != null) {
                        val color = source.substring(arg1 + 1, colorEnd - 1).trim()
                        val body = source.substring(arg2 + 1, bodyEnd - 1)
                        append("\\textcolor{").append(color).append("}{").append(body).append('}')
                        i = bodyEnd
                        continue
                    }
                }
            }
            append(source[i++])
        }
    }
}

private val textGroupPattern = Regex("""\\(text|textrm|textnormal|mathrm|textbf|textit|mathsf|mathtt)\{([^{}]*)\}""")
private val micros = Regex("[μµ]")

private val mathUnicodeMap = mapOf(
    'μ' to "{\\mu}",
    'µ' to "{\\mu}",
    '×' to "\\times ",
    '÷' to "\\div ",
    '±' to "\\pm ",
    '∓' to "\\mp ",
    '≤' to "\\le ",
    '≥' to "\\ge ",
    '≠' to "\\ne ",
    '≈' to "\\approx ",
    '≡' to "\\equiv ",
    '∞' to "\\infty ",
    '∈' to "\\in ",
    '∉' to "\\notin ",
    '⊂' to "\\subset ",
    '⊆' to "\\subseteq ",
    '⊃' to "\\supset ",
    '⊇' to "\\supseteq ",
    '∪' to "\\cup ",
    '∩' to "\\cap ",
    '∅' to "\\emptyset ",
    '∀' to "\\forall ",
    '∃' to "\\exists ",
    '¬' to "\\neg ",
    '∧' to "\\land ",
    '∨' to "\\lor ",
    '→' to "\\to ",
    '←' to "\\leftarrow ",
    '↔' to "\\leftrightarrow ",
    '⇒' to "\\Rightarrow ",
    '⇐' to "\\Leftarrow ",
    '⇔' to "\\Leftrightarrow ",
    '↦' to "\\mapsto ",
    '·' to "\\cdot ",
    '…' to "\\ldots ",
    '°' to "^{\\circ}",
    '∂' to "\\partial ",
    '∇' to "\\nabla ",
    'α' to "\\alpha ",
    'β' to "\\beta ",
    'γ' to "\\gamma ",
    'δ' to "\\delta ",
    'ε' to "\\varepsilon ",
    'θ' to "\\theta ",
    'λ' to "\\lambda ",
    'π' to "\\pi ",
    'ρ' to "\\rho ",
    'σ' to "\\sigma ",
    'τ' to "\\tau ",
    'φ' to "\\varphi ",
    'ω' to "\\omega ",
    'Δ' to "\\Delta ",
    'Σ' to "\\Sigma ",
    'Π' to "\\Pi ",
    'Ω' to "\\Omega ",
    '＋' to "+",
    '－' to "-",
    '＝' to "=",
    '（' to "(",
    '）' to ")",
    '＜' to "<",
    '＞' to ">"
)

private fun normalizeMicroAndUnicode(source: String): String {
    val result = StringBuilder(source.length)
    var last = 0
    for (match in textGroupPattern.findAll(source)) {
        // Transform math-mode segment before this text group
        appendMathUnicode(result, source, last, match.range.first)
        // Inside text groups, only rewrite unsupported micro glyphs while keeping prose intact.
        val cmd = match.groupValues[1]
        val body = match.groupValues[2]
        if (!micros.containsMatchIn(body)) {
            result.append(match.value)
        } else {
            result.append(
                body.split(micros).joinToString("{\\mu}") { part ->
                    if (part.isEmpty()) "" else "\\$cmd{$part}"
                }
            )
        }
        last = match.range.last + 1
    }
    appendMathUnicode(result, source, last, source.length)
    return result.toString()
}

private fun appendMathUnicode(out: StringBuilder, source: String, from: Int, until: Int) {
    for (i in from until until) {
        val ch = source[i]
        val mapped = mathUnicodeMap[ch]
        if (mapped != null) out.append(mapped) else out.append(ch)
    }
}

private fun isEscaped(source: String, index: Int): Boolean {
    var backslashes = 0
    var at = index - 1
    while (at >= 0 && source[at] == '\\') { backslashes++; at-- }
    return backslashes % 2 == 1
}

private fun findMatchingBrace(source: String, openIndex: Int): Int? {
    if (openIndex >= source.length || source[openIndex] != '{') return null
    var depth = 0
    for (i in openIndex until source.length) {
        if (!isEscaped(source, i)) {
            if (source[i] == '{') depth++
            else if (source[i] == '}' && --depth == 0) return i + 1
        }
    }
    return null
}
