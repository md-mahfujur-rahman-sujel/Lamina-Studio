package org.lamina.desktop

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.File
import java.io.InputStream
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.UUID
import javax.imageio.ImageIO
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** A raster wallpaper the user uploaded and saved inside Lamina Desktop's private data directory. */
@Serializable
data class DesktopFavoriteWallpaper(
    val id: String,
    val displayName: String,
    /** Stored file name inside the favorites directory (never a user-supplied path). */
    val fileName: String,
    /** Small PNG preview, or null when none could be generated (for example WebP). */
    val thumbnailFileName: String? = null,
    /** "jpg", "png" or "webp", decided from file content rather than the picked file's name. */
    val format: String,
    val sizeBytes: Long,
    val addedAtEpochMs: Long,
    val sha256Hex: String,
    val width: Int,
    val height: Int,
)

@Serializable
private data class DesktopFavoriteIndex(
    val version: Int = 1,
    val items: List<DesktopFavoriteWallpaper> = emptyList(),
)

sealed class DesktopFavoriteImportResult {
    data class Saved(val wallpaper: DesktopFavoriteWallpaper) : DesktopFavoriteImportResult()
    data class Rejected(val reason: String) : DesktopFavoriteImportResult()
}

/**
 * User-owned favorite wallpaper library for Lamina Desktop.
 *
 * Images are copied into [rootDir], validated by content (JPEG/PNG/WebP magic bytes plus a header-only
 * dimension read that never decodes the full image), de-duplicated by SHA-256, and indexed in a JSON file
 * that is replaced atomically. Nothing here changes the operating system; applying a favorite goes through
 * [DesktopFavoriteWallpaperService] and the existing [DesktopWallpaperService].
 */
class DesktopFavoriteWallpaperStore(
    private val rootDir: File,
    private val imageProbe: (File, String) -> Pair<Int, Int>? = ::probeDesktopImage,
    private val thumbnailer: (File, String, File) -> Boolean = ::writeDesktopThumbnail,
    private val maxBytes: Long = DEFAULT_MAX_BYTES,
    private val nowMs: () -> Long = System::currentTimeMillis,
    private val idFactory: () -> String = { UUID.randomUUID().toString() },
) {
    private var cache: List<DesktopFavoriteWallpaper>? = null

    /** Newest first. */
    @Synchronized
    fun list(): List<DesktopFavoriteWallpaper> = ensureLoaded()

    @Synchronized
    fun importFile(source: File): DesktopFavoriteImportResult {
        if (!source.isFile) return DesktopFavoriteImportResult.Rejected("The selected file is unavailable.")
        return try {
            source.inputStream().use { importStream(it, source.name) }
        } catch (e: Exception) {
            DesktopFavoriteImportResult.Rejected("Could not read the selected file: ${e.message ?: "I/O error"}")
        }
    }

    @Synchronized
    fun importStream(input: InputStream, suggestedName: String?): DesktopFavoriteImportResult = try {
        importLocked(input, suggestedName)
    } catch (e: Exception) {
        DesktopFavoriteImportResult.Rejected("Could not save wallpaper: ${e.message ?: "storage error"}")
    }

    /** The stored image, only if it is a regular file confined to the favorites directory. */
    fun fileFor(wallpaper: DesktopFavoriteWallpaper): File? = confined(wallpaper.fileName, isSafeFileName(wallpaper.fileName))

    fun thumbnailFor(wallpaper: DesktopFavoriteWallpaper): File? {
        val name = wallpaper.thumbnailFileName ?: return null
        return confined(name, isSafeThumbnailName(name))
    }

    /** True only when the stored file still hashes to the value recorded when it was saved. */
    fun verifyIntegrity(wallpaper: DesktopFavoriteWallpaper): Boolean {
        val file = fileFor(wallpaper) ?: return false
        return runCatching { sha256Hex(file) == wallpaper.sha256Hex }.getOrDefault(false)
    }

    @Synchronized
    fun delete(id: String): Boolean {
        val current = ensureLoaded()
        val target = current.firstOrNull { it.id == id } ?: return false
        // Files first: a crash in between leaves an entry without a file (dropped on load)
        // instead of an orphan file that would be re-adopted as a "recovered" wallpaper.
        val image = fileFor(target)
        if (image != null && !image.delete() && image.exists()) return false
        thumbnailFor(target)?.delete()
        val next = current.filterNot { it.id == id }
        writeIndex(next)
        cache = next
        return true
    }

    @Synchronized
    fun rename(id: String, newName: String): Boolean {
        val current = ensureLoaded()
        val target = current.firstOrNull { it.id == id } ?: return false
        val renamed = target.copy(displayName = sanitizeDisplayName(newName, current.indexOf(target) + 1))
        val next = current.map { if (it.id == id) renamed else it }
        writeIndex(next)
        cache = next
        return true
    }

    // ---- internals ----

    private fun confined(name: String, safe: Boolean): File? {
        if (!safe) return null
        return runCatching {
            val root = rootDir.canonicalFile
            File(root, name).canonicalFile.takeIf { it.parentFile == root && it.isFile }
        }.getOrNull()
    }

    private fun importLocked(input: InputStream, suggestedName: String?): DesktopFavoriteImportResult {
        val current = ensureLoaded()
        if (current.size >= MAX_FAVORITES) {
            return DesktopFavoriteImportResult.Rejected("Favorites are full ($MAX_FAVORITES). Remove one before adding another.")
        }
        rootDir.mkdirs()
        val id = idFactory()
        val tmp = File(rootDir, "$TEMP_PREFIX$id")
        val tmpThumb = File(rootDir, "$TEMP_PREFIX$id.thumb")
        try {
            val digest = MessageDigest.getInstance("SHA-256")
            val header = ByteArray(HEADER_BYTES)
            var headerLen = 0
            var total = 0L
            input.use { src ->
                tmp.outputStream().buffered().use { out ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val n = src.read(buffer)
                        if (n < 0) break
                        if (headerLen < HEADER_BYTES) {
                            val take = minOf(n, HEADER_BYTES - headerLen)
                            System.arraycopy(buffer, 0, header, headerLen, take)
                            headerLen += take
                        }
                        total += n
                        if (total > maxBytes) {
                            return DesktopFavoriteImportResult.Rejected("Image is larger than ${maxBytes / (1024 * 1024)} MB.")
                        }
                        digest.update(buffer, 0, n)
                        out.write(buffer, 0, n)
                    }
                }
            }
            if (total == 0L) return DesktopFavoriteImportResult.Rejected("The selected file is empty.")

            val ext = sniffExtension(header, headerLen)
                ?: return DesktopFavoriteImportResult.Rejected("Unsupported file type. Choose a JPEG, PNG or WebP image.")
            val (width, height) = imageProbe(tmp, ext)
                ?: return DesktopFavoriteImportResult.Rejected("This image could not be read and may be corrupted.")
            if (width <= 0 || height <= 0 ||
                max(width, height) > MAX_DIMENSION_PX ||
                width.toLong() * height.toLong() > MAX_PIXELS
            ) {
                return DesktopFavoriteImportResult.Rejected("Image dimensions (${width}x$height) are outside the supported range.")
            }

            val sha = digest.digest().toHex()
            current.firstOrNull { it.sha256Hex == sha }?.let {
                return DesktopFavoriteImportResult.Rejected("\"${it.displayName}\" is already in your favorites.")
            }

            val finalName = "$id.$ext"
            if (!isSafeFileName(finalName)) return DesktopFavoriteImportResult.Rejected("Internal error: unsafe storage name.")
            val dest = File(rootDir, finalName)
            moveReplacing(tmp, dest)

            val thumbName = "$id.thumb.png"
            val thumbOk = runCatching { thumbnailer(dest, ext, tmpThumb) && tmpThumb.isFile }.getOrDefault(false)
            val thumbnailFileName = if (thumbOk && isSafeThumbnailName(thumbName)) {
                moveReplacing(tmpThumb, File(rootDir, thumbName))
                thumbName
            } else {
                null
            }

            val entry = DesktopFavoriteWallpaper(
                id = id,
                displayName = sanitizeDisplayName(suggestedName, current.size + 1),
                fileName = finalName,
                thumbnailFileName = thumbnailFileName,
                format = ext,
                sizeBytes = total,
                addedAtEpochMs = nowMs(),
                sha256Hex = sha,
                width = width,
                height = height,
            )
            val next = listOf(entry) + current
            try {
                writeIndex(next)
            } catch (e: Exception) {
                dest.delete()
                thumbnailFileName?.let { File(rootDir, it).delete() }
                throw e
            }
            cache = next
            return DesktopFavoriteImportResult.Saved(entry)
        } finally {
            if (tmp.exists()) tmp.delete()
            if (tmpThumb.exists()) tmpThumb.delete()
        }
    }

    private fun ensureLoaded(): List<DesktopFavoriteWallpaper> {
        cache?.let { return it }
        rootDir.mkdirs()
        rootDir.listFiles()
            ?.filter { it.name.startsWith(TEMP_PREFIX) || it.name == INDEX_TMP_NAME }
            ?.forEach { it.delete() }

        val indexItems = readIndex()
        val files = rootDir.listFiles()?.filter { it.isFile }.orEmpty().associateBy { it.name }

        val kept = indexItems.orEmpty()
            .filter { isSafeFileName(it.fileName) && it.fileName in files }
            .map { item ->
                // Drop a dangling or unsafe thumbnail reference but keep the wallpaper.
                val thumb = item.thumbnailFileName
                if (thumb != null && !(isSafeThumbnailName(thumb) && thumb in files)) item.copy(thumbnailFileName = null) else item
            }
        val keptNames = kept.map { it.fileName }.toSet()
        val keptThumbs = kept.mapNotNull { it.thumbnailFileName }.toSet()

        // Valid-named images the index does not know (crash between move and index write, or an unreadable
        // index) are adopted instead of deleted so user data is never lost.
        val adopted = files.values
            .filter { isSafeFileName(it.name) && it.name !in keptNames }
            .sortedBy { it.lastModified() }
            .mapNotNull { adoptOrphan(it) }
        // Thumbnails nobody references are disposable.
        files.values
            .filter { isSafeThumbnailName(it.name) && it.name !in keptThumbs }
            .forEach { orphanThumb ->
                if (adopted.none { it.thumbnailFileName == orphanThumb.name }) orphanThumb.delete()
            }

        val merged = (kept + adopted).sortedByDescending { it.addedAtEpochMs }
        if (indexItems == null || merged.toSet() != indexItems.toSet()) {
            runCatching { writeIndex(merged) }
        }
        cache = merged
        return merged
    }

    private fun adoptOrphan(file: File): DesktopFavoriteWallpaper? {
        val ext = file.extension.lowercase()
        val (width, height) = imageProbe(file, ext) ?: return null
        val id = file.nameWithoutExtension
        val thumbName = "$id.thumb.png"
        val thumbExists = File(rootDir, thumbName).isFile
        return DesktopFavoriteWallpaper(
            id = id,
            displayName = "Recovered wallpaper",
            fileName = file.name,
            thumbnailFileName = if (thumbExists) thumbName else null,
            format = ext,
            sizeBytes = file.length(),
            addedAtEpochMs = file.lastModified(),
            sha256Hex = sha256Hex(file),
            width = width,
            height = height,
        )
    }

    private fun readIndex(): List<DesktopFavoriteWallpaper>? {
        val indexFile = File(rootDir, INDEX_NAME)
        if (!indexFile.isFile) return null
        return try {
            json.decodeFromString(DesktopFavoriteIndex.serializer(), indexFile.readText()).items
        } catch (e: Exception) {
            runCatching { indexFile.copyTo(File(rootDir, "$INDEX_NAME.corrupt"), overwrite = true) }
            null
        }
    }

    private fun writeIndex(items: List<DesktopFavoriteWallpaper>) {
        rootDir.mkdirs()
        val tmp = File(rootDir, INDEX_TMP_NAME)
        tmp.writeText(json.encodeToString(DesktopFavoriteIndex.serializer(), DesktopFavoriteIndex(items = items)))
        moveReplacing(tmp, File(rootDir, INDEX_NAME))
    }

    private fun moveReplacing(source: File, dest: File) {
        try {
            Files.move(source.toPath(), dest.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        } catch (_: AtomicMoveNotSupportedException) {
            Files.move(source.toPath(), dest.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
    }

    companion object {
        const val DEFAULT_MAX_BYTES = 25L * 1024 * 1024
        const val MAX_FAVORITES = 100
        const val MAX_DIMENSION_PX = 16_384
        const val MAX_PIXELS = 100_000_000L
        const val THUMBNAIL_MAX_PX = 320
        private const val HEADER_BYTES = 16
        private const val INDEX_NAME = "index.json"
        private const val INDEX_TMP_NAME = "index.json.tmp"
        private const val TEMP_PREFIX = ".tmp-"
        private val SAFE_FILE_NAME = Regex("^[A-Za-z0-9_-]{1,64}\\.(jpg|png|webp)$")
        private val SAFE_THUMB_NAME = Regex("^[A-Za-z0-9_-]{1,64}\\.thumb\\.png$")
        private val IMAGE_EXTENSION_SUFFIX = Regex("\\.(jpe?g|png|webp)$", RegexOption.IGNORE_CASE)
        private val json = Json { ignoreUnknownKeys = true }

        fun isSafeFileName(name: String): Boolean = SAFE_FILE_NAME.matches(name)
        fun isSafeThumbnailName(name: String): Boolean = SAFE_THUMB_NAME.matches(name)

        /** Decides the format from the first bytes of the file. Returns null for anything else. */
        fun sniffExtension(header: ByteArray, length: Int): String? {
            fun b(i: Int) = header[i].toInt() and 0xFF
            if (length >= 3 && b(0) == 0xFF && b(1) == 0xD8 && b(2) == 0xFF) return "jpg"
            if (length >= 8 &&
                b(0) == 0x89 && b(1) == 0x50 && b(2) == 0x4E && b(3) == 0x47 &&
                b(4) == 0x0D && b(5) == 0x0A && b(6) == 0x1A && b(7) == 0x0A
            ) return "png"
            if (length >= 12 &&
                b(0) == 'R'.code && b(1) == 'I'.code && b(2) == 'F'.code && b(3) == 'F'.code &&
                b(8) == 'W'.code && b(9) == 'E'.code && b(10) == 'B'.code && b(11) == 'P'.code
            ) return "webp"
            return null
        }

        fun sanitizeDisplayName(raw: String?, fallbackIndex: Int): String {
            val cleaned = raw.orEmpty()
                .replace(IMAGE_EXTENSION_SUFFIX, "")
                .filter { !it.isISOControl() }
                .replace(Regex("\\s+"), " ")
                .trim()
                .take(60)
            return cleaned.ifBlank { "Wallpaper $fallbackIndex" }
        }

        /**
         * Reads width/height from a WebP header (VP8, VP8L or VP8X). The Java runtime has no WebP decoder,
         * so this validates the container header only; pixel data is not decoded.
         */
        fun readWebpDimensions(file: File): Pair<Int, Int>? {
            val bytes = ByteArray(32)
            val read = file.inputStream().use { it.read(bytes) }
            if (read < 30) return null
            fun u(i: Int) = bytes[i].toInt() and 0xFF
            if (String(bytes, 0, 4, Charsets.US_ASCII) != "RIFF" || String(bytes, 8, 4, Charsets.US_ASCII) != "WEBP") return null
            return when (String(bytes, 12, 4, Charsets.US_ASCII)) {
                "VP8 " -> {
                    if (u(23) != 0x9D || u(24) != 0x01 || u(25) != 0x2A) return null
                    val w = (u(26) or (u(27) shl 8)) and 0x3FFF
                    val h = (u(28) or (u(29) shl 8)) and 0x3FFF
                    if (w > 0 && h > 0) w to h else null
                }
                "VP8L" -> {
                    if (u(20) != 0x2F) return null
                    val w = 1 + (((u(22) and 0x3F) shl 8) or u(21))
                    val h = 1 + (((u(24) and 0x0F) shl 10) or (u(23) shl 2) or ((u(22) and 0xC0) shr 6))
                    w to h
                }
                "VP8X" -> {
                    val w = 1 + (u(24) or (u(25) shl 8) or (u(26) shl 16))
                    val h = 1 + (u(27) or (u(28) shl 8) or (u(29) shl 16))
                    w to h
                }
                else -> null
            }
        }
    }
}

/** Verifies a favorite's SHA-256 and then applies it through the existing, rollback-protected wallpaper service. */
class DesktopFavoriteWallpaperService(
    private val store: DesktopFavoriteWallpaperStore,
    private val wallpaperService: DesktopWallpaperService,
) {
    fun apply(wallpaper: DesktopFavoriteWallpaper): Result<String> {
        val file = store.fileFor(wallpaper)
            ?: return Result.failure(IllegalStateException("The saved wallpaper file is missing; it was not applied."))
        if (!store.verifyIntegrity(wallpaper)) {
            return Result.failure(IllegalStateException("Wallpaper SHA-256 verification failed; the file was not applied."))
        }
        return wallpaperService.applyWallpaper(file)
    }
}

private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }

internal fun sha256Hex(file: File): String {
    val digest = MessageDigest.getInstance("SHA-256")
    file.inputStream().buffered().use { stream ->
        val buffer = ByteArray(64 * 1024)
        while (true) {
            val n = stream.read(buffer)
            if (n < 0) break
            digest.update(buffer, 0, n)
        }
    }
    return digest.digest().toHex()
}

/** Reads image dimensions from the file header only (no full decode). */
private fun probeDesktopImage(file: File, ext: String): Pair<Int, Int>? = runCatching {
    if (ext == "webp") return@runCatching DesktopFavoriteWallpaperStore.readWebpDimensions(file)
    ImageIO.createImageInputStream(file)?.use { stream ->
        val readers = ImageIO.getImageReaders(stream)
        if (!readers.hasNext()) return@use null
        val reader = readers.next()
        try {
            reader.setInput(stream, true, true)
            reader.getWidth(0) to reader.getHeight(0)
        } finally {
            reader.dispose()
        }
    }
}.getOrNull()

/** Writes a small PNG preview using subsampled decoding so large images do not exhaust memory. */
private fun writeDesktopThumbnail(source: File, ext: String, dest: File): Boolean = runCatching {
    if (ext == "webp") return@runCatching false
    val limit = DesktopFavoriteWallpaperStore.THUMBNAIL_MAX_PX
    ImageIO.createImageInputStream(source)?.use { stream ->
        val readers = ImageIO.getImageReaders(stream)
        if (!readers.hasNext()) return@use false
        val reader = readers.next()
        try {
            reader.setInput(stream, true, true)
            val longest = max(reader.getWidth(0), reader.getHeight(0))
            val step = (longest / (limit * 2)).coerceAtLeast(1)
            val param = reader.defaultReadParam.apply { setSourceSubsampling(step, step, 0, 0) }
            val decoded = reader.read(0, param)
            val scale = min(1.0, limit.toDouble() / max(decoded.width, decoded.height))
            val w = max(1, (decoded.width * scale).roundToInt())
            val h = max(1, (decoded.height * scale).roundToInt())
            val out = BufferedImage(w, h, BufferedImage.TYPE_INT_RGB)
            val g = out.createGraphics()
            try {
                g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR)
                g.drawImage(decoded, 0, 0, w, h, null)
            } finally {
                g.dispose()
            }
            ImageIO.write(out, "png", dest)
        } finally {
            reader.dispose()
        }
    } ?: false
}.getOrDefault(false)
