package com.iambishistha.omanote.desktop.update

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Base64

/**
 * The release workflow signs latest.json with scripts/desktop-release/sign-latest.mjs (Node); the
 * app checks it here. These fixtures were made by that script with a throwaway key, so a change to
 * either side's format fails this test.
 */
class NodeSignedManifestTest {
    private fun resource(name: String) = javaClass.getResource("/update/$name")!!.readBytes()

    @Test fun aManifestSignedByTheReleaseScriptVerifies() {
        val key = Base64.getDecoder().decode(resource("test-public-key.txt").decodeToString().trim())
        val release = verifyManifest(resource("latest.json"), resource("latest.json.sig").decodeToString(), key)
        assertEquals("1.0.1", release?.version)
        assertEquals(3L, release?.assets?.get("linux-appimage")?.size)
    }
}
