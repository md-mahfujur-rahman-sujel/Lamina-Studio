package org.lamina.desktop

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class WindowsWallpaperCandidatesTest {
    @get:Rule val temp = TemporaryFolder()

    @Test
    fun `falls back to the image Windows keeps when the reported path is stale`() {
        val appData = temp.newFolder("appdata")
        val themes = File(appData, "Microsoft/Windows/Themes").apply { mkdirs() }
        File(themes, "TranscodedWallpaper").writeBytes(byteArrayOf(1, 2, 3))

        val usable = windowsWallpaperCandidates("C:\\gone\\missing.jpg", appData.path).first { it.isFile }

        assertEquals("TranscodedWallpaper", usable.name)
    }

    @Test
    fun `a reported path that exists is preferred`() {
        val appData = temp.newFolder("appdata2")
        val themes = File(appData, "Microsoft/Windows/Themes").apply { mkdirs() }
        File(themes, "TranscodedWallpaper").writeBytes(byteArrayOf(1))
        val reported = temp.newFile("real.jpg").apply { writeBytes(byteArrayOf(9)) }

        val usable = windowsWallpaperCandidates(reported.path, appData.path).first { it.isFile }

        assertEquals(reported.path, usable.path)
    }

    @Test
    fun `no candidates exist when nothing is reported and there is no Windows folder`() {
        assertTrue(windowsWallpaperCandidates(null, null).isEmpty())
        assertTrue(windowsWallpaperCandidates("  ", temp.newFolder("empty").path).none { it.isFile })
    }

    @Test
    fun `image type is detected from file contents`() {
        val jpeg = temp.newFile("a").apply { writeBytes(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte())) }
        val png = temp.newFile("b").apply {
            writeBytes(byteArrayOf(0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte(), 0x0D, 0x0A))
        }
        val unknown = temp.newFile("c").apply { writeBytes(byteArrayOf(0, 1, 2, 3, 4)) }

        assertEquals("jpg", sniffImageExtension(jpeg))
        assertEquals("png", sniffImageExtension(png))
        assertNull(sniffImageExtension(unknown))
    }
}
