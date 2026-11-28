package org.lamina.desktop

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.time.LocalTime

class WindowsWallpaperTaskAdapterTest {
    @get:Rule val temp = TemporaryFolder()

    @Test
    fun `registers and removes a per-user daily task with encoded profile name`() {
        val executable = temp.newFile("Lamina Desktop.exe")
        val calls = mutableListOf<List<String>>()
        val runner = DesktopCommandRunner { command ->
            calls += command
            when {
                command.contains("/Create") -> "SUCCESS: task registered"
                command.contains("/Delete") -> "SUCCESS: task deleted"
                else -> "TaskName: LaminaWallpaper"
            }
        }
        val adapter = WindowsDailyWallpaperTaskAdapter(executable.absolutePath, runner, isWindowsHost = true)

        assertTrue(adapter.capability().supported)
        assertTrue(adapter.schedule("Morning; & profile", LocalTime.of(7, 5)).isSuccess)
        assertTrue(adapter.clear("Morning; & profile").isSuccess)

        val create = calls.first { it.contains("/Create") }
        assertEquals("07:05", create[create.indexOf("/ST") + 1])
        val action = create[create.indexOf("/TR") + 1]
        assertTrue(action.startsWith("\"${executable.absolutePath}\" --lamina-apply-profile "))
        assertFalse(action.contains("Morning; & profile"))
        assertTrue(calls.any { it.contains("/Delete") })
    }

    @Test
    fun `requires the installed Lamina executable and reports unsupported hosts`() {
        val runner = DesktopCommandRunner { "available" }
        val devAdapter = WindowsDailyWallpaperTaskAdapter("java.exe", runner, isWindowsHost = true)
        val linuxAdapter = WindowsDailyWallpaperTaskAdapter(null, runner, isWindowsHost = false)

        assertFalse(devAdapter.capability().supported)
        assertFalse(linuxAdapter.capability().supported)
    }
}
