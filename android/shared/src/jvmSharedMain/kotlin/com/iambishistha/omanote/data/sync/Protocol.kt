package com.iambishistha.omanote.data.sync

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** The sync protocol's version; a device speaking another one is told so and the sync stops. */
const val PROTOCOL_VERSION = 1

/** The messages (spec §8). Every one travels as one JSON frame. */
@Serializable
sealed interface Msg {
    /** [recopyKeeper]: after a long time apart, the device whose copy wins everything this time. */
    @Serializable @SerialName("hello") data class Hello(val deviceId: String, val protocol: Int, val clockMillis: Long, val recopyKeeper: String? = null) : Msg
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
    @Serializable @SerialName("bye") data class Bye(val reason: String) : Msg
}

internal val ProtocolJson = Json { ignoreUnknownKeys = true; explicitNulls = false; encodeDefaults = true; classDiscriminator = "t" }

internal fun Msg.encode(): ByteArray = ProtocolJson.encodeToString(Msg.serializer(), this).toByteArray()

internal fun decodeMsg(frame: ByteArray): Msg = ProtocolJson.decodeFromString(Msg.serializer(), frame.decodeToString())
