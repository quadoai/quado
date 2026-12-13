package com.quadrant.core.assist

/**
 * Speech recognisers write numbers as words ("call the dentist at three thirty pm"); Quado reads
 * times and dates from digits. This turns spoken numbers into the way they'd be typed, before the
 * words reach the composer: "three thirty pm" → "3:30pm", "the twenty first" → "the 21st",
 * "fifteen minutes" → "15 minutes". "One" is left alone unless it's clearly a number ("no one",
 * "the one with" stay as they are).
 */
object SpokenNumbers {
    private val UNITS = mapOf(
        "zero" to 0, "one" to 1, "two" to 2, "three" to 3, "four" to 4, "five" to 5, "six" to 6, "seven" to 7, "eight" to 8, "nine" to 9,
        "ten" to 10, "eleven" to 11, "twelve" to 12, "thirteen" to 13, "fourteen" to 14, "fifteen" to 15, "sixteen" to 16,
        "seventeen" to 17, "eighteen" to 18, "nineteen" to 19,
    )
    private val TENS = mapOf("twenty" to 20, "thirty" to 30, "forty" to 40, "fifty" to 50, "sixty" to 60, "seventy" to 70, "eighty" to 80, "ninety" to 90)
    private val ORDINALS = mapOf(
        "first" to 1, "second" to 2, "third" to 3, "fourth" to 4, "fifth" to 5, "sixth" to 6, "seventh" to 7, "eighth" to 8, "ninth" to 9,
        "tenth" to 10, "eleventh" to 11, "twelfth" to 12, "thirteenth" to 13, "fourteenth" to 14, "fifteenth" to 15, "sixteenth" to 16,
        "seventeenth" to 17, "eighteenth" to 18, "nineteenth" to 19, "twentieth" to 20, "thirtieth" to 30,
    )
    /** Words that make a lone "one" a number: "one pm", "at one", "one hour". */
    private val COUNTED = Regex("""^(?:am|pm|a\.?m\.?|p\.?m\.?|o'?clock|hours?|minutes?|mins?|days?|weeks?|months?|years?|times?|more|of|thirty|fifteen|forty|forty five|oh)$""")
    private val LEADS = setOf("at", "by", "for", "until", "till", "from", "to", "every", "in", "about", "around", "number", "page", "chapter")

    private fun suffix(n: Int) = when { n % 100 in 11..13 -> "th"; n % 10 == 1 -> "st"; n % 10 == 2 -> "nd"; n % 10 == 3 -> "rd"; else -> "th" }

    fun toDigits(text: String): String {
        if (text.isBlank()) return text
        val words = text.trim().split(Regex("""\s+""")).toMutableList()
        val out = ArrayList<String>()
        var i = 0
        while (i < words.size) {
            val w = words[i].lowercase()
            // Ordinals, alone or after a ten: "third", "twenty first".
            val tens = TENS[w]
            val nextOrd = words.getOrNull(i + 1)?.lowercase()?.let { ORDINALS[it] }
            if (tens != null && nextOrd != null && nextOrd < 10) { val n = tens + nextOrd; out += "$n${suffix(n)}"; i += 2; continue }
            ORDINALS[w]?.let { n ->
                // "second" is too often a moment ("one second") to change unless a date is near.
                val prev = out.lastOrNull()?.lowercase()
                val dateish = prev == "the" || prev in MONTHS || words.getOrNull(i + 1)?.lowercase() == "of"
                if (w != "second" || dateish) { out += "$n${suffix(n)}"; i++; return@let }
                out += words[i]; i++
            }?.let { continue }
            // Cardinal runs: "twenty five", "one hundred and five", "nineteen". "Three thirty" is
            // two numbers (a time), so a ten only joins a run that has no units or tens yet.
            if (UNITS.containsKey(w) || TENS.containsKey(w)) {
                var j = i
                var current = 0
                while (j < words.size) {
                    val x = words[j].lowercase()
                    val inHundred = current % 100
                    val joined = when {
                        TENS.containsKey(x) && inHundred == 0 && (j == i || current >= 100) -> { current += TENS[x]!!; true }
                        UNITS.containsKey(x) && (j == i || (current >= 100 && inHundred == 0) || (inHundred >= 20 && inHundred % 10 == 0 && UNITS[x]!! in 1..9)) -> { current += UNITS[x]!!; true }
                        x == "hundred" && current in 1..9 -> { current *= 100; true }
                        x == "and" && current >= 100 && inHundred == 0 && words.getOrNull(j + 1)?.lowercase()?.let { UNITS.containsKey(it) || TENS.containsKey(it) } == true -> true
                        else -> false
                    }
                    if (!joined) break
                    j++
                }
                // A lone "one" stays a word unless something around it makes it a count or a time.
                val after = words.getOrNull(j)?.lowercase().orEmpty()
                val before = out.lastOrNull()?.lowercase().orEmpty()
                if (j - i == 1 && w == "one" && !COUNTED.containsMatchIn(after) && before !in LEADS) { out += words[i]; i++; continue }
                out += current.toString()
                i = j
                continue
            }
            out += words[i]
            i++
        }
        var s = out.joinToString(" ")
        // Times: "3 30 pm" → "3:30pm", "3 pm" → "3pm", "at 3 30" → "at 3:30", "3 oh 5" → "3:05", "3 o'clock" → "3:00".
        s = s.replace(Regex("""\b(a|p)\.? ?m\b\.?""", RegexOption.IGNORE_CASE)) { "${it.groupValues[1].lowercase()}m" }
        s = s.replace(Regex("""\b(\d{1,2}) oh (\d)\b""")) { "${it.groupValues[1]}:0${it.groupValues[2]}" }
        s = s.replace(Regex("""\b(\d{1,2}) (\d{2}) ?(am|pm)\b""")) { "${it.groupValues[1]}:${it.groupValues[2]}${it.groupValues[3]}" }
        s = s.replace(Regex("""\b(at|by|from|until|till|to) (\d{1,2}) ([0-5]\d)\b""")) { "${it.groupValues[1]} ${it.groupValues[2]}:${it.groupValues[3]}" }
        s = s.replace(Regex("""\b(\d{1,2}) ?(am|pm)\b""")) { "${it.groupValues[1]}${it.groupValues[2]}" }
        s = s.replace(Regex("""\b(\d{1,2}) o'?clock\b""", RegexOption.IGNORE_CASE)) { "${it.groupValues[1]}:00" }
        return s
    }

    private val MONTHS = setOf("january", "february", "march", "april", "may", "june", "july", "august", "september", "october", "november", "december")

    /** Dictated words as a person would type them: digits for numbers and times, a capital to start. */
    fun tidy(text: String): String = toDigits(text).trim().replaceFirstChar { it.uppercase() }
}
