package org.lamina.desktop

import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.LocalDateTime
import java.time.LocalTime

class DesktopWallpaperSchedulerTest {
    @get:Rule val temp = TemporaryFolder()

    @Test
    fun `scheduled profile applies once per local date and resumes on the next date`() {
        val store = DesktopProfileStore(File(temp.newFolder("scheduler"), "profiles.properties"))
        store.save("Morning", "org.lamina.theme.morning")
        store.setDailyWallpaperSchedule("Morning", LocalTime.of(7, 30))
        val appliedDates = mutableListOf<String>()
        val scheduler = DesktopWallpaperScheduler(store, { profile ->
            appliedDates += profile.name
            Result.success("Applied ${profile.name}")
        })

        scheduler.runDue(LocalDateTime.of(2026, 11, 27, 7, 30))
        scheduler.runDue(LocalDateTime.of(2026, 11, 27, 7, 30, 20))
        scheduler.runDue(LocalDateTime.of(2026, 11, 28, 7, 30))
        scheduler.close()

        assertEquals(listOf("Morning", "Morning"), appliedDates)
    }

    @Test
    fun `does not apply profile before its daily scheduled time`() {
        val store = DesktopProfileStore(File(temp.newFolder("before-time"), "profiles.properties"))
        store.save("Evening", "org.lamina.theme.evening")
        store.setDailyWallpaperSchedule("Evening", LocalTime.of(20, 0))
        val applied = mutableListOf<String>()
        val scheduler = DesktopWallpaperScheduler(store, { profile ->
            applied += profile.name
            Result.success("Applied ${profile.name}")
        })

        scheduler.runDue(LocalDateTime.of(2026, 11, 27, 19, 59))
        scheduler.close()

        assertEquals(emptyList<String>(), applied)
    }

    @Test
    fun `applies a missed schedule once when desktop app starts later that day`() {
        val store = DesktopProfileStore(File(temp.newFolder("late-start"), "profiles.properties"))
        store.save("Morning", "org.lamina.theme.morning")
        store.setDailyWallpaperSchedule("Morning", LocalTime.of(7, 30))
        val applied = mutableListOf<String>()
        val scheduler = DesktopWallpaperScheduler(store, { profile ->
            applied += profile.name
            Result.success("Applied ${profile.name}")
        })

        scheduler.runDue(LocalDateTime.of(2026, 11, 27, 13, 5))
        scheduler.runDue(LocalDateTime.of(2026, 11, 27, 13, 6))
        scheduler.close()

        assertEquals(listOf("Morning"), applied)
    }
}
