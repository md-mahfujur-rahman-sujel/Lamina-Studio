package org.lamina.desktop

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class KdeWallpaperAdapterTest {
    @get:Rule val temp = TemporaryFolder()

    @Test
    fun `captures single screen static wallpaper and applies through generated Plasma script`() {
        val current = File(temp.newFolder("kde-current"), "current.png").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        val commands = mutableListOf<List<String>>()
        val runner = DesktopCommandRunner { command ->
            commands += command
            when {
                command.lastOrNull() == "--version" -> "qdbus6 6.0"
                command.lastOrNull()?.contains("var ds = desktopsForActivity") == true &&
                    command.last().contains("plugin ===") ->
                    """{"ok":true,"desktopCount":1,"plugin":"org.kde.image","image":"${current.toURI()}"}"""
                else -> """{"ok":true,"desktopCount":1}"""
            }
        }
        val adapter = KdeWallpaperAdapter(runner)

        assertTrue(adapter.capability().supported)
        assertEquals(current.absolutePath, adapter.captureCurrentWallpaper()?.imagePath)
        val selected = File(temp.newFolder("kde-selected"), "selected.png").apply { writeBytes(byteArrayOf(4, 5, 6)) }
        assertTrue(adapter.applyWallpaper(selected).isSuccess)
        val applyScript = commands.last().last()
        assertTrue(applyScript.contains("org.kde.image"))
        assertTrue(applyScript.contains(selected.toURI().toASCIIString()))
        assertTrue(applyScript.contains("d.reloadConfig()"))
    }

    @Test
    fun `refuses unsupported wallpaper plugins and multiple desktop containments`() {
        var captureResponse = """{"ok":false,"desktopCount":1,"plugin":"org.kde.slideshow","image":""}"""
        val adapter = KdeWallpaperAdapter(DesktopCommandRunner { command ->
            if (command.lastOrNull() == "--version") "qdbus6 6.0" else captureResponse
        })

        assertEquals(null, adapter.captureCurrentWallpaper())
        captureResponse = """{"ok":false,"desktopCount":2,"plugin":"org.kde.image","image":"file:///tmp/a.png"}"""
        assertEquals(null, adapter.captureCurrentWallpaper())
    }

    @Test
    fun `reports apply failure when Plasma rejects script result`() {
        val adapter = KdeWallpaperAdapter(DesktopCommandRunner { command ->
            if (command.lastOrNull() == "--version") "qdbus6 6.0" else """{"ok":false,"desktopCount":2}"""
        })
        val selected = File(temp.newFolder("rejected"), "image.png").apply { writeBytes(byteArrayOf(1)) }

        val result = adapter.applyWallpaper(selected)

        assertFalse(result.isSuccess)
    }
}
