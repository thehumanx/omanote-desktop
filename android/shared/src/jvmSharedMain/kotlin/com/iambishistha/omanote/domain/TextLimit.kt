package com.iambishistha.omanote.domain

/**
 * The most text one page or note holds. Android reads a database row through a window of about
 * 2 MB: a longer one saves, and then can't be read back.
 */
const val MAX_TEXT_BYTES = 1_000_000

/** [text] is over the limit, counted as it's stored (UTF-8: three bytes a letter in Nepali or Hindi). */
fun isTooLong(text: String): Boolean =
    text.length > MAX_TEXT_BYTES || (text.length * 3L > MAX_TEXT_BYTES && text.toByteArray().size > MAX_TEXT_BYTES)

/** For records of any kind: a page or note over the limit. */
fun isTooLong(record: Any): Boolean = when (record) {
    is Page -> isTooLong(record.docJson)
    is Note -> isTooLong(record.body)
    else -> false
}

/** Whether to refuse [next] in place of [current]: too long, unless it's a long one getting shorter. */
fun isRefusedAsTooLong(next: String, current: String = ""): Boolean = isTooLong(next) && next.length >= current.length
