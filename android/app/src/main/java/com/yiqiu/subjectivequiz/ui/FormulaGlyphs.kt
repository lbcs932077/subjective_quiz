package com.yiqiu.subjectivequiz.ui

/** Adapt unsupported Unicode glyphs only at the formula drawing boundary. */
internal fun formulaDrawingSource(latex: String): String {
    val text = Regex("""\\(text|textrm|textnormal|mathrm)\{([^{}]*)\}""")
    val micros = Regex("[μµ]")
    return text.replace(latex) { match ->
        val body = match.groupValues[2]
        if (!micros.containsMatchIn(body)) match.value
        else body.split(micros).joinToString("{\\mu}") { part ->
            if (part.isEmpty()) "" else "\\${match.groupValues[1]}{$part}"
        }
    }.replace(micros) { "{\\mu}" }
}
