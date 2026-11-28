package org.lamina.desktop

import java.io.File
import java.util.Properties

internal interface DesktopColorSchemeAdapter {
    fun capability(): DesktopCapability
    fun currentScheme(): String?
    fun applyScheme(scheme: String): Result<Unit>
}

/** Applies GNOME's supported color-scheme preference, which only affects apps that honor it. */
class DesktopColorSchemeService internal constructor(
    private val adapter: DesktopColorSchemeAdapter = detectColorSchemeAdapter(),
    private val profileFile: File = File(defaultDataDirectory(), "desktop-profile.properties"),
) {
    fun capability(): DesktopCapability = adapter.capability()

    fun applyAppearance(appearance: String): Result<String?> {
        val target = when (appearance.trim().lowercase()) {
            "light" -> "prefer-light"
            "dark" -> "prefer-dark"
            else -> return Result.success(null)
        }
        if (!adapter.capability().supported) return Result.success(null)
        val previous = adapter.currentScheme()
            ?: return Result.failure(IllegalStateException("Could not read the current desktop color-scheme preference."))
        save(PREVIOUS_SCHEME_KEY, previous)
        adapter.applyScheme(target).getOrElse {
            return Result.failure(IllegalStateException("Desktop color-scheme change failed: ${it.message}"))
        }
        return Result.success("GNOME application color preference set to ${appearance.lowercase()}.")
    }

    fun restorePreviousAppearance(): Result<String?> {
        val previous = load(PREVIOUS_SCHEME_KEY) ?: return Result.success(null)
        if (!adapter.capability().supported) {
            return Result.failure(UnsupportedOperationException("The saved desktop color-scheme preference can only be restored on supported GNOME sessions."))
        }
        adapter.applyScheme(previous).getOrElse {
            return Result.failure(IllegalStateException("Desktop color-scheme restore failed: ${it.message}"))
        }
        return Result.success("Previous GNOME application color preference restored.")
    }

    private fun save(key: String, value: String) {
        val properties = Properties()
        if (profileFile.isFile) profileFile.inputStream().use(properties::load)
        properties.setProperty(key, value)
        profileFile.parentFile?.mkdirs()
        profileFile.outputStream().use { properties.store(it, "Lamina Desktop local profile") }
    }

    private fun load(key: String): String? = runCatching {
        if (!profileFile.isFile) return null
        Properties().also { profileFile.inputStream().use(it::load) }.getProperty(key)
    }.getOrNull()

    private companion object { const val PREVIOUS_SCHEME_KEY = "previousGnomeColorScheme" }
}

internal class GnomeColorSchemeAdapter(
    private val runner: DesktopCommandRunner,
) : DesktopColorSchemeAdapter {
    override fun capability(): DesktopCapability {
        val writable = runner.run(listOf("gsettings", "writable", SCHEMA, KEY))?.trim() == "true"
        return if (writable) {
            DesktopCapability(true, "GNOME application color preference is available for supporting applications.")
        } else {
            DesktopCapability(false, "This GNOME session does not expose a writable color-scheme preference.")
        }
    }

    override fun currentScheme(): String? = runner.run(listOf("gsettings", "get", SCHEMA, KEY))
        ?.trim()?.removeSurrounding("'")?.removeSurrounding("\"")
        ?.takeIf { it in ALLOWED_SCHEMES }

    override fun applyScheme(scheme: String): Result<Unit> = runCatching {
        require(scheme in ALLOWED_SCHEMES) { "Unsupported GNOME color-scheme value." }
        check(runner.run(listOf("gsettings", "set", SCHEMA, KEY, scheme)) != null) {
            "GNOME rejected the color-scheme preference."
        }
        check(currentScheme() == scheme) { "GNOME did not confirm the requested color-scheme preference." }
    }

    private companion object {
        const val SCHEMA = "org.gnome.desktop.interface"
        const val KEY = "color-scheme"
        val ALLOWED_SCHEMES = setOf("default", "prefer-light", "prefer-dark")
    }
}

private class UnsupportedColorSchemeAdapter : DesktopColorSchemeAdapter {
    override fun capability() = DesktopCapability(false, "Desktop color-scheme integration is not implemented for this OS/desktop environment.")
    override fun currentScheme(): String? = null
    override fun applyScheme(scheme: String): Result<Unit> = Result.failure(UnsupportedOperationException(capability().message))
}

private fun detectColorSchemeAdapter(): DesktopColorSchemeAdapter = if (
    System.getProperty("os.name").startsWith("Linux", ignoreCase = true) &&
    System.getenv("XDG_CURRENT_DESKTOP").orEmpty().contains("GNOME", ignoreCase = true)
) {
    GnomeColorSchemeAdapter(SystemDesktopCommandRunner)
} else {
    UnsupportedColorSchemeAdapter()
}
