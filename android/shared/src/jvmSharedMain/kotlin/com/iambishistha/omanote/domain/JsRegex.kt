package com.iambishistha.omanote.domain

/**
 * JavaScript's `\s`, spelled out for character classes. The JVM's `\s` is ASCII only, and the
 * flag that widens it crashes on Android's ICU regex engine (see AndroidRegexTest).
 */
internal const val JS_SPACE = "\\t\\n\\u000B\\f\\r \\u00A0\\u1680\\u2000-\\u200A\\u2028\\u2029\\u202F\\u205F\\u3000\\uFEFF"
