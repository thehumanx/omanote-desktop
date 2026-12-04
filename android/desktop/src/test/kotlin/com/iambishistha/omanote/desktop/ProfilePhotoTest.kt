package com.iambishistha.omanote.desktop

import com.iambishistha.omanote.data.profile.DesktopProfilePhoto
import kotlinx.coroutines.runBlocking
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.jetbrains.skia.Surface
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.nio.file.Files

/** The desktop's profile photo: a square from the middle of the picture, as on the phone. */
class ProfilePhotoTest {
    @Test fun aWidePictureBecomesTheSquarePhoto() = runBlocking {
        val dir = Files.createTempDirectory("omanote").toFile()
        val store = DesktopProfilePhoto(dir)
        val png = Surface.makeRasterN32Premul(900, 600).makeImageSnapshot().encodeToData(EncodedImageFormat.PNG)!!.bytes
        store.setFromBytes(png)
        val saved = assertNotNull(store.savedFile()).let { store.savedFile()!! }
        val image = Image.makeFromEncoded(saved.readBytes())
        assertEquals(384 to 384, image.width to image.height)
        assertNotNull(store.photo.value)
        store.remove()
        assertNull(store.savedFile())
    }

    @Test fun notAPictureIsRefused() = runBlocking {
        assertFalse(DesktopProfilePhoto(Files.createTempDirectory("omanote").toFile()).setFromBytes("hello".toByteArray()))
    }
}
