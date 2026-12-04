package com.iambishistha.omanote.domain

/**
 * Port of packages/shared/src/verb-utils.ts: turns a todo title's opening verb into the
 * past tense for the event a completion logs ("Call mom" -> "Called mom"). Checked
 * against the TypeScript by HelpersCorpusTest.
 */

private val IRREGULAR = mapOf(
    "arise" to "arose",
    "awake" to "awoke",
    "be" to "was",
    "bear" to "bore",
    "beat" to "beat",
    "become" to "became",
    "begin" to "began",
    "bend" to "bent",
    "bind" to "bound",
    "bite" to "bit",
    "bleed" to "bled",
    "blow" to "blew",
    "break" to "broke",
    "breed" to "bred",
    "bring" to "brought",
    "broadcast" to "broadcast",
    "build" to "built",
    "burn" to "burned",
    "buy" to "bought",
    "catch" to "caught",
    "choose" to "chose",
    "come" to "came",
    "cost" to "cost",
    "cut" to "cut",
    "deal" to "dealt",
    "dig" to "dug",
    "do" to "did",
    "draw" to "drew",
    "drink" to "drank",
    "drive" to "drove",
    "eat" to "ate",
    "fall" to "fell",
    "feed" to "fed",
    "feel" to "felt",
    "fight" to "fought",
    "find" to "found",
    "flee" to "fled",
    "fly" to "flew",
    "forget" to "forgot",
    "forgive" to "forgave",
    "freeze" to "froze",
    "get" to "got",
    "give" to "gave",
    "go" to "went",
    "grow" to "grew",
    "hang" to "hung",
    "have" to "had",
    "hear" to "heard",
    "hide" to "hid",
    "hit" to "hit",
    "hold" to "held",
    "hurt" to "hurt",
    "keep" to "kept",
    "know" to "knew",
    "lay" to "laid",
    "lead" to "led",
    "leave" to "left",
    "lend" to "lent",
    "let" to "let",
    "lose" to "lost",
    "make" to "made",
    "mean" to "meant",
    "meet" to "met",
    "pay" to "paid",
    "proofread" to "proofread",
    "put" to "put",
    "quit" to "quit",
    "read" to "read",
    "ride" to "rode",
    "ring" to "rang",
    "rise" to "rose",
    "run" to "ran",
    "say" to "said",
    "see" to "saw",
    "sell" to "sold",
    "send" to "sent",
    "set" to "set",
    "shake" to "shook",
    "shoot" to "shot",
    "show" to "showed",
    "shrink" to "shrank",
    "shut" to "shut",
    "sing" to "sang",
    "sink" to "sank",
    "sit" to "sat",
    "sleep" to "slept",
    "slide" to "slid",
    "speak" to "spoke",
    "spend" to "spent",
    "split" to "split",
    "spread" to "spread",
    "stand" to "stood",
    "steal" to "stole",
    "stick" to "stuck",
    "strike" to "struck",
    "sweep" to "swept",
    "swim" to "swam",
    "swing" to "swung",
    "take" to "took",
    "teach" to "taught",
    "tear" to "tore",
    "tell" to "told",
    "think" to "thought",
    "throw" to "threw",
    "understand" to "understood",
    "wake" to "woke",
    "wear" to "wore",
    "win" to "won",
    "withdraw" to "withdrew",
    "rewrite" to "rewrote",
    "write" to "wrote",
)

private val VOWELS = setOf('a', 'e', 'i', 'o', 'u')

// Only these (plus IRREGULAR) are conjugated, so nouns like "gym" are never touched.
private val COMMON_IMPERATIVE_VERBS = setOf(
    "add", "apply", "arrange", "ask", "attend", "avoid", "book", "browse", "build", "buy", "call", "cancel", "change", "check", "clean", "clear", "close", "collect", "complete", "connect", "contact", "continue", "cook", "copy", "create", "delete", "design", "discuss", "download", "draft", "edit", "email", "enable", "exercise", "fill", "finish", "fix", "follow", "implement", "install", "join", "learn", "listen", "meet", "message", "move", "open", "order", "organize", "pay", "pick", "plan", "post", "practice", "prepare", "print", "purchase", "record", "register", "remove", "rename", "repair", "reply", "research", "respond", "review", "save", "schedule", "send", "share", "sign", "start", "stop", "study", "submit", "talk", "test", "transfer", "update", "upload", "verify", "visit", "walk", "watch", "work", "write",
    // Everyday ones: home, errands, people, food, body.
    "bake", "boil", "brush", "charge", "chop", "confirm", "deliver", "donate", "drop", "dust",
    "empty", "fetch", "file", "floss", "fold", "fry", "grab", "grill", "heat", "help", "invite",
    "iron", "jog", "lift", "lock", "look", "mail", "meditate", "mop", "mow", "pack", "phone",
    "plant", "prep", "recharge", "recycle", "refill", "rehearse", "remind", "renew", "replace",
    "reserve", "return", "scan", "shave", "shop", "shower", "sort", "stretch", "text", "thank",
    "tidy", "train", "translate", "trim", "try", "turn", "type", "unlock", "unpack", "vacuum",
    "wash", "water", "wrap",
)

// Longer verbs stressed on their last syllable double the last letter like one-syllable ones do.
private val DOUBLES_ON_LAST = setOf("admit", "commit", "submit", "transfer", "permit", "omit", "regret", "prefer", "refer", "occur", "control", "patrol", "equip", "upset")

/** How many vowel groups a word has: roughly its syllables ("plan" 1, "visit" 2). A final silent e doesn't count. */
private fun syllables(w: String): Int = Regex("[aeiouy]+").findAll(w.removeSuffix("e")).count()

private fun regularPastTense(verb: String): String {
    val w = verb.lowercase()
    if (w.endsWith("e")) return "${verb}d"
    if (w.endsWith("y") && w.length > 1 && w[w.length - 2] !in VOWELS) return "${verb.dropLast(1)}ied"
    val len = w.length
    if (len >= 3) {
        val c1 = w[len - 3]
        val c2 = w[len - 2]
        val c3 = w[len - 1]
        // consonant-vowel-consonant -> double the last consonant, when the last syllable carries the
        // stress: one-syllable words ("stopped"), the few listed ("submitted"), and a final l the
        // British way, as the app spells ("cancelled"). Not "visited", "opened", "ordered".
        val cvc = c1 !in VOWELS && c2 in VOWELS && c3 !in VOWELS && c3 != 'w' && c3 != 'x' && c3 != 'y'
        if (cvc && (syllables(w) == 1 || w in DOUBLES_ON_LAST || c3 == 'l')) return "$verb$c3" + "ed"
    }
    return "${verb}ed"
}

private fun preserveCase(original: String, result: String): String =
    if (original[0] == original[0].uppercaseChar()) result.replaceFirstChar { it.uppercaseChar() } else result

/**
 * JavaScript's `\s`, spelled out: the JVM's `\s` is ASCII only, and the Unicode-class flag that widens
 * it crashes on Android, whose ICU regex engine rejects it.
 */
private val JS_WHITESPACE = Regex("[\\t\\n\\u000B\\f\\r \\u00A0\\u1680\\u2000-\\u200A\\u2028\\u2029\\u202F\\u205F\\u3000\\uFEFF]+")

fun conjugateTitleToPastTense(title: String): String {
    if (title.isEmpty()) return title
    // Split keeping whitespace runs (JS `split(/(\s+)/)`), so the rejoin is exact.
    val tokens = mutableListOf<String>()
    var last = 0
    for (m in JS_WHITESPACE.findAll(title)) {
        tokens += title.substring(last, m.range.first)
        tokens += m.value
        last = m.range.last + 1
    }
    tokens += title.substring(last)
    val firstWord = tokens[0]
    if (firstWord.isEmpty()) return title
    val lower = firstWord.lowercase()
    val pastForm = IRREGULAR[lower]?.let { preserveCase(firstWord, it) }
        ?: if (lower in COMMON_IMPERATIVE_VERBS) preserveCase(firstWord, regularPastTense(lower)) else return title
    tokens[0] = pastForm
    return tokens.joinToString("")
}
