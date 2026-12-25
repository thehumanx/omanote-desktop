package com.iambishistha.omanote.desktop.sync

import com.iambishistha.omanote.data.sync.PairResult
import com.iambishistha.omanote.data.sync.Pairing
import com.iambishistha.omanote.AppContainer
import com.iambishistha.omanote.desktop.desktopContainer
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermission

/** The desktop's sync key and pairing (plan Review Focus: key survives, owner-only, copied database). */
class DesktopSyncTest {
    private val dirs = mutableListOf<File>()
    private val apps = mutableListOf<AppContainer>()
    private val dirOf = mutableMapOf<AppContainer, File>()

    private fun newDir() = Files.createTempDirectory("omanote").toFile().also { dirs += it }
    private fun app(dir: File = newDir()) = desktopContainer(dir).also { apps += it; dirOf[it] = dir }
    private fun AppContainer.close() = db.close()
    private val AppContainer.dir get() = dirOf.getValue(this)
    private fun DesktopSync(c: AppContainer) = com.iambishistha.omanote.desktop.sync.DesktopSync(c, c.dir)

    @After fun close() { apps.forEach { runCatching { it.close() } }; dirs.forEach { it.deleteRecursively() } }

    @Test fun keepsTheSameKeyAcrossLoads() {
        val file = File(newDir(), "sync-key.p12")
        val first = DesktopIdentity.loadOrCreate(file, "device-1")
        val again = DesktopIdentity.loadOrCreate(file, "device-1")
        assertEquals(first.certSha256, again.certSha256)
        assertArrayEquals(first.certificateDer, again.certificateDer)
        assertNotNull(again.keyManager.getPrivateKey(again.keyManager.chooseServerAlias("EC", null, null)))
    }

    @Test fun fileIsOwnerOnly() {
        val file = File(newDir(), "sync-key.p12")
        DesktopIdentity.loadOrCreate(file, "device-1")
        assertEquals(setOf(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE), Files.getPosixFilePermissions(file.toPath()))
    }

    @Test fun copiedDatabaseIsANewDevice() = runBlocking {
        val dirA = newDir()
        val a = app(dirA)
        DesktopSync(a).identity()
        val before = a.repos.sync.deviceId()
        a.close()
        val dirB = newDir()
        File(dirA, "omanote.db").copyTo(File(dirB, "omanote.db"))
        val b = app(dirB)
        DesktopSync(b).identity()
        assertNotEquals(before, b.repos.sync.deviceId())
    }

    /** S-6: the whole folder copied, key and all. */
    @Test fun aFolderCopiedToAnotherComputerIsANewDeviceAndSaysSo() = runBlocking {
        val dirA = newDir()
        val a = app(dirA)
        fun sync(c: AppContainer, machine: String?) = com.iambishistha.omanote.desktop.sync.DesktopSync(c, c.dir, machine = { machine })
        sync(a, "one").identity()
        a.db.sync().upsertPeer(com.iambishistha.omanote.data.sync.PeerEntity("phone", "Phone", "x", ByteArray(0), pairedAt = 1))
        val before = a.repos.sync.deviceId()
        a.close()
        val dirB = newDir()
        dirA.copyRecursively(dirB, overwrite = true)

        // Opened again where it was, or where the computer can't be told: the same device.
        val again = app(dirA)
        sync(again, "one").identity(); sync(again, null).identity()
        assertEquals(before, again.repos.sync.deviceId())
        assertEquals(1, again.db.sync().peers().size)

        val b = app(dirB)
        var told = 0
        sync(b, "two").apply { onMoved = { told++ } }.identity()
        assertNotEquals(before, b.repos.sync.deviceId())
        assertEquals(0, b.db.sync().peers().size)
        assertEquals(1, told)
        sync(b, "two").apply { onMoved = { told++ } }.identity()
        assertEquals("said once", 1, told)
    }

    @Test fun nameIsTheComputersBeforeSyncStarts() = runBlocking {
        val sync = DesktopSync(app())
        assertNotEquals("Another device", sync.deviceName())
    }

    @Test fun pairsWithAnotherDeviceOverRealTls() = runBlocking {
        val laptop = app()
        val phone = app()
        val sync = DesktopSync(laptop)
        val phonePairing = Pairing(phone.db, phone.repos, DesktopIdentity.loadOrCreate(File(phone.dir, "sync-key.p12"), phone.repos.sync.deviceId()), phone.clock::now)
        phone.repos.sync.setDeviceName("Phone")
        val open = sync.offer("127.0.0.1")
        try {
            coroutineScope {
                val waiting = async { open.awaitPaired() }
                val accepted = phonePairing.accept(open.offer)
                assertEquals(PairResult.Paired(laptop.repos.sync.deviceName()), accepted)
                assertEquals(PairResult.Paired("Phone"), withTimeout(10_000) { waiting.await() })
            }
        } finally { open.close() }
        assertEquals(listOf(phone.repos.sync.deviceId()), laptop.db.sync().peers().map { it.deviceId })
        assertEquals(listOf(laptop.repos.sync.deviceId()), phone.db.sync().peers().map { it.deviceId })
    }
}
