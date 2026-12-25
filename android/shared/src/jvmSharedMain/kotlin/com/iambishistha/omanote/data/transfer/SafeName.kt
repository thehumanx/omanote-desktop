package com.iambishistha.omanote.data.transfer

private const val MAX_NAME_BYTES = 200
private const val MAX_ENDING_BYTES = 20
private val WINDOWS_DEVICES = Regex("(?i)(con|prn|aux|nul|com[1-9]|lpt[1-9])(\\..*)?")

/**
 * [name] as a plain file name that every system takes: no folders, no hidden or reversing characters,
 * none of the names Windows keeps for itself, and short enough to add " (2)" or a part's ending to.
 */
fun safeFileName(name: String): String {
    val plain = name.substringAfterLast('/').substringAfterLast('\\')
        // Control and formatting characters: a right-to-left override makes "fdp.exe" read as "exe.pdf".
        .filterNot { it.isISOControl() || Character.getType(it) == Character.FORMAT.toInt() }
        .map { if (it in "<>:\"|?*") '_' else it }.joinToString("")
        .trim().trimEnd('.', ' ')
    if (plain.isEmpty()) return "file"
    val short = shorten(plain)
    return if (WINDOWS_DEVICES.matches(short)) "_$short" else short
}

private fun shorten(name: String): String {
    if (name.toByteArray().size <= MAX_NAME_BYTES) return name
    val ending = split(name).second.takeIf { it.toByteArray().size <= MAX_ENDING_BYTES }.orEmpty()
    val room = MAX_NAME_BYTES - ending.toByteArray().size
    val base = StringBuilder()
    var used = 0
    for (cp in name.removeSuffix(ending).codePoints().toArray()) {
        val c = String(Character.toChars(cp))
        used += c.toByteArray().size
        if (used > room) break
        base.append(c)
    }
    return base.toString().trimEnd() + ending
}

/** "invoice.pdf" as "invoice" and ".pdf"; ".env" has no ending. */
private fun split(name: String): Pair<String, String> {
    val dot = name.lastIndexOf('.')
    return if (dot > 0) name.substring(0, dot) to name.substring(dot) else name to ""
}

/** [name], or "invoice (2).pdf" and on when it's [taken]. */
fun freeName(name: String, taken: (String) -> Boolean): String {
    if (!taken(name)) return name
    val (base, ending) = split(name)
    return generateSequence(2) { it + 1 }.map { "$base ($it)$ending" }.first { !taken(it) }
}
