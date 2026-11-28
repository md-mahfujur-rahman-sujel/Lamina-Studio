package org.lamina.desktop

import java.io.File
import java.util.Base64
import java.util.Properties
import java.time.LocalDate
import java.time.LocalTime

data class DesktopAppearanceProfile(
    val name: String,
    val themeId: String,
    val dailyWallpaperTime: LocalTime? = null,
)

class DesktopProfileStore(private val file: File) {
    @Synchronized fun list(): List<DesktopAppearanceProfile> {
        val properties = load()
        return properties.stringPropertyNames()
        .filter { it.startsWith(PREFIX) }
        .mapNotNull { key ->
            val name = decodeName(key.removePrefix(PREFIX)) ?: return@mapNotNull null
            DesktopAppearanceProfile(name, properties.getProperty(key), properties.getProperty(scheduleKey(name))?.let { value ->
                runCatching { LocalTime.parse(value) }.getOrNull()
            })
        }
        .sortedBy { it.name.lowercase() }
    }

    @Synchronized fun save(name: String, themeId: String) {
        val cleanName = name.trim()
        require(cleanName.length in 2..48) { "Profile name must be between 2 and 48 characters." }
        require(themeId.isNotBlank()) { "Choose an installed theme for the profile." }
        val properties = load()
        properties.setProperty(PREFIX + encodeName(cleanName), themeId)
        persist(properties)
    }

    @Synchronized fun remove(name: String) {
        val properties = load()
        val cleanName = name.trim()
        properties.remove(PREFIX + encodeName(cleanName))
        properties.remove(scheduleKey(cleanName))
        properties.remove(lastRunKey(cleanName))
        persist(properties)
    }

    @Synchronized fun setDailyWallpaperSchedule(name: String, time: LocalTime) {
        val cleanName = name.trim()
        val properties = load()
        require(properties.containsKey(PREFIX + encodeName(cleanName))) { "Save the appearance profile before scheduling it." }
        properties.setProperty(scheduleKey(cleanName), time.toString())
        properties.remove(lastRunKey(cleanName))
        persist(properties)
    }

    @Synchronized fun clearWallpaperSchedule(name: String) {
        val properties = load()
        properties.remove(scheduleKey(name.trim()))
        properties.remove(lastRunKey(name.trim()))
        persist(properties)
    }

    @Synchronized fun lastScheduledRunDate(name: String): LocalDate? = load().getProperty(lastRunKey(name.trim()))
        ?.let { value -> runCatching { LocalDate.parse(value) }.getOrNull() }

    @Synchronized fun markScheduledRun(name: String, date: LocalDate) {
        val properties = load()
        properties.setProperty(lastRunKey(name.trim()), date.toString())
        persist(properties)
    }

    private fun load(): Properties = Properties().also { properties ->
        if (file.isFile) file.inputStream().use(properties::load)
    }

    private fun persist(properties: Properties) {
        file.parentFile?.mkdirs()
        val temp = File(file.parentFile, "${file.name}.tmp")
        temp.outputStream().use { properties.store(it, "Lamina Desktop appearance profiles") }
        try {
            java.nio.file.Files.move(
                temp.toPath(),
                file.toPath(),
                java.nio.file.StandardCopyOption.REPLACE_EXISTING,
                java.nio.file.StandardCopyOption.ATOMIC_MOVE,
            )
        } catch (_: java.nio.file.AtomicMoveNotSupportedException) {
            java.nio.file.Files.move(temp.toPath(), file.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING)
        }
    }

    private fun encodeName(name: String) = Base64.getUrlEncoder().withoutPadding().encodeToString(name.toByteArray(Charsets.UTF_8))
    private fun decodeName(encoded: String): String? = runCatching { String(Base64.getUrlDecoder().decode(encoded), Charsets.UTF_8) }.getOrNull()
    private fun scheduleKey(name: String) = "schedule.${encodeName(name)}"
    private fun lastRunKey(name: String) = "scheduleLastRun.${encodeName(name)}"

    private companion object { const val PREFIX = "profile." }
}
