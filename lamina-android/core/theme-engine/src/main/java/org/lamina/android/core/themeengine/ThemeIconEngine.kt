package org.lamina.android.core.themeengine

import org.lamina.android.core.model.IconEntrySpec
import org.lamina.android.core.model.InstalledTheme
import org.lamina.android.core.model.LauncherAppInfo

data class IconCoverageReport(
    val totalDiscoveredApps: Int,
    val autoMatchedCount: Int,
    val manualOverrideCount: Int,
    val effectiveMappedCount: Int,
    val unmappedApps: List<LauncherAppInfo>,
)

/**
 * Pure matching & override resolution engine mapping Standard Theme Package v2 icon packs
 * onto discovered Android launchable activities inside Lamina Launcher.
 */
object ThemeIconEngine {

    private val semanticKeywords: Map<String, List<String>> = mapOf(
        "messages" to listOf("messaging", "sms", "mms", "messages", "chat"),
        "phone" to listOf("dialer", "phone", "telecom", "call"),
        "safari" to listOf("browser", "chrome", "firefox", "edge", "webview", "opera", "brave", "vivaldi"),
        "browser" to listOf("browser", "chrome", "firefox", "edge", "brave"),
        "mail" to listOf("mail", "gmail", "email", "outlook", "k9", "protonmail"),
        "camera" to listOf("camera", "opencamera", "gcam"),
        "photos" to listOf("gallery", "photos", "fstop", "aves", "media"),
        "calendar" to listOf("calendar", "agenda", "etar"),
        "notes" to listOf("notes", "keep", "note", "obsidian", "notion"),
        "maps" to listOf("maps", "navigation", "osmand", "waze"),
        "settings" to listOf("settings", "preferences"),
        "music" to listOf("music", "spotify", "ytmusic", "applemusic", "symfonium", "audio"),
        "clock" to listOf("deskclock", "clock", "alarm", "timer"),
        "calculator" to listOf("calculator", "calc"),
        "files" to listOf("documentsui", "files", "filemanager", "solidexplorer"),
    )

    fun matchThemeIconsToApps(
        apps: List<LauncherAppInfo>,
        theme: InstalledTheme,
        existingManualOverrides: Map<String, String> = emptyMap(),
        preserveManualOverrides: Boolean = true,
    ): Map<String, String> {
        if (theme.isSamplePreset || theme.installRootPath.isBlank()) {
            return if (preserveManualOverrides) existingManualOverrides else emptyMap()
        }

        val validIcons = theme.iconPackConfig.icons.filter { icon ->
            icon.asset.isNotBlank() && ThemeAssetResolver.resolveIconAssetFile(theme, icon.asset) != null
        }

        val resolved = linkedMapOf<String, String>()
        for (app in apps) {
            if (preserveManualOverrides) {
                val manual = existingManualOverrides[app.componentKey]
                if (!manual.isNullOrBlank() && ThemeAssetResolver.resolveIconAssetFile(theme, manual) != null) {
                    resolved[app.componentKey] = manual
                    continue
                }
            }

            val match = findBestIconMatch(app, validIcons)
            if (match != null) {
                resolved[app.componentKey] = match.asset
            }
        }

        // Preserve any extra manual overrides that refer to currently valid assets in the theme
        if (preserveManualOverrides) {
            existingManualOverrides.forEach { (key, asset) ->
                if (key !in resolved && ThemeAssetResolver.resolveIconAssetFile(theme, asset) != null) {
                    resolved[key] = asset
                }
            }
        }

        return resolved
    }

    fun findBestIconMatch(
        app: LauncherAppInfo,
        availableIcons: List<IconEntrySpec>,
    ): IconEntrySpec? {
        if (availableIcons.isEmpty()) return null

        val pkg = app.packageName.lowercase()
        val act = app.activityName.lowercase()
        val lbl = app.label.lowercase()

        // 1. Direct label or ID token match
        availableIcons.firstOrNull { icon ->
            val id = icon.id.lowercase()
            val iconLabel = icon.label.lowercase()
            lbl == iconLabel ||
                lbl == id ||
                pkg.endsWith(".$id") ||
                pkg.contains(".$id.") ||
                act.contains(id)
        }?.let { return it }

        // 2. Semantic Android package/activity keyword matching
        for (icon in availableIcons) {
            val idKey = icon.id.lowercase()
            val labelKey = icon.label.lowercase()
            val keywords = semanticKeywords[idKey] ?: semanticKeywords[labelKey] ?: continue
            if (keywords.any { kw -> pkg.contains(kw) || act.contains(kw) || lbl.contains(kw) }) {
                return icon
            }
        }

        return null
    }

    fun computeIconCoverageReport(
        apps: List<LauncherAppInfo>,
        theme: InstalledTheme?,
        activeMappings: Map<String, String>,
        manualOverrides: Map<String, String>,
    ): IconCoverageReport {
        val validManualKeys = manualOverrides.keys.filter { it in activeMappings }
        val autoCount = if (theme != null && !theme.isSamplePreset) {
            apps.count { app ->
                app.componentKey in activeMappings && app.componentKey !in validManualKeys
            }
        } else {
            0
        }
        val unmapped = apps.filter { it.componentKey !in activeMappings }
        return IconCoverageReport(
            totalDiscoveredApps = apps.size,
            autoMatchedCount = autoCount,
            manualOverrideCount = validManualKeys.size,
            effectiveMappedCount = activeMappings.size.coerceAtMost(apps.size),
            unmappedApps = unmapped,
        )
    }
}
