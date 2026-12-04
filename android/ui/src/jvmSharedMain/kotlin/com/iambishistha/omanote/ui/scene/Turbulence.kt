package com.iambishistha.omanote.ui.scene

import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.sqrt

/**
 * SVG's `feTurbulence`, ported from the reference code in the Filter Effects spec
 * (https://www.w3.org/TR/filter-effects-1/#feTurbulenceElement), so the scene grain is the same
 * noise the browser draws for index.css's grain tile.
 */
class Turbulence(seed: Long = 0) {
    private val lattice = IntArray(B_SIZE + B_SIZE + 2)
    private val gradient = Array(4) { Array(B_SIZE + B_SIZE + 2) { DoubleArray(2) } }

    init {
        var s = setupSeed(seed)
        for (k in 0 until 4) {
            for (i in 0 until B_SIZE) {
                lattice[i] = i
                for (j in 0 until 2) {
                    s = random(s)
                    gradient[k][i][j] = ((s % (B_SIZE + B_SIZE)) - B_SIZE).toDouble() / B_SIZE
                }
                val g = gradient[k][i]
                val len = sqrt(g[0] * g[0] + g[1] * g[1])
                g[0] /= len
                g[1] /= len
            }
        }
        var i = B_SIZE - 1
        while (i > 0) {
            val k = lattice[i]
            s = random(s)
            val j = (s % B_SIZE).toInt()
            lattice[i] = lattice[j]
            lattice[j] = k
            i--
        }
        for (n in 0 until B_SIZE + 2) {
            lattice[B_SIZE + n] = lattice[n]
            for (k in 0 until 4) for (j in 0 until 2) gradient[k][B_SIZE + n][j] = gradient[k][n][j]
        }
    }

    private class Stitch(var width: Int, var height: Int, var wrapX: Int, var wrapY: Int)

    private fun noise2(channel: Int, x: Double, y: Double, stitch: Stitch?): Double {
        // As Skia does: the stitch test runs on the whole lattice index, before it's masked.
        var t = x + PERLIN_N
        var bx0 = t.toInt()
        var bx1 = bx0 + 1
        val rx0 = t - t.toInt()
        val rx1 = rx0 - 1.0
        t = y + PERLIN_N
        var by0 = t.toInt()
        var by1 = by0 + 1
        val ry0 = t - t.toInt()
        val ry1 = ry0 - 1.0
        if (stitch != null) {
            if (bx0 >= stitch.wrapX) bx0 -= stitch.width
            if (bx1 >= stitch.wrapX) bx1 -= stitch.width
            if (by0 >= stitch.wrapY) by0 -= stitch.height
            if (by1 >= stitch.wrapY) by1 -= stitch.height
        }
        bx0 = bx0 and BM; bx1 = bx1 and BM; by0 = by0 and BM; by1 = by1 and BM
        val i = lattice[bx0]
        val j = lattice[bx1]
        val g = gradient[channel]
        val sx = rx0 * rx0 * (3.0 - 2.0 * rx0)
        val sy = ry0 * ry0 * (3.0 - 2.0 * ry0)
        var q = g[lattice[i + by0]]
        var u = rx0 * q[0] + ry0 * q[1]
        q = g[lattice[j + by0]]
        var v = rx1 * q[0] + ry0 * q[1]
        val a = u + sx * (v - u)
        q = g[lattice[i + by1]]
        u = rx0 * q[0] + ry1 * q[1]
        q = g[lattice[j + by1]]
        v = rx1 * q[0] + ry1 * q[1]
        val b = u + sx * (v - u)
        return a + sy * (b - a)
    }

    /** `type="fractalNoise"` with `stitchTiles="stitch"` over a tile at the origin: the raw sum, about -1..1. */
    fun fractalSum(channel: Int, x: Double, y: Double, baseFrequency: Double, octaves: Int, tileWidth: Double, tileHeight: Double): Double {
        val fx = stitchFrequency(baseFrequency, tileWidth)
        val fy = stitchFrequency(baseFrequency, tileHeight)
        val w = (tileWidth * fx + 0.5).toInt()
        val h = (tileHeight * fy + 0.5).toInt()
        val stitch = Stitch(w, h, PERLIN_N + w, PERLIN_N + h)
        var vx = x * fx
        var vy = y * fy
        var ratio = 1.0
        var sum = 0.0
        repeat(octaves) {
            sum += noise2(channel, vx, vy, stitch) / ratio
            vx *= 2; vy *= 2; ratio *= 2
            stitch.width *= 2
            stitch.wrapX = 2 * stitch.wrapX - PERLIN_N
            stitch.height *= 2
            stitch.wrapY = 2 * stitch.wrapY - PERLIN_N
        }
        return sum
    }

    /** One channel of the filter's output, 0..1, as the browser stores it: `(sum + 1) / 2`, clamped. */
    fun fractalNoise(channel: Int, x: Double, y: Double, baseFrequency: Double, octaves: Int, tileWidth: Double, tileHeight: Double): Double =
        ((fractalSum(channel, x, y, baseFrequency, octaves, tileWidth, tileHeight) + 1.0) / 2.0).coerceIn(0.0, 1.0)

    private companion object {
        const val B_SIZE = 0x100
        const val BM = 0xff
        const val PERLIN_N = 0x1000
        const val RAND_M = 2147483647L
        const val RAND_A = 16807L
        const val RAND_Q = 127773L
        const val RAND_R = 2836L

        fun setupSeed(seed: Long): Long {
            var s = seed
            if (s <= 0) s = -(s % (RAND_M - 1)) + 1
            if (s > RAND_M - 1) s = RAND_M - 1
            return s
        }

        fun random(seed: Long): Long {
            var r = RAND_A * (seed % RAND_Q) - RAND_R * (seed / RAND_Q)
            if (r <= 0) r += RAND_M
            return r
        }

        /** The spec's stitching: the nearer of the two frequencies that fit a whole number of cells in the tile. */
        fun stitchFrequency(base: Double, tile: Double): Double {
            if (base == 0.0) return base
            val lo = floor(tile * base) / tile
            val hi = ceil(tile * base) / tile
            return if (base / lo < hi / base) lo else hi
        }
    }
}
