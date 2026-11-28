package org.lamina.desktop

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class DesktopColorSchemeServiceTest {
    @get:Rule val temp = TemporaryFolder()

    @Test
    fun `GNOME adapter reads and verifies only supported user color schemes`() {
        var current = "default"
        val calls = mutableListOf<List<String>>()
        val runner = DesktopCommandRunner { command ->
            calls += command
            when (command.drop(1)) {
                listOf("writable", "org.gnome.desktop.interface", "color-scheme") -> "true"
                listOf("get", "org.gnome.desktop.interface", "color-scheme") -> "'$current'"
                listOf("set", "org.gnome.desktop.interface", "color-scheme", "prefer-dark") -> "".also { current = "prefer-dark" }
                else -> null
            }
        }
        val adapter = GnomeColorSchemeAdapter(runner)

        assertTrue(adapter.capability().supported)
        assertEquals("default", adapter.currentScheme())
        assertTrue(adapter.applyScheme("prefer-dark").isSuccess)
        assertEquals("prefer-dark", current)
        assertTrue(adapter.applyScheme("command").isFailure)
        assertEquals(4, calls.count { it.firstOrNull() == "gsettings" })
    }

    @Test
    fun `color preference changes persist their backup and restore previous scheme`() {
        val file = File(temp.newFolder("scheme"), "profile.properties")
        val adapter = FakeColorSchemeAdapter("default")
        val service = DesktopColorSchemeService(adapter, file)

        assertTrue(service.applyAppearance("dark").isSuccess)
        assertEquals("prefer-dark", adapter.current)
        assertEquals("default", DesktopColorSchemeService(adapter, file).restorePreviousAppearance().getOrThrow()?.let { adapter.current })
    }

    private class FakeColorSchemeAdapter(var current: String) : DesktopColorSchemeAdapter {
        override fun capability() = DesktopCapability(true, "test color preference")
        override fun currentScheme() = current
        override fun applyScheme(scheme: String): Result<Unit> = runCatching { current = scheme }
    }
}
