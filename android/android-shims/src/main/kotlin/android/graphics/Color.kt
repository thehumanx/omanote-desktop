package android.graphics

/** Desktop stand-in for Android's Color.parseColor ("#RRGGBB" or "#AARRGGBB"). */
object Color {
    fun parseColor(colorString: String): Int {
        val hex = colorString.removePrefix("#")
        val value = hex.toLong(16)
        return when (hex.length) {
            6 -> (0xFF000000 or value).toInt()
            8 -> value.toInt()
            else -> throw IllegalArgumentException("Unknown color $colorString")
        }
    }
}
