package org.lamina.desktop

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.LocalTime

class DesktopProfileStoreTest {
    @get:Rule val temp = TemporaryFolder()

    @Test
    fun `stores profiles across application restarts and safely replaces existing profiles`() {
        val file = File(temp.newFolder("persist"), "appearance.properties")
        val firstRun = DesktopProfileStore(file)
        firstRun.save("Work setup", "org.lamina.theme.work")
        firstRun.save("Work setup", "org.lamina.theme.work_v2")

        val restarted = DesktopProfileStore(file)
        assertEquals(listOf(DesktopAppearanceProfile("Work setup", "org.lamina.theme.work_v2")), restarted.list())
        restarted.remove("Work setup")
        assertEquals(emptyList<DesktopAppearanceProfile>(), restarted.list())
    }

    @Test
    fun `rejects blank profile names and missing themes`() {
        val file = File(temp.newFolder("validation"), "appearance.properties")
        val store = DesktopProfileStore(file)
        assertThrows(IllegalArgumentException::class.java) { store.save(" ", "org.lamina.theme.one") }
        assertThrows(IllegalArgumentException::class.java) { store.save("Profile", "") }
    }

    @Test
    fun `persists daily wallpaper schedules and removes them with their profile`() {
        val file = File(temp.newFolder("schedule"), "appearance.properties")
        val store = DesktopProfileStore(file)
        store.save("Morning", "org.lamina.theme.morning")
        store.setDailyWallpaperSchedule("Morning", LocalTime.of(7, 30))

        val restarted = DesktopProfileStore(file)
        assertEquals(LocalTime.of(7, 30), restarted.list().single().dailyWallpaperTime)

        restarted.remove("Morning")
        assertEquals(emptyList<DesktopAppearanceProfile>(), restarted.list())
    }
}
