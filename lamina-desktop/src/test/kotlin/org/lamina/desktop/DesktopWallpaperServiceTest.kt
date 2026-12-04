package org.lamina.desktop

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class DesktopWallpaperServiceTest {
    @get:Rule val temp = TemporaryFolder()

    @Test
    fun `wallpaper apply captures backup and restore returns the previous image`() {
        val directory = temp.newFolder("wallpapers")
        val before = File(directory, "before.png").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        val selected = File(directory, "selected.jpg").apply { writeBytes(byteArrayOf(4, 5, 6)) }
        val adapter = FakeWallpaperAdapter(before)
        val service = DesktopWallpaperService(adapter, File(directory, "profile.properties"), File(directory, "backups"))

        assertTrue(service.applyWallpaper(selected).isSuccess)
        assertEquals(selected.absolutePath, adapter.current.absolutePath)
        assertTrue(service.restorePreviousWallpaper().isSuccess)
        assertEquals(byteArrayOf(1, 2, 3).toList(), adapter.current.readBytes().toList())
    }

    @Test
    fun `wallpaper operation fails closed when backup cannot be read or the type is unsupported`() {
        val directory = temp.newFolder("no-wallpaper")
        val selected = File(directory, "selected.png").apply { writeBytes(byteArrayOf(1)) }
        val missingCurrent = FakeWallpaperAdapter(File(directory, "missing.png"))
        val service = DesktopWallpaperService(missingCurrent, File(directory, "profile.properties"), File(directory, "backups"))

        assertTrue(service.applyWallpaper(selected).isFailure)
        assertFalse(missingCurrent.applied)
        assertTrue(service.applyWallpaper(File(directory, "selected.svg").apply { writeText("<svg/>") }).isFailure)
    }

    @Test
    fun `partial wallpaper failure triggers automatic restore from the saved backup`() {
        val directory = temp.newFolder("wallpaper-rollback")
        val before = File(directory, "before.png").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        val selected = File(directory, "selected.png").apply { writeBytes(byteArrayOf(4, 5, 6)) }
        val adapter = FailingWallpaperAdapter(before)
        val service = DesktopWallpaperService(adapter, File(directory, "profile.properties"), File(directory, "backups"))

        val result = service.applyWallpaper(selected)

        assertTrue(result.isFailure)
        assertEquals(listOf<Byte>(1, 2, 3), adapter.current.readBytes().toList())
        assertTrue(result.exceptionOrNull()?.message.orEmpty().contains("previous wallpaper was restored"))
    }

    @Test
    fun `the replaced wallpaper is handed to onBeforeReplace before it changes`() {
        val directory = temp.newFolder("keep-previous")
        val before = File(directory, "before.png").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        val selected = File(directory, "selected.png").apply { writeBytes(byteArrayOf(4, 5, 6)) }
        val adapter = FakeWallpaperAdapter(before)
        val seen = mutableListOf<List<Byte>>()
        val service = DesktopWallpaperService(
            adapter,
            File(directory, "profile.properties"),
            File(directory, "backups"),
            onBeforeReplace = { previous -> seen += previous.readBytes().toList(); assertFalse(adapter.applied) },
        )

        assertTrue(service.applyWallpaper(selected).isSuccess)
        assertEquals(listOf(listOf<Byte>(1, 2, 3)), seen)
    }

    @Test
    fun `a failing onBeforeReplace never blocks applying the wallpaper`() {
        val directory = temp.newFolder("keep-previous-fails")
        val before = File(directory, "before.png").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        val selected = File(directory, "selected.png").apply { writeBytes(byteArrayOf(4, 5, 6)) }
        val adapter = FakeWallpaperAdapter(before)
        val service = DesktopWallpaperService(
            adapter,
            File(directory, "profile.properties"),
            File(directory, "backups"),
            onBeforeReplace = { error("disk full") },
        )

        assertTrue(service.applyWallpaper(selected).isSuccess)
        assertTrue(adapter.applied)
    }

    private class FakeWallpaperAdapter(var current: File) : DesktopWallpaperAdapter {
        var applied = false
        override fun capability() = DesktopCapability(true, "test adapter")
        override fun captureCurrentWallpaper() = current.takeIf(File::isFile)?.let { DesktopWallpaperSnapshot(it.absolutePath) }
        override fun applyWallpaper(image: File): Result<Unit> = runCatching { current = image; applied = true }
    }

    private class FailingWallpaperAdapter(var current: File) : DesktopWallpaperAdapter {
        override fun capability() = DesktopCapability(true, "test adapter")
        override fun captureCurrentWallpaper() = DesktopWallpaperSnapshot(current.absolutePath)
        override fun applyWallpaper(image: File): Result<Unit> {
            current = image
            return Result.failure(IllegalStateException("simulated second-step failure"))
        }
        override fun restoreWallpaper(snapshot: DesktopWallpaperSnapshot, backupImage: File): Result<Unit> = runCatching {
            current = backupImage
        }
    }
}
