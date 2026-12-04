package org.lamina.android.core.themeengine

import android.content.Context
import android.graphics.BitmapFactory
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FilterInputStream
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/** A raster wallpaper the user uploaded and saved inside Lamina's private storage. */
@Serializable
data class FavoriteWallpaper(
    val id: String,
    val displayName: String,
    /** Stored file name inside the favorites directory (never a user-supplied path). */
    val fileName: String,
    /** One of "jpg", "png", "webp" (decided from file content, not from the picked file name). */
    val format: String,
    val sizeBytes: Long,
    val addedAtEpochMs: Long,
    val sha256Hex: String,
    val width: Int,
    val height: Int,
)

@Serializable
private data class FavoriteWallpaperIndex(
    val version: Int = 1,
    val items: List<FavoriteWallpaper> = emptyList(),
)

data class FavoriteWallpaperZipImportSummary(val saved: Int, val skipped: Int, val firstProblem: String?)

sealed class FavoriteWallpaperImportResult {
    data class Saved(val wallpaper: FavoriteWallpaper) : FavoriteWallpaperImportResult()
    /** [isDuplicate] is true when an identical image (same SHA-256) is already in the library. */
    data class Rejected(val reason: String, val isDuplicate: Boolean = false) : FavoriteWallpaperImportResult()
}

/**
 * User-owned favorite wallpaper library.
 *
 * Images are copied into app-private storage (so no storage permission is needed and the
 * original can be deleted), validated by content (JPEG/PNG/WebP magic bytes plus a bounds decode
 * that never allocates the full bitmap), de-duplicated by SHA-256, and indexed in a small JSON file
 * that is written atomically. This deliberately does not touch the Room schema.
 *
 * Applying a favorite uses [WallpaperPlatformGateway]; it does not change any theme lifecycle state.
 */
@Singleton
class FavoriteWallpaperLibrary(
    private val rootDir: File,
    private val imageProbe: (File) -> Pair<Int, Int>?,
    private val maxBytes: Long = DEFAULT_MAX_BYTES,
    private val nowMs: () -> Long = System::currentTimeMillis,
    private val idFactory: () -> String = { UUID.randomUUID().toString() },
) {
    @Inject
    constructor(@ApplicationContext context: Context) : this(
        rootDir = File(context.filesDir, DIR_NAME),
        imageProbe = ::probeImageBounds,
    )

    private val mutex = Mutex()
    private val state = MutableStateFlow<List<FavoriteWallpaper>>(emptyList())
    private var loaded = false

    /** Newest first. Empty until [refresh] (or the first mutation) has loaded the index. */
    val wallpapers: StateFlow<List<FavoriteWallpaper>> = state.asStateFlow()

    suspend fun refresh() {
        withContext(Dispatchers.IO) { mutex.withLock { loadLocked(force = true) } }
    }

    suspend fun importFrom(input: InputStream, suggestedName: String?): FavoriteWallpaperImportResult =
        withContext(Dispatchers.IO) {
            mutex.withLock {
                try {
                    importLocked(input, suggestedName)
                } catch (e: Exception) {
                    FavoriteWallpaperImportResult.Rejected(
                        "Could not save wallpaper: ${e.message ?: "storage error"}",
                    )
                }
            }
        }

    /** Writes every favorite into a ZIP (original image bytes). Returns how many were written. */
    suspend fun exportAll(output: OutputStream): Int = withContext(Dispatchers.IO) {
        mutex.withLock {
            loadLocked(force = false)
            var count = 0
            ZipOutputStream(output.buffered()).use { zip ->
                state.value.forEach { wallpaper ->
                    val file = resolveFile(wallpaper) ?: return@forEach
                    zip.putNextEntry(ZipEntry(wallpaper.fileName))
                    file.inputStream().use { it.copyTo(zip) }
                    zip.closeEntry()
                    count++
                }
            }
            count
        }
    }

    /**
     * Imports images from a ZIP made by [exportAll] (or any ZIP of JPEG/PNG/WebP files). Every entry goes through
     * the same validation as a normal upload (content sniffing, size/dimension limits, SHA-256 de-duplication);
     * entry names are only used for display and are never used as paths.
     */
    suspend fun importZip(input: InputStream): FavoriteWallpaperZipImportSummary = withContext(Dispatchers.IO) {
        var saved = 0
        var skipped = 0
        var firstProblem: String? = null
        var entries = 0
        ZipInputStream(input.buffered()).use { zip ->
            while (entries < MAX_ZIP_ENTRIES) {
                val entry = zip.nextEntry ?: break
                entries++
                if (entry.isDirectory) continue
                val shield = object : FilterInputStream(zip) {
                    override fun close() = Unit // keep the ZIP stream open for the next entry
                }
                val name = entry.name.substringAfterLast('/').substringAfterLast('\\')
                when (val result = importFrom(shield, name)) {
                    is FavoriteWallpaperImportResult.Saved -> saved++
                    is FavoriteWallpaperImportResult.Rejected -> {
                        skipped++
                        if (firstProblem == null) firstProblem = result.reason
                    }
                }
                zip.closeEntry()
            }
        }
        FavoriteWallpaperZipImportSummary(saved, skipped, firstProblem)
    }

    /** Returns the stored file only if it is a regular file confined to the favorites directory. */
    fun resolveFile(wallpaper: FavoriteWallpaper): File? {
        if (!isSafeFileName(wallpaper.fileName)) return null
        return runCatching {
            val root = rootDir.canonicalFile
            val file = File(root, wallpaper.fileName).canonicalFile
            file.takeIf { it.parentFile == root && it.isFile }
        }.getOrNull()
    }

    suspend fun delete(id: String): Boolean = withContext(Dispatchers.IO) {
        mutex.withLock {
            loadLocked(force = false)
            val target = state.value.firstOrNull { it.id == id } ?: return@withLock false
            val file = if (isSafeFileName(target.fileName)) File(rootDir, target.fileName) else null
            // Delete the file first: a crash in between leaves an index entry with no file,
            // which load() drops, instead of an orphan file that would be re-adopted.
            if (file != null && file.exists() && !file.delete()) return@withLock false
            val next = state.value.filterNot { it.id == id }
            writeIndexLocked(next)
            state.value = next
            true
        }
    }

    suspend fun rename(id: String, newName: String): Boolean = withContext(Dispatchers.IO) {
        mutex.withLock {
            loadLocked(force = false)
            val current = state.value
            val target = current.firstOrNull { it.id == id } ?: return@withLock false
            val renamed = target.copy(displayName = sanitizeDisplayName(newName, current.indexOf(target) + 1))
            val next = current.map { if (it.id == id) renamed else it }
            writeIndexLocked(next)
            state.value = next
            true
        }
    }

    // ---- internals (all called with [mutex] held) ----

    private fun importLocked(input: InputStream, suggestedName: String?): FavoriteWallpaperImportResult {
        loadLocked(force = false)
        if (state.value.size >= MAX_FAVORITES) {
            return FavoriteWallpaperImportResult.Rejected(
                "Favorites are full ($MAX_FAVORITES). Remove one before adding another.",
            )
        }
        rootDir.mkdirs()
        val id = idFactory()
        val tmp = File(rootDir, "$TEMP_PREFIX$id")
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
                            return FavoriteWallpaperImportResult.Rejected(
                                "Image is larger than ${maxBytes / (1024 * 1024)} MB.",
                            )
                        }
                        digest.update(buffer, 0, n)
                        out.write(buffer, 0, n)
                    }
                }
            }
            if (total == 0L) return FavoriteWallpaperImportResult.Rejected("The selected file is empty.")

            val ext = sniffExtension(header, headerLen)
                ?: return FavoriteWallpaperImportResult.Rejected(
                    "Unsupported file type. Choose a JPEG, PNG or WebP image.",
                )
            val (width, height) = imageProbe(tmp)
                ?: return FavoriteWallpaperImportResult.Rejected(
                    "This image could not be read and may be corrupted.",
                )
            if (width <= 0 || height <= 0 ||
                maxOf(width, height) > MAX_DIMENSION_PX ||
                width.toLong() * height.toLong() > MAX_PIXELS
            ) {
                return FavoriteWallpaperImportResult.Rejected(
                    "Image dimensions (${width}×$height) are outside the supported range.",
                )
            }

            val sha = digest.digest().joinToString("") { "%02x".format(it) }
            state.value.firstOrNull { it.sha256Hex == sha }?.let {
                return FavoriteWallpaperImportResult.Rejected("\"${it.displayName}\" is already in your favorites.", isDuplicate = true)
            }

            val finalName = "$id.$ext"
            if (!isSafeFileName(finalName)) {
                return FavoriteWallpaperImportResult.Rejected("Internal error: unsafe storage name.")
            }
            val dest = File(rootDir, finalName)
            moveReplacing(tmp, dest)

            val entry = FavoriteWallpaper(
                id = id,
                displayName = sanitizeDisplayName(suggestedName, state.value.size + 1),
                fileName = finalName,
                format = ext,
                sizeBytes = total,
                addedAtEpochMs = nowMs(),
                sha256Hex = sha,
                width = width,
                height = height,
            )
            val next = listOf(entry) + state.value
            try {
                writeIndexLocked(next)
            } catch (e: Exception) {
                dest.delete()
                throw e
            }
            state.value = next
            return FavoriteWallpaperImportResult.Saved(entry)
        } finally {
            if (tmp.exists()) tmp.delete()
        }
    }

    private fun loadLocked(force: Boolean) {
        if (loaded && !force) return
        rootDir.mkdirs()
        rootDir.listFiles()
            ?.filter { it.name.startsWith(TEMP_PREFIX) || it.name == INDEX_TMP_NAME }
            ?.forEach { it.delete() }

        val indexItems = readIndex()
        val filesByName = rootDir.listFiles()
            ?.filter { it.isFile && isSafeFileName(it.name) }
            .orEmpty()
            .associateBy { it.name }

        val kept = indexItems.orEmpty().filter { isSafeFileName(it.fileName) && it.fileName in filesByName }
        val keptNames = kept.map { it.fileName }.toSet()
        // Files with valid names that the index does not know (crash between move and index write,
        // or an unreadable index) are adopted rather than deleted so user data is never lost.
        val adopted = filesByName.values
            .filter { it.name !in keptNames }
            .sortedBy { it.lastModified() }
            .mapNotNull { adoptOrphan(it) }

        val merged = (kept + adopted).sortedByDescending { it.addedAtEpochMs }
        if (indexItems == null || merged.toSet() != indexItems.toSet()) {
            runCatching { writeIndexLocked(merged) }
        }
        state.value = merged
        loaded = true
    }

    private fun adoptOrphan(file: File): FavoriteWallpaper? {
        val ext = file.extension.lowercase()
        val (width, height) = imageProbe(file) ?: return null
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().buffered().use { stream ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val n = stream.read(buffer)
                if (n < 0) break
                digest.update(buffer, 0, n)
            }
        }
        return FavoriteWallpaper(
            id = file.nameWithoutExtension,
            displayName = "Recovered wallpaper",
            fileName = file.name,
            format = ext,
            sizeBytes = file.length(),
            addedAtEpochMs = file.lastModified(),
            sha256Hex = digest.digest().joinToString("") { "%02x".format(it) },
            width = width,
            height = height,
        )
    }

    private fun readIndex(): List<FavoriteWallpaper>? {
        val indexFile = File(rootDir, INDEX_NAME)
        if (!indexFile.isFile) return null
        return try {
            json.decodeFromString(FavoriteWallpaperIndex.serializer(), indexFile.readText()).items
        } catch (e: Exception) {
            runCatching { indexFile.copyTo(File(rootDir, "$INDEX_NAME.corrupt"), overwrite = true) }
            null
        }
    }

    private fun writeIndexLocked(items: List<FavoriteWallpaper>) {
        rootDir.mkdirs()
        val tmp = File(rootDir, INDEX_TMP_NAME)
        tmp.writeText(json.encodeToString(FavoriteWallpaperIndex.serializer(), FavoriteWallpaperIndex(items = items)))
        moveReplacing(tmp, File(rootDir, INDEX_NAME))
    }

    private fun moveReplacing(source: File, dest: File) {
        try {
            Files.move(
                source.toPath(),
                dest.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE,
            )
        } catch (e: AtomicMoveNotSupportedException) {
            Files.move(source.toPath(), dest.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
    }

    companion object {
        const val DIR_NAME = "favorite_wallpapers"
        const val DEFAULT_MAX_BYTES = 25L * 1024 * 1024
        const val MAX_FAVORITES = 100
        const val MAX_ZIP_ENTRIES = 200
        const val MAX_DIMENSION_PX = 16_384
        const val MAX_PIXELS = 100_000_000L
        private const val HEADER_BYTES = 16
        private const val INDEX_NAME = "index.json"
        private const val INDEX_TMP_NAME = "index.json.tmp"
        private const val TEMP_PREFIX = ".tmp-"
        private val SAFE_FILE_NAME = Regex("^[A-Za-z0-9_-]{1,64}\\.(jpg|png|webp)$")
        private val IMAGE_EXTENSION_SUFFIX = Regex("\\.(jpe?g|png|webp)$", RegexOption.IGNORE_CASE)
        private val json = Json { ignoreUnknownKeys = true }

        fun isSafeFileName(name: String): Boolean = SAFE_FILE_NAME.matches(name)

        /** Decides the format from the first bytes of the file. Returns null for anything else. */
        fun sniffExtension(header: ByteArray, length: Int): String? {
            fun b(i: Int) = header[i].toInt() and 0xFF
            if (length >= 3 && b(0) == 0xFF && b(1) == 0xD8 && b(2) == 0xFF) return "jpg"
            if (length >= 8 &&
                b(0) == 0x89 && b(1) == 0x50 && b(2) == 0x4E && b(3) == 0x47 &&
                b(4) == 0x0D && b(5) == 0x0A && b(6) == 0x1A && b(7) == 0x0A
            ) {
                return "png"
            }
            if (length >= 12 &&
                b(0) == 'R'.code && b(1) == 'I'.code && b(2) == 'F'.code && b(3) == 'F'.code &&
                b(8) == 'W'.code && b(9) == 'E'.code && b(10) == 'B'.code && b(11) == 'P'.code
            ) {
                return "webp"
            }
            return null
        }

        fun sanitizeDisplayName(raw: String?, fallbackIndex: Int): String {
            val withoutExt = raw.orEmpty().replace(IMAGE_EXTENSION_SUFFIX, "")
            val cleaned = withoutExt
                .filter { !it.isISOControl() }
                .replace(Regex("\\s+"), " ")
                .trim()
                .take(60)
            return cleaned.ifBlank { "Wallpaper $fallbackIndex" }
        }
    }
}

/** Reads image bounds only; does not allocate the pixel buffer. */
private fun probeImageBounds(file: File): Pair<Int, Int>? {
    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.absolutePath, options)
    return if (options.outWidth > 0 && options.outHeight > 0) options.outWidth to options.outHeight else null
}
