package org.lamina.desktop

import java.io.File
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.Properties

/** Applies verified icon assets to user-owned Linux application shortcuts and keeps an exact restore copy. */
class DesktopShortcutIconService internal constructor(
    private val userHome: File = File(System.getProperty("user.home")),
    private val dataDirectory: File = defaultDataDirectory(),
    private val isLinuxHost: Boolean = System.getProperty("os.name").startsWith("Linux", ignoreCase = true),
) {
    fun capability(): DesktopCapability = if (isLinuxHost) {
        DesktopCapability(true, "User-owned Linux .desktop shortcuts can use verified Lamina icon assets.")
    } else {
        DesktopCapability(false, "Shortcut icon replacement is currently supported only for Linux user application shortcuts.")
    }

    fun applyIcon(
        shortcut: File,
        themeId: String,
        icon: DesktopShortcutIconAsset,
        library: ThemePackageLibrary,
    ): Result<String> = runCatching {
        check(capability().supported) { capability().message }
        require(library.verifyAssetIntegrity(themeId, icon.file)) { "The selected theme icon failed SHA-256 verification." }
        require(icon.file.extension.lowercase() in SAFE_ICON_EXTENSIONS) { "The selected icon format is unsupported for Linux shortcuts." }
        require(icon.file.length() in 1..MAX_ICON_ASSET_BYTES) { "The selected icon exceeds the 16 MiB limit." }
        val target = resolveUserShortcut(shortcut)
        val state = stateDirectories()
        val key = sha256(target.toString().toByteArray(Charsets.UTF_8))
        val mappingFile = state.mappings.resolve("$key.properties")
        if (Files.isSymbolicLink(mappingFile)) throw IllegalStateException("Refused a symbolic-link icon mapping record.")
        val currentBytes = Files.readAllBytes(target)
        require(currentBytes.size <= MAX_DESKTOP_FILE_BYTES) { "Desktop shortcut file is larger than the supported limit." }
        val currentText = decodeUtf8(currentBytes)
        validateDesktopEntry(currentText)

        val oldProperties = readMapping(mappingFile)
        val backupPath: java.nio.file.Path
        val backupHash: String
        if (oldProperties != null) {
            require(oldProperties.getProperty("targetPath") == target.toString()) { "Icon mapping target identity changed." }
            val previouslyAppliedHash = oldProperties.getProperty("appliedSha256")
            require(previouslyAppliedHash == sha256(currentBytes)) {
                "The desktop shortcut changed after Lamina edited it; restore was blocked to preserve the user's changes."
            }
            backupPath = resolveOwnedFile(state.backups, oldProperties.getProperty("backupFile"))
            backupHash = oldProperties.getProperty("backupSha256")
            require(Files.isRegularFile(backupPath) && sha256(Files.readAllBytes(backupPath)) == backupHash) {
                "The original shortcut backup is missing or failed its integrity check."
            }
        } else {
            backupPath = state.backups.resolve("$key.desktop")
            if (Files.isSymbolicLink(backupPath)) throw IllegalStateException("Refused a symbolic-link shortcut backup.")
            atomicWrite(backupPath, currentBytes, target)
            backupHash = sha256(currentBytes)
        }

        val iconHash = sha256(icon.file.readBytes())
        val installedIcon = state.icons.resolve("$key-$iconHash.${icon.file.extension.lowercase()}")
        if (Files.isSymbolicLink(installedIcon)) throw IllegalStateException("Refused a symbolic-link copied icon asset.")
        if (!Files.exists(installedIcon, LinkOption.NOFOLLOW_LINKS)) atomicWrite(installedIcon, icon.file.readBytes())
        val newText = setDesktopEntryIcon(currentText, desktopValue(installedIcon.toString()))
        val newBytes = newText.toByteArray(Charsets.UTF_8)
        val newHash = sha256(newBytes)
        require(Files.size(target) <= MAX_DESKTOP_FILE_BYTES && sha256(Files.readAllBytes(target)) == sha256(currentBytes)) {
            "The desktop shortcut changed during the operation; no update was applied."
        }
        try {
            atomicWrite(target, newBytes, target)
            writeMapping(mappingFile, Properties().apply {
                setProperty("targetPath", target.toString())
                setProperty("backupFile", backupPath.fileName.toString())
                setProperty("backupSha256", backupHash)
                setProperty("appliedSha256", newHash)
                setProperty("iconFile", installedIcon.fileName.toString())
            })
        } catch (failure: Throwable) {
            atomicWrite(target, currentBytes, target)
            if (oldProperties == null) Files.deleteIfExists(backupPath)
            Files.deleteIfExists(installedIcon)
            throw failure
        }
        oldProperties?.getProperty("iconFile")?.takeIf { it != installedIcon.fileName.toString() }?.let {
            runCatching { Files.deleteIfExists(resolveOwnedFile(state.icons, it)) }
        }
        "Applied ${icon.label} to ${target.fileName}. The original shortcut is backed up for restoration."
    }

    fun restoreIcon(shortcut: File): Result<String> = runCatching {
        check(capability().supported) { capability().message }
        val target = resolveUserShortcut(shortcut)
        val state = stateDirectories()
        val key = sha256(target.toString().toByteArray(Charsets.UTF_8))
        val mappingFile = state.mappings.resolve("$key.properties")
        val properties = readMapping(mappingFile) ?: throw IllegalStateException("No Lamina icon override is recorded for this shortcut.")
        require(properties.getProperty("targetPath") == target.toString()) { "Icon mapping target identity changed." }
        require(Files.size(target) <= MAX_DESKTOP_FILE_BYTES) { "Desktop shortcut file is larger than the supported limit." }
        val currentBytes = Files.readAllBytes(target)
        require(sha256(currentBytes) == properties.getProperty("appliedSha256")) {
            "The shortcut changed after Lamina edited it; restore was blocked to preserve the user's changes."
        }
        val backup = resolveOwnedFile(state.backups, properties.getProperty("backupFile"))
        require(Files.size(backup) <= MAX_DESKTOP_FILE_BYTES) { "Original shortcut backup is larger than the supported limit." }
        val originalBytes = Files.readAllBytes(backup)
        require(sha256(originalBytes) == properties.getProperty("backupSha256")) { "Original shortcut backup failed its integrity check." }
        atomicWrite(target, originalBytes, target)
        Files.deleteIfExists(mappingFile)
        properties.getProperty("iconFile")?.let { Files.deleteIfExists(resolveOwnedFile(state.icons, it)) }
        Files.deleteIfExists(backup)
        "Restored ${target.fileName} to its original shortcut contents."
    }

    fun hasOverride(shortcut: File): Boolean = runCatching {
        val target = resolveUserShortcut(shortcut)
        val key = sha256(target.toString().toByteArray(Charsets.UTF_8))
        readMapping(stateDirectories().mappings.resolve("$key.properties")) != null
    }.getOrDefault(false)

    private fun resolveUserShortcut(shortcut: File): java.nio.file.Path {
        val home = userHome.canonicalFile.toPath()
        val pathParts = listOf(home.resolve(".local"), home.resolve(".local/share"), home.resolve(".local/share/applications"))
        pathParts.forEach { directory ->
            require(!Files.isSymbolicLink(directory) && Files.isDirectory(directory)) {
                "Linux user application shortcuts directory is unavailable or linked."
            }
            require(directory.toRealPath().startsWith(home)) { "Linux application shortcut directory escaped the user's home." }
        }
        val target = shortcut.toPath().toAbsolutePath().normalize()
        require(!Files.isSymbolicLink(target) && Files.isRegularFile(target, LinkOption.NOFOLLOW_LINKS)) {
            "Choose a regular, non-symbolic-link .desktop shortcut file."
        }
        val canonical = target.toRealPath()
        val applicationDirectory = pathParts.last().toRealPath()
        require(canonical.parent == applicationDirectory && canonical.fileName.toString().endsWith(".desktop", ignoreCase = true)) {
            "Only shortcuts in the current user's applications directory can be changed."
        }
        return canonical
    }

    private fun stateDirectories(): StateDirectories {
        val home = userHome.canonicalFile.toPath()
        val dataRoot = dataDirectory.canonicalFile.toPath()
        require(dataRoot.startsWith(home)) { "Shortcut recovery storage must remain inside the current user's home directory." }
        val root = dataRoot.resolve("shortcut-icon-state")
        val mappings = root.resolve("mappings")
        val backups = root.resolve("backups")
        val icons = root.resolve("icons")
        listOf(root, mappings, backups, icons).forEach { path ->
            require(!Files.isSymbolicLink(path)) { "Refused a symbolic-link icon recovery directory." }
            Files.createDirectories(path)
            require(path.toRealPath().startsWith(root.toAbsolutePath().normalize())) {
                "Shortcut icon recovery storage escaped its configured directory."
            }
        }
        return StateDirectories(mappings.toRealPath(), backups.toRealPath(), icons.toRealPath())
    }

    private fun readMapping(file: java.nio.file.Path): Properties? {
        if (!Files.exists(file, LinkOption.NOFOLLOW_LINKS)) return null
        require(!Files.isSymbolicLink(file) && Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) {
            "Shortcut icon mapping is not a regular file."
        }
        require(Files.size(file) <= MAX_MAPPING_BYTES) { "Shortcut icon mapping is too large." }
        return Properties().also { properties -> Files.newInputStream(file).use(properties::load) }
    }

    private fun writeMapping(file: java.nio.file.Path, properties: Properties) {
        val temporary = Files.createTempFile(file.parent, ".lamina-icon-map-", ".tmp")
        try {
            Files.newOutputStream(temporary).use { properties.store(it, "Lamina Desktop shortcut icon recovery record") }
            try {
                Files.move(temporary, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            } catch (_: java.nio.file.AtomicMoveNotSupportedException) {
                Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING)
            }
        } finally { Files.deleteIfExists(temporary) }
    }

    private fun resolveOwnedFile(directory: java.nio.file.Path, fileName: String?): java.nio.file.Path {
        require(!fileName.isNullOrBlank() && File(fileName).name == fileName) { "Invalid shortcut recovery filename." }
        val path = directory.resolve(fileName).normalize()
        require(path.parent == directory && !Files.isSymbolicLink(path)) { "Shortcut recovery file escaped its storage directory." }
        return path
    }

    private fun validateDesktopEntry(text: String) {
        require(text.length <= MAX_DESKTOP_FILE_BYTES && '\u0000' !in text) { "Desktop shortcut content is invalid or too large." }
        var inDesktopEntry = false
        var foundDesktopEntry = false
        val fields = mutableMapOf<String, String>()
        var desktopEntryCount = 0
        text.lineSequence().forEach { rawLine ->
            val line = rawLine.removeSuffix("\r")
            if (line.startsWith("[")) {
                inDesktopEntry = line == "[Desktop Entry]"
                if (inDesktopEntry) desktopEntryCount += 1
                foundDesktopEntry = foundDesktopEntry || inDesktopEntry
            } else if (inDesktopEntry && '=' in line && !line.trimStart().startsWith("#")) {
                val key = line.substringBefore('=')
                fields.putIfAbsent(key, line.substringAfter('='))
            }
        }
        require(desktopEntryCount == 1 && foundDesktopEntry && fields["Type"] == "Application" && !fields["Name"].isNullOrBlank() && !fields["Exec"].isNullOrBlank()) {
            "Choose a valid Type=Application shortcut with Name and Exec fields."
        }
        require(!fields["Hidden"].equals("true", ignoreCase = true) && !fields["NoDisplay"].equals("true", ignoreCase = true)) {
            "Hidden or non-display application entries cannot be edited."
        }
    }

    private fun setDesktopEntryIcon(text: String, iconValue: String): String {
        val separator = if ("\r\n" in text) "\r\n" else "\n"
        val hadTrailingNewline = text.endsWith('\n')
        val lines = text.split(Regex("\r?\n")).toMutableList()
        var inDesktopEntry = false
        var iconWritten = false
        val output = mutableListOf<String>()
        lines.forEach { line ->
            if (line.startsWith("[")) inDesktopEntry = line == "[Desktop Entry]"
            if (inDesktopEntry && line.substringBefore('=').trim() == "Icon" && '=' in line) {
                if (!iconWritten) output += "Icon=$iconValue"
                iconWritten = true
            } else {
                output += line
                if (inDesktopEntry && line == "[Desktop Entry]" && !iconWritten) {
                    // Insert the replacement immediately after the group header; remove an older Icon below.
                    output += "Icon=$iconValue"
                    iconWritten = true
                }
            }
        }
        require(iconWritten) { "Desktop shortcut has no editable Desktop Entry group." }
        val result = output.joinToString(separator)
        return if (hadTrailingNewline) result.trimEnd('\r', '\n') + separator else result
    }

    private fun desktopValue(path: String): String {
        require(path.isNotBlank() && path.none { it.code < 0x20 || it.code == 0x7f })
        return path.replace("\\", "\\\\").replace(" ", "\\s")
    }

    private fun decodeUtf8(bytes: ByteArray): String = Charsets.UTF_8.newDecoder()
        .onMalformedInput(CodingErrorAction.REPORT)
        .onUnmappableCharacter(CodingErrorAction.REPORT)
        .decode(ByteBuffer.wrap(bytes)).toString()

    private fun atomicWrite(target: java.nio.file.Path, bytes: ByteArray, preservePermissionsFrom: java.nio.file.Path? = null) {
        val temporary = Files.createTempFile(target.parent, ".lamina-shortcut-", ".tmp")
        try {
            Files.write(temporary, bytes)
            if (preservePermissionsFrom != null) {
                runCatching { Files.getPosixFilePermissions(preservePermissionsFrom).also { Files.setPosixFilePermissions(temporary, it) } }
            }
            try {
                Files.move(temporary, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            } catch (_: java.nio.file.AtomicMoveNotSupportedException) {
                Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING)
            }
        } finally { Files.deleteIfExists(temporary) }
    }

    private fun sha256(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
    private data class StateDirectories(val mappings: java.nio.file.Path, val backups: java.nio.file.Path, val icons: java.nio.file.Path)

    private companion object {
        const val MAX_DESKTOP_FILE_BYTES = 128 * 1024
        const val MAX_MAPPING_BYTES = 16 * 1024
        const val MAX_ICON_ASSET_BYTES = 16L * 1024 * 1024
        val SAFE_ICON_EXTENSIONS = setOf("svg", "png", "jpg", "jpeg", "webp")
    }
}
