package org.lamina.desktop

import java.io.File
import java.security.MessageDigest
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Base64

interface DesktopBackgroundWallpaperTaskAdapter {
    fun capability(): DesktopCapability
    fun schedule(profileName: String, time: LocalTime): Result<String>
    fun clear(profileName: String): Result<String>
}

/** Registers a per-user interactive daily task for a packaged Windows installation. */
class DesktopBackgroundWallpaperTaskService internal constructor(
    private val adapter: DesktopBackgroundWallpaperTaskAdapter = detectDesktopBackgroundWallpaperTaskAdapter(),
) {
    fun capability(): DesktopCapability = adapter.capability()
    fun schedule(profileName: String, time: LocalTime): Result<String> = adapter.schedule(profileName, time)
    fun clear(profileName: String): Result<String> = adapter.clear(profileName)
}

internal class WindowsDailyWallpaperTaskAdapter(
    private val executablePath: String?,
    private val commandRunner: DesktopCommandRunner,
    private val isWindowsHost: Boolean,
) : DesktopBackgroundWallpaperTaskAdapter {
    override fun capability(): DesktopCapability {
        if (!isWindowsHost) return DesktopCapability(false, "Windows Task Scheduler is unavailable on this operating system.")
        val executable = executablePath?.let(::File)
        if (executable == null || !executable.isFile || !executable.name.equals("Lamina Desktop.exe", ignoreCase = true)) {
            return DesktopCapability(false, "OS-level wallpaper schedules require the installed Lamina Desktop Windows application.")
        }
        return if (commandRunner.run(listOf("schtasks.exe", "/Query", "/FO", "LIST", "/NH")) != null) {
            DesktopCapability(true, "Windows Task Scheduler can run daily wallpaper profiles in the signed-in user session.")
        } else {
            DesktopCapability(false, "Windows Task Scheduler is unavailable or denied for this user.")
        }
    }

    override fun schedule(profileName: String, time: LocalTime): Result<String> = runCatching {
        check(capability().supported) { capability().message }
        require(profileName.isNotBlank()) { "A saved profile is required for scheduling." }
        val executable = executablePath!!
        val taskName = taskName(profileName)
        val encodedName = Base64.getUrlEncoder().withoutPadding().encodeToString(profileName.toByteArray(Charsets.UTF_8))
        val action = "\"$executable\" --lamina-apply-profile $encodedName"
        check(commandRunner.run(listOf(
            "schtasks.exe", "/Create", "/F", "/SC", "DAILY", "/ST", time.format(TIME_FORMAT),
            "/TN", taskName, "/TR", action, "/IT",
        )) != null) { "Windows Task Scheduler rejected the daily wallpaper task." }
        "Scheduled $profileName daily at ${time.format(TIME_FORMAT)} while this Windows user is signed in."
    }

    override fun clear(profileName: String): Result<String> = runCatching {
        check(capability().supported) { capability().message }
        val taskName = taskName(profileName)
        val existing = commandRunner.run(listOf("schtasks.exe", "/Query", "/TN", taskName, "/FO", "LIST", "/NH"))
            ?: return@runCatching "No Windows wallpaper task was registered for $profileName."
        check(existing.isNotBlank()) { "Windows Task Scheduler returned an empty task record." }
        check(commandRunner.run(listOf("schtasks.exe", "/Delete", "/F", "/TN", taskName)) != null) {
            "Windows Task Scheduler could not remove the wallpaper task."
        }
        "Cleared the Windows daily wallpaper task for $profileName."
    }

    private fun taskName(profileName: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(profileName.toByteArray(Charsets.UTF_8))
        val suffix = digest.take(10).joinToString("") { "%02x".format(it) }
        return "LaminaWallpaper-$suffix"
    }

    private companion object {
        val TIME_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
    }
}

internal class UnsupportedDesktopBackgroundTaskAdapter : DesktopBackgroundWallpaperTaskAdapter {
    override fun capability() = DesktopCapability(false, "OS-level wallpaper scheduling is not implemented for this desktop environment.")
    override fun schedule(profileName: String, time: LocalTime) = Result.failure<String>(UnsupportedOperationException(capability().message))
    override fun clear(profileName: String) = Result.failure<String>(UnsupportedOperationException(capability().message))
}

private fun detectWindowsWallpaperTaskAdapter(): DesktopBackgroundWallpaperTaskAdapter {
    val executable = runCatching { ProcessHandle.current().info().command().orElse(null) }.getOrNull()
    return if (System.getProperty("os.name").startsWith("Windows", ignoreCase = true)) {
        WindowsDailyWallpaperTaskAdapter(executable, SystemDesktopCommandRunner, isWindowsHost = true)
    } else UnsupportedDesktopBackgroundTaskAdapter()
}

internal fun detectDesktopBackgroundWallpaperTaskAdapter(): DesktopBackgroundWallpaperTaskAdapter = when {
    System.getProperty("os.name").startsWith("Linux", ignoreCase = true) -> detectLinuxSystemdWallpaperTaskAdapter()
    System.getProperty("os.name").startsWith("Windows", ignoreCase = true) -> detectWindowsWallpaperTaskAdapter()
    else -> UnsupportedDesktopBackgroundTaskAdapter()
}
