package org.lamina.desktop

import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Base64

/** Installs an opt-in user timer and service; no system-wide units or privileges are used. */
internal class LinuxSystemdWallpaperTaskAdapter(
    private val executablePath: String?,
    private val userHome: File,
    private val commandRunner: DesktopCommandRunner,
    private val isLinuxHost: Boolean,
) : DesktopBackgroundWallpaperTaskAdapter {
    override fun capability(): DesktopCapability {
        if (!isLinuxHost) return DesktopCapability(false, "systemd user timers are available only on Linux.")
        val executable = executablePath?.let(::File)?.takeIf { it.isFile && it.canExecute() }
            ?: return DesktopCapability(false, "OS-level wallpaper scheduling requires the installed Lamina Desktop launcher.")
        if (!executable.isAbsolute) return DesktopCapability(false, "The installed Lamina Desktop launcher path must be absolute.")
        return if (commandRunner.run(listOf("systemctl", "--user", "show-environment")) != null) {
            DesktopCapability(true, "A systemd user manager is available for persistent daily wallpaper schedules.")
        } else {
            DesktopCapability(false, "The systemd user manager is unavailable for this session.")
        }
    }

    override fun schedule(profileName: String, time: LocalTime): Result<String> = runCatching {
        check(capability().supported) { capability().message }
        require(profileName.isNotBlank()) { "A saved profile is required for scheduling." }
        val unit = unitName(profileName)
        val encodedName = Base64.getUrlEncoder().withoutPadding().encodeToString(profileName.toByteArray(Charsets.UTF_8))
        val service = """
            [Unit]
            Description=Lamina Desktop scheduled wallpaper profile

            [Service]
            Type=oneshot
            ExecStart=${quoteUnitArgument(executablePath!!)} --lamina-apply-profile $encodedName
            TimeoutStartSec=180
        """.trimIndent() + "\n"
        val timer = """
            [Unit]
            Description=Lamina Desktop daily wallpaper schedule

            [Timer]
            OnCalendar=*-*-* ${time.format(TIME_FORMAT)}:00
            Persistent=true
            Unit=$unit.service

            [Install]
            WantedBy=timers.target
        """.trimIndent() + "\n"
        val paths = writeUnits(unit, service, timer)
        try {
            check(commandRunner.run(listOf("systemctl", "--user", "daemon-reload")) != null) {
                "systemd could not reload the user unit files."
            }
            check(commandRunner.run(listOf("systemctl", "--user", "enable", "--now", "$unit.timer")) != null) {
                "systemd could not enable the wallpaper timer."
            }
        } catch (failure: Throwable) {
            paths.forEach { Files.deleteIfExists(it) }
            commandRunner.run(listOf("systemctl", "--user", "daemon-reload"))
            throw failure
        }
        "Scheduled $profileName daily at ${time.format(TIME_FORMAT)} using a persistent systemd user timer."
    }

    override fun clear(profileName: String): Result<String> = runCatching {
        check(capability().supported) { capability().message }
        val unit = unitName(profileName)
        val paths = unitFiles(unit)
        val anyFiles = paths.any(Files::exists)
        if (!anyFiles) return@runCatching "No systemd wallpaper timer was registered for this profile."
        check(commandRunner.run(listOf("systemctl", "--user", "disable", "--now", "$unit.timer")) != null) {
            "systemd could not stop and disable the wallpaper timer; unit files were preserved."
        }
        paths.forEach { path ->
            if (Files.isSymbolicLink(path)) throw IllegalStateException("Refused to remove a symbolic-link systemd unit file.")
            Files.deleteIfExists(path)
        }
        check(commandRunner.run(listOf("systemctl", "--user", "daemon-reload")) != null) {
            "systemd could not reload after removing the wallpaper timer."
        }
        "Cleared the systemd daily wallpaper timer for $profileName."
    }

    private fun writeUnits(unit: String, service: String, timer: String): List<java.nio.file.Path> {
        val unitDirectory = safeUserUnitDirectory()
        val files = unitFiles(unit)
        if (files.any { Files.isSymbolicLink(it) }) throw IllegalStateException("Refused to overwrite a symbolic-link systemd unit file.")
        val servicePath = unitDirectory.resolve("$unit.service")
        val timerPath = unitDirectory.resolve("$unit.timer")
        atomicWrite(servicePath, service)
        atomicWrite(timerPath, timer)
        return listOf(servicePath, timerPath)
    }

    private fun unitFiles(unit: String): List<java.nio.file.Path> {
        val directory = safeUserUnitDirectory()
        return listOf(directory.resolve("$unit.service"), directory.resolve("$unit.timer"))
    }

    private fun safeUserUnitDirectory(): java.nio.file.Path {
        val home = userHome.canonicalFile.toPath()
        require(home.isAbsolute && Files.isDirectory(home)) { "The current user's home directory is unavailable." }
        val config = home.resolve(".config")
        val systemd = config.resolve("systemd")
        val user = systemd.resolve("user")
        listOf(config, systemd, user).forEach { path ->
            require(!Files.isSymbolicLink(path)) { "Refused a symbolic-link user systemd directory." }
            Files.createDirectories(path)
            val real = path.toRealPath()
            require(real.startsWith(home)) { "User systemd directory escaped the home directory." }
        }
        return user.toRealPath()
    }

    private fun atomicWrite(target: java.nio.file.Path, text: String) {
        val temporary = Files.createTempFile(target.parent, ".lamina-unit-", ".tmp")
        try {
            Files.writeString(temporary, text, Charsets.UTF_8)
            try {
                Files.move(temporary, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            } catch (_: java.nio.file.AtomicMoveNotSupportedException) {
                Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING)
            }
        } finally {
            Files.deleteIfExists(temporary)
        }
    }

    private fun unitName(profileName: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(profileName.toByteArray(Charsets.UTF_8))
        val suffix = digest.take(10).joinToString("") { "%02x".format(it) }
        return "lamina-wallpaper-$suffix"
    }

    private fun quoteUnitArgument(argument: String): String {
        require(argument.isNotBlank() && argument.none { it.code < 0x20 || it.code == 0x7f }) {
            "Launcher path contains unsupported control characters."
        }
        return escapeSystemdExecArgument(argument)
    }

    private companion object {
        val TIME_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
    }
}

internal fun detectLinuxSystemdWallpaperTaskAdapter(): DesktopBackgroundWallpaperTaskAdapter {
    val executable = runCatching { ProcessHandle.current().info().command().orElse(null) }.getOrNull()
    val home = File(System.getProperty("user.home"))
    return if (System.getProperty("os.name").startsWith("Linux", ignoreCase = true)) {
        LinuxSystemdWallpaperTaskAdapter(executable, home, SystemDesktopCommandRunner, isLinuxHost = true)
    } else UnsupportedDesktopBackgroundTaskAdapter()
}

internal fun escapeSystemdExecArgument(argument: String): String {
    require(argument.isNotBlank() && argument.none { it.code < 0x20 || it.code == 0x7f })
    return "\"${argument.replace("\\", "\\\\").replace("\"", "\\\"").replace("%", "%%").replace("$", "$$")}\""
}
