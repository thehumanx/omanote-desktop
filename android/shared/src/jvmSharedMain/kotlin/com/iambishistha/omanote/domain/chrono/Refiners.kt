package com.iambishistha.omanote.domain.chrono

import java.util.regex.Pattern

/**
 * Port of chrono-node 2.9.0's refiners used by the English casual configuration
 * (MIT, Wanasit Tanakitrungruang).
 */
internal interface Refiner {
    fun refine(context: Context, results: List<Result>): List<Result>
}

private fun Regex.test(s: String) = containsMatchIn(s)

internal abstract class MergingRefiner : Refiner {
    abstract fun shouldMerge(textBetween: String, current: Result, next: Result, context: Context): Boolean
    abstract fun merge(textBetween: String, current: Result, next: Result, context: Context): Result

    override fun refine(context: Context, results: List<Result>): List<Result> {
        if (results.size < 2) return results
        val merged = mutableListOf<Result>()
        var cur = results[0]
        for (i in 1 until results.size) {
            val next = results[i]
            val between = context.text.substring(minOf(cur.index + cur.text.length, context.text.length), maxOf(minOf(next.index, context.text.length), minOf(cur.index + cur.text.length, context.text.length)))
            if (!shouldMerge(between, cur, next, context)) {
                merged += cur
                cur = next
            } else {
                cur = merge(between, cur, next, context)
            }
        }
        merged += cur
        return merged
    }
}

internal class OverlapRemovalRefiner : Refiner {
    override fun refine(context: Context, results: List<Result>): List<Result> {
        if (results.size < 2) return results
        val filtered = mutableListOf<Result>()
        var prev = results[0]
        for (i in 1 until results.size) {
            val r = results[i]
            if (r.index >= prev.index + prev.text.length) {
                filtered += prev
                prev = r
                continue
            }
            prev = if (r.text.length > prev.text.length) r else prev
        }
        filtered += prev
        return filtered
    }
}

internal class MergeWeekdayComponentRefiner : MergingRefiner() {
    override fun shouldMerge(textBetween: String, current: Result, next: Result, context: Context) =
        current.start.isOnlyWeekdayComponent() && !current.start.isCertain("hour") && next.start.isCertain("day") &&
            Regex("^,?\\s*$").test(textBetween)

    override fun merge(textBetween: String, current: Result, next: Result, context: Context): Result {
        val r = next.clone()
        r.index = current.index
        r.text = current.text + textBetween + r.text
        r.start.assign("weekday", current.start.get("weekday")!!)
        r.end?.assign("weekday", current.start.get("weekday")!!)
        return r
    }
}

internal class MergeDateTimeRefiner : MergingRefiner() {
    private val between = Regex("^\\s*(T|at|after|before|on|of|,|-|\\.|∙|:)?\\s*$")

    override fun shouldMerge(textBetween: String, current: Result, next: Result, context: Context) =
        ((current.start.isOnlyDate() && next.start.isOnlyTime()) || (next.start.isOnlyDate() && current.start.isOnlyTime())) &&
            between.test(textBetween)

    override fun merge(textBetween: String, current: Result, next: Result, context: Context): Result {
        val r = if (current.start.isOnlyDate()) mergeDateTimeResult(current, next) else mergeDateTimeResult(next, current)
        r.index = current.index
        r.text = current.text + textBetween + next.text
        return r
    }
}

internal class MergeDateRangeRefiner : MergingRefiner() {
    private val between = Regex("^\\s*(to|-|–|until|through|till)\\s*$", RegexOption.IGNORE_CASE)

    override fun shouldMerge(textBetween: String, current: Result, next: Result, context: Context) =
        current.end == null && next.end == null && between.test(textBetween)

    override fun merge(textBetween: String, current: Result, next: Result, context: Context): Result {
        var from = current
        var to = next
        if (!from.start.isOnlyWeekdayComponent() && !to.start.isOnlyWeekdayComponent()) {
            to.start.certainComponents().forEach { k -> if (!from.start.isCertain(k)) from.start.imply(k, to.start.get(k)!!) }
            from.start.certainComponents().forEach { k -> if (!to.start.isCertain(k)) to.start.imply(k, from.start.get(k)!!) }
        }
        if (from.start.date().time > to.start.date().time) {
            var fromDate = from.start.date()
            var toDate = to.start.date()
            when {
                to.start.isOnlyWeekdayComponent() && addDuration(toDate, mapOf("day" to 7.0)).time > fromDate.time -> {
                    toDate = addDuration(toDate, mapOf("day" to 7.0))
                    to.start.imply("day", toDate.getDate()); to.start.imply("month", toDate.getMonth() + 1); to.start.imply("year", toDate.getFullYear())
                }
                from.start.isOnlyWeekdayComponent() && addDuration(fromDate, mapOf("day" to -7.0)).time < toDate.time -> {
                    fromDate = addDuration(fromDate, mapOf("day" to -7.0))
                    from.start.imply("day", fromDate.getDate()); from.start.imply("month", fromDate.getMonth() + 1); from.start.imply("year", fromDate.getFullYear())
                }
                to.start.isDateWithUnknownYear() && addDuration(toDate, mapOf("year" to 1.0)).time > fromDate.time -> {
                    toDate = addDuration(toDate, mapOf("year" to 1.0))
                    to.start.imply("year", toDate.getFullYear())
                }
                from.start.isDateWithUnknownYear() && addDuration(fromDate, mapOf("year" to -1.0)).time < toDate.time -> {
                    fromDate = addDuration(fromDate, mapOf("year" to -1.0))
                    from.start.imply("year", fromDate.getFullYear())
                }
                else -> {
                    val t = to; to = from; from = t
                }
            }
        }
        val r = from.clone()
        r.start = from.start
        r.end = to.start
        r.index = minOf(from.index, to.index)
        r.text = if (from.index < to.index) from.text + textBetween + to.text else to.text + textBetween + from.text
        return r
    }
}

internal class MergeRelativeAfterDateRefiner : MergingRefiner() {
    override fun shouldMerge(textBetween: String, current: Result, next: Result, context: Context): Boolean {
        if (!Regex("^\\s*$").test(textBetween)) return false
        return Regex("^[+-]").test(next.text)
    }

    override fun merge(textBetween: String, current: Result, next: Result, context: Context): Result {
        var units = En.parseDuration(next.text) ?: emptyMap()
        if (Regex("^-").test(next.text)) units = reverseDuration(units)
        val c = Components.createRelativeFromReference(Reference.fromDate(current.start.date()), units)
        return Result(current.reference, current.index, current.text + textBetween + next.text, c)
    }
}

internal class MergeRelativeFollowByDateRefiner : MergingRefiner() {
    private fun earlier(r: Result) = Regex("\\s+(before|from)$", RegexOption.IGNORE_CASE).test(r.text)
    private fun later(r: Result) = Regex("\\s+(after|since)$", RegexOption.IGNORE_CASE).test(r.text)

    override fun shouldMerge(textBetween: String, current: Result, next: Result, context: Context): Boolean {
        if (!Regex("^\\s*$").test(textBetween)) return false
        if (!earlier(current) && !later(current)) return false
        fun truthy(v: Int?) = v != null && v != 0
        return truthy(next.start.get("day")) && truthy(next.start.get("month")) && truthy(next.start.get("year"))
    }

    override fun merge(textBetween: String, current: Result, next: Result, context: Context): Result {
        var duration = En.parseDuration(current.text) ?: emptyMap()
        if (earlier(current)) duration = reverseDuration(duration)
        val c = Components.createRelativeFromReference(Reference.fromDate(next.start.date()), duration)
        return Result(next.reference, current.index, current.text + textBetween + next.text, c)
    }
}

internal class ExtractTimezoneOffsetRefiner : Refiner {
    private val pattern = Pattern.compile("^\\s*(?:\\(?(?:GMT|UTC)\\s?)?([+-])(\\d{1,2})(?::?(\\d{2}))?\\)?", Pattern.CASE_INSENSITIVE)

    override fun refine(context: Context, results: List<Result>): List<Result> {
        for (r in results) {
            if (r.start.isCertain("timezoneOffset")) continue
            val m = pattern.matcher(context.text.substring(minOf(r.index + r.text.length, context.text.length)))
            if (!m.find()) continue
            var offset = jsParseInt(m.group(2)) * 60 + jsParseInt(m.group(3) ?: "0")
            if (offset > 14 * 60) continue
            if (m.group(1) == "-") offset = -offset
            r.end?.assign("timezoneOffset", offset)
            r.start.assign("timezoneOffset", offset)
            r.text += m.group(0)
        }
        return results
    }
}

internal class ExtractTimezoneAbbrRefiner : Refiner {
    private val pattern = Pattern.compile("^\\s*,?\\s*\\(?([A-Z]{2,4})\\)?(?=\\W|$)", Pattern.CASE_INSENSITIVE)

    override fun refine(context: Context, results: List<Result>): List<Result> {
        for (r in results) {
            val m = pattern.matcher(context.text.substring(minOf(r.index + r.text.length, context.text.length)))
            if (!m.find()) continue
            val raw = m.group(1)
            val abbr = raw.uppercase()
            val extracted = toTimezoneOffset(abbr, r.start.date()) ?: continue
            val current = r.start.get("timezoneOffset")
            if (current != null && extracted != current) {
                if (r.start.isCertain("timezoneOffset")) continue
                if (abbr != raw) continue
            }
            if (r.start.isOnlyDate() && abbr != raw) continue
            r.text += m.group(0)
            if (!r.start.isCertain("timezoneOffset")) r.start.assign("timezoneOffset", extracted)
            r.end?.let { if (!it.isCertain("timezoneOffset")) it.assign("timezoneOffset", extracted) }
        }
        return results
    }
}

internal class ForwardDateRefiner : Refiner {
    override fun refine(context: Context, results: List<Result>): List<Result> {
        if (!context.forwardDate) return results
        for (r in results) {
            var refDate = context.reference.dateWithAdjustedTimezone()
            if (r.start.isOnlyTime() && context.reference.instant.time > r.start.date().time) {
                val following = context.reference.dateWithAdjustedTimezone().copy()
                following.setDate(following.getDate() + 1)
                implySimilarDate(r.start, following)
                r.end?.let { end ->
                    if (end.isOnlyTime()) {
                        implySimilarDate(end, following)
                        if (r.start.date().time > end.date().time) {
                            following.setDate(following.getDate() + 1)
                            implySimilarDate(end, following)
                        }
                    }
                }
            }
            if (r.start.isOnlyWeekdayComponent() && refDate.time > r.start.date().time) {
                var daysToAdd = r.start.get("weekday")!! - refDate.getDay()
                if (daysToAdd <= 0) daysToAdd += 7
                refDate = addDuration(refDate, mapOf("day" to daysToAdd.toDouble()))
                implySimilarDate(r.start, refDate)
                r.end?.let { end ->
                    if (end.isOnlyWeekdayComponent()) {
                        var add = end.get("weekday")!! - refDate.getDay()
                        if (add <= 0) add += 7
                        refDate = addDuration(refDate, mapOf("day" to add.toDouble()))
                        implySimilarDate(end, refDate)
                    }
                }
            }
            if (r.start.isDateWithUnknownYear() && refDate.time > r.start.date().time) {
                var i = 0
                while (i < 3 && refDate.time > r.start.date().time) {
                    r.start.imply("year", r.start.get("year")!! + 1)
                    r.end?.let { if (!it.isCertain("year")) it.imply("year", it.get("year")!! + 1) }
                    i++
                }
            }
        }
        return results
    }
}

internal class UnlikelyFormatFilter : Refiner {
    override fun refine(context: Context, results: List<Result>) = results.filter { r ->
        !Regex("^\\d*(\\.\\d*)?$").test(r.text.replaceFirst(" ", "")) && r.start.isValidDate() && (r.end?.isValidDate() ?: true)
    }
}

internal class ExtractYearSuffixRefiner : Refiner {
    private val pattern = Pattern.compile("^\\s*(${En.YEAR_PATTERN})", Pattern.CASE_INSENSITIVE)

    override fun refine(context: Context, results: List<Result>): List<Result> {
        for (r in results) {
            if (!r.start.isDateWithUnknownYear()) continue
            val m = pattern.matcher(context.text.substring(minOf(r.index + r.text.length, context.text.length)))
            if (!m.find()) continue
            if (m.group(0).trim().length <= 3) continue
            val year = En.parseYear(m.group(1))
            r.end?.assign("year", year)
            r.start.assign("year", year)
            r.text += m.group(0)
        }
        return results
    }
}

internal class EnUnlikelyFormatFilter : Refiner {
    override fun refine(context: Context, results: List<Result>) = results.filter { r ->
        val text = r.text.trim()
        when {
            text == context.text.trim() -> true
            text.lowercase() == "may" -> Regex("\\b(in)$", RegexOption.IGNORE_CASE).test(context.text.substring(0, r.index).trim())
            text.lowercase().endsWith("the second") -> false
            else -> true
        }
    }
}
