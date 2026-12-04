package com.iambishistha.omanote.domain

import com.iambishistha.omanote.domain.chrono.Chrono
import com.iambishistha.omanote.domain.chrono.JsDate
import java.time.ZonedDateTime

/**
 * Natural-language dates ("tomorrow at 5pm", "next friday"), answering exactly as the web's
 * chrono-node does: the engine in `domain/chrono` is a port of chrono-node 2.9.0's English
 * casual parser, checked against recorded chrono answers by NaturalDateTest.
 */
data class NaturalDateResult(
    val index: Int,
    val text: String,
    val start: ZonedDateTime,
    /** chrono's `isCertain("hour") || isCertain("minute") || isCertain("second")`. */
    val timeCertain: Boolean,
    /** The components the text named outright ("hour", "meridiem", "weekday", "day"…); the rest are implied. */
    val certain: Set<String> = emptySet(),
)

/** `chrono.parse(text, reference, { forwardDate })`. */
fun parseNaturalDates(text: String, reference: ZonedDateTime, forwardDate: Boolean = true): List<NaturalDateResult> =
    Chrono.parse(text, JsDate(reference.toInstant().toEpochMilli(), reference.zone), forwardDate).map {
        NaturalDateResult(
            index = it.index,
            text = it.text,
            start = it.start.date().toZonedDateTime(),
            timeCertain = it.start.isCertain("hour") || it.start.isCertain("minute") || it.start.isCertain("second"),
            certain = it.start.certainComponents().toSet(),
        )
    }
