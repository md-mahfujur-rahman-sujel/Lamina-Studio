package org.lamina.desktop

import java.io.File
import java.time.LocalDate
import java.util.Properties

/** Whether Lamina Desktop automatically keeps a copy of the wallpaper the OS is showing. On by default. */
class DesktopWallpaperAutoSaveSettings(private val file: File) {
    @Synchronized
    fun isEnabled(): Boolean = runCatching {
        if (!file.isFile) return true
        Properties().also { p -> file.inputStream().use(p::load) }.getProperty(KEY)?.toBooleanStrictOrNull() ?: true
    }.getOrDefault(true)

    @Synchronized
    fun setEnabled(enabled: Boolean) {
        val properties = Properties()
        if (file.isFile) runCatching { file.inputStream().use(properties::load) }
        properties.setProperty(KEY, enabled.toString())
        file.parentFile?.mkdirs()
        file.outputStream().use { properties.store(it, "Lamina Desktop wallpaper auto-save") }
    }

    private companion object {
        const val KEY = "autoSaveCurrentWallpaper"
    }
}

sealed class DesktopCaptureResult {
    data class Saved(val wallpaper: DesktopFavoriteWallpaper) : DesktopCaptureResult()
    data class AlreadySaved(val wallpaper: DesktopFavoriteWallpaper) : DesktopCaptureResult()
    object Disabled : DesktopCaptureResult()
    data class Unavailable(val reason: String) : DesktopCaptureResult()
}

/**
 * Keeps the wallpaper the operating system currently shows in the favorites library.
 *
 * It copies the image (the OS file is never modified), skips it when an identical image is already saved
 * (SHA-256), and never removes anything. Windows slideshows, solid colors and unsupported desktops have no
 * single readable image, which is reported as [DesktopCaptureResult.Unavailable] instead of guessed.
 */
class DesktopCurrentWallpaperCapture(
    private val store: DesktopFavoriteWallpaperStore,
    private val settings: DesktopWallpaperAutoSaveSettings,
    private val currentWallpaper: () -> File?,
    private val today: () -> LocalDate = LocalDate::now,
) {
    /** Automatic path: does nothing when the user switched auto-save off. */
    fun captureIfEnabled(): DesktopCaptureResult =
        if (settings.isEnabled()) capture() else DesktopCaptureResult.Disabled

    /** Manual path ("Save current wallpaper" button): ignores the auto-save setting. */
    fun capture(): DesktopCaptureResult {
        val file = runCatching { currentWallpaper() }.getOrNull()
            ?: return DesktopCaptureResult.Unavailable(
                "The current wallpaper is not a single image Lamina can read (slideshow, solid color, or unsupported desktop).",
            )
        return saveFile(file)
    }

    /** Saves [file] unless an identical image is already in the library. Used before Lamina replaces a wallpaper. */
    fun saveFile(file: File): DesktopCaptureResult {
        if (!file.isFile) return DesktopCaptureResult.Unavailable("The wallpaper file is unavailable.")
        val sha = runCatching { sha256Hex(file) }.getOrNull()
            ?: return DesktopCaptureResult.Unavailable("The wallpaper file could not be read.")
        store.list().firstOrNull { it.sha256Hex == sha }?.let { return DesktopCaptureResult.AlreadySaved(it) }
        val name = "Current wallpaper ${today()}"
        return when (val result = runCatching { file.inputStream().use { store.importStream(it, name) } }
            .getOrElse { return DesktopCaptureResult.Unavailable("Could not read the wallpaper: ${it.message}") }) {
            is DesktopFavoriteImportResult.Saved -> DesktopCaptureResult.Saved(result.wallpaper)
            is DesktopFavoriteImportResult.Rejected -> DesktopCaptureResult.Unavailable(result.reason)
        }
    }
}
