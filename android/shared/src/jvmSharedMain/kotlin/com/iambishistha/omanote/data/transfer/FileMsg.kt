package com.iambishistha.omanote.data.transfer

import com.iambishistha.omanote.data.sync.ProtocolJson
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** A frame's first byte on the file line: a [FileMsg] as JSON, or a piece of the file being sent. */
const val FRAME_MSG: Byte = 0
const val FRAME_PIECE: Byte = 1

/** How much of a file goes in one frame: small enough that memory stays flat and a stop is quick. */
const val PIECE_BYTES = 256 * 1024

/**
 * What the two sides of a file line say. The receiving side leads: it asks for one file at a time
 * ([Want]) and the other answers with [Start], pieces, and how it ended.
 */
@Serializable
sealed interface FileMsg {
    /** Send me this file, from [from]; [modifiedAt] and [size] are the original's when I took what I have. */
    @Serializable @SerialName("want") data class Want(val id: String, val from: Long, val modifiedAt: Long? = null, val size: Long? = null) : FileMsg
    @Serializable @SerialName("got") data class Got(val id: String) : FileMsg
    @Serializable @SerialName("noRoom") data class NoRoom(val id: String) : FileMsg

    /** Pieces of [id] follow, from [from]: 0 when the file changed since the receiver's part was taken. */
    @Serializable @SerialName("start") data class Start(val id: String, val from: Long, val size: Long? = null, val modifiedAt: Long? = null) : FileMsg
    /** [size]: how much it really was, when the app it came from keeps saying otherwise. */
    @Serializable @SerialName("end") data class End(val id: String, val size: Long? = null) : FileMsg
    /** The file was edited while it was being sent: what arrived is no good. */
    @Serializable @SerialName("changed") data class Changed(val id: String) : FileMsg
    /** The file can't be read any more, or isn't yours to ask for. */
    @Serializable @SerialName("gone") data class Gone(val id: String) : FileMsg

    /** Cancelled, from either side; or given up on by the receiver, with the [FileProblem] that did it. */
    @Serializable @SerialName("stop") data class Stop(val id: String, val problem: String? = null) : FileMsg
    /** Nothing more to ask for. When both sides say it, the line closes. */
    @Serializable @SerialName("idle") data object Idle : FileMsg
    @Serializable @SerialName("ping") data object Ping : FileMsg
}

fun FileMsg.frame(): ByteArray = byteArrayOf(FRAME_MSG) + ProtocolJson.encodeToString(FileMsg.serializer(), this).toByteArray()

fun decodeFileMsg(frame: ByteArray): FileMsg = ProtocolJson.decodeFromString(FileMsg.serializer(), frame.decodeToString(1, frame.size))
