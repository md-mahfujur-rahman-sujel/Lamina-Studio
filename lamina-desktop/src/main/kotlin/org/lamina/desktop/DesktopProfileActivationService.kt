package org.lamina.desktop

/** Applies the desktop component Lamina currently supports for a saved theme profile. */
class DesktopProfileActivationService(
    private val library: ThemePackageLibrary,
    private val wallpaperService: DesktopWallpaperService,
    private val colorSchemeService: DesktopColorSchemeService = DesktopColorSchemeService(),
) {
    fun activateWallpaper(profile: DesktopAppearanceProfile, installedThemes: List<DesktopTheme>): Result<String> {
        val theme = installedThemes.firstOrNull { it.id == profile.themeId }
            ?: return Result.failure(IllegalStateException("The theme for profile ${profile.name} is no longer installed."))
        val wallpaper = theme.homeWallpaper
            ?: return Result.failure(IllegalStateException("Profile ${profile.name} has no home wallpaper to apply."))
        if (!library.verifyAssetIntegrity(theme.id, wallpaper)) {
            return Result.failure(IllegalStateException("Wallpaper SHA-256 verification failed; the file was not applied."))
        }
        wallpaperService.applyWallpaper(wallpaper).getOrElse {
            return Result.failure(it)
        }
        val appearance = library.previewMetadata(theme.id)?.appearance.orEmpty()
        val colorSchemeResult = colorSchemeService.applyAppearance(appearance)
        val colorSchemeMessage = colorSchemeResult.getOrElse { failure ->
            val restoreResult = wallpaperService.restorePreviousWallpaper()
            val recoveryMessage = restoreResult.fold({ it }, { "Wallpaper rollback failed: ${it.message}" })
            return Result.failure(IllegalStateException(
                "Could not apply the profile color preference: ${failure.message}. $recoveryMessage",
                failure,
            ))
        }
        val applied = colorSchemeMessage?.let { " $it" }.orEmpty()
        return Result.success("Applied profile ${profile.name} wallpaper.$applied Other desktop theme components remain unapplied.")
    }
}
