package org.lamina.desktop

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.awt.Color
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import javax.imageio.ImageIO

class DesktopFavoriteWallpaperStoreTest {
    @get:Rule val temp = TemporaryFolder()

    private var counter = 0

    private val pngHeader = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)

    /** A real image encoded by ImageIO so the default probe and thumbnailer are exercised. */
    private fun realImage(format: String, width: Int, height: Int, shade: Int): ByteArray {
        val image = BufferedImage(width, height, BufferedImage.TYPE_INT_RGB)
        val g = image.createGraphics()
        g.color = Color(shade, 120, 200)
        g.fillRect(0, 0, width, height)
        g.dispose()
        return ByteArrayOutputStream().also { check(ImageIO.write(image, format, it)) }.toByteArray()
    }

    private fun fakeStore(
        dir: File = File(temp.root, "favs"),
        maxBytes: Long = DesktopFavoriteWallpaperStore.DEFAULT_MAX_BYTES,
        probe: (File, String) -> Pair<Int, Int>? = { _, _ -> 1920 to 1080 },
    ) = DesktopFavoriteWallpaperStore(
        rootDir = dir,
        imageProbe = probe,
        thumbnailer = { _, _, _ -> false },
        maxBytes = maxBytes,
        nowMs = { 1_000L + counter },
        idFactory = { "id${++counter}" },
    )

    private fun fakePng(seed: Int, extra: Int = 32) = pngHeader + ByteArray(extra) { (it + seed).toByte() }

    private fun saved(result: DesktopFavoriteImportResult): DesktopFavoriteWallpaper {
        assertTrue("expected Saved but was $result", result is DesktopFavoriteImportResult.Saved)
        return (result as DesktopFavoriteImportResult.Saved).wallpaper
    }

    @Test
    fun `imports real png and jpeg with dimensions and thumbnails`() {
        val store = DesktopFavoriteWallpaperStore(File(temp.root, "real"))
        val png = saved(store.importStream(ByteArrayInputStream(realImage("png", 800, 600, 10)), "Sunset.PNG"))
        val jpg = saved(store.importStream(ByteArrayInputStream(realImage("jpg", 1000, 500, 90)), "Forest.jpeg"))

        assertEquals("png", png.format)
        assertEquals(800, png.width)
        assertEquals(600, png.height)
        assertEquals("Sunset", png.displayName)
        assertEquals("jpg", jpg.format)
        assertEquals(1000, jpg.width)
        assertEquals(listOf(jpg.id, png.id), store.list().map { it.id })

        val thumb = store.thumbnailFor(png)
        assertNotNull(thumb)
        val thumbImage = ImageIO.read(thumb!!)
        assertTrue(maxOf(thumbImage.width, thumbImage.height) <= DesktopFavoriteWallpaperStore.THUMBNAIL_MAX_PX)
        assertTrue(store.verifyIntegrity(png))
    }

    @Test
    fun `favorites persist across store instances`() {
        val dir = File(temp.root, "persist")
        val first = fakeStore(dir)
        val a = saved(first.importStream(ByteArrayInputStream(fakePng(1)), "Keep me"))

        val second = fakeStore(dir)
        assertEquals(listOf(a), second.list())
        assertNotNull(second.fileFor(a))
    }

    @Test
    fun `rejects non image content and leaves no files behind`() {
        val dir = File(temp.root, "reject")
        val store = fakeStore(dir)
        val result = store.importStream(ByteArrayInputStream("<svg><script>alert(1)</script></svg>".toByteArray()), "evil.png")
        assertTrue(result is DesktopFavoriteImportResult.Rejected)
        assertTrue(store.list().isEmpty())
        assertTrue(dir.listFiles().orEmpty().none { it.name.startsWith(".tmp-") || it.extension in setOf("png", "jpg", "webp") })
    }

    @Test
    fun `rejects empty oversize corrupt and absurd images`() {
        val small = fakeStore(maxBytes = 100)
        assertTrue(small.importStream(ByteArrayInputStream(ByteArray(0)), "empty.png") is DesktopFavoriteImportResult.Rejected)
        assertTrue(small.importStream(ByteArrayInputStream(fakePng(1, extra = 500)), "big.png") is DesktopFavoriteImportResult.Rejected)

        val corrupt = fakeStore(File(temp.root, "corrupt")) { _, _ -> null }
        assertTrue(corrupt.importStream(ByteArrayInputStream(fakePng(2)), "bad.png") is DesktopFavoriteImportResult.Rejected)

        val huge = fakeStore(File(temp.root, "huge")) { _, _ -> 20_000 to 20_000 }
        assertTrue(huge.importStream(ByteArrayInputStream(fakePng(3)), "huge.png") is DesktopFavoriteImportResult.Rejected)

        assertTrue(small.list().isEmpty())
        assertTrue(corrupt.list().isEmpty())
        assertTrue(huge.list().isEmpty())
    }

    @Test
    fun `duplicate content is rejected`() {
        val store = fakeStore()
        saved(store.importStream(ByteArrayInputStream(fakePng(1)), "First"))
        assertTrue(store.importStream(ByteArrayInputStream(fakePng(1)), "Second") is DesktopFavoriteImportResult.Rejected)
        assertEquals(1, store.list().size)
    }

    @Test
    fun `delete removes files and entry and rename updates the name`() {
        val store = DesktopFavoriteWallpaperStore(File(temp.root, "delete"))
        val a = saved(store.importStream(ByteArrayInputStream(realImage("png", 100, 100, 1)), "One"))
        val b = saved(store.importStream(ByteArrayInputStream(realImage("png", 100, 100, 2)), "Two"))
        val fileA = store.fileFor(a)!!
        val thumbA = store.thumbnailFor(a)!!

        assertTrue(store.rename(b.id, "  Renamed\u0000 name  "))
        assertEquals("Renamed name", store.list().first { it.id == b.id }.displayName)

        assertTrue(store.delete(a.id))
        assertFalse(fileA.exists())
        assertFalse(thumbA.exists())
        assertEquals(listOf(b.id), store.list().map { it.id })
        assertFalse(store.delete("does-not-exist"))
    }

    @Test
    fun `corrupt index adopts orphan images drops missing ones and clears temp files`() {
        val dir = File(temp.root, "recover")
        val first = fakeStore(dir)
        val a = saved(first.importStream(ByteArrayInputStream(fakePng(1)), "A"))
        val b = saved(first.importStream(ByteArrayInputStream(fakePng(2)), "B"))

        File(dir, "index.json").writeText("{ this is not json")
        File(dir, ".tmp-leftover").writeBytes(byteArrayOf(1, 2, 3))
        File(dir, b.fileName).delete()

        val second = fakeStore(dir)
        assertEquals(listOf(a.fileName), second.list().map { it.fileName })
        assertEquals("Recovered wallpaper", second.list().single().displayName)
        assertFalse(File(dir, ".tmp-leftover").exists())
        assertTrue(File(dir, "index.json.corrupt").exists())
    }

    @Test
    fun `tampered stored file fails integrity verification and is not applied`() {
        val dir = File(temp.root, "tamper")
        val store = fakeStore(dir)
        val fav = saved(store.importStream(ByteArrayInputStream(fakePng(1)), "Wall"))
        assertTrue(store.verifyIntegrity(fav))

        store.fileFor(fav)!!.appendBytes(byteArrayOf(9, 9, 9))
        assertFalse(store.verifyIntegrity(fav))

        val applied = mutableListOf<File>()
        val adapter = RecordingAdapter(File(temp.root, "current.png").apply { writeBytes(fakePng(5)) }, applied)
        val service = DesktopFavoriteWallpaperService(
            store,
            DesktopWallpaperService(adapter, File(temp.root, "profile.properties"), File(temp.root, "backups")),
        )
        val result = service.apply(fav)
        assertTrue(result.isFailure)
        assertTrue(applied.isEmpty())
    }

    @Test
    fun `verified favorite is applied through the wallpaper service with a backup`() {
        val store = fakeStore(File(temp.root, "apply"))
        val fav = saved(store.importStream(ByteArrayInputStream(fakePng(1)), "Wall"))
        val applied = mutableListOf<File>()
        val current = File(temp.root, "current.png").apply { writeBytes(fakePng(5)) }
        val service = DesktopFavoriteWallpaperService(
            store,
            DesktopWallpaperService(RecordingAdapter(current, applied), File(temp.root, "profile.properties"), File(temp.root, "backups")),
        )
        val result = service.apply(fav)
        assertTrue(result.isSuccess)
        assertEquals(listOf(store.fileFor(fav)), applied)
        assertTrue(File(temp.root, "backups").listFiles().orEmpty().isNotEmpty())
    }

    @Test
    fun `fileFor refuses tampered names`() {
        val store = fakeStore()
        val evil = DesktopFavoriteWallpaper(
            id = "x", displayName = "x", fileName = "../outside.png", format = "png",
            sizeBytes = 1, addedAtEpochMs = 1, sha256Hex = "00", width = 1, height = 1,
        )
        assertNull(store.fileFor(evil))
        assertNull(store.thumbnailFor(evil.copy(fileName = "ok.png", thumbnailFileName = "..\\x.thumb.png")))
        assertFalse(DesktopFavoriteWallpaperStore.isSafeFileName("..\\x.png"))
        assertFalse(DesktopFavoriteWallpaperStore.isSafeFileName("a.svg"))
        assertTrue(DesktopFavoriteWallpaperStore.isSafeFileName("3f2a-9b.webp"))
        assertTrue(DesktopFavoriteWallpaperStore.isSafeThumbnailName("3f2a-9b.thumb.png"))
    }

    @Test
    fun `sniffs formats and reads webp headers`() {
        val jpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte())
        assertEquals("png", DesktopFavoriteWallpaperStore.sniffExtension(pngHeader, pngHeader.size))
        assertEquals("jpg", DesktopFavoriteWallpaperStore.sniffExtension(jpeg, jpeg.size))
        assertNull(DesktopFavoriteWallpaperStore.sniffExtension("GIF89a......".toByteArray(), 12))
        assertNull(DesktopFavoriteWallpaperStore.sniffExtension(byteArrayOf(), 0))

        // VP8X: canvas is 1920x1080 stored as (size - 1) in 24-bit little endian.
        val vp8x = ByteArray(32)
        "RIFF".toByteArray().copyInto(vp8x, 0)
        "WEBP".toByteArray().copyInto(vp8x, 8)
        "VP8X".toByteArray().copyInto(vp8x, 12)
        val w = 1919
        val h = 1079
        vp8x[24] = (w and 0xFF).toByte(); vp8x[25] = ((w shr 8) and 0xFF).toByte(); vp8x[26] = ((w shr 16) and 0xFF).toByte()
        vp8x[27] = (h and 0xFF).toByte(); vp8x[28] = ((h shr 8) and 0xFF).toByte(); vp8x[29] = ((h shr 16) and 0xFF).toByte()
        assertEquals("webp", DesktopFavoriteWallpaperStore.sniffExtension(vp8x, vp8x.size))
        val file = temp.newFile("sample.webp").apply { writeBytes(vp8x) }
        assertEquals(1920 to 1080, DesktopFavoriteWallpaperStore.readWebpDimensions(file))

        file.writeBytes(ByteArray(40))
        assertNull(DesktopFavoriteWallpaperStore.readWebpDimensions(file))
    }

    @Test
    fun `webp import works with the default probe and has no thumbnail`() {
        val vp8x = ByteArray(40)
        "RIFF".toByteArray().copyInto(vp8x, 0)
        "WEBP".toByteArray().copyInto(vp8x, 8)
        "VP8X".toByteArray().copyInto(vp8x, 12)
        vp8x[24] = 0x7F; vp8x[27] = 0x3F
        val store = DesktopFavoriteWallpaperStore(File(temp.root, "webp"))
        val fav = saved(store.importStream(ByteArrayInputStream(vp8x), "pic.webp"))
        assertEquals("webp", fav.format)
        assertEquals(128, fav.width)
        assertEquals(64, fav.height)
        assertNull(fav.thumbnailFileName)
    }

    @Test
    fun `display names are cleaned and fall back when blank`() {
        assertEquals("Wallpaper 3", DesktopFavoriteWallpaperStore.sanitizeDisplayName(null, 3))
        assertEquals("Wallpaper 1", DesktopFavoriteWallpaperStore.sanitizeDisplayName("   .png", 1))
        assertEquals("Mr. Smith", DesktopFavoriteWallpaperStore.sanitizeDisplayName("Mr. Smith", 1))
        assertEquals(60, DesktopFavoriteWallpaperStore.sanitizeDisplayName("x".repeat(200), 1).length)
    }

    private class RecordingAdapter(
        private val currentWallpaper: File,
        private val applied: MutableList<File>,
    ) : DesktopWallpaperAdapter {
        override fun capability() = DesktopCapability(true, "test adapter")
        override fun captureCurrentWallpaper() = DesktopWallpaperSnapshot(currentWallpaper.absolutePath)
        override fun applyWallpaper(image: File): Result<Unit> {
            applied.add(image)
            return Result.success(Unit)
        }
    }
}
