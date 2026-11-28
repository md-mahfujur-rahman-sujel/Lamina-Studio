package org.lamina.android.core.themeengine

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.File

class FavoriteWallpaperLibraryTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val pngHeader = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
    private val jpegHeader = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte())
    private val webpHeader = "RIFF".toByteArray() + byteArrayOf(0, 0, 0, 0) + "WEBP".toByteArray()

    private var idCounter = 0

    private fun png(seed: Int, extra: Int = 32) = pngHeader + ByteArray(extra) { (it + seed).toByte() }

    private fun library(
        dir: File = File(tempFolder.root, "favs"),
        maxBytes: Long = FavoriteWallpaperLibrary.DEFAULT_MAX_BYTES,
        probe: (File) -> Pair<Int, Int>? = { 1080 to 1920 },
    ) = FavoriteWallpaperLibrary(
        rootDir = dir,
        imageProbe = probe,
        maxBytes = maxBytes,
        nowMs = { 1_000L + idCounter },
        idFactory = { "id${++idCounter}" },
    )

    private fun saved(result: FavoriteWallpaperImportResult): FavoriteWallpaper {
        assertTrue("expected Saved but was $result", result is FavoriteWallpaperImportResult.Saved)
        return (result as FavoriteWallpaperImportResult.Saved).wallpaper
    }

    @Test
    fun `saves png jpeg and webp by content and lists newest first`() = runBlocking {
        val lib = library()
        val a = saved(lib.importFrom(ByteArrayInputStream(png(1)), "Sunset.PNG"))
        val b = saved(lib.importFrom(ByteArrayInputStream(jpegHeader + ByteArray(20) { 7 }), "Forest.jpeg"))
        val c = saved(lib.importFrom(ByteArrayInputStream(webpHeader + ByteArray(20) { 9 }), "Ocean"))

        assertEquals("png", a.format)
        assertEquals("jpg", b.format)
        assertEquals("webp", c.format)
        assertEquals("Sunset", a.displayName)
        assertEquals("Forest", b.displayName)
        assertEquals(listOf(c.id, b.id, a.id), lib.wallpapers.value.map { it.id })
        assertTrue(lib.resolveFile(a)!!.isFile)
        assertEquals(1080, a.width)
    }

    @Test
    fun `favorites survive a restart with a new library instance`() = runBlocking {
        val dir = File(tempFolder.root, "persist")
        val first = library(dir)
        val a = saved(first.importFrom(ByteArrayInputStream(png(1)), "Keep me"))

        val second = library(dir)
        assertTrue(second.wallpapers.value.isEmpty())
        second.refresh()
        assertEquals(listOf(a), second.wallpapers.value)
        assertNotNull(second.resolveFile(a))
    }

    @Test
    fun `rejects non image content and leaves no temp files behind`() = runBlocking {
        val dir = File(tempFolder.root, "reject")
        val lib = library(dir)
        val res = lib.importFrom(ByteArrayInputStream("<svg><script>alert(1)</script></svg>".toByteArray()), "evil.png")
        assertTrue(res is FavoriteWallpaperImportResult.Rejected)
        assertTrue(lib.wallpapers.value.isEmpty())
        assertTrue(dir.listFiles().orEmpty().none { it.name.startsWith(".tmp-") })
        assertTrue(dir.listFiles().orEmpty().none { it.extension in setOf("png", "jpg", "webp") })
    }

    @Test
    fun `rejects empty oversize corrupt and absurd dimension images`() = runBlocking {
        val small = library(maxBytes = 100)
        assertTrue(small.importFrom(ByteArrayInputStream(ByteArray(0)), "empty.png") is FavoriteWallpaperImportResult.Rejected)
        assertTrue(small.importFrom(ByteArrayInputStream(png(1, extra = 500)), "big.png") is FavoriteWallpaperImportResult.Rejected)

        val corrupt = library(File(tempFolder.root, "corrupt")) { null }
        assertTrue(corrupt.importFrom(ByteArrayInputStream(png(2)), "bad.png") is FavoriteWallpaperImportResult.Rejected)

        val huge = library(File(tempFolder.root, "huge")) { 20_000 to 20_000 }
        assertTrue(huge.importFrom(ByteArrayInputStream(png(3)), "huge.png") is FavoriteWallpaperImportResult.Rejected)

        assertTrue(small.wallpapers.value.isEmpty())
        assertTrue(corrupt.wallpapers.value.isEmpty())
        assertTrue(huge.wallpapers.value.isEmpty())
    }

    @Test
    fun `duplicate content is rejected`() = runBlocking {
        val lib = library()
        saved(lib.importFrom(ByteArrayInputStream(png(1)), "First"))
        val dup = lib.importFrom(ByteArrayInputStream(png(1)), "Second")
        assertTrue(dup is FavoriteWallpaperImportResult.Rejected)
        assertEquals(1, lib.wallpapers.value.size)
    }

    @Test
    fun `delete removes file and entry and rename updates the name`() = runBlocking {
        val lib = library()
        val a = saved(lib.importFrom(ByteArrayInputStream(png(1)), "One"))
        val b = saved(lib.importFrom(ByteArrayInputStream(png(2)), "Two"))
        val fileA = lib.resolveFile(a)!!

        assertTrue(lib.rename(b.id, "  Renamed\u0000 name  "))
        assertEquals("Renamed name", lib.wallpapers.value.first { it.id == b.id }.displayName)

        assertTrue(lib.delete(a.id))
        assertFalse(fileA.exists())
        assertEquals(listOf(b.id), lib.wallpapers.value.map { it.id })
        assertFalse(lib.delete("does-not-exist"))
    }

    @Test
    fun `corrupt index adopts orphan files drops missing ones and clears temp files`() = runBlocking {
        val dir = File(tempFolder.root, "recover")
        val first = library(dir)
        val a = saved(first.importFrom(ByteArrayInputStream(png(1)), "A"))
        val b = saved(first.importFrom(ByteArrayInputStream(png(2)), "B"))

        File(dir, "index.json").writeText("{ this is not json")
        File(dir, ".tmp-leftover").writeBytes(byteArrayOf(1, 2, 3))
        File(dir, b.fileName).delete()

        val second = library(dir)
        second.refresh()

        assertEquals(listOf(a.fileName), second.wallpapers.value.map { it.fileName })
        assertEquals("Recovered wallpaper", second.wallpapers.value.single().displayName)
        assertFalse(File(dir, ".tmp-leftover").exists())
        assertTrue(File(dir, "index.json.corrupt").exists())
    }

    @Test
    fun `resolveFile refuses tampered file names`() {
        val lib = library()
        val evil = FavoriteWallpaper(
            id = "x", displayName = "x", fileName = "../outside.png", format = "png",
            sizeBytes = 1, addedAtEpochMs = 1, sha256Hex = "00", width = 1, height = 1,
        )
        assertNull(lib.resolveFile(evil))
        assertFalse(FavoriteWallpaperLibrary.isSafeFileName("..\\x.png"))
        assertFalse(FavoriteWallpaperLibrary.isSafeFileName("a.svg"))
        assertTrue(FavoriteWallpaperLibrary.isSafeFileName("3f2a-9b.webp"))
    }

    @Test
    fun `sniffExtension identifies supported formats only`() {
        assertEquals("png", FavoriteWallpaperLibrary.sniffExtension(pngHeader, pngHeader.size))
        assertEquals("jpg", FavoriteWallpaperLibrary.sniffExtension(jpegHeader, jpegHeader.size))
        assertEquals("webp", FavoriteWallpaperLibrary.sniffExtension(webpHeader, webpHeader.size))
        assertNull(FavoriteWallpaperLibrary.sniffExtension("GIF89a......".toByteArray(), 12))
        assertNull(FavoriteWallpaperLibrary.sniffExtension(byteArrayOf(), 0))
    }

    @Test
    fun `display names are cleaned and fall back when blank`() {
        assertEquals("Wallpaper 3", FavoriteWallpaperLibrary.sanitizeDisplayName(null, 3))
        assertEquals("Wallpaper 1", FavoriteWallpaperLibrary.sanitizeDisplayName("   .png", 1))
        assertEquals("Mr. Smith", FavoriteWallpaperLibrary.sanitizeDisplayName("Mr. Smith", 1))
        assertEquals(60, FavoriteWallpaperLibrary.sanitizeDisplayName("x".repeat(200), 1).length)
    }
}
