package com.iambishistha.omanote.domain.chrono

/**
 * Port of chrono-node 2.9.0's engine (chrono.js) with the English casual configuration
 * (locales/en/configuration.js + configurations.js). MIT, Wanasit Tanakitrungruang.
 */
internal object Chrono {
    private val parsers: List<Parser> = listOf(
        YearMonthDayParser(),
        IsoFormatParser(),
        SlashDateFormatParser(),
        TimeUnitWithinFormatParser(),
        MonthNameLittleEndianParser(),
        MonthNameMiddleEndianParser(),
        WeekdayParser(),
        SlashMonthFormatParser(),
        TimeExpressionParser(),
        TimeUnitAgoFormatParser(),
        TimeUnitLaterFormatParser(),
        CasualDateParser(),
        CasualTimeParser(),
        MonthNameParser(),
        RelativeDateFormatParser(),
        TimeUnitCasualRelativeFormatParser(),
    )

    private val refiners: List<Refiner> = listOf(
        OverlapRemovalRefiner(),
        MergeRelativeAfterDateRefiner(),
        MergeRelativeFollowByDateRefiner(),
        OverlapRemovalRefiner(),
        ExtractTimezoneOffsetRefiner(),
        MergeWeekdayComponentRefiner(),
        MergeDateTimeRefiner(),
        ExtractTimezoneAbbrRefiner(),
        OverlapRemovalRefiner(),
        ForwardDateRefiner(),
        UnlikelyFormatFilter(),
        MergeDateTimeRefiner(),
        ExtractYearSuffixRefiner(),
        MergeDateRangeRefiner(),
        EnUnlikelyFormatFilter(),
    )

    fun parse(text: String, refDate: JsDate, forwardDate: Boolean): List<Result> {
        val context = Context(text, refDate, forwardDate)
        var results = parsers.flatMap { execute(context, it) }.sortedBy { it.index }
        for (refiner in refiners) results = refiner.refine(context, results)
        return results
    }

    private fun execute(context: Context, parser: Parser): List<Result> {
        val results = mutableListOf<Result>()
        val pattern = parser.pattern(context)
        val original = context.text
        var remaining = original
        var m = pattern.matcher(remaining)
        while (m.find()) {
            val match = Match(m.start() + original.length - remaining.length, (0..m.groupCount()).map { m.group(it) }.toMutableList())
            val extracted = parser.extract(context, match)
            if (extracted == null) {
                remaining = original.substring(minOf(match.index + 1, original.length))
                m = pattern.matcher(remaining)
                continue
            }
            val parsed = when (extracted) {
                is Result -> extracted
                is Components -> context.result(match.index, match.text).also { it.start = extracted }
                is Map<*, *> -> {
                    @Suppress("UNCHECKED_CAST")
                    context.result(match.index, match.text, context.components(extracted as Map<String, Int>))
                }
                else -> error("unexpected parser output")
            }
            results += parsed
            remaining = original.substring(minOf(parsed.index + parsed.text.length, original.length))
            m = pattern.matcher(remaining)
        }
        return results
    }
}
