package com.iambishistha.omanote.desktop.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ManifestVerifierTest {
    private val json = UpdateTestKeys.manifest("1.0.1", mapOf("linux-appimage" to Triple("https://example.test/a", 3L, "abc"))).toByteArray()

    @Test fun acceptsAManifestSignedWithOurKey() {
        val release = verifyManifest(json, UpdateTestKeys.sign(json), UpdateTestKeys.raw(UpdateTestKeys.pair))
        assertEquals("1.0.1", release?.version)
        assertEquals(3L, release?.assets?.get("linux-appimage")?.size)
    }

    @Test fun rejectsOneChangedByte() {
        val tampered = json.copyOf().also { it[10] = (it[10] + 1).toByte() }
        assertNull(verifyManifest(tampered, UpdateTestKeys.sign(json), UpdateTestKeys.raw(UpdateTestKeys.pair)))
    }

    @Test fun rejectsAnotherKeysSignature() {
        assertNull(verifyManifest(json, UpdateTestKeys.sign(json, UpdateTestKeys.other), UpdateTestKeys.raw(UpdateTestKeys.pair)))
    }

    @Test fun rejectsACaptivePortalsPage() {
        val html = "<html><body>Log in to the Wi-Fi</body></html>".toByteArray()
        assertNull(verifyManifest(html, "not base64 !!", UpdateTestKeys.raw(UpdateTestKeys.pair)))
        assertNull(verifyManifest(html, UpdateTestKeys.sign(html), UpdateTestKeys.raw(UpdateTestKeys.pair)))
    }
}
