package com.iambishistha.omanote.domain.chrono

import java.util.regex.Pattern

/**
 * Port of chrono-node 2.9.0's parsers used by the English casual configuration
 * (MIT, Wanasit Tanakitrungruang). Structure and names follow the JavaScript files.
 */

/** A regex match whose index the parser may move, as chrono's parsers do with `match.index`. */
internal class Match(var index: Int, val groups: MutableList<String?>) {
    operator fun get(i: Int): String? = groups.getOrNull(i)
    val text: String get() = groups[0]!!
}

internal class Context(val text: String, refDate: JsDate, val forwardDate: Boolean) {
    val reference = Reference(refDate)
    val refDate: JsDate get() = reference.instant

    fun components(known: Map<String, Int>? = null) = Components(reference, known)

    fun result(index: Int, text: String, start: Components? = null, end: Components? = null) = Result(reference, index, text, start, end)

    fun result(index: Int, endIndex: Int) = result(index, text.substring(index, endIndex))
}

internal interface Parser {
    fun pattern(context: Context): Pattern
    /** A [Result], [Components], a known-components map, or null. */
    fun extract(context: Context, match: Match): Any?
}

private const val I = Pattern.CASE_INSENSITIVE

internal abstract class WordBoundaryParser : Parser {
    abstract fun innerPattern(context: Context): String
    abstract fun innerExtract(context: Context, match: Match): Any?

    private var cachedInner: String? = null
    private var cachedPattern: Pattern? = null

    override fun pattern(context: Context): Pattern {
        val inner = innerPattern(context)
        if (inner != cachedInner) {
            cachedInner = inner
            cachedPattern = Pattern.compile("(\\W|^)$inner", I)
        }
        return cachedPattern!!
    }

    override fun extract(context: Context, match: Match): Any? {
        val header = match[1] ?: ""
        match.index += header.length
        match.groups[0] = match.text.substring(header.length)
        for (i in 2 until match.groups.size) match.groups[i - 1] = match.groups[i]
        return innerExtract(context, match)
    }
}

// ------------------------------------------------------------------ ENYearMonthDayParser

internal class YearMonthDayParser : WordBoundaryParser() {
    override fun innerPattern(context: Context) =
        "([0-9]{4})[-\\.\\/\\s](?:(${matchAnyPattern(En.MONTH.keys)})|([0-9]{1,2}))[-\\.\\/\\s]([0-9]{1,2})(?=\\W|$)"

    override fun innerExtract(context: Context, match: Match): Any? {
        val year = jsParseInt(match[1]!!)
        var day = jsParseInt(match[4]!!)
        var month = match[3]?.let { jsParseInt(it) } ?: En.MONTH[match[2]!!.lowercase()]!!
        if (month < 1 || month > 12) {
            if (day in 1..12) {
                val t = month; month = day; day = t
            }
        }
        if (day < 1 || day > 31) return null
        return mapOf("day" to day, "month" to month, "year" to year)
    }
}

// ------------------------------------------------------------------ ISOFormatParser

internal class IsoFormatParser : WordBoundaryParser() {
    override fun innerPattern(context: Context) =
        "([0-9]{4})\\-([0-9]{1,2})\\-([0-9]{1,2})(?:T([0-9]{1,2}):([0-9]{1,2})(?::([0-9]{1,2})(?:\\.(\\d{1,4}))?)?(Z|([+-]\\d{2}):?(\\d{2})?)?)?(?=\\W|$)"

    override fun innerExtract(context: Context, match: Match): Any {
        val c = context.components(mapOf("year" to jsParseInt(match[1]!!), "month" to jsParseInt(match[2]!!), "day" to jsParseInt(match[3]!!)))
        if (match[4] != null) {
            c.assign("hour", jsParseInt(match[4]!!))
            c.assign("minute", jsParseInt(match[5]!!))
            match[6]?.let { c.assign("second", jsParseInt(it)) }
            match[7]?.let { c.assign("millisecond", jsParseInt(it)) }
            if (match[8] != null) {
                var offset = 0
                match[9]?.let { h ->
                    val minuteOffset = match[10]?.let { jsParseInt(it) } ?: 0
                    offset = jsParseInt(h) * 60
                    offset = if (offset < 0) offset - minuteOffset else offset + minuteOffset
                }
                c.assign("timezoneOffset", offset)
            }
        }
        return c
    }
}

// ------------------------------------------------------------------ SlashDateFormatParser (little endian = false)

internal class SlashDateFormatParser : Parser {
    private val pattern = Pattern.compile("([^\\d]|^)([0-3]{0,1}[0-9]{1})[\\/\\.\\-]([0-3]{0,1}[0-9]{1})(?:[\\/\\.\\-]([0-9]{4}|[0-9]{2}))?(\\W|$)", I)

    override fun pattern(context: Context) = pattern

    override fun extract(context: Context, match: Match): Any? {
        val index = match.index + match[1]!!.length
        val indexEnd = match.index + match.text.length - match[5]!!.length
        if (index > 0 && Regex("\\d/?$").containsMatchIn(context.text.substring(0, index))) return null
        if (indexEnd < context.text.length && Regex("^/?\\d").containsMatchIn(context.text.substring(indexEnd))) return null
        val text = context.text.substring(index, indexEnd)
        if (Regex("^\\d\\.\\d$").containsMatchIn(text) || Regex("^\\d\\.\\d{1,2}\\.\\d{1,2}\\s*$").containsMatchIn(text)) return null
        if (match[4] == null && text.indexOf('/') < 0) return null
        val result = context.result(index, text)
        var month = jsParseInt(match[2]!!)
        var day = jsParseInt(match[3]!!)
        if (month < 1 || month > 12) {
            if (month > 12) {
                if (day in 1..12 && month <= 31) {
                    val t = day; day = month; month = t
                } else {
                    return null
                }
            }
        }
        if (day < 1 || day > 31) return null
        result.start.assign("day", day)
        result.start.assign("month", month)
        if (match[4] != null) {
            result.start.assign("year", findMostLikelyADYear(jsParseInt(match[4]!!)))
        } else {
            result.start.imply("year", findYearClosestToRef(context.refDate, day, month))
        }
        return result
    }
}

// ------------------------------------------------------------------ ENTimeUnitWithinFormatParser (strict = false)

internal class TimeUnitWithinFormatParser : WordBoundaryParser() {
    override fun innerPattern(context: Context): String {
        val optional = if (context.forwardDate) "?" else ""
        return "(?:(?:within|in|for)\\s*)$optional(?:(?:about|around|roughly|approximately|just)\\s*(?:~\\s*)?)?(${En.TIME_UNITS_PATTERN})(?=\\W|$)"
    }

    override fun innerExtract(context: Context, match: Match): Any? {
        if (Regex("^for\\s*the\\s*\\w+").containsMatchIn(match.text)) return null
        val units = En.parseDuration(match[1]!!) ?: return null
        return Components.createRelativeFromReference(context.reference, units)
    }
}

// ------------------------------------------------------------------ ENMonthNameLittleEndianParser

internal class MonthNameLittleEndianParser : WordBoundaryParser() {
    override fun innerPattern(context: Context) =
        "(?:on\\s{0,3})?(${En.ORDINAL_NUMBER_PATTERN})(?:\\s{0,3}(?:to|\\-|\\–|until|through|till)?\\s{0,3}(${En.ORDINAL_NUMBER_PATTERN}))?" +
            "(?:-|/|\\s{0,3}(?:of)?\\s{0,3})(${matchAnyPattern(En.MONTH.keys)})(?:(?:-|/|,?\\s{0,3})(${En.YEAR_PATTERN}(?!\\w)))?(?=\\W|$)"

    override fun innerExtract(context: Context, match: Match): Any? {
        val result = context.result(match.index, match.text)
        val month = En.MONTH[match[3]!!.lowercase()]!!
        val day = En.parseOrdinalNumberPattern(match[1]!!)
        if (day > 31) {
            match.index += match[1]!!.length
            return null
        }
        result.start.assign("month", month)
        result.start.assign("day", day)
        if (match[4] != null) result.start.assign("year", En.parseYear(match[4]!!))
        else result.start.imply("year", findYearClosestToRef(context.refDate, day, month))
        match[2]?.let {
            result.end = result.start.clone()
            result.end!!.assign("day", En.parseOrdinalNumberPattern(it))
        }
        return result
    }
}

// ------------------------------------------------------------------ ENMonthNameMiddleEndianParser (shouldSkipYearLikeDate = false)

internal class MonthNameMiddleEndianParser : WordBoundaryParser() {
    override fun innerPattern(context: Context) =
        "(${matchAnyPattern(En.MONTH.keys)})(?:-|/|\\s*,?\\s*)(${En.ORDINAL_NUMBER_PATTERN})(?!\\s*(?:am|pm))\\s*" +
            "(?:(?:to|\\-)\\s*(${En.ORDINAL_NUMBER_PATTERN})\\s*)?(?:(?:-|/|\\s*,\\s*|\\s+)(${En.YEAR_PATTERN}))?(?=\\W|$)(?!\\:\\d)"

    override fun innerExtract(context: Context, match: Match): Any? {
        val month = En.MONTH[match[1]!!.lowercase()]!!
        val day = En.parseOrdinalNumberPattern(match[2]!!)
        if (day > 31) return null
        val c = context.components(mapOf("day" to day, "month" to month))
        if (match[4] != null) c.assign("year", En.parseYear(match[4]!!))
        else c.imply("year", findYearClosestToRef(context.refDate, day, month))
        val to = match[3] ?: return c
        val result = context.result(match.index, match.text)
        result.start = c
        result.end = c.clone().also { it.assign("day", En.parseOrdinalNumberPattern(to)) }
        return result
    }
}

// ------------------------------------------------------------------ ENWeekdayParser

internal class WeekdayParser : WordBoundaryParser() {
    override fun innerPattern(context: Context) =
        "(?:(?:\\,|\\(|\\（)\\s*)?(?:on\\s*?)?(?:(this|last|past|next)\\s*)?(${matchAnyPattern(En.WEEKDAY.keys)}|weekend|weekday)" +
            "(?:\\s*(?:\\,|\\)|\\）))?(?:\\s*(this|last|past|next)\\s*week)?(?=\\W|$)"

    override fun innerExtract(context: Context, match: Match): Any? {
        val word = (match[1] ?: match[3] ?: "").lowercase()
        val modifier = when (word) {
            "last", "past" -> "last"
            "next" -> "next"
            "this" -> "this"
            else -> null
        }
        val weekdayWord = match[2]!!.lowercase()
        val weekday = En.WEEKDAY[weekdayWord] ?: when (weekdayWord) {
            "weekend" -> if (modifier == "last") 0 else 6
            "weekday" -> {
                val ref = context.reference.dateWithAdjustedTimezone().getDay()
                if (ref == 0 || ref == 6) {
                    if (modifier == "last") 5 else 1
                } else {
                    var w = ref - 1
                    w = if (modifier == "last") w - 1 else w + 1
                    (w % 5) + 1
                }
            }
            else -> return null
        }
        return createParsingComponentsAtWeekday(context.reference, weekday, modifier)
    }
}

// ------------------------------------------------------------------ ENSlashMonthFormatParser

internal class SlashMonthFormatParser : WordBoundaryParser() {
    override fun innerPattern(context: Context) = "([0-9]|0[1-9]|1[012])/([0-9]{4})"

    override fun innerExtract(context: Context, match: Match): Any =
        context.components().imply("day", 1).assign("month", jsParseInt(match[1]!!)).assign("year", jsParseInt(match[2]!!))
}

// ------------------------------------------------------------------ ENTimeExpressionParser (strict = false)

internal class TimeExpressionParser : Parser {
    private val primary = Pattern.compile(
        "(^|\\s|T|\\b)(?:(?:at|from)\\s*)??(\\d{1,4})(?:(?:\\.|:|：)(\\d{1,2})(?:(?::|：)(\\d{2})(?:\\.(\\d{1,6}))?)?)?" +
            "(?:\\s*(a\\.m\\.|p\\.m\\.|am?|pm?))?" +
            "(?:\\s*(?:o\\W*clock|at\\s*night|in\\s*the\\s*(?:morning|afternoon)))?(?!/)(?=\\W|$)",
        I,
    )
    private val following = Pattern.compile(
        "^(\\s*(?:\\-|\\–|\\~|\\〜|to|until|through|till|\\?)\\s*)(\\d{1,4})(?:(?:\\.|\\:|\\：)(\\d{1,2})(?:(?:\\.|\\:|\\：)(\\d{1,2})(?:\\.(\\d{1,6}))?)?)?" +
            "(?:\\s*(a\\.m\\.|p\\.m\\.|am?|pm?))?(?!/)(?=\\W|$)",
        I,
    )

    override fun pattern(context: Context) = primary

    override fun extract(context: Context, match: Match): Any? {
        val start = extractPrimary(context, match)
        if (start == null) {
            match.index += if (Regex("^\\d{4}").containsMatchIn(match.text)) 4 else match.text.length
            return null
        }
        val index = match.index + match[1]!!.length
        val text = match.text.substring(match[1]!!.length)
        val result = context.result(index, text, start)
        match.index += match.text.length
        val remaining = context.text.substring(minOf(match.index, context.text.length))
        val m = following.matcher(remaining)
        val followingMatch = if (m.find()) Match(m.start(), (0..m.groupCount()).map { m.group(it) }.toMutableList()) else null
        if (Regex("^\\d{3,4}").containsMatchIn(text) && followingMatch != null) {
            if (Regex("^\\s*([+-])\\s*\\d{2,4}$").containsMatchIn(followingMatch.text)) return null
            if (Regex("^\\s*([+-])\\s*\\d{2}\\W\\d{2}").containsMatchIn(followingMatch.text)) return null
        }
        if (followingMatch == null || Regex("^\\s*([+-])\\s*\\d{3,4}$").containsMatchIn(followingMatch.text)) {
            return checkWithoutFollowing(result)
        }
        result.end = extractFollowing(context, followingMatch, result)
        if (result.end != null) result.text += followingMatch.text
        return checkWithFollowing(result)
    }

    private fun extractPrimary(context: Context, match: Match): Components? {
        val c = context.components()
        var minute = 0
        var meridiem: Int? = null
        var hour = jsParseInt(match[2]!!)
        if (hour > 100) {
            if (match[2]!!.length == 4 && match[3] == null && match[6] == null) return null
            if (match[3] != null) return null
            minute = hour % 100
            hour /= 100
        }
        if (hour > 24) return null
        if (match[3] != null) {
            if (match[3]!!.length == 1 && match[6] == null) return null
            minute = jsParseInt(match[3]!!)
        }
        if (minute >= 60) return null
        if (hour > 12) meridiem = Meridiem.PM
        match[6]?.let { ampmText ->
            if (hour > 12) return null
            val ampm = ampmText[0].lowercaseChar()
            if (ampm == 'a') {
                meridiem = Meridiem.AM
                if (hour == 12) hour = 0
            }
            if (ampm == 'p') {
                meridiem = Meridiem.PM
                if (hour != 12) hour += 12
            }
        }
        c.assign("hour", hour)
        c.assign("minute", minute)
        if (meridiem != null) c.assign("meridiem", meridiem!!) else c.imply("meridiem", if (hour < 12) Meridiem.AM else Meridiem.PM)
        match[5]?.let {
            val ms = jsParseInt(it.substring(0, minOf(3, it.length)))
            if (ms >= 1000) return null
            c.assign("millisecond", ms)
        }
        match[4]?.let {
            val second = jsParseInt(it)
            if (second >= 60) return null
            c.assign("second", second)
        }
        // ENTimeExpressionParser additions.
        val whole = match.text
        if (whole.endsWith("night")) {
            val h = c.get("hour")!!
            if (h in 6 until 12) {
                c.assign("hour", h + 12); c.assign("meridiem", Meridiem.PM)
            } else if (h < 6) {
                c.assign("meridiem", Meridiem.AM)
            }
        }
        if (whole.endsWith("afternoon")) {
            c.assign("meridiem", Meridiem.PM)
            val h = c.get("hour")!!
            if (h in 0..6) c.assign("hour", h + 12)
        }
        if (whole.endsWith("morning")) {
            c.assign("meridiem", Meridiem.AM)
            val h = c.get("hour")!!
            if (h < 12) c.assign("hour", h)
        }
        return c
    }

    private fun extractFollowing(context: Context, match: Match, result: Result): Components? {
        val c = context.components()
        match[5]?.let {
            val ms = jsParseInt(it.substring(0, minOf(3, it.length)))
            if (ms >= 1000) return null
            c.assign("millisecond", ms)
        }
        match[4]?.let {
            val second = jsParseInt(it)
            if (second >= 60) return null
            c.assign("second", second)
        }
        var hour = jsParseInt(match[2]!!)
        var minute = 0
        var meridiem = -1
        if (match[3] != null) {
            minute = jsParseInt(match[3]!!)
        } else if (hour > 100) {
            minute = hour % 100
            hour /= 100
        }
        if (minute >= 60 || hour > 24) return null
        if (hour >= 12) meridiem = Meridiem.PM
        match[6]?.let { ampmText ->
            if (hour > 12) return null
            val ampm = ampmText[0].lowercaseChar()
            if (ampm == 'a') {
                meridiem = Meridiem.AM
                if (hour == 12) {
                    hour = 0
                    if (!c.isCertain("day")) c.imply("day", c.get("day")!! + 1)
                }
            }
            if (ampm == 'p') {
                meridiem = Meridiem.PM
                if (hour != 12) hour += 12
            }
            if (!result.start.isCertain("meridiem")) {
                if (meridiem == Meridiem.AM) {
                    result.start.imply("meridiem", Meridiem.AM)
                    if (result.start.get("hour") == 12) result.start.assign("hour", 0)
                } else {
                    result.start.imply("meridiem", Meridiem.PM)
                    if (result.start.get("hour") != 12) result.start.assign("hour", result.start.get("hour")!! + 12)
                }
            }
        }
        c.assign("hour", hour)
        c.assign("minute", minute)
        if (meridiem >= 0) {
            c.assign("meridiem", meridiem)
        } else {
            val startAtPm = result.start.isCertain("meridiem") && result.start.get("hour")!! > 12
            if (startAtPm) {
                if (result.start.get("hour")!! - 12 > hour) {
                    c.imply("meridiem", Meridiem.AM)
                } else if (hour <= 12) {
                    c.assign("hour", hour + 12); c.assign("meridiem", Meridiem.PM)
                }
            } else if (hour > 12) {
                c.imply("meridiem", Meridiem.PM)
            } else {
                c.imply("meridiem", Meridiem.AM)
            }
        }
        if (c.date().time < result.start.date().time) c.imply("day", c.get("day")!! + 1)
        return c
    }

    private fun checkWithoutFollowing(result: Result): Result? {
        if (Regex("^\\d$").containsMatchIn(result.text)) return null
        if (Regex("^\\d\\d\\d+$").containsMatchIn(result.text)) return null
        if (Regex("\\d[apAP]$").containsMatchIn(result.text)) return null
        Regex("[^\\d:.](\\d[\\d.]+)$").find(result.text)?.let { m ->
            val ending = m.groupValues[1]
            if ("." in ending && !Regex("\\d(\\.\\d{2})+$").containsMatchIn(ending)) return null
            if (jsParseInt(ending) > 24) return null
        }
        return result
    }

    private fun checkWithFollowing(result: Result): Result? {
        if (Regex("^\\d+-\\d+$").containsMatchIn(result.text)) return null
        Regex("[^\\d:.](\\d[\\d.]+)\\s*-\\s*(\\d[\\d.]+)$").find(result.text)?.let { m ->
            val starting = m.groupValues[1]
            val ending = m.groupValues[2]
            if ("." in ending && !Regex("\\d(\\.\\d{2})+$").containsMatchIn(ending)) return null
            if (jsParseInt(ending) > 24 || jsParseInt(starting) > 24) return null
        }
        return result
    }
}

// ------------------------------------------------------------------ ENTimeUnitAgoFormatParser / ENTimeUnitLaterFormatParser (strict = false)

internal class TimeUnitAgoFormatParser : WordBoundaryParser() {
    override fun innerPattern(context: Context) = "(${En.TIME_UNITS_PATTERN})\\s{0,5}(?:ago|before|earlier)(?=\\W|$)"

    override fun innerExtract(context: Context, match: Match): Any? {
        val duration = En.parseDuration(match[1]!!) ?: return null
        return Components.createRelativeFromReference(context.reference, reverseDuration(duration))
    }
}

internal class TimeUnitLaterFormatParser : WordBoundaryParser() {
    override fun innerPattern(context: Context) = "(${En.TIME_UNITS_PATTERN})\\s{0,5}(?:later|after|from now|henceforth|forward|out)(?=(?:\\W|$))"

    override fun innerExtract(context: Context, match: Match): Any? {
        val duration = En.parseDuration(match[1]!!) ?: return null
        return Components.createRelativeFromReference(context.reference, duration)
    }
}

// ------------------------------------------------------------------ ENCasualDateParser / ENCasualTimeParser

internal class CasualDateParser : WordBoundaryParser() {
    override fun innerPattern(context: Context) = "(now|today|tonight|tomorrow|overmorrow|tmr|tmrw|yesterday|last\\s*night)(?=\\W|$)"

    override fun innerExtract(context: Context, match: Match): Any {
        var target = context.refDate
        val lower = match.text.lowercase()
        var c = context.components()
        when (lower) {
            "now" -> c = Casual.now(context.reference)
            "today" -> c = Casual.today(context.reference)
            "yesterday" -> c = Casual.theDayAfter(context.reference, -1)
            "tomorrow", "tmr", "tmrw" -> c = Casual.theDayAfter(context.reference, 1)
            "tonight" -> c = Casual.tonight(context.reference)
            "overmorrow" -> c = Casual.theDayAfter(context.reference, 2)
            else -> if (Regex("last\\s*night").containsMatchIn(lower)) {
                if (target.getHours() > 6) {
                    val previous = target.copy()
                    previous.setDate(previous.getDate() - 1)
                    target = previous
                }
                assignSimilarDate(c, target)
                c.imply("hour", 0)
            }
        }
        return c
    }
}

internal class CasualTimeParser : WordBoundaryParser() {
    override fun innerPattern(context: Context) = "(?:this)?\\s{0,3}(morning|afternoon|evening|night|midnight|midday|noon)(?=\\W|$)"

    override fun innerExtract(context: Context, match: Match): Any? = when (match[1]!!.lowercase()) {
        "afternoon" -> Casual.afternoon(context.reference)
        "evening", "night" -> Casual.evening(context.reference)
        "midnight" -> Casual.midnight(context.reference)
        "morning" -> Casual.morning(context.reference)
        "noon", "midday" -> Casual.noon(context.reference)
        else -> null
    }
}

// ------------------------------------------------------------------ ENMonthNameParser

internal class MonthNameParser : WordBoundaryParser() {
    override fun innerPattern(context: Context) =
        "((?:in)\\s*)?(${matchAnyPattern(En.MONTH.keys)})\\s*(?:(?:,|-|of)?\\s*(${En.YEAR_PATTERN})?)?(?=[^\\s\\w]|\\s+[^0-9]|\\s+$|$)"

    override fun innerExtract(context: Context, match: Match): Any? {
        val monthName = match[2]!!.lowercase()
        if (match.text.length <= 3 && monthName !in En.FULL_MONTH) return null
        val result = context.result(match.index + (match[1] ?: "").length, match.index + match.text.length)
        result.start.imply("day", 1)
        val month = En.MONTH[monthName]!!
        result.start.assign("month", month)
        if (match[3] != null) result.start.assign("year", En.parseYear(match[3]!!))
        else result.start.imply("year", findYearClosestToRef(context.refDate, 1, month))
        return result
    }
}

// ------------------------------------------------------------------ ENRelativeDateFormatParser

internal class RelativeDateFormatParser : WordBoundaryParser() {
    override fun innerPattern(context: Context) =
        "(this|last|past|next|after\\s*this)\\s*(${matchAnyPattern(En.TIME_UNIT.keys)})(?=\\s*)(?=\\W|$)"

    override fun innerExtract(context: Context, match: Match): Any {
        val modifier = match[1]!!.lowercase()
        val unitWord = match[2]!!.lowercase()
        val unit = En.TIME_UNIT[unitWord]!!
        if (modifier == "next" || modifier.startsWith("after")) {
            return Components.createRelativeFromReference(context.reference, mapOf(unit to 1.0))
        }
        if (modifier == "last" || modifier == "past") {
            return Components.createRelativeFromReference(context.reference, mapOf(unit to -1.0))
        }
        val c = context.components()
        val date = context.reference.instant.copy()
        when {
            Regex("week", RegexOption.IGNORE_CASE).containsMatchIn(unitWord) -> {
                date.setDate(date.getDate() - date.getDay())
                c.imply("day", date.getDate()); c.imply("month", date.getMonth() + 1); c.imply("year", date.getFullYear())
            }
            Regex("month", RegexOption.IGNORE_CASE).containsMatchIn(unitWord) -> {
                date.setDate(1)
                c.imply("day", date.getDate()); c.assign("year", date.getFullYear()); c.assign("month", date.getMonth() + 1)
            }
            Regex("year", RegexOption.IGNORE_CASE).containsMatchIn(unitWord) -> {
                date.setDate(1); date.setMonth(0)
                c.imply("day", date.getDate()); c.imply("month", date.getMonth() + 1); c.assign("year", date.getFullYear())
            }
        }
        return c
    }
}

// ------------------------------------------------------------------ ENTimeUnitCasualRelativeFormatParser (allowAbbreviations = true)

internal class TimeUnitCasualRelativeFormatParser : WordBoundaryParser() {
    override fun innerPattern(context: Context) = "(this|last|past|next|after|\\+|-)\\s*(${En.TIME_UNITS_PATTERN})(?=\\W|$)"

    override fun innerExtract(context: Context, match: Match): Any? {
        val prefix = match[1]!!.lowercase()
        var duration = En.parseDuration(match[2]!!) ?: return null
        if (prefix == "last" || prefix == "past" || prefix == "-") duration = reverseDuration(duration)
        return Components.createRelativeFromReference(context.reference, duration)
    }
}
