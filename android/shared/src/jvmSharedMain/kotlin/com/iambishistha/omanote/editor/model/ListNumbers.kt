package com.iambishistha.omanote.editor.model

import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull

/** The number shown before each ordered list item. */
fun listNumbers(blocks: List<Block>): Map<String, Int> {
    val out = mutableMapOf<String, Int>()
    val counters = mutableMapOf<Int, Int>()
    val kinds = mutableMapOf<Int, Boolean>()
    for (block in blocks) {
        if (block !is Block.ListItem) {
            counters.clear(); kinds.clear(); continue
        }
        if (block.continuation) continue
        counters.keys.removeAll { it > block.depth }
        kinds.keys.removeAll { it > block.depth }
        if (block.startsList || kinds[block.depth] != block.ordered || block.depth !in counters) {
            val start = (block.listAttrs?.get("start") as? JsonPrimitive)?.intOrNull ?: 1
            counters[block.depth] = start - 1
            kinds[block.depth] = block.ordered
        }
        counters[block.depth] = counters.getValue(block.depth) + 1
        if (block.ordered) out[block.id] = counters.getValue(block.depth)
    }
    return out
}
