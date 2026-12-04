package com.iambishistha.omanote.domain

import java.time.LocalDateTime

/**
 * Port of src/components/layout/greetings.ts: the canvas greeting, picked by time of day
 * and rotated by date. With no account there is no name to add, so the text is the phrase
 * alone. Checked against the TypeScript by CanvasCorpusTest.
 */
data class Greeting(val emoji: String, val text: String)

private val GREETINGS: Map<String, List<String>> = mapOf(
    "early" to listOf(
        "🌄 Rise and shine",
        "🌅 Up with the sun",
        "🐦 Good morning, early bird",
        "☕ Off to an early start",
        "✨ Good morning",
        "🚀 Early start today",
        "🌞 Hello, sunshine",
        "🥱 Look at you, up early",
        "🌤️ Good morning",
        "🧠 Fresh start",
        "👁️ Quiet morning hours",
        "🎧 Just you and the quiet",
        "🕔 Nobody else is awake yet",
    ),
    "morning" to listOf(
        "☀️ Good morning",
        "🌤️ Morning",
        "🥐 Good morning",
        "☕ Good morning, time for coffee",
        "🎯 Ready to get started",
        "🧠 Let's get going",
        "🌻 Good to see you",
        "😄 Good morning",
        "🫶 Good morning, glad you're here",
        "🌞 Good morning",
        "🥳 Here's to a good day",
    ),
    "afternoon" to listOf(
        "⛅ Good afternoon",
        "🌻 Good afternoon",
        "🍜 Keep going, you've got this",
        "🧃 Afternoon boost",
        "📈 Making progress",
        "🫡 You're doing great",
        "🕑 Good afternoon",
        "🍦 Take a short break if you need it",
        "🌤️ Getting there",
        "🐢 Slow and steady, that's fine",
    ),
    "evening" to listOf(
        "🌆 Good evening",
        "🌇 Good evening",
        "🍜 You've earned a break",
        "🛋️ Time to wind down",
        "🌙 Good evening",
        "🫶 Look at you, still going",
        "✨ Nice work today",
        "🥂 You made it through the day",
        "🌅 Good evening",
        "🫁 Deep breath, you made it",
        "📖 Time to wind down",
    ),
    "night" to listOf(
        "🌙 Still up",
        "🕯️ Burning the midnight oil",
        "🦉 Night owl",
        "💫 Working late",
        "🌌 Quiet hours",
        "🛌 Might be time for bed",
        "😴 Almost bedtime",
        "🌊 Late night",
    ),
)

private fun greetingBucket(hour: Int): String = when (hour) {
    in 4..6 -> "early"
    in 7..11 -> "morning"
    in 12..16 -> "afternoon"
    in 17..20 -> "evening"
    else -> "night"
}

/** `hashGreetingSeed`: JavaScript months are 0-based. */
private fun seed(at: LocalDateTime, bucket: String) = at.year * 372 + (at.monthValue - 1) * 31 + at.dayOfMonth + bucket[0].code

fun greetingFor(nowLocal: LocalDateTime, firstVisit: Boolean): Greeting {
    if (firstVisit) return Greeting("👋", "Welcome to omanote")
    val bucket = greetingBucket(nowLocal.hour)
    val options = GREETINGS.getValue(bucket)
    val phrase = options[seed(nowLocal, bucket) % options.size]
    val emoji = phrase.split(Regex("\\s+"))[0]
    return Greeting(emoji, phrase.substring(emoji.length).trim())
}

/**
 * The capture slip's greeting, one thought with its question: "Good afternoon, Sam" (then "What's
 * on your mind?"). Plain by time of day; the small hours get a simple hello rather than a "good
 * night" that reads as goodbye. [name] is what onboarding asked to call you; blank leaves it out.
 */
fun slipGreeting(hour: Int, name: String): String {
    val part = when (hour) {
        in 4..11 -> "Good morning"
        in 12..16 -> "Good afternoon"
        in 17..23 -> "Good evening"
        else -> "Hello"
    }
    val who = name.trim()
    return if (who.isEmpty()) part else "$part, $who"
}
