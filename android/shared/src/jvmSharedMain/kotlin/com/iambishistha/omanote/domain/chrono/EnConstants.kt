package com.iambishistha.omanote.domain.chrono

import java.util.regex.Pattern

/** Port of chrono-node 2.9.0 locales/en/constants.js (MIT, Wanasit Tanakitrungruang). Key order matters. */
internal object En {
    val WEEKDAY: LinkedHashMap<String, Int> = linkedMapOf(
        "sunday" to 0, "sun" to 0, "sun." to 0, "monday" to 1, "mon" to 1, "mon." to 1,
        "tuesday" to 2, "tue" to 2, "tue." to 2, "wednesday" to 3, "wed" to 3, "wed." to 3,
        "thursday" to 4, "thurs" to 4, "thurs." to 4, "thur" to 4, "thur." to 4, "thu" to 4, "thu." to 4,
        "friday" to 5, "fri" to 5, "fri." to 5, "saturday" to 6, "sat" to 6, "sat." to 6,
    )

    val FULL_MONTH: LinkedHashMap<String, Int> = linkedMapOf(
        "january" to 1, "february" to 2, "march" to 3, "april" to 4, "may" to 5, "june" to 6,
        "july" to 7, "august" to 8, "september" to 9, "october" to 10, "november" to 11, "december" to 12,
    )

    val MONTH: LinkedHashMap<String, Int> = LinkedHashMap(FULL_MONTH).apply {
        putAll(
            linkedMapOf(
                "jan" to 1, "jan." to 1, "feb" to 2, "feb." to 2, "mar" to 3, "mar." to 3, "apr" to 4, "apr." to 4,
                "jun" to 6, "jun." to 6, "jul" to 7, "jul." to 7, "aug" to 8, "aug." to 8, "sep" to 9, "sep." to 9,
                "sept" to 9, "sept." to 9, "oct" to 10, "oct." to 10, "nov" to 11, "nov." to 11, "dec" to 12, "dec." to 12,
            ),
        )
    }

    val INTEGER_WORD: LinkedHashMap<String, Int> = linkedMapOf(
        "one" to 1, "two" to 2, "three" to 3, "four" to 4, "five" to 5, "six" to 6,
        "seven" to 7, "eight" to 8, "nine" to 9, "ten" to 10, "eleven" to 11, "twelve" to 12,
    )

    val ORDINAL_WORD: LinkedHashMap<String, Int> = linkedMapOf(
        "first" to 1, "second" to 2, "third" to 3, "fourth" to 4, "fifth" to 5, "sixth" to 6, "seventh" to 7,
        "eighth" to 8, "ninth" to 9, "tenth" to 10, "eleventh" to 11, "twelfth" to 12, "thirteenth" to 13,
        "fourteenth" to 14, "fifteenth" to 15, "sixteenth" to 16, "seventeenth" to 17, "eighteenth" to 18,
        "nineteenth" to 19, "twentieth" to 20, "twenty first" to 21, "twenty-first" to 21, "twenty second" to 22,
        "twenty-second" to 22, "twenty third" to 23, "twenty-third" to 23, "twenty fourth" to 24, "twenty-fourth" to 24,
        "twenty fifth" to 25, "twenty-fifth" to 25, "twenty sixth" to 26, "twenty-sixth" to 26, "twenty seventh" to 27,
        "twenty-seventh" to 27, "twenty eighth" to 28, "twenty-eighth" to 28, "twenty ninth" to 29, "twenty-ninth" to 29,
        "thirtieth" to 30, "thirty first" to 31, "thirty-first" to 31,
    )

    private val TIME_UNIT_NO_ABBR: LinkedHashMap<String, String> = linkedMapOf(
        "second" to "second", "seconds" to "second", "minute" to "minute", "minutes" to "minute",
        "hour" to "hour", "hours" to "hour", "day" to "day", "days" to "day", "week" to "week", "weeks" to "week",
        "month" to "month", "months" to "month", "quarter" to "quarter", "quarters" to "quarter",
        "year" to "year", "years" to "year",
    )

    val TIME_UNIT: LinkedHashMap<String, String> = linkedMapOf(
        "s" to "second", "sec" to "second", "second" to "second", "seconds" to "second",
        "m" to "minute", "min" to "minute", "mins" to "minute", "minute" to "minute", "minutes" to "minute",
        "h" to "hour", "hr" to "hour", "hrs" to "hour", "hour" to "hour", "hours" to "hour",
        "d" to "day", "day" to "day", "days" to "day", "w" to "week", "week" to "week", "weeks" to "week",
        "mo" to "month", "mon" to "month", "mos" to "month", "month" to "month", "months" to "month",
        "qtr" to "quarter", "quarter" to "quarter", "quarters" to "quarter",
        "y" to "year", "yr" to "year", "year" to "year", "years" to "year",
    ).apply { putAll(TIME_UNIT_NO_ABBR) }

    val NUMBER_PATTERN = "(?:${matchAnyPattern(INTEGER_WORD.keys)}|[0-9]+|[0-9]+\\.[0-9]+|half(?:\\s{0,2}an?)?|an?\\b(?:\\s{0,2}few)?|few|several|the|a?\\s{0,2}couple\\s{0,2}(?:of)?)"

    fun parseNumberPattern(match: String): Double {
        val num = match.lowercase()
        INTEGER_WORD[num]?.let { return it.toDouble() }
        if (num == "a" || num == "an" || num == "the") return 1.0
        if ("few" in num) return 3.0
        if ("half" in num) return 0.5
        if ("couple" in num) return 2.0
        if ("several" in num) return 7.0
        return jsParseFloat(num)
    }

    val ORDINAL_NUMBER_PATTERN = "(?:${matchAnyPattern(ORDINAL_WORD.keys)}|[0-9]{1,2}(?:st|nd|rd|th)?)"

    fun parseOrdinalNumberPattern(match: String): Int {
        val num = match.lowercase()
        ORDINAL_WORD[num]?.let { return it }
        return jsParseInt(num.replace(Regex("(?:st|nd|rd|th)$", RegexOption.IGNORE_CASE), ""))
    }

    const val YEAR_PATTERN = "(?:[1-9][0-9]{0,3}\\s{0,2}(?:BE|AD|BC|BCE|CE)|[1-2][0-9]{3}|[5-9][0-9]|2[0-5])"

    fun parseYear(input: String): Int {
        var match = input
        if (Regex("BE", RegexOption.IGNORE_CASE).containsMatchIn(match)) {
            match = match.replaceFirst(Regex("BE", RegexOption.IGNORE_CASE), "")
            return jsParseInt(match) - 543
        }
        if (Regex("BCE?", RegexOption.IGNORE_CASE).containsMatchIn(match)) {
            match = match.replaceFirst(Regex("BCE?", RegexOption.IGNORE_CASE), "")
            return -jsParseInt(match)
        }
        if (Regex("(AD|CE)", RegexOption.IGNORE_CASE).containsMatchIn(match)) {
            match = match.replaceFirst(Regex("(AD|CE)", RegexOption.IGNORE_CASE), "")
            return jsParseInt(match)
        }
        return findMostLikelyADYear(jsParseInt(match))
    }

    private val SINGLE_TIME_UNIT_PATTERN = "($NUMBER_PATTERN)\\s{0,3}(${matchAnyPattern(TIME_UNIT.keys)})"
    private val SINGLE_TIME_UNIT_REGEX: Pattern = Pattern.compile(SINGLE_TIME_UNIT_PATTERN, Pattern.CASE_INSENSITIVE)
    private val SINGLE_TIME_UNIT_NO_ABBR_PATTERN = "($NUMBER_PATTERN)\\s{0,3}(${matchAnyPattern(TIME_UNIT_NO_ABBR.keys)})"
    private const val TIME_UNIT_CONNECTOR_PATTERN = "\\s{0,5},?(?:\\s*and)?\\s{0,5}"

    val TIME_UNITS_PATTERN = repeatedTimeunitPattern("(?:(?:about|around)\\s{0,3})?", SINGLE_TIME_UNIT_PATTERN, TIME_UNIT_CONNECTOR_PATTERN)
    val TIME_UNITS_NO_ABBR_PATTERN = repeatedTimeunitPattern("(?:(?:about|around)\\s{0,3})?", SINGLE_TIME_UNIT_NO_ABBR_PATTERN, TIME_UNIT_CONNECTOR_PATTERN)

    fun parseDuration(timeunitText: String): Map<String, Double>? {
        val fragments = LinkedHashMap<String, Double>()
        var remaining = timeunitText
        var m = SINGLE_TIME_UNIT_REGEX.matcher(remaining)
        while (m.find()) {
            val whole = m.group(0)
            if (!Regex("^[a-zA-Z]+$").matches(whole)) {
                fragments[TIME_UNIT[m.group(2).lowercase()]!!] = parseNumberPattern(m.group(1))
            }
            remaining = remaining.substring(minOf(whole.length, remaining.length)).trim()
            m = SINGLE_TIME_UNIT_REGEX.matcher(remaining)
        }
        return fragments.ifEmpty { null }
    }
}

/** JavaScript's parseInt(s, 10): optional whitespace and sign, then leading digits. NaN becomes Int.MIN_VALUE. */
internal fun jsParseInt(s: String): Int {
    val m = Regex("""^\s*([+-]?\d+)""").find(s) ?: return Int.MIN_VALUE
    return m.groupValues[1].toBigInteger().toInt()
}

/** JavaScript's parseFloat: the longest leading decimal number. */
internal fun jsParseFloat(s: String): Double {
    val m = Regex("""^\s*([+-]?(?:\d+\.?\d*|\.\d+)(?:[eE][+-]?\d+)?)""").find(s) ?: return Double.NaN
    return m.groupValues[1].toDouble()
}
