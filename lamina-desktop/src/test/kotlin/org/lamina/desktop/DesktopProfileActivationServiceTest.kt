package org.lamina.desktop

import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class DesktopProfileActivationServiceTest {
    @get:Rule val temp = TemporaryFolder()

    @Test
    fun `activation refuses an uninstalled theme and leaves the OS untouched`() {
        val directory = temp.newFolder("missing-theme")
        val adapter = FakeWallpaperAdapter(File(directory, "current.png"))
        val service = DesktopProfileActivationService(
            ThemePackageLibrary(File(directory, "themes")),
            DesktopWallpaperService(adapter, File(directory, "profile.properties"), File(directory, "backups")),
        )

        val result = service.activateWallpaper(
            DesktopAppearanceProfile("Work", "org.lamina.theme.missing"),
            emptyList(),
        )

        assertTrue(result.isFailure)
        assertFalse(adapter.applied)
    }

    @Test
    fun `activation rejects a modified package wallpaper before applying it`() {
        val directory = temp.newFolder("tampered-theme")
        val library = ThemePackageLibrary(File(directory, "themes"))
        val fixture = javaClass.getResourceAsStream("/studio_cupertino_frost_v2.zip")!!.use { it.readBytes() }
        val archive = File(directory, "theme.zip").apply { writeBytes(fixture) }
        val theme = library.importPackage(archive)
        val wallpaper = theme.homeWallpaper!!
        wallpaper.appendText("changed")
        val current = File(directory, "current.png").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        val adapter = FakeWallpaperAdapter(current)
        val service = DesktopProfileActivationService(
            library,
            DesktopWallpaperService(adapter, File(directory, "profile.properties"), File(directory, "backups")),
        )

        val result = service.activateWallpaper(
            DesktopAppearanceProfile("Frost", theme.id),
            listOf(theme),
        )

        assertTrue(result.isFailure)
        assertFalse(adapter.applied)
    }

    @Test
    fun `activation applies an intact saved profile wallpaper and reports its real scope`() {
        val directory = temp.newFolder("valid-profile")
        val library = ThemePackageLibrary(File(directory, "themes"))
        val archive = File(directory, "theme.zip").apply { writeBytes(packageWithWallpaper()) }
        val theme = library.importPackage(archive)
        val current = File(directory, "current.png").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        val adapter = FakeWallpaperAdapter(current)
        val service = DesktopProfileActivationService(
            library,
            DesktopWallpaperService(adapter, File(directory, "profile.properties"), File(directory, "backups")),
        )

        val result = service.activateWallpaper(
            DesktopAppearanceProfile("Work", theme.id),
            listOf(theme),
        )

        assertTrue(result.isSuccess)
        assertTrue(adapter.applied)
        assertTrue(result.getOrThrow().contains("Other desktop theme components remain unapplied"))
    }

    private fun packageWithWallpaper(): ByteArray {
        val wallpaper = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
        val hash = MessageDigest.getInstance("SHA-256").digest(wallpaper).joinToString("") { "%02x".format(it) }
        val manifest = buildJsonObject {
            put("schemaVersion", 2)
            put("format", "lamina-theme-package")
            put("packageType", "standard-theme")
            put("id", "org.lamina.theme.profile")
            put("name", "Profile theme")
            put("version", "1.0")
            put("category", "Minimal")
            putJsonObject("components") { putJsonArray("wallpapers") { add("assets/wallpapers/home.png") } }
            putJsonObject("integrity") {
                put("algorithm", "SHA-256")
                putJsonObject("assets") { put("assets/wallpapers/home.png", hash) }
            }
        }.toString().toByteArray()
        return ByteArrayOutputStream().use { output ->
            ZipOutputStream(output).use { zip ->
                zip.putNextEntry(ZipEntry("manifest.json")); zip.write(manifest); zip.closeEntry()
                zip.putNextEntry(ZipEntry("assets/wallpapers/home.png")); zip.write(wallpaper); zip.closeEntry()
            }
            output.toByteArray()
        }
    }

    private class FakeWallpaperAdapter(private var current: File) : DesktopWallpaperAdapter {
        var applied = false
        override fun capability() = DesktopCapability(true, "test adapter")
        override fun captureCurrentWallpaper() = current.takeIf(File::isFile)?.let { DesktopWallpaperSnapshot(it.absolutePath) }
        override fun applyWallpaper(image: File): Result<Unit> = runCatching { current = image; applied = true }
    }
}
