package com.iambishistha.omanote.data.sync

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** The sync protocol's version; a device speaking another one is told so and the sync stops. */
const val PROTOCOL_VERSION = 1

/** In a hello: this device can send and receive files (spec 2026-12-24-file-sending). Older apps ignore the list. */
const val FEATURE_FILES = "files"

/** The messages (spec §8). Every one travels as one JSON frame. */
@Serializable
sealed interface Msg {
    /**
     * [recopyKeeper]: after a long time apart, the device whose copy wins everything this time.
     * [features]: what this app can do beyond version 1 (none from 1.1.0 and older). A message an
     * older app doesn't know ends its line, so new ones go only to a device that lists them.
     */
    @Serializable @SerialName("hello") data class Hello(val deviceId: String, val protocol: Int, val clockMillis: Long, val recopyKeeper: String? = null, val features: List<String> = emptyList()) : Msg
    /** Send me your changes after this change number (yours). */
    @Serializable @SerialName("changes") data class Changes(val sinceSeq: Long) : Msg
    @Serializable @SerialName("batch") data class Batch(val batch: ChangeBatch) : Msg
    /** Applied your changes up to this change number. */
    @Serializable @SerialName("ack") data class Ack(val upToSeq: Long) : Msg
    @Serializable @SerialName("needImages") data class NeedImages(val keys: List<String>) : Msg
    @Serializable @SerialName("image") data class Image(val key: String, val mime: String, val base64: String) : Msg
    @Serializable @SerialName("imagesDone") data object ImagesDone : Msg
    /** I have everything you had when I asked. */
    @Serializable @SerialName("done") data object Done : Msg
    /** Keeps a quiet live line alive; a line silent past the idle time has dropped. */
    @Serializable @SerialName("ping") data object Ping : Msg
    /** Something changed here: ask again. */
    @Serializable @SerialName("nudge") data object Nudge : Msg
    /** I have files to move and you're the one who dials: please open the file line. Only to a device with [FEATURE_FILES]. */
    @Serializable @SerialName("openFiles") data object OpenFiles : Msg
    @Serializable @SerialName("bye") data class Bye(val reason: String) : Msg
}

internal val ProtocolJson = Json { ignoreUnknownKeys = true; explicitNulls = false; encodeDefaults = true; classDiscriminator = "t" }

internal fun Msg.encode(): ByteArray = ProtocolJson.encodeToString(Msg.serializer(), this).toByteArray()

internal fun decodeMsg(frame: ByteArray): Msg = ProtocolJson.decodeFromString(Msg.serializer(), frame.decodeToString())

/** The first frame of a line that isn't sync: what it's for, and whose it is. */
@Serializable
data class LineHello(val line: String, val deviceId: String)

/** [LineHello.line] for the line files travel on. */
const val LINE_FILES = "files"

enum class LineKind { SYNC, FILES }

/** What a new line is for, from its first frame. Anything but a [LineHello] is sync, as every line was before. */
fun lineKind(firstFrame: ByteArray): LineKind {
    val hello = runCatching { ProtocolJson.decodeFromString(LineHello.serializer(), firstFrame.decodeToString()) }.getOrNull()
    return if (hello?.line == LINE_FILES) LineKind.FILES else LineKind.SYNC
}
