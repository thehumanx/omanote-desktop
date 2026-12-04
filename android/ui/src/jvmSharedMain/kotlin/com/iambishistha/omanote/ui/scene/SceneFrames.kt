package com.iambishistha.omanote.ui.scene

/** Which baked painting to show: wide for landscape, tall for portrait, thumb (320×200) for small previews. */
enum class SceneFrame(val width: Int, val height: Int) {
    Wide(2400, 1500),
    Tall(1290, 2796),
    Thumb(320, 200),
}

/** The page shows the wide painting in landscape and the tall one in portrait. */
fun sceneFrameFor(landscape: Boolean): SceneFrame = if (landscape) SceneFrame.Wide else SceneFrame.Tall

/**
 * The BitmapFactory sample size that decodes [frame] no smaller than it needs to cover a
 * [width]×[height] px box: the largest power of two at or under the cover scale. A full tall
 * frame is about 14MB decoded, so a small screen or a picker tile takes a fraction of it.
 */
fun sampleSizeFor(frame: SceneFrame, width: Int, height: Int): Int {
    val cover = maxOf(width.toFloat() / frame.width, height.toFloat() / frame.height)
    if (cover <= 0f) return 1
    var sample = 1
    while (sample * 2 <= 1f / cover) sample *= 2
    return sample
}

/**
 * The size to decode [frame] at to cover a [width]×[height] px box: scaled down to the box, never
 * up. A 1080×2400 phone gets ~1107×2400 (~10.6MB) instead of the full 1290×2796 (~14.4MB).
 */
fun decodedSizeFor(frame: SceneFrame, width: Int, height: Int): Pair<Int, Int> {
    val cover = minOf(1f, maxOf(width.toFloat() / frame.width, height.toFloat() / frame.height))
    return Math.round(frame.width * cover) to Math.round(frame.height * cover)
}
