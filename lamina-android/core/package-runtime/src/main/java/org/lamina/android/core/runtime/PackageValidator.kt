package org.lamina.android.core.runtime

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import org.lamina.android.core.model.LAMINA_PACKAGE_FORMAT
import org.lamina.android.core.model.LAMINA_SCHEMA_VERSION_V2
import org.lamina.android.core.model.LAMINA_SCHEMA_VERSION_V3
import org.lamina.android.core.model.LAMINA_STANDARD_PACKAGE_TYPE
import org.lamina.android.core.model.ThemeManifestV2

object PackageValidator {
    private val PACKAGE_ID_REGEX = Regex("^[a-zA-Z0-9._-]{3,80}$")
    private val SEMVER_REGEX = Regex("^\\d+\\.\\d+\\.\\d+(-[a-zA-Z0-9.]+)?$")
    private val UNSAFE_PATH_REGEX = Regex("(^/|\\\\|\\.\\.|\\u0000)")
    private val UNSAFE_SCHEME_REGEX = Regex("^(javascript|data|vbscript|file):", RegexOption.IGNORE_CASE)
    private val EXECUTABLE_EXT_REGEX = Regex(
        "\\.(sh|apk|so|dex|bat|exe|bin|elf|jar|ps1|cmd|com|vbs|js|mjs|py|pl|rb)$",
        RegexOption.IGNORE_CASE,
    )
    private val UNSAFE_SVG_CONTENT_REGEX = Regex(
        "<script\\b|\\bon[a-z]+\\s*=|javascript:|vbscript:|data:text/html|data:image/svg\\+xml|<!DOCTYPE\\b|<!ENTITY\\b|<foreignObject\\b|<iframe\\b|<object\\b|<embed\\b",
        RegexOption.IGNORE_CASE,
    )
    private val EXTERNAL_SVG_REF_REGEX = Regex(
        """\b(?:xlink:href|href|src)\s*=\s*["']\s*https?:""",
        RegexOption.IGNORE_CASE,
    )

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = false
    }

    /**
     * Normalizes and validates an archive-relative path.
     * Rejects absolute paths, backslashes, `.` / `..` segments, empty segments (`//`),
     * control characters, URI schemes, and executable/script extensions.
     */
    fun normalizeSafeArchivePath(rawPath: String): String? {
        val trimmed = rawPath.trim()
        if (trimmed.isEmpty() || trimmed.endsWith("/")) return null
        if (trimmed.any { it.code < 0x20 || it.code == 0x7F }) return null
        if (UNSAFE_SCHEME_REGEX.containsMatchIn(trimmed)) return null
        if (UNSAFE_PATH_REGEX.containsMatchIn(trimmed)) return null
        if (EXECUTABLE_EXT_REGEX.containsMatchIn(trimmed)) return null

        val segments = trimmed.split('/')
        if (segments.any { it.isEmpty() || it == "." || it == ".." }) return null
        return segments.joinToString("/")
    }

    fun isSafeArchiveEntryPath(rawPath: String): Boolean = normalizeSafeArchivePath(rawPath) != null

    fun validateManifestJson(
        rawJson: String,
        existingPackageIds: Set<String> = emptySet(),
        limits: PackageArchiveLimits = PackageArchiveLimits(),
    ): ManifestValidationResult {
        val trimmed = rawJson.trim()
        if (trimmed.isEmpty()) {
            return ManifestValidationResult(false, listOf("manifest.json is empty."), emptyList(), emptyList(), null)
        }
        if (trimmed.toByteArray(Charsets.UTF_8).size > limits.maxManifestBytes) {
            return ManifestValidationResult(
                false,
                listOf("manifest.json exceeds ${limits.maxManifestBytes} byte limit."),
                emptyList(),
                emptyList(),
                null,
            )
        }

        val rootElement: JsonObject = try {
            json.parseToJsonElement(trimmed).jsonObject
        } catch (ex: Exception) {
            return ManifestValidationResult(
                false,
                listOf("Invalid manifest.json syntax: ${ex.message ?: "Unable to parse JSON"}"),
                emptyList(),
                emptyList(),
                null,
            )
        }

        val errors = mutableListOf<String>()
        val warnings = mutableListOf<String>()

        for (disallowedTopLevel in listOf("root", "scripts", "installScript", "postFsData")) {
            if (disallowedTopLevel in rootElement) {
                errors.add("Top-level \"$disallowedTopLevel\" execution block is disallowed in Standard Theme Packages.")
            }
        }

        val schemaVersion = (rootElement["schemaVersion"] as? JsonPrimitive)?.intOrNull
        if (schemaVersion != LAMINA_SCHEMA_VERSION_V2 && schemaVersion != LAMINA_SCHEMA_VERSION_V3) {
            errors.add(
                "Unsupported schemaVersion ($schemaVersion). Lamina Android supports schemaVersion $LAMINA_SCHEMA_VERSION_V2 and $LAMINA_SCHEMA_VERSION_V3.",
            )
        }

        val manifest = try {
            json.decodeFromString(ThemeManifestV2.serializer(), trimmed)
        } catch (ex: Exception) {
            errors.add("Manifest structure mismatch: ${ex.message ?: "Missing required fields"}")
            return ManifestValidationResult(false, errors, warnings, emptyList(), null)
        }

        if (manifest.format.isNotEmpty() && manifest.format != LAMINA_PACKAGE_FORMAT) {
            errors.add("Unsupported package format \"${manifest.format}\"; expected \"$LAMINA_PACKAGE_FORMAT\".")
        }
        val allowedPackageTypes = if (schemaVersion == LAMINA_SCHEMA_VERSION_V3) {
            setOf(LAMINA_STANDARD_PACKAGE_TYPE, "hybrid-theme")
        } else {
            setOf(LAMINA_STANDARD_PACKAGE_TYPE)
        }
        if (manifest.packageType.isNotEmpty() && manifest.packageType !in allowedPackageTypes) {
            errors.add(
                "Unsupported packageType \"${manifest.packageType}\". Root development scaffolds cannot be imported as Standard Theme Packages.",
            )
        }

        if (!PACKAGE_ID_REGEX.matches(manifest.id)) {
            errors.add("Package id \"${manifest.id}\" must be 3-80 alphanumeric, dot, underscore, or hyphen characters.")
        } else if (existingPackageIds.any { it.equals(manifest.id, ignoreCase = true) }) {
            errors.add("Duplicate package identifier \"${manifest.id}\" is already installed.")
        }

        if (manifest.name.trim().length !in 2..48) {
            errors.add("Theme name must be between 2 and 48 characters.")
        }
        if (!SEMVER_REGEX.matches(manifest.version)) {
            errors.add("Theme version \"${manifest.version}\" must use semantic versioning (e.g. 1.0.0).")
        }

        val req = manifest.requirements
        if (req == null) {
            warnings.add("Manifest omits requirements block; minimum Android API defaults to 26.")
        } else {
            if (req.rootRequired && schemaVersion == LAMINA_SCHEMA_VERSION_V2) {
                errors.add("Standard Theme Package runtime rejects manifests declaring rootRequired: true.")
            } else if (req.rootRequired && schemaVersion == LAMINA_SCHEMA_VERSION_V3) {
                warnings.add("Package declares optional root system modifications; they are never auto-executed on import and require explicit Root Studio verification & signing.")
            }
            if (req.minimumAndroidApi !in 26..36) {
                errors.add("minimumAndroidApi (${req.minimumAndroidApi}) must be between API 26 and API 36.")
            }
        }

        val referenced = linkedSetOf<String>()
        val referencedLower = hashSetOf<String>()
        val componentsObj = rootElement["components"] as? JsonObject
        if (componentsObj == null) {
            errors.add("Manifest requires a \"components\" object.")
        } else {
            for ((key, value) in componentsObj) {
                if (key == "root" || key == "scripts") {
                    errors.add("Blocked unverified execution block \"$key\" in components.")
                    continue
                }
                collectValidatedPaths("components.$key", value, referenced, referencedLower, errors)
            }
        }

        if (manifest.systemModifications.isNotEmpty()) {
            if (schemaVersion != LAMINA_SCHEMA_VERSION_V3) {
                errors.add("Declarative systemModifications require schemaVersion $LAMINA_SCHEMA_VERSION_V3.")
            } else {
                manifest.systemModifications.forEachIndexed { idx, modRef ->
                    checkSinglePath(
                        fieldName = "systemModifications[$idx].manifestPath",
                        rawValue = modRef.manifestPath,
                        outPaths = referenced,
                        seenLower = referencedLower,
                        errors = errors,
                    )
                }
            }
        }

        if (manifest.components.wallpapers.isEmpty()) {
            warnings.add("Manifest declares no wallpapers under components.wallpapers.")
        }

        val integrityAssets = manifest.integrity?.assets.orEmpty()
        if (integrityAssets.isEmpty()) {
            warnings.add("Manifest omits SHA-256 asset digests under integrity.assets; payload integrity is unverified.")
        }

        return ManifestValidationResult(
            valid = errors.isEmpty(),
            errors = errors,
            warnings = warnings,
            referencedPaths = referenced.toList(),
            manifest = if (errors.isEmpty()) manifest else null,
        )
    }

    private fun collectValidatedPaths(
        fieldName: String,
        element: JsonElement,
        outPaths: MutableSet<String>,
        seenLower: MutableSet<String>,
        errors: MutableList<String>,
    ) {
        when (element) {
            is JsonPrimitive -> {
                if (element.isString) {
                    checkSinglePath(fieldName, element.content, outPaths, seenLower, errors)
                } else {
                    errors.add("$fieldName must be a string path.")
                }
            }
            is JsonArray -> {
                element.forEachIndexed { idx, child ->
                    if (child is JsonPrimitive && child.isString) {
                        checkSinglePath("$fieldName[$idx]", child.content, outPaths, seenLower, errors)
                    } else {
                        errors.add("$fieldName[$idx] must be a string path.")
                    }
                }
            }
            else -> errors.add("$fieldName must be a path string or array of strings.")
        }
    }

    private fun checkSinglePath(
        fieldName: String,
        rawValue: String,
        outPaths: MutableSet<String>,
        seenLower: MutableSet<String>,
        errors: MutableList<String>,
    ) {
        val cleaned = rawValue.trim()
        when {
            cleaned.isEmpty() -> errors.add("Empty resource path in $fieldName.")
            UNSAFE_SCHEME_REGEX.containsMatchIn(cleaned) ->
                errors.add("Blocked unsafe URI scheme in $fieldName: \"$rawValue\".")
            UNSAFE_PATH_REGEX.containsMatchIn(cleaned) ->
                errors.add("Blocked path traversal or absolute path in $fieldName: \"$rawValue\".")
            EXECUTABLE_EXT_REGEX.containsMatchIn(cleaned) ->
                errors.add("Blocked executable or script file reference in $fieldName: \"$rawValue\".")
            cleaned.endsWith("/") ->
                errors.add("Invalid directory-only reference in $fieldName: \"$rawValue\".")
            else -> {
                val normalized = normalizeSafeArchivePath(cleaned)
                if (normalized == null || normalized != cleaned) {
                    errors.add("Unnormalized or unsafe resource path in $fieldName: \"$rawValue\".")
                } else if (!seenLower.add(normalized.lowercase()) && !outPaths.contains(normalized)) {
                    errors.add("Case-colliding duplicate resource path in $fieldName: \"$rawValue\".")
                } else {
                    outPaths.add(normalized)
                }
            }
        }
    }

    fun validateFontAsset(fileName: String, bytes: ByteArray): FontValidationResult {
        val lower = fileName.lowercase()
        val ext = when {
            lower.endsWith(".ttf") -> "ttf"
            lower.endsWith(".otf") -> "otf"
            lower.endsWith(".woff2") -> "woff2"
            else -> return FontValidationResult(
                valid = false,
                renderableOnAndroidTypeface = false,
                format = "unknown",
                error = "Font asset \"$fileName\" must have .ttf, .otf, or .woff2 extension.",
            )
        }

        if (bytes.size < 4 || bytes.size > 8 * 1024 * 1024) {
            return FontValidationResult(
                valid = false,
                renderableOnAndroidTypeface = false,
                format = ext,
                error = "Font asset \"$fileName\" size (${bytes.size} bytes) is outside valid bounds (4B..8MB).",
            )
        }

        val b0 = bytes[0].toInt() and 0xFF
        val b1 = bytes[1].toInt() and 0xFF
        val b2 = bytes[2].toInt() and 0xFF
        val b3 = bytes[3].toInt() and 0xFF

        val isTtf = (b0 == 0x00 && b1 == 0x01 && b2 == 0x00 && b3 == 0x00) ||
            (b0 == 0x74 && b1 == 0x72 && b2 == 0x75 && b3 == 0x65)
        val isOtf = b0 == 0x4F && b1 == 0x54 && b2 == 0x54 && b3 == 0x4F
        val isWoff2 = b0 == 0x77 && b1 == 0x4F && b2 == 0x46 && b3 == 0x32

        return when (ext) {
            "ttf" -> {
                if (!isTtf) {
                    FontValidationResult(false, false, ext, "Font asset \"$fileName\" failed TTF magic header validation.")
                } else if (bytes.size >= 12 && !hasValidSfntTableCount(bytes)) {
                    FontValidationResult(false, false, ext, "Font asset \"$fileName\" has a corrupted SFNT table directory.")
                } else {
                    FontValidationResult(true, true, ext)
                }
            }
            "otf" -> {
                if (!isOtf) {
                    FontValidationResult(false, false, ext, "Font asset \"$fileName\" failed OTF (OTTO) magic header validation.")
                } else if (bytes.size >= 12 && !hasValidSfntTableCount(bytes)) {
                    FontValidationResult(false, false, ext, "Font asset \"$fileName\" has a corrupted OpenType table directory.")
                } else {
                    FontValidationResult(true, true, ext)
                }
            }
            "woff2" -> {
                if (!isWoff2) {
                    FontValidationResult(false, false, ext, "Font asset \"$fileName\" failed WOFF2 (wOF2) magic header validation.")
                } else {
                    FontValidationResult(
                        valid = true,
                        renderableOnAndroidTypeface = false,
                        format = ext,
                        warning = "WOFF2 font container \"$fileName\" passed header validation, but Android Typeface.createFromFile only renders .ttf/.otf; in-app preview falls back to system font.",
                    )
                }
            }
            else -> FontValidationResult(false, false, ext, "Unsupported font format.")
        }
    }

    private fun hasValidSfntTableCount(bytes: ByteArray): Boolean {
        val numTables = ((bytes[4].toInt() and 0xFF) shl 8) or (bytes[5].toInt() and 0xFF)
        return numTables in 1..512
    }

    fun validateFontBinary(fileName: String, bytes: ByteArray): Pair<Boolean, String?> {
        val res = validateFontAsset(fileName, bytes)
        return res.valid to res.error
    }

    fun validateWallpaperAsset(fileName: String, bytes: ByteArray): Pair<Boolean, String?> {
        if (bytes.isEmpty() || bytes.size > 10 * 1024 * 1024) {
            return false to "Wallpaper asset \"$fileName\" is empty or exceeds 10 MB."
        }
        val lower = fileName.lowercase()
        return when {
            lower.endsWith(".jpg") || lower.endsWith(".jpeg") -> validateJpeg(fileName, bytes, "Wallpaper")
            lower.endsWith(".png") -> validatePng(fileName, bytes, "Wallpaper")
            lower.endsWith(".webp") -> validateWebp(fileName, bytes, "Wallpaper")
            lower.endsWith(".svg") -> validateSvgMarkup(fileName, bytes, "Vector wallpaper")
            else -> false to "Unsupported wallpaper format for \"$fileName\" (allowed: .jpg, .png, .webp, .svg)."
        }
    }

    fun validateIconAsset(fileName: String, bytes: ByteArray): Pair<Boolean, String?> {
        if (bytes.isEmpty() || bytes.size > 2 * 1024 * 1024) {
            return false to "Icon asset \"$fileName\" is empty or exceeds 2 MB."
        }
        val lower = fileName.lowercase()
        return when {
            lower.endsWith(".svg") -> validateSvgMarkup(fileName, bytes, "Icon SVG")
            lower.endsWith(".png") -> validatePng(fileName, bytes, "Icon")
            lower.endsWith(".webp") -> validateWebp(fileName, bytes, "Icon")
            else -> false to "Unsupported icon format for \"$fileName\" (allowed: .svg, .png, .webp)."
        }
    }

    fun validateSvgMarkup(fileName: String, bytes: ByteArray, label: String = "SVG asset"): Pair<Boolean, String?> {
        val text = bytes.toString(Charsets.UTF_8)
        return when {
            text.contains('\u0000') ->
                false to "$label \"$fileName\" contains NUL bytes."
            !text.contains("<svg", ignoreCase = true) ->
                false to "$label \"$fileName\" does not contain an <svg> root element."
            UNSAFE_SVG_CONTENT_REGEX.containsMatchIn(text) ->
                false to "$label \"$fileName\" contains disallowed script, XXE, foreignObject, or event-handler markup."
            EXTERNAL_SVG_REF_REGEX.containsMatchIn(text) ->
                false to "$label \"$fileName\" contains disallowed external http(s) resource references."
            else -> true to null
        }
    }

    private fun validateJpeg(fileName: String, bytes: ByteArray, label: String): Pair<Boolean, String?> {
        val validSoi = bytes.size >= 3 &&
            (bytes[0].toInt() and 0xFF) == 0xFF &&
            (bytes[1].toInt() and 0xFF) == 0xD8 &&
            (bytes[2].toInt() and 0xFF) == 0xFF
        if (!validSoi) return false to "$label \"$fileName\" failed JPEG magic header check."
        if (bytes.size >= 16) {
            val hasEoi = (bytes[bytes.size - 2].toInt() and 0xFF) == 0xFF &&
                (bytes[bytes.size - 1].toInt() and 0xFF) == 0xD9
            if (!hasEoi) {
                return false to "$label \"$fileName\" appears truncated or corrupted (missing JPEG EOI marker)."
            }
        }
        return true to null
    }

    private fun validatePng(fileName: String, bytes: ByteArray, label: String): Pair<Boolean, String?> {
        val validPrefix = bytes.size >= 4 &&
            (bytes[0].toInt() and 0xFF) == 0x89 &&
            (bytes[1].toInt() and 0xFF) == 0x50 &&
            (bytes[2].toInt() and 0xFF) == 0x4E &&
            (bytes[3].toInt() and 0xFF) == 0x47
        if (!validPrefix) return false to "$label \"$fileName\" failed PNG magic header check."
        if (bytes.size >= 8) {
            val validSig = (bytes[4].toInt() and 0xFF) == 0x0D &&
                (bytes[5].toInt() and 0xFF) == 0x0A &&
                (bytes[6].toInt() and 0xFF) == 0x1A &&
                (bytes[7].toInt() and 0xFF) == 0x0A
            if (!validSig) return false to "$label \"$fileName\" failed PNG signature validation."
        }
        if (bytes.size >= 16) {
            val hasIhdr = bytes[12] == 'I'.code.toByte() &&
                bytes[13] == 'H'.code.toByte() &&
                bytes[14] == 'D'.code.toByte() &&
                bytes[15] == 'R'.code.toByte()
            if (!hasIhdr) return false to "$label \"$fileName\" is corrupted (missing PNG IHDR chunk)."
        }
        return true to null
    }

    private fun validateWebp(fileName: String, bytes: ByteArray, label: String): Pair<Boolean, String?> {
        val validHeader = bytes.size >= 12 &&
            bytes[0] == 'R'.code.toByte() && bytes[1] == 'I'.code.toByte() &&
            bytes[2] == 'F'.code.toByte() && bytes[3] == 'F'.code.toByte() &&
            bytes[8] == 'W'.code.toByte() && bytes[9] == 'E'.code.toByte() &&
            bytes[10] == 'B'.code.toByte() && bytes[11] == 'P'.code.toByte()
        if (!validHeader) return false to "$label \"$fileName\" failed WebP magic header check."
        if (bytes.size >= 16) {
            val chunk = String(bytes, 12, 4, Charsets.US_ASCII)
            if (chunk != "VP8 " && chunk != "VP8L" && chunk != "VP8X") {
                return false to "$label \"$fileName\" has an unrecognized or corrupted WebP chunk tag ($chunk)."
            }
        }
        return true to null
    }
}
