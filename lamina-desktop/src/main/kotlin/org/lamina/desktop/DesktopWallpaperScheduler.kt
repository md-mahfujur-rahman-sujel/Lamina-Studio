package org.lamina.desktop

import java.time.Clock
import java.time.LocalDateTime
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit

/** Runs daily profile wallpaper schedules while Lamina Desktop is open. */
class DesktopWallpaperScheduler(
    private val profileStore: DesktopProfileStore,
    private val applyProfile: (DesktopAppearanceProfile) -> Result<String>,
    private val clock: Clock = Clock.systemDefaultZone(),
    private val executor: ScheduledExecutorService = Executors.newSingleThreadScheduledExecutor { runnable ->
        Thread(runnable, "lamina-wallpaper-scheduler").apply { isDaemon = true }
    },
) : AutoCloseable {
    @Volatile private var started = false

    fun start(onResult: (DesktopAppearanceProfile, Result<String>) -> Unit = { _, _ -> }) {
        if (started) return
        started = true
        executor.scheduleWithFixedDelay({
            runCatching { runDue(LocalDateTime.now(clock), onResult) }
        }, 0, POLL_SECONDS, TimeUnit.SECONDS)
    }

    /** Exposed for deterministic checks; production calls this from the minute poller. */
    fun runDue(now: LocalDateTime = LocalDateTime.now(clock), onResult: (DesktopAppearanceProfile, Result<String>) -> Unit = { _, _ -> }) {
        val currentMinute = now.toLocalTime().withSecond(0).withNano(0)
        profileStore.list()
            .filter { it.dailyWallpaperTime?.let { scheduledTime -> !scheduledTime.isAfter(currentMinute) } == true }
            .filter { profileStore.lastScheduledRunDate(it.name) != now.toLocalDate() }
            .forEach { profile ->
                // Persist before applying so a failed apply is not retried every poll during the same minute.
                profileStore.markScheduledRun(profile.name, now.toLocalDate())
                val result = runCatching { applyProfile(profile) }
                    .getOrElse { Result.failure(it) }
                onResult(profile, result)
            }
    }

    override fun close() {
        started = false
        executor.shutdownNow()
    }

    private companion object { const val POLL_SECONDS = 20L }
}
