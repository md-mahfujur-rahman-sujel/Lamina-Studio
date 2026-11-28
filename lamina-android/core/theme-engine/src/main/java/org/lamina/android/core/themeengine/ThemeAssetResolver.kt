package org.lamina.android.core.themeengine

import org.lamina.android.core.model.InstalledTheme
import java.io.File

data class ThemeAssetValidationReport(
    val themeId: String,
    val installRootValid: Boolean,
    val homeWallpaperFile: File?,
    val homeWallpaperRasterSupported: Boolean,
    val lockWallpaperFile: File?,
    val lockWallpaperRasterSupported: Boolean,
    val bundledFontFile: File?,
    val fontTypefaceSupported: Boolean,
    val resolvedIconCount: Int,
    val missingIconAssets: List<String>,
    val issues: List<String>,
)

/**
 * Resolves extracted theme assets strictly confined inside the package install directory.
 */
object ThemeAssetResolver {

    private val rasterExtensions = setOf("jpg", "jpeg", "png", "webp")
    private val typefaceExtensions = setOf("ttf", "otf")

    fun resolveConfinedFile(installRootPath: String, relativeOrChildPath: String?): File? {
        if (installRootPath.isBlank() || relativeOrChildPath.isNullOrBlank()) return null
        return runCatching {
            val root = File(installRootPath).canonicalFile
            if (!root.exists() || !root.isDirectory) return null
            val candidateRaw = File(relativeOrChildPath)
            val target = if (candidateRaw.isAbsolute) {
                candidateRaw.canonicalFile
            } else {
                File(root, relativeOrChildPath).canonicalFile
            }
            target.takeIf {
                (it.path == root.path || it.path.startsWith(root.path + File.separator)) &&
                    it.exists() &&
                    it.isFile
            }
        }.getOrNull()
    }

    fun resolveHomeWallpaperFile(theme: InstalledTheme): File? {
        val raw = theme.homeWallpaperPath ?: return null
        val file = File(raw)
        if (theme.installRootPath.isBlank()) return null
        return resolveConfinedFile(theme.installRootPath, file.path)
    }

    fun resolveLockWallpaperFile(theme: InstalledTheme): File? {
        val raw = theme.lockWallpaperPath ?: return null
        if (theme.installRootPath.isBlank()) return null
        return resolveConfinedFile(theme.installRootPath, raw)
    }

    fun resolveBundledFontFile(theme: InstalledTheme): File? {
        val raw = theme.bundledFontPath ?: return null
        if (theme.installRootPath.isBlank()) return null
        val file = resolveConfinedFile(theme.installRootPath, raw) ?: return null
        return file.takeIf { it.extension.lowercase() in typefaceExtensions }
    }

    fun resolveIconAssetFile(theme: InstalledTheme, assetRelativePath: String?): File? {
        if (theme.installRootPath.isBlank() || assetRelativePath.isNullOrBlank()) return null
        return resolveConfinedFile(theme.installRootPath, assetRelativePath)
    }

    fun isRasterWallpaperFile(file: File?): Boolean =
        file != null && file.exists() && file.extension.lowercase() in rasterExtensions

    fun isSvgAssetFile(file: File?): Boolean =
        file != null && file.exists() && file.extension.equals("svg", ignoreCase = true)

    fun validatePackageAssets(theme: InstalledTheme): ThemeAssetValidationReport {
        val issues = mutableListOf<String>()
        val rootDir = theme.installRootPath.takeIf { it.isNotBlank() }?.let(::File)
        val rootValid = theme.isSamplePreset || (rootDir != null && rootDir.exists() && rootDir.isDirectory)

        if (!theme.isSamplePreset && !rootValid) {
            issues.add("Extracted package directory does not exist on disk.")
        }

        val homeWp = resolveHomeWallpaperFile(theme)
        val lockWp = resolveLockWallpaperFile(theme)
        if (!theme.homeWallpaperPath.isNullOrBlank() && homeWp == null) {
            issues.add("Declared home wallpaper asset could not be resolved safely inside package storage.")
        }
        if (homeWp != null && isSvgAssetFile(homeWp)) {
            issues.add("Home wallpaper is SVG; supported in Lamina Launcher backdrop but not Android WallpaperManager.")
        }

        val rawFontFile = if (theme.installRootPath.isNotBlank() && !theme.bundledFontPath.isNullOrBlank()) {
            resolveConfinedFile(theme.installRootPath, theme.bundledFontPath)
        } else {
            null
        }
        val fontFile = resolveBundledFontFile(theme)
        if (!theme.bundledFontPath.isNullOrBlank() && rawFontFile == null) {
            issues.add("Declared font asset is missing or confined outside package root.")
        } else if (rawFontFile != null && fontFile == null) {
            issues.add("Bundled font (${rawFontFile.name}) is not TTF/OTF; Compose uses Android family fallback.")
        }

        val missingIcons = mutableListOf<String>()
        var resolvedIcons = 0
        if (!theme.isSamplePreset) {
            for (icon in theme.iconPackConfig.icons) {
                if (icon.asset.isNotBlank()) {
                    val file = resolveIconAssetFile(theme, icon.asset)
                    if (file != null) resolvedIcons++ else missingIcons.add(icon.asset)
                }
            }
            if (missingIcons.isNotEmpty()) {
                issues.add("${missingIcons.size} indexed icon asset(s) missing on disk.")
            }
        }

        return ThemeAssetValidationReport(
            themeId = theme.packageId,
            installRootValid = rootValid,
            homeWallpaperFile = homeWp,
            homeWallpaperRasterSupported = isRasterWallpaperFile(homeWp),
            lockWallpaperFile = lockWp,
            lockWallpaperRasterSupported = isRasterWallpaperFile(lockWp),
            bundledFontFile = fontFile,
            fontTypefaceSupported = fontFile != null && theme.fontRenderableOnAndroid,
            resolvedIconCount = resolvedIcons,
            missingIconAssets = missingIcons,
            issues = issues,
        )
    }
}
