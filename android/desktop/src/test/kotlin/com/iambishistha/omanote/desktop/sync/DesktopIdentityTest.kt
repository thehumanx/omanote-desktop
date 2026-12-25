package com.iambishistha.omanote.desktop.sync

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import java.net.URI
import java.nio.file.FileSystems
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermissions

class DesktopIdentityTest {
    @Test fun theKeyIsKeptAndOnlyItsOwnerCanReadIt() {
        val file = Files.createTempDirectory("omanote").resolve("sync/key.p12")
        val made = DesktopIdentity.loadOrCreate(file, "laptop")
        assertEquals("rw-------", PosixFilePermissions.toString(Files.getPosixFilePermissions(file)))
        assertArrayEquals(made.certificateDer, DesktopIdentity.loadOrCreate(file, "laptop").certificateDer)
    }

    /** Windows has no POSIX permissions, and asking for them throws. A zip's file system, the same on every machine, has none either. */
    @Test fun theKeyIsMadeWhereThereAreNoPosixPermissions() {
        val zip = Files.createTempDirectory("omanote").resolve("disk.zip")
        FileSystems.newFileSystem(URI.create("jar:${zip.toUri()}"), mapOf("create" to "true")).use { disk ->
            val file = disk.getPath("/omanote/key.p12")
            val made = DesktopIdentity.loadOrCreate(file, "laptop")
            assertArrayEquals(made.certificateDer, DesktopIdentity.loadOrCreate(file, "laptop").certificateDer)
        }
    }
}
