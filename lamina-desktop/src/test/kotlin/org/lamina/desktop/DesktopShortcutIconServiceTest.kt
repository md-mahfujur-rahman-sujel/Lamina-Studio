package org.lamina.desktop

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class DesktopShortcutIconServiceTest {
    @get:Rule val temp = TemporaryFolder()

    @Test
    fun `applies a verified package icon to a user shortcut and restores exact original bytes`() {
        val home = temp.newFolder("home")
        val data = File(home, ".config/lamina")
        val applications = File(home, ".local/share/applications").apply { mkdirs() }
        val shortcut = File(applications, "demo.desktop").apply { writeText(DESKTOP_ENTRY) }
        val library = importTheme(home)
        val theme = library.listInstalled().single()
        val icon = library.shortcutIconAssets(theme.id).first()
        val service = DesktopShortcutIconService(home, data, isLinuxHost = true)

        assertTrue(service.applyIcon(shortcut, theme.id, icon, library).isSuccess)
        assertTrue(service.hasOverride(shortcut))
        val applied = shortcut.readText()
        assertTrue(applied.contains("Icon="))
        assertTrue(applied.contains("shortcut-icon-state"))
        assertFalse(applied == DESKTOP_ENTRY)

        assertTrue(service.restoreIcon(shortcut).isSuccess)
        assertFalse(service.hasOverride(shortcut))
        assertTrue(shortcut.readText() == DESKTOP_ENTRY)
    }

    @Test
    fun `refuses restoration after the user changes the shortcut and refuses files outside applications`() {
        val home = temp.newFolder("home-tamper")
        val data = File(home, ".config/lamina")
        val applications = File(home, ".local/share/applications").apply { mkdirs() }
        val shortcut = File(applications, "demo.desktop").apply { writeText(DESKTOP_ENTRY) }
        val library = importTheme(home)
        val theme = library.listInstalled().single()
        val service = DesktopShortcutIconService(home, data, isLinuxHost = true)
        val icon = library.shortcutIconAssets(theme.id).first()
        assertTrue(service.applyIcon(shortcut, theme.id, icon, library).isSuccess)
        shortcut.appendText("\n# user edit\n")

        assertTrue(service.restoreIcon(shortcut).isFailure)
        assertTrue(shortcut.readText().endsWith("# user edit\n"))

        val outside = File(temp.newFolder("outside"), "external.desktop").apply { writeText(DESKTOP_ENTRY) }
        assertTrue(service.applyIcon(outside, theme.id, icon, library).isFailure)
    }

    @Test
    fun `rejects a tampered theme icon before changing the desktop shortcut`() {
        val home = temp.newFolder("home-integrity")
        val applications = File(home, ".local/share/applications").apply { mkdirs() }
        val shortcut = File(applications, "demo.desktop").apply { writeText(DESKTOP_ENTRY) }
        val library = importTheme(home)
        val theme = library.listInstalled().single()
        val icon = library.shortcutIconAssets(theme.id).first()
        icon.file.appendText("tampered")
        val service = DesktopShortcutIconService(home, File(home, ".config/lamina"), isLinuxHost = true)

        assertTrue(service.applyIcon(shortcut, theme.id, icon, library).isFailure)
        assertTrue(shortcut.readText() == DESKTOP_ENTRY)
    }

    private fun importTheme(home: File): ThemePackageLibrary {
        val library = ThemePackageLibrary(File(home, "themes"))
        val archive = File(home, "studio-theme.zip").apply {
            this@DesktopShortcutIconServiceTest.javaClass.getResourceAsStream("/studio_cupertino_frost_v2.zip")!!.use { writeBytes(it.readBytes()) }
        }
        library.importPackage(archive)
        return library
    }

    private companion object {
        const val DESKTOP_ENTRY = "[Desktop Entry]\nType=Application\nName=Demo App\nExec=/usr/bin/demo\nIcon=demo-old\nCategories=Utility;\n"
    }
}
