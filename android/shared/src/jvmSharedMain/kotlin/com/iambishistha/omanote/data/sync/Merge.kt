package com.iambishistha.omanote.data.sync

import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import java.security.MessageDigest

/** One version of a record: when it was changed, and on which device. */
data class Version(val updatedAt: Long, val changedBy: String)

/** How far a record has seen each device's edits: device id → that device's change number. */
typealias VersionVector = Map<String, Long>

private val vectorSerializer = MapSerializer(String.serializer(), Long.serializer())

fun encodeVector(v: VersionVector): String = Json.encodeToString(vectorSerializer, v)

fun decodeVector(s: String?): VersionVector = s?.let { runCatching { Json.decodeFromString(vectorSerializer, it) }.getOrNull() } ?: emptyMap()

/** [a] has seen everything [b] has. */
fun dominates(a: VersionVector, b: VersionVector): Boolean = b.all { (device, n) -> (a[device] ?: 0L) >= n }

fun mergeVectors(a: VersionVector, b: VersionVector): VersionVector = (a.keys + b.keys).associateWith { maxOf(a[it] ?: 0L, b[it] ?: 0L) }

sealed interface MergeOutcome {
    /** Nothing to do: this device already has the incoming version (or a later one). */
    data object KeepLocal : MergeOutcome
    data object TakeIncoming : MergeOutcome
    /** Changed on both: this device's version stays, now marked as having seen the incoming one. */
    data object LocalWins : MergeOutcome
    /**
     * Pages and notes whose content changed on both: the newer stays at the record's id ([takeIncoming]
     * says whether that's the incoming one) and the older is saved as a new record, [copyId].
     */
    data class KeepBoth(val takeIncoming: Boolean, val copyId: String) : MergeOutcome
}

/** What to do, and the vector the record at its id ends up with. */
data class MergeResult(val outcome: MergeOutcome, val vector: VersionVector)

/** Newer by time; on a tie, the larger device id, so both devices pick the same one. */
fun newer(a: Version, b: Version): Boolean = a.updatedAt > b.updatedAt || (a.updatedAt == b.updatedAt && a.changedBy > b.changedBy)

/**
 * What to do with an [incoming] version of a record that's [local] here (spec §3). The vectors
 * decide whether one came after the other (then it simply wins, however its clock reads) or both
 * changed at the same time; only then does the newer one win, or, for pages and notes whose content
 * differs ([keepsBoth], [contentDiffers]), both are kept.
 */
fun merge(
    local: Version?,
    localVector: VersionVector,
    incoming: Version,
    incomingVector: VersionVector,
    contentDiffers: Boolean,
    keepsBoth: Boolean,
    rowId: String,
    /** This device's copy was edited after its database was put back from an older one, so neither version has seen the other, whatever the vectors say. */
    apart: Boolean = false,
): MergeResult {
    if (local == null) return MergeResult(MergeOutcome.TakeIncoming, incomingVector)
    // The same version (perhaps reached by two routes): keep it, knowing what both have seen.
    if (incoming == local) return MergeResult(MergeOutcome.KeepLocal, mergeVectors(localVector, incomingVector))
    if (!apart && dominates(localVector, incomingVector)) return MergeResult(MergeOutcome.KeepLocal, localVector)
    if (!apart && dominates(incomingVector, localVector)) return MergeResult(MergeOutcome.TakeIncoming, incomingVector)
    val merged = mergeVectors(localVector, incomingVector)
    val incomingWins = newer(incoming, local)
    if (keepsBoth && contentDiffers) return MergeResult(MergeOutcome.KeepBoth(incomingWins, conflictCopyId(if (incomingWins) local else incoming, rowId)), merged)
    return MergeResult(if (incomingWins) MergeOutcome.TakeIncoming else MergeOutcome.LocalWins, merged)
}

/** The conflict copy's id, made from the losing version, so both devices make the same copy. */
fun conflictCopyId(loser: Version, rowId: String): String =
    MessageDigest.getInstance("SHA-256").digest("$rowId|${loser.updatedAt}|${loser.changedBy}".toByteArray())
        .joinToString("") { "%02x".format(it) }.take(32)
