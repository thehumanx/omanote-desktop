package com.iambishistha.omanote.ui.update

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** One installer in a release: where it is, and what it must be once downloaded. */
@Serializable
data class ReleaseAsset(val url: String, val size: Long, val sha256: String)

/**
 * A desktop release as its signed `latest.json` describes it (spec
 * 2026-12-04-apps-only-website-and-desktop-releases §3–4): the version, its notes, and an installer
 * per platform key (windows-x64, macos-arm64, macos-x64, linux-appimage, linux-deb).
 */
@Serializable
data class Release(val version: String, val notes: String = "", @SerialName("platforms") val assets: Map<String, ReleaseAsset> = emptyMap())

/** Where the desktop's update stands. The phone never has one (Play updates it). */
sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data class Available(val release: Release, val asset: ReleaseAsset) : UpdateState
    data class Downloading(val fraction: Float) : UpdateState
    data class Ready(val file: java.io.File, val release: Release) : UpdateState
    data class Failed(val message: String) : UpdateState
}
