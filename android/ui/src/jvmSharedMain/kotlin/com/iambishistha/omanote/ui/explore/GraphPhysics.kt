package com.iambishistha.omanote.ui.explore

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/** HashtagGraph's simulation constants. */
private const val REPULSION = 5000f
private const val SPRING_K = 0.025f
private const val GRAVITY = 0.012f
private const val DAMPING = 0.82f

/**
 * Not in the web: a node may move at most this far per frame. Two tags seeded almost on top of
 * each other get a near-infinite push, which flings large graphs off screen.
 */
private const val MAX_SPEED = 30f

/** The web runs the simulation for 200 frames, then stops. */
const val SIM_FRAMES = 200

class SimNode(val id: String, val label: String, val count: Int, var x: Float, var y: Float, var vx: Float = 0f, var vy: Float = 0f, val r: Float)
data class SimEdge(val a: Int, val b: Int, val weight: Int)

/** physicsStep: repulsion between every pair, springs along edges, a pull to the centre, damping. */
fun physicsStep(nodes: List<SimNode>, edges: List<SimEdge>, random: Random) {
    val n = nodes.size
    for (i in 0 until n) {
        val ni = nodes[i]
        var fx = 0f
        var fy = 0f
        for (j in 0 until n) {
            if (i == j) continue
            val nj = nodes[j]
            val dx = ni.x - nj.x
            val dy = ni.y - nj.y
            val d2 = dx * dx + dy * dy
            if (d2 < 0.01f) {
                fx += (random.nextFloat() - 0.5f) * 2
                fy += (random.nextFloat() - 0.5f) * 2
                continue
            }
            val d = sqrt(d2)
            val f = REPULSION / d2
            fx += dx / d * f
            fy += dy / d * f
        }
        for (edge in edges) {
            if (edge.a != i && edge.b != i) continue
            val other = nodes[if (edge.a == i) edge.b else edge.a]
            val dx = other.x - ni.x
            val dy = other.y - ni.y
            val d = sqrt(dx * dx + dy * dy) + 0.01f
            val f = SPRING_K * (d - (ni.r + other.r + 60))
            fx += dx / d * f
            fy += dy / d * f
        }
        fx -= ni.x * GRAVITY
        fy -= ni.y * GRAVITY
        ni.vx = ((ni.vx + fx) * DAMPING).coerceIn(-MAX_SPEED, MAX_SPEED)
        ni.vy = ((ni.vy + fy) * DAMPING).coerceIn(-MAX_SPEED, MAX_SPEED)
    }
    for (node in nodes) {
        node.x += node.vx
        node.y += node.vy
    }
    resolveCollisions(nodes)
}

/** A chip's height on the graph. */
const val CHIP_HEIGHT = 30f
private const val CHIP_GAP = 6f

/**
 * Not in the web, whose chips can land on top of each other: push any two overlapping chips apart
 * along the axis where they overlap least, and stop them on that axis so the push doesn't build speed. Returns whether anything moved.
 */
fun resolveCollisions(nodes: List<SimNode>): Boolean {
    var moved = false
    for (i in nodes.indices) {
        val a = nodes[i]
        for (j in i + 1 until nodes.size) {
            val b = nodes[j]
            val dx = b.x - a.x
            val dy = b.y - a.y
            val ox = (a.r - 8) + (b.r - 8) + CHIP_GAP - kotlin.math.abs(dx)
            val oy = CHIP_HEIGHT + CHIP_GAP - kotlin.math.abs(dy)
            if (ox <= 0f || oy <= 0f) continue
            moved = true
            if (oy <= ox) {
                val push = oy / 2 * (if (dy >= 0f) 1 else -1)
                a.y -= push; b.y += push
                a.vy = 0f; b.vy = 0f
            } else {
                val push = ox / 2 * (if (dx >= 0f) 1 else -1)
                a.x -= push; b.x += push
                a.vx = 0f; b.vx = 0f
            }
        }
    }
    return moved
}

/** After the simulation stops: separate chips until none overlap (bounded, so a dense graph can't hang). */
fun settle(nodes: List<SimNode>, maxPasses: Int = 200) {
    repeat(maxPasses) { if (!resolveCollisions(nodes)) return }
}

/** seededRng: a 32-bit string hash, then a mixer. The web seeds with the tag's server id; the phone has none, so it seeds with the name. */
private class SeededRng(seed: String) {
    private var h = 0
    init { for (ch in seed) h = 31 * h + ch.code }
    fun next(): Double {
        h = (h xor (h ushr 16)) * 0x45d9f3b
        h = (h xor (h ushr 16)) * 0x45d9f3b
        return (h.toLong() and 0xFFFFFFFFL) / 4294967296.0
    }
}

/** Where a tag starts: a random angle, 80–210 from the centre. */
fun seedPosition(seed: String): Pair<Float, Float> {
    val rng = SeededRng(seed)
    val angle = rng.next() * PI * 2
    val dist = 80 + rng.next() * 130
    return (cos(angle) * dist).toFloat() to (sin(angle) * dist).toFloat()
}

/** chipLabel / chipWidth: "#design · 4", at least 64 wide. */
fun chipLabel(label: String, count: Int) = if (count > 0) "#$label · $count" else "#$label"
fun chipWidth(label: String, count: Int): Float = maxOf(64f, chipLabel(label, count).length * 7.2f + 14 * 2)
