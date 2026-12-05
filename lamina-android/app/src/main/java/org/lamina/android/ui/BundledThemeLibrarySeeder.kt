package org.lamina.android.ui

import android.content.Context
import android.net.Uri
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.lamina.android.core.database.ThemeRepository
import org.lamina.android.core.runtime.PackageImportResult
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

data class BundledLibrarySeedReport(
    val installed: Int,
    val alreadyPresent: Int,
    val failed: Int,
)

/**
 * Installs the theme packages bundled in assets/library on first launch (and again when the bundled
 * library version changes). Each ZIP is imported through the normal, fully validated import path
 * without changing which theme is active.
 */
@Singleton
class BundledThemeLibrarySeeder @Inject constructor(
    @ApplicationContext private val context: Context,
    private val repository: ThemeRepository,
) {
    suspend fun seedIfNeeded(): BundledLibrarySeedReport = withContext(Dispatchers.IO) {
        val none = BundledLibrarySeedReport(0, 0, 0)
        val index = runCatching {
            JSONObject(context.assets.open(INDEX_ASSET).use { it.readBytes().toString(Charsets.UTF_8) })
        }.getOrNull() ?: return@withContext none
        val version = index.optString("libraryVersion")
        val themes = index.optJSONArray("themes")
        if (version.isBlank() || themes == null) return@withContext none

        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (prefs.getString(KEY_VERSION, null) == version) return@withContext none

        val tempDir = File(context.cacheDir, "lamina_bundled_seed").apply { mkdirs() }
        var installed = 0
        var present = 0
        var failed = 0
        var firstError: String? = null

        for (i in 0 until themes.length()) {
            val item = themes.optJSONObject(i) ?: continue
            val packageId = item.optString("packageId")
            val fileName = item.optString("file")
            if (packageId.isBlank() || !SAFE_FILE_NAME.matches(fileName)) continue
            if (repository.getTheme(packageId) != null) {
                present++
                continue
            }
            val temp = File(tempDir, fileName)
            try {
                context.assets.open("$ASSET_DIR/$fileName").use { input ->
                    temp.outputStream().use { output -> input.copyTo(output) }
                }
                when (
                    val result = repository.importStandardThemeZip(
                        uriString = Uri.fromFile(temp).toString(),
                        replaceExisting = false,
                        activate = false,
                    )
                ) {
                    is PackageImportResult.Success -> installed++
                    is PackageImportResult.Failure -> {
                        failed++
                        if (firstError == null) firstError = "$fileName: ${result.errors.firstOrNull() ?: result.stage}"
                    }
                }
            } catch (failure: Exception) {
                failed++
                if (firstError == null) firstError = "$fileName: ${failure.message ?: failure::class.java.simpleName}"
            } finally {
                temp.delete()
            }
        }

        prefs.edit().putString(KEY_VERSION, version).apply()
        if (installed > 0 || failed > 0) {
            repository.logOperation(
                category = "bundled_library",
                message = "Built-in library: installed $installed, already present $present, failed $failed." +
                    (firstError?.let { " First error: $it" } ?: ""),
                severity = if (failed == 0) "info" else "warning",
            )
        }
        BundledLibrarySeedReport(installed, present, failed)
    }

    private companion object {
        const val ASSET_DIR = "library"
        const val INDEX_ASSET = "library/index.json"
        const val PREFS_NAME = "lamina_bundled_library"
        const val KEY_VERSION = "seeded_version"
        val SAFE_FILE_NAME = Regex("^[A-Za-z0-9._-]{3,120}\\.zip$")
    }
}
