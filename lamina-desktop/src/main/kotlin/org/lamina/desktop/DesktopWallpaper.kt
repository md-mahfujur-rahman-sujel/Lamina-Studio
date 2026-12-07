package org.lamina.desktop

import com.sun.jna.Memory
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.win32.StdCallLibrary
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.Properties
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit

data class DesktopCapability(val supported: Boolean, val message: String)
data class DesktopWallpaperSnapshot(val imagePath: String, val platformState: String? = null)

interface DesktopWallpaperAdapter {
    fun capability(): DesktopCapability
    fun captureCurrentWallpaper(): DesktopWallpaperSnapshot?
    fun applyWallpaper(image: File): Result<Unit>
    fun restoreWallpaper(snapshot: DesktopWallpaperSnapshot, backupImage: File): Result<Unit> = applyWallpaper(backupImage)
}

class DesktopWallpaperService(
    private val adapter: DesktopWallpaperAdapter = detectDesktopWallpaperAdapter(),
    private val profileFile: File = File(defaultDataDirectory(), "desktop-profile.properties"),
    private val backupDirectory: File = File(defaultDataDirectory(), "wallpaper-backups"),
    /** Called with the wallpaper that is about to be replaced, so it can be kept. Failures never block applying. */
    private val onBeforeReplace: (File) -> Unit = {},
) {
    fun capability(): DesktopCapability = adapter.capability()

    /** The wallpaper file the operating system currently reports, or null when it cannot be read as a single image. */
    fun currentWallpaperFile(): File? {
        if (!adapter.capability().supported) return null
        return adapter.captureCurrentWallpaper()?.imagePath?.let(::File)?.takeIf { it.isFile }
    }

    fun applyWallpaper(image: File): Result<String> {
        if (!image.isFile) return Result.failure(IllegalArgumentException("Wallpaper image is unavailable."))
        if (image.extension.lowercase() !in setOf("png", "jpg", "jpeg", "webp")) {
            return Result.failure(IllegalArgumentException("Desktop wallpaper application supports PNG, JPEG, and WebP files."))
        }
        val capability = adapter.capability()
        if (!capability.supported) return Result.failure(UnsupportedOperationException(capability.message))
        val previousSnapshot = adapter.captureCurrentWallpaper()
            ?: return Result.failure(
                IllegalStateException(
                    "Could not read the current wallpaper (solid color or unavailable file), so Lamina left it unchanged. " +
                        "Set any picture as your wallpaper in Windows Settings once, then try again.",
                ),
            )
        val previous = File(previousSnapshot.imagePath)
        if (!previous.isFile) return Result.failure(IllegalStateException("Current wallpaper backup source is unavailable; Lamina left it unchanged."))
        if (!backupDirectory.mkdirs() && !backupDirectory.isDirectory) {
            return Result.failure(IllegalStateException("Could not create wallpaper recovery storage."))
        }
        runCatching { onBeforeReplace(previous) }
        // Windows' own copy (TranscodedWallpaper) has no extension, so detect the real type from its header.
        val backupExtension = previous.extension.lowercase().ifBlank { sniffImageExtension(previous) ?: "img" }
        val backupFile = File(backupDirectory, "previous-wallpaper.$backupExtension")
        runCatching { Files.copy(previous.toPath(), backupFile.toPath(), StandardCopyOption.REPLACE_EXISTING) }
            .getOrElse { return Result.failure(IllegalStateException("Could not back up the current wallpaper: ${it.message}")) }
        val applyFailure = adapter.applyWallpaper(image).exceptionOrNull()
        if (applyFailure != null) {
            val rollbackFailure = runCatching { adapter.restoreWallpaper(previousSnapshot, backupFile).getOrThrow() }.exceptionOrNull()
            val recovery = if (rollbackFailure == null) {
                "The previous wallpaper was restored."
            } else {
                "Automatic restore failed; the saved backup remains at ${backupFile.absolutePath}."
            }
            return Result.failure(
                IllegalStateException("Wallpaper application failed: ${applyFailure.message}. $recovery", applyFailure),
            )
        }
        saveProfile("previousWallpaperBackup", backupFile.absolutePath)
        saveProfile("previousWallpaperState", previousSnapshot.platformState.orEmpty())
        saveProfile("activeWallpaper", image.absolutePath)
        return Result.success("Wallpaper applied. Lamina saved the previous wallpaper for restoration.")
    }

    fun restorePreviousWallpaper(): Result<String> {
        val backupPath = loadProfile("previousWallpaperBackup")
            ?: return Result.failure(IllegalStateException("No saved wallpaper backup is available."))
        val backup = File(backupPath)
        if (!backup.isFile) return Result.failure(IllegalStateException("Saved wallpaper backup is missing."))
        val previousState = loadProfile("previousWallpaperState").orEmpty().ifBlank { null }
        adapter.restoreWallpaper(DesktopWallpaperSnapshot(backup.absolutePath, previousState), backup).getOrElse {
            return Result.failure(IllegalStateException("Wallpaper restore failed: ${it.message}"))
        }
        saveProfile("activeWallpaper", backup.absolutePath)
        return Result.success("Previous wallpaper restored.")
    }

    private fun saveProfile(key: String, value: String) {
        val properties = Properties()
        if (profileFile.isFile) profileFile.inputStream().use(properties::load)
        properties.setProperty(key, value)
        profileFile.parentFile?.mkdirs()
        profileFile.outputStream().use { properties.store(it, "Lamina Desktop local profile") }
    }

    private fun loadProfile(key: String): String? = runCatching {
        if (!profileFile.isFile) return null
        Properties().also { profileFile.inputStream().use(it::load) }.getProperty(key)
    }.getOrNull()
}

private class WindowsWallpaperAdapter : DesktopWallpaperAdapter {
    override fun capability() = DesktopCapability(true, "Windows desktop wallpaper is available through the Windows user API.")

    override fun captureCurrentWallpaper(): DesktopWallpaperSnapshot? = runCatching {
        val reported = runCatching {
            val buffer = Memory(32_768)
            check(User32.INSTANCE.SystemParametersInfoW(SPI_GETDESKWALLPAPER, buffer.size().toInt() / 2, buffer, 0))
            buffer.getWideString(0).trim().takeIf(String::isNotEmpty)
        }.getOrNull()
        // The reported path can be empty or stale (slideshow, Spotlight, theme, moved file). Windows also keeps
        // the image it is drawing in its Themes folder, so fall back to that before giving up.
        windowsWallpaperCandidates(reported, System.getenv("APPDATA"))
            .firstOrNull { it.isFile && it.length() > 0 }
            ?.let { DesktopWallpaperSnapshot(it.absolutePath) }
    }.getOrNull()

    override fun applyWallpaper(image: File): Result<Unit> = runCatching {
        val pathMemory = Memory((image.absolutePath.length + 1) * 2L)
        pathMemory.setWideString(0, image.absolutePath)
        check(User32.INSTANCE.SystemParametersInfoW(
            SPI_SETDESKWALLPAPER,
            0,
            pathMemory,
            SPIF_UPDATEINIFILE or SPIF_SENDWININICHANGE,
        )) { "Windows rejected the wallpaper request (error ${Native.getLastError()})." }
    }

    private interface User32 : StdCallLibrary {
        fun SystemParametersInfoW(action: Int, parameter: Int, value: Pointer?, flags: Int): Boolean

        companion object {
            val INSTANCE: User32 = Native.load("user32", User32::class.java)
        }
    }

    private companion object {
        const val SPI_SETDESKWALLPAPER = 0x0014
        const val SPI_GETDESKWALLPAPER = 0x0073
        const val SPIF_UPDATEINIFILE = 0x01
        const val SPIF_SENDWININICHANGE = 0x02
    }
}

private class GnomeWallpaperAdapter : DesktopWallpaperAdapter {
    override fun capability(): DesktopCapability = if (commandExists("gsettings")) {
        DesktopCapability(true, "GNOME wallpaper settings are available.")
    } else DesktopCapability(false, "GNOME gsettings is unavailable.")

    override fun captureCurrentWallpaper(): DesktopWallpaperSnapshot? {
        val output = runCommand("gsettings", "get", "org.gnome.desktop.background", "picture-uri") ?: return null
        val uri = output.trim().removeSurrounding("'").removeSurrounding("\"")
        val imagePath = runCatching { File(java.net.URI(uri)).absolutePath }.getOrNull() ?: return null
        val darkUri = runCommand("gsettings", "get", "org.gnome.desktop.background", "picture-uri-dark")
            ?.trim()?.removeSurrounding("'")?.removeSurrounding("\"")
        val state = java.util.Base64.getEncoder().encodeToString("$uri\u0000${darkUri.orEmpty()}".toByteArray())
        return DesktopWallpaperSnapshot(imagePath, state)
    }

    override fun applyWallpaper(image: File): Result<Unit> = runCatching {
        val uri = image.toURI().toASCIIString()
        require(runCommand("gsettings", "set", "org.gnome.desktop.background", "picture-uri", uri) != null) {
            "GNOME rejected the wallpaper setting."
        }
        // Not all GNOME versions expose a separate dark wallpaper key.
        val darkKeyWritable = runCommand("gsettings", "writable", "org.gnome.desktop.background", "picture-uri-dark")
            ?.trim() == "true"
        if (darkKeyWritable) {
            require(runCommand("gsettings", "set", "org.gnome.desktop.background", "picture-uri-dark", uri) != null) {
                "GNOME rejected the dark wallpaper setting."
            }
        }
    }

    override fun restoreWallpaper(snapshot: DesktopWallpaperSnapshot, backupImage: File): Result<Unit> = runCatching {
        val encoded = snapshot.platformState
        if (encoded == null) {
            applyWallpaper(backupImage).getOrThrow()
        } else {
            val state = String(java.util.Base64.getDecoder().decode(encoded)).split('\u0000', limit = 2)
            require(state.isNotEmpty() && state[0].startsWith("file:")) { "Saved GNOME wallpaper state is invalid." }
            check(runCommand("gsettings", "set", "org.gnome.desktop.background", "picture-uri", state[0]) != null) {
                "GNOME rejected the previous wallpaper restore."
            }
            if (state.size > 1 && state[1].isNotBlank()) {
                runCommand("gsettings", "set", "org.gnome.desktop.background", "picture-uri-dark", state[1])
            }
        }
    }
}

internal fun interface DesktopCommandRunner {
    fun run(command: List<String>): String?
}

internal class KdeWallpaperAdapter(
    private val commandRunner: DesktopCommandRunner = SystemDesktopCommandRunner,
) : DesktopWallpaperAdapter {
    private val qdbus = listOf("qdbus6", "qdbus").firstOrNull { commandRunner.run(listOf(it, "--version")) != null }

    override fun capability(): DesktopCapability = if (qdbus != null) {
        DesktopCapability(
            true,
            "KDE Plasma wallpaper apply/restore is available for a single static-image desktop on the current activity. Multi-screen, other activities, slideshows, and other wallpaper plugins are not changed.",
        )
    } else {
        DesktopCapability(false, "KDE Plasma's qdbus command is unavailable.")
    }

    override fun captureCurrentWallpaper(): DesktopWallpaperSnapshot? {
        val output = evaluate(CAPTURE_SCRIPT) ?: return null
        val result = parseResult(output) ?: return null
        if (result["ok"]?.jsonPrimitive?.content != "true" ||
            result["plugin"]?.jsonPrimitive?.content != IMAGE_PLUGIN ||
            result["desktopCount"]?.jsonPrimitive?.content != "1"
        ) return null
        val imageUri = result["image"]?.jsonPrimitive?.content ?: return null
        val imagePath = runCatching {
            val uri = java.net.URI(imageUri)
            require(uri.scheme == "file")
            File(uri).absolutePath
        }.getOrNull() ?: return null
        return DesktopWallpaperSnapshot(imagePath, "kde-image-v1")
    }

    override fun applyWallpaper(image: File): Result<Unit> = applyImageUri(image.toURI().toASCIIString())

    override fun restoreWallpaper(snapshot: DesktopWallpaperSnapshot, backupImage: File): Result<Unit> {
        if (snapshot.platformState != "kde-image-v1") {
            return Result.failure(IllegalStateException("Saved KDE wallpaper state is unsupported; no change was made."))
        }
        return applyImageUri(backupImage.toURI().toASCIIString())
    }

    private fun applyImageUri(uri: String): Result<Unit> = runCatching {
        val safeUri = JsonPrimitive(uri).toString()
        val script = """
            var ds = desktopsForActivity(currentActivity());
            if (!ds || ds.length !== 1) {
                print(JSON.stringify({ok:false, desktopCount:ds ? ds.length : 0}));
            } else {
                var d = ds[0];
                d.wallpaperPlugin = "$IMAGE_PLUGIN";
                d.currentConfigGroup = ["Wallpaper", "$IMAGE_PLUGIN", "General"];
                d.writeConfig("Image", $safeUri);
                d.reloadConfig();
                print(JSON.stringify({ok:d.readConfig("Image", "") === $safeUri, desktopCount:ds.length}));
            }
        """.trimIndent()
        val result = parseResult(evaluate(script) ?: error("KDE Plasma did not return an apply result."))
            ?: error("KDE Plasma returned an invalid wallpaper result.")
        require(result["ok"]?.jsonPrimitive?.content == "true" &&
            result["desktopCount"]?.jsonPrimitive?.content == "1"
        ) { "KDE Plasma rejected the wallpaper change or the current activity is not a single desktop." }
    }

    private fun evaluate(script: String): String? {
        val binary = qdbus ?: return null
        return commandRunner.run(
            listOf(
                binary,
                "org.kde.plasmashell",
                "/PlasmaShell",
                "org.kde.PlasmaShell.evaluateScript",
                script,
            ),
        )
    }

    private fun parseResult(output: String): JsonObject? {
        val candidates = output.lineSequence().map(String::trim).filter(String::isNotEmpty).toList().asReversed()
        return candidates.firstNotNullOfOrNull { line ->
            runCatching { Json.parseToJsonElement(line).jsonObject }.getOrNull()
        }
    }

    private companion object {
        const val IMAGE_PLUGIN = "org.kde.image"
        const val CAPTURE_SCRIPT = """
            var ds = desktopsForActivity(currentActivity());
            if (!ds || ds.length !== 1) {
                print(JSON.stringify({ok:false, desktopCount:ds ? ds.length : 0}));
            } else {
                var d = ds[0];
                var plugin = d.wallpaperPlugin;
                d.currentConfigGroup = ["Wallpaper", plugin, "General"];
                print(JSON.stringify({
                    ok:plugin === "org.kde.image",
                    desktopCount:ds.length,
                    plugin:plugin,
                    image:d.readConfig("Image", "")
                }));
            }
        """
    }
}

private class UnsupportedWallpaperAdapter(private val reason: String) : DesktopWallpaperAdapter {
    override fun capability() = DesktopCapability(false, reason)
    override fun captureCurrentWallpaper(): DesktopWallpaperSnapshot? = null
    override fun applyWallpaper(image: File): Result<Unit> = Result.failure(UnsupportedOperationException(reason))
}

private fun detectDesktopWallpaperAdapter(): DesktopWallpaperAdapter = when {
    System.getProperty("os.name").startsWith("Windows", ignoreCase = true) -> WindowsWallpaperAdapter()
    System.getProperty("os.name").startsWith("Linux", ignoreCase = true) &&
        System.getenv("XDG_CURRENT_DESKTOP").orEmpty().contains("GNOME", ignoreCase = true) -> GnomeWallpaperAdapter()
    System.getProperty("os.name").startsWith("Linux", ignoreCase = true) &&
        System.getenv("XDG_CURRENT_DESKTOP").orEmpty().contains("KDE", ignoreCase = true) -> KdeWallpaperAdapter()
    else -> UnsupportedWallpaperAdapter("Wallpaper application is unsupported on this operating system or desktop environment.")
}

internal object SystemDesktopCommandRunner : DesktopCommandRunner {
    override fun run(command: List<String>): String? = runCatching {
    val process = ProcessBuilder(command).redirectErrorStream(true).start()
    val outputFuture = CompletableFuture.supplyAsync {
        process.inputStream.use { input ->
            val captured = ByteArrayOutputStream()
            val buffer = ByteArray(2048)
            var total = 0
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                if (total < MAX_COMMAND_OUTPUT_BYTES) {
                    val kept = minOf(count, MAX_COMMAND_OUTPUT_BYTES - total)
                    captured.write(buffer, 0, kept)
                    total += kept
                }
            }
            captured.toString(Charsets.UTF_8.name())
        }
    }
    if (!process.waitFor(COMMAND_TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
        process.destroyForcibly()
        process.inputStream.close()
        outputFuture.cancel(true)
        return@runCatching null
    }
    val output = outputFuture.get(1, TimeUnit.SECONDS).trim()
    if (process.exitValue() == 0) output else null
    }.getOrNull()
}

/**
 * Places where Windows may hold the wallpaper it is showing, best first: the path it reports, the image it
 * is actually drawing (TranscodedWallpaper), then recent cached copies. Entries may not exist; callers check.
 */
internal fun windowsWallpaperCandidates(reportedPath: String?, appData: String?): List<File> = buildList {
    reportedPath?.takeIf { it.isNotBlank() }?.let { add(File(it)) }
    if (!appData.isNullOrBlank()) {
        val themes = File(appData, "Microsoft/Windows/Themes")
        add(File(themes, "TranscodedWallpaper"))
        File(themes, "CachedFiles")
            .listFiles(java.io.FileFilter { it.isFile })
            ?.sortedByDescending { it.lastModified() }
            ?.let(::addAll)
    }
}

/** Detects an image type from its first bytes, for files that have no extension. */
internal fun sniffImageExtension(file: File): String? = runCatching {
    val head = ByteArray(12)
    val read = file.inputStream().use { it.read(head) }
    when {
        read >= 3 && head[0] == 0xFF.toByte() && head[1] == 0xD8.toByte() && head[2] == 0xFF.toByte() -> "jpg"
        read >= 4 && head[0] == 0x89.toByte() && head[1] == 'P'.code.toByte() &&
            head[2] == 'N'.code.toByte() && head[3] == 'G'.code.toByte() -> "png"
        read >= 12 && String(head, 0, 4, Charsets.US_ASCII) == "RIFF" &&
            String(head, 8, 4, Charsets.US_ASCII) == "WEBP" -> "webp"
        read >= 2 && head[0] == 'B'.code.toByte() && head[1] == 'M'.code.toByte() -> "bmp"
        else -> null
    }
}.getOrNull()

private fun runCommand(vararg command: String): String? = SystemDesktopCommandRunner.run(command.toList())

private fun commandExists(command: String): Boolean = runCommand(command, "--version") != null

private const val COMMAND_TIMEOUT_SECONDS = 5L
private const val MAX_COMMAND_OUTPUT_BYTES = 16 * 1024

internal fun defaultDataDirectory(): File {
    val home = File(System.getProperty("user.home"))
    val os = System.getProperty("os.name").lowercase()
    val directory = when {
        os.contains("win") -> File(System.getenv("APPDATA") ?: File(home, "AppData/Roaming").path, "Lamina")
        os.contains("mac") -> File(home, "Library/Application Support/Lamina")
        else -> File(System.getenv("XDG_CONFIG_HOME") ?: File(home, ".config").path, "lamina")
    }
    require(directory.canonicalFile.toPath().startsWith(home.canonicalFile.toPath()) || os.contains("win")) {
        "Lamina data directory must be within the current user's profile."
    }
    return directory
}
