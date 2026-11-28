package org.lamina.desktop

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.Assume.assumeTrue
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.file.Files
import java.time.LocalTime

class LinuxSystemdWallpaperTaskAdapterTest {
    @get:Rule val temp = TemporaryFolder()

    @Test
    fun `writes persistent user service and timer then reloads and enables the timer`() {
        val home = temp.newFolder("home")
        val executable = File(home, "Lamina Desktop/bin/Lamina Desktop").apply {
            parentFile.mkdirs()
            writeText("test launcher")
            setExecutable(true)
        }
        val calls = mutableListOf<List<String>>()
        val runner = DesktopCommandRunner { command -> calls += command; "ok" }
        val adapter = LinuxSystemdWallpaperTaskAdapter(executable.absolutePath, home, runner, isLinuxHost = true)

        assertTrue(adapter.capability().supported)
        assertTrue(adapter.schedule("Work; profile", LocalTime.of(7, 5)).isSuccess)

        val units = File(home, ".config/systemd/user")
        val service = units.listFiles()!!.single { it.extension == "service" }.readText()
        val timer = units.listFiles()!!.single { it.extension == "timer" }.readText()
        assertTrue(service.contains("ExecStart=${escapeSystemdExecArgument(executable.absolutePath)} --lamina-apply-profile "))
        assertFalse(service.contains("Work; profile"))
        assertTrue(timer.contains("OnCalendar=*-*-* 07:05:00"))
        assertTrue(timer.contains("Persistent=true"))
        assertTrue(calls.any {
            it.take(4) == listOf("systemctl", "--user", "enable", "--now") && it.last().endsWith(".timer")
        })
    }

    @Test
    fun `disables timer before removing its user unit files`() {
        val home = temp.newFolder("clear-home")
        val executable = File(home, "Lamina Desktop").apply { writeText("test"); setExecutable(true) }
        val calls = mutableListOf<List<String>>()
        val runner = DesktopCommandRunner { command -> calls += command; "ok" }
        val adapter = LinuxSystemdWallpaperTaskAdapter(executable.absolutePath, home, runner, isLinuxHost = true)
        adapter.schedule("Evening", LocalTime.of(20, 0)).getOrThrow()

        assertTrue(adapter.clear("Evening").isSuccess)
        assertTrue(calls.any { it.take(4) == listOf("systemctl", "--user", "disable", "--now") })
        assertEquals(0, File(home, ".config/systemd/user").listFiles()!!.size)
    }

    @Test
    fun `refuses unit directories that escape home through symbolic links`() {
        val home = temp.newFolder("symlink-home")
        val outside = temp.newFolder("outside")
        val linkResult = runCatching { Files.createSymbolicLink(File(home, ".config").toPath(), outside.toPath()) }
        assumeTrue("Symbolic links are not available for this test user/platform.", linkResult.isSuccess)
        val executable = File(home, "Lamina Desktop").apply { writeText("test"); setExecutable(true) }
        val adapter = LinuxSystemdWallpaperTaskAdapter(executable.absolutePath, home, DesktopCommandRunner { "ok" }, isLinuxHost = true)

        assertTrue(adapter.schedule("Unsafe", LocalTime.of(8, 0)).isFailure)
        assertEquals(0, outside.listFiles()!!.size)
    }

    @Test
    fun `removes generated units when systemd rejects enablement`() {
        val home = temp.newFolder("failed-enable-home")
        val executable = File(home, "Lamina Desktop").apply { writeText("test"); setExecutable(true) }
        val runner = DesktopCommandRunner { command ->
            if (command.contains("enable")) null else "ok"
        }
        val adapter = LinuxSystemdWallpaperTaskAdapter(executable.absolutePath, home, runner, isLinuxHost = true)

        assertTrue(adapter.schedule("Rejected", LocalTime.of(8, 0)).isFailure)
        assertEquals(0, File(home, ".config/systemd/user").listFiles()!!.size)
    }

    @Test
    fun `systemd command path escaping prevents specifier and variable expansion`() {
        assertEquals("\"/home/O'Reilly/Lamina %% Client/\$\$app\"", escapeSystemdExecArgument("/home/O'Reilly/Lamina % Client/\$app"))
    }
}
