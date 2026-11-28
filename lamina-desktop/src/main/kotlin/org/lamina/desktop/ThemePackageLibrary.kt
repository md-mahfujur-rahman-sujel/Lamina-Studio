package org.lamina.desktop

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.intOrNull
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import java.util.zip.ZipInputStream

data class DesktopTheme(
    val id: String,
    val name: String,
    val version: String,
    val category: String,
    val packageDirectory: File,
    val homeWallpaper: File?,
)

data class DesktopThemePreview(
    val accentHex: String,
    val appearance: String,
    val glassPreset: String?,
    val fontFamily: String?,
    val iconPackStyle: String?,
    val iconCount: Int,
)

data class DesktopShortcutIconAsset(val label: String, val packagePath: String, val file: File)

data class PackageValidationException(override val message: String) : IllegalArgumentException(message)

class ThemePackageLibrary(private val root: File) {
    private val json = Json { ignoreUnknownKeys = false }

    init {
        require(root.mkdirs() || root.isDirectory) { "Theme library directory could not be created." }
    }

    fun listInstalled(): List<DesktopTheme> = root.listFiles()
        .orEmpty()
        .filter { it.isDirectory && !Files.isSymbolicLink(it.toPath()) }
        .mapNotNull { readInstalledTheme(it) }
        .sortedBy { it.name.lowercase() }

    fun importPackage(archive: File): DesktopTheme {
        if (!archive.isFile || archive.length() !in 1..MAX_ARCHIVE_BYTES) {
            throw PackageValidationException("Choose a ZIP package between 1 byte and 50 MiB.")
        }
        val entries = linkedMapOf<String, ByteArray>()
        var expandedBytes = 0L
        var entryCount = 0
        ZipInputStream(archive.inputStream().buffered()).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                if (++entryCount > MAX_ENTRIES) throw PackageValidationException("ZIP contains too many entries.")
                if (entry.isDirectory) {
                    zip.closeEntry()
                    continue
                }
                val path = validateEntryPath(entry.name)
                val out = ByteArrayOutputStream()
                val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                while (true) {
                    val count = zip.read(buffer)
                    if (count < 0) break
                    expandedBytes += count
                    if (expandedBytes > MAX_EXPANDED_BYTES) throw PackageValidationException("Expanded package exceeds 200 MiB.")
                    out.write(buffer, 0, count)
                }
                if (entries.put(path, out.toByteArray()) != null) throw PackageValidationException("ZIP contains a duplicate path: $path")
                zip.closeEntry()
            }
        }

        val manifestBytes = entries["manifest.json"] ?: throw PackageValidationException("manifest.json is missing.")
        val manifest = runCatching { json.parseToJsonElement(manifestBytes.toString(Charsets.UTF_8)).jsonObject }
            .getOrElse { throw PackageValidationException("manifest.json is invalid JSON.") }
        val version = manifest.intField("schemaVersion")
        if (version != 2) throw PackageValidationException("Only Standard Theme Package schemaVersion 2 is supported.")
        if (manifest.stringField("format") != "lamina-theme-package" || manifest.stringField("packageType") != "standard-theme") {
            throw PackageValidationException("Package must be a Lamina Standard Theme Package.")
        }
        val id = manifest.stringField("id")
        if (!PACKAGE_ID.matches(id)) throw PackageValidationException("Manifest package ID is invalid.")
        val name = manifest.stringField("name").take(80)
        val packageVersion = manifest.stringField("version").take(40)
        if (name.isBlank() || packageVersion.isBlank()) throw PackageValidationException("Manifest name and version are required.")

        val hashes = runCatching { manifest.getValue("integrity").jsonObject.getValue("assets").jsonObject }
            .getOrElse { throw PackageValidationException("Integrity SHA-256 table is missing.") }
        if (hashes.isEmpty()) throw PackageValidationException("Integrity SHA-256 table is empty.")
        for ((path, expectedValue) in hashes) {
            validateEntryPath(path)
            val payload = entries[path] ?: throw PackageValidationException("Hashed package asset is missing: $path")
            val expected = (expectedValue as? JsonPrimitive)?.content?.lowercase().orEmpty()
            val actual = sha256(payload)
            if (!SHA256.matches(expected) || expected != actual) throw PackageValidationException("SHA-256 check failed for $path")
            if (path.endsWith(".svg", ignoreCase = true)) validateSvg(payload, path)
        }
        val payloadPaths = entries.keys - "manifest.json"
        if (payloadPaths != hashes.keys) throw PackageValidationException("Every package file must have a matching integrity hash; unlisted or missing payloads were found.")
        collectReferencedPaths(manifest["components"]).forEach { path ->
            if (path !in entries) throw PackageValidationException("Manifest references missing package file: $path")
        }
        val wallpaperPath = manifest.getValue("components").jsonObject["wallpapers"]
            ?.let { (it as? kotlinx.serialization.json.JsonArray)?.firstOrNull()?.jsonPrimitive?.content }
        val staging = File(root, ".staging-${System.nanoTime()}").canonicalFile
        if (!staging.mkdirs()) throw PackageValidationException("Could not create package staging directory.")
        try {
            for ((path, bytes) in entries) {
                val output = File(staging, path).canonicalFile
                if (!output.toPath().startsWith(staging.toPath())) throw PackageValidationException("Archive entry escaped staging directory.")
                if (Files.isSymbolicLink(output.toPath())) throw PackageValidationException("Symbolic links are not allowed in themes.")
                output.parentFile?.mkdirs()
                output.writeBytes(bytes)
            }
            val target = File(root, safeId(id)).canonicalFile
            if (target.parentFile != root.canonicalFile) throw PackageValidationException("Package target escaped the theme library.")
            if (target.exists()) throw PackageValidationException("This theme package ID is already installed.")
            try {
                Files.move(staging.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE)
            } catch (_: java.nio.file.AtomicMoveNotSupportedException) {
                Files.move(staging.toPath(), target.toPath())
            }
            val wallpaper = wallpaperPath?.let { path -> File(target, path).takeIf { it.isFile } }
            return DesktopTheme(id, name, packageVersion, manifest.stringField("category"), target, wallpaper)
        } catch (failure: Throwable) {
            staging.deleteRecursively()
            throw failure
        }
    }

    fun remove(themeId: String): Boolean {
        if (!PACKAGE_ID.matches(themeId)) return false
        val target = File(root, safeId(themeId)).canonicalFile
        if (target.parentFile != root.canonicalFile || Files.isSymbolicLink(target.toPath())) return false
        return target.exists() && target.deleteRecursively()
    }

    fun verifyAssetIntegrity(themeId: String, asset: File): Boolean = runCatching {
        if (!PACKAGE_ID.matches(themeId)) return false
        val themeDirectory = File(root, safeId(themeId)).canonicalFile
        val checkedAsset = asset.canonicalFile
        if (themeDirectory.parentFile != root.canonicalFile || !checkedAsset.toPath().startsWith(themeDirectory.toPath())) return false
        val relativePath = themeDirectory.toPath().relativize(checkedAsset.toPath()).toString().replace(File.separatorChar, '/')
        validateEntryPath(relativePath)
        val manifest = json.parseToJsonElement(File(themeDirectory, "manifest.json").readText()).jsonObject
        val expected = manifest.getValue("integrity").jsonObject.getValue("assets").jsonObject[relativePath]?.jsonPrimitive?.content
            ?: return false
        checkedAsset.isFile && SHA256.matches(expected) && sha256(checkedAsset.readBytes()) == expected
    }.getOrDefault(false)

    fun previewMetadata(themeId: String): DesktopThemePreview? = runCatching {
        if (!PACKAGE_ID.matches(themeId)) return null
        val themeDirectory = File(root, safeId(themeId)).canonicalFile
        if (themeDirectory.parentFile != root.canonicalFile || Files.isSymbolicLink(themeDirectory.toPath())) return null
        val manifest = json.parseToJsonElement(File(themeDirectory, "manifest.json").readText()).jsonObject
        val components = manifest["components"]?.jsonObject ?: return null
        fun readConfig(path: String?): JsonObject? {
            if (path == null) return null
            val normalized = validateEntryPath(path)
            val file = File(themeDirectory, normalized).canonicalFile
            if (Files.isSymbolicLink(File(themeDirectory, normalized).toPath())) return null
            if (!verifyAssetIntegrity(themeId, file)) return null
            return json.parseToJsonElement(file.readText()).jsonObject
        }
        val surface = readConfig(components["surface"]?.jsonPrimitive?.content)
        val typography = readConfig(components["typography"]?.jsonPrimitive?.content)
        val iconPack = readConfig(components["iconPackConfig"]?.jsonPrimitive?.content)
        val accent = surface?.get("accentTintHex")?.jsonPrimitive?.content
            ?.takeIf { SAFE_HEX_COLOR.matches(it) } ?: "#007AFF"
        val iconCount = (iconPack?.get("icons") as? kotlinx.serialization.json.JsonArray)?.size
            ?: iconPack?.get("iconCount")?.jsonPrimitive?.intOrNull
            ?: 0
        DesktopThemePreview(
            accentHex = accent,
            appearance = surface?.get("appearance")?.jsonPrimitive?.content
                ?: manifest["appearance"]?.jsonPrimitive?.content ?: "unspecified",
            glassPreset = surface?.get("glassPreset")?.jsonPrimitive?.content,
            fontFamily = typography?.get("fontFamily")?.jsonPrimitive?.content,
            iconPackStyle = iconPack?.get("packStyle")?.jsonPrimitive?.content,
            iconCount = iconCount.coerceIn(0, 10_000),
        )
    }.getOrNull()

    /** Returns only icon files named by a verified icon-pack config and covered by its package hash table. */
    fun shortcutIconAssets(themeId: String): List<DesktopShortcutIconAsset> = runCatching {
        if (!PACKAGE_ID.matches(themeId)) return emptyList()
        val themeDirectory = File(root, safeId(themeId)).canonicalFile
        if (themeDirectory.parentFile != root.canonicalFile || Files.isSymbolicLink(themeDirectory.toPath())) return emptyList()
        val manifest = json.parseToJsonElement(File(themeDirectory, "manifest.json").readText()).jsonObject
        val components = manifest["components"]?.jsonObject ?: return emptyList()
        val iconConfigPath = components["iconPackConfig"]?.jsonPrimitive?.content ?: return emptyList()
        val iconConfigFile = File(themeDirectory, validateEntryPath(iconConfigPath)).canonicalFile
        if (!verifyAssetIntegrity(themeId, iconConfigFile)) return emptyList()
        val iconConfig = json.parseToJsonElement(iconConfigFile.readText()).jsonObject
        val entries = iconConfig["icons"] as? kotlinx.serialization.json.JsonArray ?: return emptyList()
        entries.mapNotNull { entry ->
            val objectValue = entry as? JsonObject ?: return@mapNotNull null
            val path = objectValue["asset"]?.jsonPrimitive?.content ?: return@mapNotNull null
            val safePath = validateEntryPath(path)
            val lexicalFile = File(themeDirectory, safePath)
            if (Files.isSymbolicLink(lexicalFile.toPath())) return@mapNotNull null
            val file = lexicalFile.canonicalFile
            val label = objectValue["label"]?.jsonPrimitive?.content
                ?: objectValue["id"]?.jsonPrimitive?.content ?: return@mapNotNull null
            if (file.extension.lowercase() !in SAFE_DESKTOP_ICON_EXTENSIONS || !verifyAssetIntegrity(themeId, file)) null
            else DesktopShortcutIconAsset(label.take(80), safePath, file)
        }
    }.getOrDefault(emptyList())

    fun exportPackage(themeId: String, destination: File) {
        if (!PACKAGE_ID.matches(themeId)) throw PackageValidationException("Package ID is invalid.")
        val source = File(root, safeId(themeId)).canonicalFile
        if (source.parentFile != root.canonicalFile || !source.isDirectory || Files.isSymbolicLink(source.toPath())) {
            throw PackageValidationException("Installed theme is unavailable for export.")
        }
        val manifest = File(source, "manifest.json")
        if (!manifest.isFile) throw PackageValidationException("Installed theme manifest is missing.")
        val manifestJson = runCatching { json.parseToJsonElement(manifest.readText()).jsonObject }
            .getOrElse { throw PackageValidationException("Installed theme manifest is invalid.") }
        if (manifestJson.intField("schemaVersion") != 2 ||
            manifestJson.stringField("format") != "lamina-theme-package" ||
            manifestJson.stringField("packageType") != "standard-theme" ||
            manifestJson.stringField("id") != themeId
        ) {
            throw PackageValidationException("Installed theme identity or Standard Theme Package v2 metadata changed; export was blocked.")
        }
        val expectedAssets = runCatching {
            manifestJson.getValue("integrity").jsonObject.getValue("assets").jsonObject
        }.getOrElse { throw PackageValidationException("Installed theme integrity table is missing.") }
        if (manifestJson.getValue("integrity").jsonObject["algorithm"]?.jsonPrimitive?.content != "SHA-256") {
            throw PackageValidationException("Installed theme integrity algorithm is unsupported; export was blocked.")
        }
        collectReferencedPaths(manifestJson["components"]).forEach { referencedPath ->
            validateEntryPath(referencedPath)
            val referencedFile = File(source, referencedPath).canonicalFile
            if (!referencedFile.toPath().startsWith(source.toPath()) || !referencedFile.isFile) {
                throw PackageValidationException("Installed theme references a missing or unsafe file; export was blocked.")
            }
        }
        val payloadFiles = mutableSetOf<String>()
        Files.walk(source.toPath()).use { paths ->
            paths.forEach { path ->
                if (Files.isSymbolicLink(path)) throw PackageValidationException("Symbolic links are not allowed in exported themes.")
                if (Files.isRegularFile(path) && path != manifest.toPath()) {
                    val relative = source.toPath().relativize(path).toString().replace(File.separatorChar, '/')
                    validateEntryPath(relative)
                    payloadFiles += relative
                }
            }
        }
        if (payloadFiles != expectedAssets.keys) {
            throw PackageValidationException("Installed theme has unlisted or missing files; export was blocked.")
        }
        for (path in expectedAssets.keys) {
            val asset = File(source, path).canonicalFile
            val expected = expectedAssets.getValue(path).jsonPrimitive.content.lowercase()
            if (!SHA256.matches(expected) || !asset.isFile || sha256(asset.readBytes()) != expected) {
                throw PackageValidationException("Installed theme asset integrity check failed for $path; export was blocked.")
            }
        }
        destination.parentFile?.mkdirs()
        val temporary = File(destination.parentFile ?: File("."), "${destination.name}.tmp-${System.nanoTime()}")
        try {
            ZipOutputStream(temporary.outputStream().buffered()).use { zip ->
                Files.walk(source.toPath()).use { paths ->
                    paths.filter { Files.isRegularFile(it) && !Files.isSymbolicLink(it) }
                        .sorted()
                        .forEach { path ->
                            val relative = source.toPath().relativize(path).toString().replace(File.separatorChar, '/')
                            validateEntryPath(relative)
                            zip.putNextEntry(ZipEntry(relative))
                            Files.newInputStream(path).use { it.copyTo(zip) }
                            zip.closeEntry()
                        }
                }
            }
            try {
                Files.move(temporary.toPath(), destination.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            } catch (_: java.nio.file.AtomicMoveNotSupportedException) {
                Files.move(temporary.toPath(), destination.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
        } catch (failure: Throwable) {
            temporary.delete()
            throw failure
        }
    }

    private fun readInstalledTheme(directory: File): DesktopTheme? = runCatching {
        val manifest = json.parseToJsonElement(File(directory, "manifest.json").readText()).jsonObject
        val id = manifest.stringField("id")
        if (directory.name != safeId(id)) return null
        val wallpaper = manifest.getValue("components").jsonObject["wallpapers"]
            ?.let { (it as? kotlinx.serialization.json.JsonArray)?.firstOrNull()?.jsonPrimitive?.content }
            ?.let { path -> File(directory, path).takeIf { it.isFile } }
        DesktopTheme(id, manifest.stringField("name"), manifest.stringField("version"), manifest.stringField("category"), directory, wallpaper)
    }.getOrNull()

    private fun validateEntryPath(path: String): String {
        if (path.isBlank() || path.startsWith('/') || path.contains('\\') || '\u0000' in path || ':' in path) {
            throw PackageValidationException("Unsafe archive path: $path")
        }
        val segments = path.split('/')
        if (segments.any { it.isBlank() || it == "." || it == ".." } || path.startsWith("//")) {
            throw PackageValidationException("Unsafe archive path: $path")
        }
        val ext = path.substringAfterLast('.', "").lowercase()
        if (ext in BLOCKED_EXTENSIONS) throw PackageValidationException("Executable payload is not allowed: $path")
        return path
    }

    private fun collectReferencedPaths(value: kotlinx.serialization.json.JsonElement?): Set<String> = when (value) {
        is JsonPrimitive -> value.content.takeIf { it.startsWith("assets/") || it.startsWith("config/") }?.let(::setOf).orEmpty()
        is kotlinx.serialization.json.JsonArray -> value.flatMapTo(mutableSetOf()) { collectReferencedPaths(it) }
        is JsonObject -> value.values.flatMapTo(mutableSetOf()) { collectReferencedPaths(it) }
        else -> emptySet()
    }

    private fun validateSvg(bytes: ByteArray, path: String) {
        val svg = bytes.toString(Charsets.UTF_8).lowercase()
        val unsafe = listOf("<!doctype", "<!entity", "<script", "<foreignobject", "javascript:", " onload=", " onerror=", " onclick=")
        val externalReference = Regex("(?:href|xlink:href)\\s*=\\s*['\"]\\s*https?://|url\\(\\s*https?://")
        if (unsafe.any(svg::contains) || externalReference.containsMatchIn(svg)) {
            throw PackageValidationException("SVG contains active or externally referenced content: $path")
        }
    }

    private fun safeId(id: String): String = id.replace(Regex("[^A-Za-z0-9._-]"), "_")
    private fun sha256(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
    private fun JsonObject.stringField(key: String): String = (get(key) as? JsonPrimitive)?.content ?: throw PackageValidationException("Manifest field '$key' is missing.")
    private fun JsonObject.intField(key: String): Int = stringField(key).toIntOrNull() ?: throw PackageValidationException("Manifest field '$key' is invalid.")

    companion object {
        const val MAX_ARCHIVE_BYTES = 50L * 1024 * 1024
        const val MAX_EXPANDED_BYTES = 200L * 1024 * 1024
        const val MAX_ENTRIES = 2_000
        private val PACKAGE_ID = Regex("^[A-Za-z0-9][A-Za-z0-9._-]{2,79}$")
        private val SHA256 = Regex("^[a-f0-9]{64}$")
        private val SAFE_HEX_COLOR = Regex("^#[0-9a-fA-F]{6}$")
        private val SAFE_DESKTOP_ICON_EXTENSIONS = setOf("svg", "png", "jpg", "jpeg", "webp")
        private val BLOCKED_EXTENSIONS = setOf("sh", "bash", "bat", "cmd", "ps1", "exe", "dll", "so", "dylib", "jar", "class", "py", "js", "wasm")
    }
}
