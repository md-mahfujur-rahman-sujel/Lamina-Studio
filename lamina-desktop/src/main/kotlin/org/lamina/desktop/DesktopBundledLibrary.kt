package org.lamina.desktop

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

data class BundledLibrarySeedResult(
    val installed: Int,
    val alreadyPresent: Int,
    val failed: List<String>,
)

/**
 * Installs the theme packages that ship inside the app (resources/library) into the user's theme
 * library on first launch. Every package goes through [ThemePackageLibrary.importPackage], so it gets
 * the same validation and SHA-256 checks as a package the user imports by hand.
 */
object DesktopBundledLibrary {
    private const val INDEX_RESOURCE = "library/index.json"
    private const val VERSION_FILE = "bundled-library.version"
    private val SAFE_RESOURCE_NAME = Regex("^[A-Za-z0-9._-]{3,120}\\.zip$")

    /** Font ids ("lib-font-inter") mapped to display names, written by tools/library/build-packages.mjs. */
    private val fontLabels: Map<String, String> by lazy {
        runCatching {
            val text = DesktopBundledLibrary::class.java.classLoader
                .getResourceAsStream("library/font-labels.json")
                ?.use { it.readBytes().toString(Charsets.UTF_8) }
            if (text == null) emptyMap() else Json.parseToJsonElement(text).jsonObject.mapValues { it.value.jsonPrimitive.content }
        }.getOrDefault(emptyMap())
    }

    /** A readable font name for the preview: the bundled label when known, otherwise a tidied id. */
    fun fontLabel(fontId: String?): String {
        if (fontId.isNullOrBlank()) return "unspecified"
        fontLabels[fontId]?.let { return it }
        return fontId.removePrefix("lib-font-")
            .split('-', '_')
            .filter { it.isNotEmpty() }
            .joinToString(" ") { part -> part.replaceFirstChar { it.uppercase() } }
    }

    fun seedIfNeeded(
        library: ThemePackageLibrary,
        dataDir: File,
        loader: ClassLoader = DesktopBundledLibrary::class.java.classLoader,
    ): BundledLibrarySeedResult {
        val none = BundledLibrarySeedResult(0, 0, emptyList())
        val indexText = loader.getResourceAsStream(INDEX_RESOURCE)
            ?.use { it.readBytes().toString(Charsets.UTF_8) }
            ?: return none
        val index = runCatching { Json.parseToJsonElement(indexText).jsonObject }.getOrNull() ?: return none
        val version = index["libraryVersion"]?.jsonPrimitive?.content ?: return none
        val marker = File(dataDir, VERSION_FILE)
        if (marker.isFile && marker.readText().trim() == version) return none

        val entries = index["themes"] as? JsonArray ?: return none
        val installedIds = library.listInstalled().map { it.id }.toSet()
        var installed = 0
        var present = 0
        val failed = mutableListOf<String>()

        for (element in entries) {
            val item = element as? JsonObject ?: continue
            val id = item["packageId"]?.jsonPrimitive?.content ?: continue
            val file = item["file"]?.jsonPrimitive?.content ?: continue
            if (id in installedIds) {
                present++
                continue
            }
            if (!SAFE_RESOURCE_NAME.matches(file)) {
                failed += "$file: unsafe resource name"
                continue
            }
            val temp = Files.createTempFile("lamina-bundled-", ".zip")
            try {
                val stream = loader.getResourceAsStream("library/$file")
                if (stream == null) {
                    failed += "$file: resource not found"
                    continue
                }
                stream.use { Files.copy(it, temp, StandardCopyOption.REPLACE_EXISTING) }
                library.importPackage(temp.toFile())
                installed++
            } catch (failure: Exception) {
                failed += "$file: ${failure.message ?: failure::class.simpleName}"
            } finally {
                Files.deleteIfExists(temp)
            }
        }

        dataDir.mkdirs()
        marker.writeText(version)
        return BundledLibrarySeedResult(installed, present, failed)
    }
}
