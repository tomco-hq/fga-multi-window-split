package io.github.fate_grand_automata.scripts.modules

private val critPercentPattern = Regex("""(\d{1,3})\s*%""")

/**
 * The crit chance in OCR text from the top of a command card, such as "20%", or null when the text
 * holds no number followed by a % sign. Crit chance can't go past 100%, so bigger numbers are misreads.
 */
internal fun parseCritPercent(text: String): Int? = critPercentPattern
    .findAll(text)
    .mapNotNull { it.groupValues[1].toIntOrNull() }
    .firstOrNull { it in 0..100 }
