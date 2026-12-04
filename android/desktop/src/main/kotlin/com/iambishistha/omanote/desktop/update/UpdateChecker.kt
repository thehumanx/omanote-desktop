package com.iambishistha.omanote.desktop.update

import com.iambishistha.omanote.ui.update.UpdateState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Asks the public releases repo for its signed `latest.json` (spec §4). A plain GET of two public
 * files: no cookies, nothing about the user or their notes. Every failure (offline, a 404 before the
 * first release, a rate limit, a bad signature) is quiet and gives [UpdateState.Idle].
 */
class UpdateChecker(
    private val http: OkHttpClient,
    private val baseUrl: String,
    private val publicKey: ByteArray,
    private val currentVersion: String,
    private val platform: String,
) {
    suspend fun check(): UpdateState = withContext(Dispatchers.IO) {
        runCatching {
            val manifest = get("latest.json") ?: return@runCatching UpdateState.Idle
            val signature = get("latest.json.sig") ?: return@runCatching UpdateState.Idle
            val release = verifyManifest(manifest, signature.decodeToString(), publicKey) ?: return@runCatching UpdateState.Idle
            val asset = release.assets[platform]
            if (asset != null && Versions.isNewer(release.version, currentVersion)) UpdateState.Available(release, asset) else UpdateState.Idle
        }.getOrDefault(UpdateState.Idle)
    }

    private fun get(name: String): ByteArray? =
        http.newCall(Request.Builder().url(baseUrl.trimEnd('/') + "/" + name).build()).execute().use { response ->
            if (response.isSuccessful) response.body?.bytes() else null
        }

    companion object {
        /** Where releases live: the latest release of the public repo, by fixed file names. */
        const val RELEASES_BASE = "https://github.com/thehumanx/omanote-desktop/releases/latest/download/"
    }
}
