package org.lamina.desktop

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.awt.Color
import java.awt.image.BufferedImage
import java.io.File
import java.time.LocalDate
import javax.imageio.ImageIO

class DesktopCurrentWallpaperCaptureTest {
    @get:Rule val temp = TemporaryFolder()

    private fun writeImage(name: String, shade: Int): File {
        val image = BufferedImage(64, 48, BufferedImage.TYPE_INT_RGB)
        val g = image.createGraphics()
        g.color = Color(shade, 90, 160)
        g.fillRect(0, 0, 64, 48)
        g.dispose()
        return File(temp.root, name).also { check(ImageIO.write(image, "png", it)) }
    }

    private fun capture(
        current: () -> File?,
        settings: DesktopWallpaperAutoSaveSettings = DesktopWallpaperAutoSaveSettings(File(temp.root, "s.properties")),
        store: DesktopFavoriteWallpaperStore = DesktopFavoriteWallpaperStore(File(temp.root, "favs")),
    ) = Triple(
        DesktopCurrentWallpaperCapture(store, settings, current) { LocalDate.of(2026, 11, 28) },
        store,
        settings,
    )

    @Test
    fun `first launch saves the current wallpaper and keeps it`() {
        val wp = writeImage("TranscodedWallpaper", 10)
        val (capture, store, _) = capture({ wp })
        val result = capture.captureIfEnabled()
        assertTrue(result is DesktopCaptureResult.Saved)
        assertEquals("Current wallpaper 2026-11-28", store.list().single().displayName)
        // The OS file itself is untouched.
        assertTrue(wp.isFile)
    }

    @Test
    fun `identical wallpaper is not saved twice`() {
        val wp = writeImage("a.png", 10)
        val (capture, store, _) = capture({ wp })
        capture.captureIfEnabled()
        val second = capture.captureIfEnabled()
        assertTrue(second is DesktopCaptureResult.AlreadySaved)
        assertEquals(1, store.list().size)
    }

    @Test
    fun `a changed wallpaper adds a new entry and old ones stay`() {
        var current = writeImage("a.png", 10)
        val (capture, store, _) = capture({ current })
        capture.captureIfEnabled()
        current = writeImage("b.png", 200)
        assertTrue(capture.captureIfEnabled() is DesktopCaptureResult.Saved)
        assertEquals(2, store.list().size)
    }

    @Test
    fun `auto save off saves nothing but the manual button still works`() {
        val wp = writeImage("a.png", 10)
        val (capture, store, settings) = capture({ wp })
        settings.setEnabled(false)
        assertFalse(settings.isEnabled())
        assertTrue(capture.captureIfEnabled() is DesktopCaptureResult.Disabled)
        assertEquals(0, store.list().size)
        assertTrue(capture.capture() is DesktopCaptureResult.Saved)
        assertEquals(1, store.list().size)
    }

    @Test
    fun `unreadable current wallpaper is reported not guessed`() {
        val (capture, store, _) = capture({ null })
        val result = capture.captureIfEnabled()
        assertTrue(result is DesktopCaptureResult.Unavailable)
        assertEquals(0, store.list().size)
    }

    @Test
    fun `non image file is rejected and nothing is saved`() {
        val junk = File(temp.root, "junk.png").also { it.writeText("not an image") }
        val (capture, store, _) = capture({ junk })
        assertTrue(capture.captureIfEnabled() is DesktopCaptureResult.Unavailable)
        assertEquals(0, store.list().size)
    }

    @Test
    fun `settings default to enabled and persist`() {
        val file = File(temp.root, "x.properties")
        assertTrue(DesktopWallpaperAutoSaveSettings(file).isEnabled())
        DesktopWallpaperAutoSaveSettings(file).setEnabled(false)
        assertFalse(DesktopWallpaperAutoSaveSettings(file).isEnabled())
    }

    @Test
    fun `saved current wallpaper survives restart`() {
        val wp = writeImage("a.png", 10)
        val dir = File(temp.root, "favs")
        capture({ wp }, store = DesktopFavoriteWallpaperStore(dir)).first.captureIfEnabled()
        assertEquals(1, DesktopFavoriteWallpaperStore(dir).list().size)
    }
}
