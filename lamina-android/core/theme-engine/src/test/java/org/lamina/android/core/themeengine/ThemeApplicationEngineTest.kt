package org.lamina.android.core.themeengine

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.lamina.android.core.designsystem.LaminaTokenEngine
import org.lamina.android.core.model.ActiveThemeApplicationState
import org.lamina.android.core.model.AnimationConfig
import org.lamina.android.core.model.CompatibilityConfig
import org.lamina.android.core.model.ComponentApplicationScope
import org.lamina.android.core.model.FontDescriptor
import org.lamina.android.core.model.IconEntrySpec
import org.lamina.android.core.model.IconPackConfig
import org.lamina.android.core.model.InstalledTheme
import org.lamina.android.core.model.LauncherAppInfo
import org.lamina.android.core.model.LauncherConfig
import org.lamina.android.core.model.LauncherGridConfig
import org.lamina.android.core.model.LauncherWallpaperSource
import org.lamina.android.core.model.LauncherWorkspaceState
import org.lamina.android.core.model.SurfaceConfig
import org.lamina.android.core.model.ThemeApplyComponentSelection
import org.lamina.android.core.model.ThemeComponentType
import org.lamina.android.core.model.ThemeLifecycleState
import org.lamina.android.core.model.TypographyConfig
import org.lamina.android.core.model.VerificationTier
import org.lamina.android.core.model.WallpaperApplyTarget
import org.lamina.android.core.model.WallpaperCropMode
import org.lamina.android.core.model.WallpaperResolutionCap
import java.io.File

class ThemeApplicationEngineTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private class InMemoryStore : ThemeApplicationStore {
        val state = MutableStateFlow(ActiveThemeApplicationState())
        val grid = MutableStateFlow(LauncherGridConfig())

        override val applicationStateFlow: Flow<ActiveThemeApplicationState> = state
        override val gridConfigFlow: Flow<LauncherGridConfig> = grid

        override suspend fun updateApplicationState(
            transform: (ActiveThemeApplicationState) -> ActiveThemeApplicationState,
        ): ActiveThemeApplicationState {
            val next = transform(state.value)
            state.value = next
            return next
        }

        override suspend fun updateGridConfig(config: LauncherGridConfig) {
            grid.value = config
        }
    }

    private class FakeCatalog(initialThemes: List<InstalledTheme>) : ThemeCatalogGateway {
        val themes = MutableStateFlow(initialThemes)
        val logs = mutableListOf<Triple<String, String, String>>()
        val appliedResources = mutableListOf<Pair<String, String>>()

        override val themesFlow: Flow<List<InstalledTheme>> = themes

        override suspend fun getTheme(packageId: String): InstalledTheme? =
            themes.value.firstOrNull { it.packageId == packageId }

        override suspend fun getAllThemesSnapshot(): List<InstalledTheme> = themes.value

        override suspend fun setActiveTheme(packageId: String) {
            themes.value = themes.value.map {
                val active = it.packageId == packageId
                it.copy(
                    isActive = active,
                    lifecycleState = if (it.androidAppliedResources.isNotEmpty()) {
                        ThemeLifecycleState.APPLIED_TO_ANDROID_RESOURCE
                    } else if (active) {
                        ThemeLifecycleState.ACTIVE_IN_LAMINA
                    } else {
                        ThemeLifecycleState.INSTALLED
                    },
                )
            }
        }

        override suspend fun updateTheme(theme: InstalledTheme) {
            themes.value = themes.value.map { if (it.packageId == theme.packageId) theme else it }
        }

        override suspend fun markAndroidResourceApplied(packageId: String, resourceKey: String) {
            appliedResources.add(packageId to resourceKey)
            themes.value = themes.value.map {
                if (it.packageId == packageId) {
                    it.copy(
                        androidAppliedResources = (it.androidAppliedResources + resourceKey).distinct(),
                        lifecycleState = ThemeLifecycleState.APPLIED_TO_ANDROID_RESOURCE,
                    )
                } else {
                    it
                }
            }
        }

        override suspend fun logOperation(category: String, message: String, severity: String) {
            logs.add(Triple(category, message, severity))
        }
    }

    private class FakeWorkspaceGateway : LauncherWorkspaceGateway {
        val ws = MutableStateFlow(LauncherWorkspaceState())
        override val workspaceFlow: Flow<LauncherWorkspaceState> = ws
        override suspend fun getWorkspace(): LauncherWorkspaceState = ws.value
        override suspend fun mutateWorkspace(
            transform: (LauncherWorkspaceState) -> LauncherWorkspaceState,
        ): LauncherWorkspaceState {
            val next = transform(ws.value)
            ws.value = next
            return next
        }
    }

    private class FakeWallpaperGateway(
        var failWithMessage: String? = null,
    ) : WallpaperPlatformGateway {
        val appliedCalls = mutableListOf<Triple<File?, WallpaperApplyTarget, WallpaperCropMode>>()
        val clearedTargets = mutableListOf<WallpaperApplyTarget>()

        override suspend fun applyWallpaperFile(
            file: File?,
            target: WallpaperApplyTarget,
            cropMode: WallpaperCropMode,
            resolutionCap: WallpaperResolutionCap,
        ): WallpaperApplyOutcome {
            if (file == null || !file.exists()) {
                return WallpaperApplyOutcome.Failed("Missing file")
            }
            if (ThemeAssetResolver.isSvgAssetFile(file)) {
                return WallpaperApplyOutcome.BlockedUnsupportedFormat("SVG unsupported by WallpaperManager")
            }
            failWithMessage?.let { return WallpaperApplyOutcome.Failed(it) }
            appliedCalls.add(Triple(file, target, cropMode))
            return WallpaperApplyOutcome.Applied(target, cropMode, resolutionCap, "Applied ok")
        }

        override suspend fun clearSystemWallpaper(target: WallpaperApplyTarget): WallpaperApplyOutcome {
            failWithMessage?.let { return WallpaperApplyOutcome.Failed(it) }
            clearedTargets.add(target)
            return WallpaperApplyOutcome.Applied(
                target,
                WallpaperCropMode.CENTER_CROP,
                WallpaperResolutionCap.ORIGINAL,
                "Cleared ok",
            )
        }
    }

    private fun createThemeFiles(id: String, withRasterWallpaper: Boolean, withTtfFont: Boolean): Pair<File, InstalledTheme> {
        val root = tempFolder.newFolder(id)
        File(root, "assets/wallpapers").mkdirs()
        File(root, "assets/icons").mkdirs()
        File(root, "assets/fonts").mkdirs()

        val wpFile = if (withRasterWallpaper) {
            File(root, "assets/wallpapers/home.png").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        } else {
            File(root, "assets/wallpapers/home.svg").apply { writeText("<svg/>") }
        }
        val msgIcon = File(root, "assets/icons/messages.png").apply { writeBytes(byteArrayOf(4, 5)) }
        val camIcon = File(root, "assets/icons/camera.png").apply { writeBytes(byteArrayOf(6, 7)) }
        val fontFile = if (withTtfFont) {
            File(root, "assets/fonts/custom.ttf").apply { writeBytes(byteArrayOf(0, 1, 0, 0)) }
        } else {
            File(root, "assets/fonts/web.woff2").apply { writeBytes(byteArrayOf(0x77, 0x4F, 0x46, 0x32)) }
        }

        val theme = InstalledTheme(
            packageId = id,
            name = "Theme $id",
            version = "2.0.0",
            category = "iOS-Inspired",
            author = "Tester",
            description = "Test theme",
            appearance = "dark",
            minimumAndroidApi = 26,
            verificationTier = VerificationTier.VALIDATED,
            compatibilityLabel = "Validated v2",
            installRootPath = root.absolutePath,
            homeWallpaperPath = wpFile.absolutePath,
            lockWallpaperPath = null,
            bundledFontPath = fontFile.absolutePath,
            verifiedAssetCount = 4,
            unsignedIntegrityNote = "Test",
            isFavorite = false,
            isActive = false,
            isSamplePreset = false,
            installedAtEpochMs = 1_000L,
            launcherConfig = LauncherConfig(gridColumns = 5, iconSizePx = 56, maskShape = "squircle", squircleCurvature = 28),
            surfaceConfig = SurfaceConfig(appearance = "dark", glassPreset = "obsidian", glassBlurPx = 24, glassOpacity = 0.62f, accentTintHex = "#38BDF8"),
            typographyConfig = TypographyConfig(fontFamily = "inter-custom", displayWeight = 600, bodyWeight = 400, scale = 1.05f),
            animationConfig = AnimationConfig(),
            iconPackConfig = IconPackConfig(
                packStyle = "frost",
                maskShape = "squircle",
                squircleCurvature = 28,
                iconCount = 2,
                icons = listOf(
                    IconEntrySpec("messages", "Messages", "assets/icons/messages.png"),
                    IconEntrySpec("camera", "Camera", "assets/icons/camera.png"),
                    IconEntrySpec("missing", "MissingIcon", "assets/icons/does_not_exist.png"),
                ),
            ),
            fontDescriptor = FontDescriptor(
                familyId = "inter-custom",
                displayName = "Inter Custom",
                category = "Sans",
                androidFallbackFamily = "sans-serif",
                bundledBinaryIncluded = true,
                bundledFontPath = "assets/fonts/${fontFile.name}",
            ),
            compatibilityConfig = CompatibilityConfig(),
            fontRenderableOnAndroid = withTtfFont,
            wallpaperRasterCompatible = withRasterWallpaper,
        )
        return root to theme
    }

    private fun sampleApps() = listOf(
        LauncherAppInfo("com.google.android.apps.messaging", "MainActivity", "Messages", "Communication", true),
        LauncherAppInfo("com.android.camera2", "CameraActivity", "Camera", "Media", true),
        LauncherAppInfo("com.example.unmapped", "HomeActivity", "Podcasts", "Audio", false),
    )

    @Test
    fun `asset resolver confines paths inside package root and validates raster vs svg and ttf vs woff2`() {
        val (root, theme) = createThemeFiles("frost", withRasterWallpaper = false, withTtfFont = false)
        val escaped = ThemeAssetResolver.resolveConfinedFile(root.absolutePath, "../../etc/passwd")
        assertNull(escaped)

        val report = ThemeAssetResolver.validatePackageAssets(theme)
        assertTrue(report.installRootValid)
        assertNotNull(report.homeWallpaperFile)
        assertFalse(report.homeWallpaperRasterSupported)
        assertNull(report.bundledFontFile)
        assertFalse(report.fontTypefaceSupported)
        assertEquals(2, report.resolvedIconCount)
        assertEquals(listOf("assets/icons/does_not_exist.png"), report.missingIconAssets)
    }

    @Test
    fun `typography resolver rejects woff2 cleanly and returns fallback without Typeface createFromFile`() {
        val (_, woffTheme) = createThemeFiles("woff", withRasterWallpaper = true, withTtfFont = false)
        val res = LaminaTokenEngine.resolveTypographyToken(woffTheme)
        assertFalse(res.bundledTypefaceLoaded)
        assertTrue(res.note.contains("WOFF2", ignoreCase = true))
    }

    @Test
    fun `icon engine matches apps by package keywords preserves manual overrides and reports unmapped apps`() {
        val (_, theme) = createThemeFiles("icons", withRasterWallpaper = true, withTtfFont = true)
        val apps = sampleApps()
        val manualOverrides = mapOf("com.example.unmapped/HomeActivity" to "assets/icons/camera.png")

        val preserved = ThemeIconEngine.matchThemeIconsToApps(apps, theme, manualOverrides, preserveManualOverrides = true)
        assertEquals("assets/icons/messages.png", preserved["com.google.android.apps.messaging/MainActivity"])
        assertEquals("assets/icons/camera.png", preserved["com.android.camera2/CameraActivity"])
        assertEquals("assets/icons/camera.png", preserved["com.example.unmapped/HomeActivity"])

        val noPreserve = ThemeIconEngine.matchThemeIconsToApps(apps, theme, manualOverrides, preserveManualOverrides = false)
        assertFalse("com.example.unmapped/HomeActivity" in noPreserve)

        val coverage = ThemeIconEngine.computeIconCoverageReport(apps, theme, noPreserve, emptyMap())
        assertEquals(3, coverage.totalDiscoveredApps)
        assertEquals(2, coverage.autoMatchedCount)
        assertEquals(1, coverage.unmappedApps.size)
        assertEquals("Podcasts", coverage.unmappedApps.first().label)
    }

    @Test
    fun `selective theme application updates only selected launcher components and saves rollback snapshot`() = runBlocking {
        val (_, themeA) = createThemeFiles("themeA", withRasterWallpaper = true, withTtfFont = true)
        val (_, themeB) = createThemeFiles("themeB", withRasterWallpaper = true, withTtfFont = false)
        val store = InMemoryStore()
        val catalog = FakeCatalog(listOf(themeA, themeB))
        val workspace = FakeWorkspaceGateway()
        val wallpaper = FakeWallpaperGateway()
        val engine = ThemeApplicationEngine(store, catalog, workspace, wallpaper)

        // Apply only colors & icons from Theme A (leave grid untouched!)
        val result = engine.applyThemeToLauncher(
            packageId = "themeA",
            selection = ThemeApplyComponentSelection(
                applyWallpaperInLauncher = false,
                applyIconsAndShapes = true,
                applyTypography = false,
                applyColorsAndGlass = true,
                applyGridAndDockLayout = false,
            ),
            discoveredApps = sampleApps(),
        )
        assertTrue(result is ThemeApplicationResult.Applied)
        assertEquals(4, store.grid.value.gridColumns) // unchanged!
        assertEquals(2, workspace.ws.value.iconMappings.size)
        assertEquals("themeA", store.state.value.activeAppliedThemeId)
        assertTrue(ThemeComponentType.COLOR_AND_GLASS.name in store.state.value.appliedComponents)
        assertFalse(ThemeComponentType.LAUNCHER_LAYOUT.name in store.state.value.appliedComponents)

        // Now apply full Theme B and verify rollback snapshot restores Theme A state cleanly
        engine.applyThemeToLauncher("themeB", ThemeApplyComponentSelection(), sampleApps())
        assertEquals("themeB", store.state.value.activeAppliedThemeId)
        assertEquals(5, store.grid.value.gridColumns)
        assertEquals(LauncherWallpaperSource.ACTIVE_THEME.name, store.grid.value.wallpaperSource)

        assertTrue(engine.restorePreviousSnapshot())
        assertEquals("themeA", store.state.value.activeAppliedThemeId)
        assertEquals(4, store.grid.value.gridColumns)
        assertEquals(2, workspace.ws.value.iconMappings.size)

        // Reset defaults clears applied launcher theme & mappings cleanly
        engine.resetToLauncherDefaults()
        assertNull(store.state.value.activeAppliedThemeId)
        assertTrue(workspace.ws.value.iconMappings.isEmpty())
    }

    @Test
    fun `wallpaper manager failure or SVG never marks android resource as applied`() = runBlocking {
        val (_, svgTheme) = createThemeFiles("svgTheme", withRasterWallpaper = false, withTtfFont = true)
        val (_, rasterTheme) = createThemeFiles("rasterTheme", withRasterWallpaper = true, withTtfFont = true)
        val store = InMemoryStore()
        val catalog = FakeCatalog(listOf(svgTheme, rasterTheme))
        val workspace = FakeWorkspaceGateway()
        val wallpaper = FakeWallpaperGateway()
        val engine = ThemeApplicationEngine(store, catalog, workspace, wallpaper)

        // 1. SVG blocked cleanly
        val svgRes = engine.applySystemWallpaper(
            svgTheme,
            WallpaperApplyTarget.HOME,
            WallpaperCropMode.CENTER_CROP,
            WallpaperResolutionCap.QHD_1440P,
        )
        assertTrue(svgRes is WallpaperApplyOutcome.BlockedUnsupportedFormat)
        assertTrue(catalog.appliedResources.isEmpty())

        // 2. OS Failure rejected cleanly
        wallpaper.failWithMessage = "SecurityException simulated"
        val failRes = engine.applySystemWallpaper(
            rasterTheme,
            WallpaperApplyTarget.BOTH,
            WallpaperCropMode.TOP_CROP,
            WallpaperResolutionCap.HD_1080P,
        )
        assertTrue(failRes is WallpaperApplyOutcome.Failed)
        assertTrue(catalog.appliedResources.isEmpty())

        // 3. Real success records ANDROID_OS_RESOURCE and resetSystemWallpaper clears it
        wallpaper.failWithMessage = null
        val okRes = engine.applySystemWallpaper(
            rasterTheme,
            WallpaperApplyTarget.HOME,
            WallpaperCropMode.CENTER_CROP,
            WallpaperResolutionCap.QHD_1440P,
        )
        assertTrue(okRes is WallpaperApplyOutcome.Applied)
        assertEquals(listOf("rasterTheme" to "home_wallpaper"), catalog.appliedResources)
        assertEquals(
            ComponentApplicationScope.ANDROID_OS_RESOURCE,
            store.state.value.appliedComponents[ThemeComponentType.SYSTEM_WALLPAPER_HOME.name]?.scope,
        )

        val clearRes = engine.resetSystemWallpaper(WallpaperApplyTarget.HOME)
        assertTrue(clearRes is WallpaperApplyOutcome.Applied)
        assertFalse(ThemeComponentType.SYSTEM_WALLPAPER_HOME.name in store.state.value.appliedComponents)
        assertTrue(catalog.getTheme("rasterTheme")?.androidAppliedResources.orEmpty().isEmpty())
    }

    @Test
    fun `persisted store state survives simulated engine restart and remembers overrides`() = runBlocking {
        val (_, themeA) = createThemeFiles("persistTheme", withRasterWallpaper = true, withTtfFont = true)
        val sharedStore = InMemoryStore()
        val sharedCatalog = FakeCatalog(listOf(themeA))
        val sharedWorkspace = FakeWorkspaceGateway()
        val wallpaper = FakeWallpaperGateway()

        val engineSession1 = ThemeApplicationEngine(sharedStore, sharedCatalog, sharedWorkspace, wallpaper)
        engineSession1.setAccentOverride("#EC4899")
        engineSession1.setReducedEffectsMode(true)
        engineSession1.setManualIconOverride("com.example.unmapped/HomeActivity", "assets/icons/messages.png")
        engineSession1.applyThemeToLauncher("persistTheme", ThemeApplyComponentSelection(), sampleApps())

        // Simulate app restart with fresh ThemeApplicationEngine backed by the same persisted store
        val engineSession2 = ThemeApplicationEngine(sharedStore, sharedCatalog, sharedWorkspace, wallpaper)
        val restoredState = engineSession2.applicationStateFlow.first()
        assertEquals("persistTheme", restoredState.activeAppliedThemeId)
        assertEquals("#EC4899", restoredState.userAccentOverrideHex)
        assertTrue(restoredState.reducedEffectsMode)
        assertEquals("assets/icons/messages.png", restoredState.manualIconOverrides["com.example.unmapped/HomeActivity"])
        assertEquals(
            "assets/icons/messages.png",
            sharedWorkspace.getWorkspace().iconMappings["com.example.unmapped/HomeActivity"],
        )
    }

    @Test
    fun `sampleSize and dimension clamping stay bounded by resolution cap`() {
        assertEquals(1, AndroidWallpaperEngine.computeInSampleSize(1080, 1920, 2560))
        assertEquals(2, AndroidWallpaperEngine.computeInSampleSize(4000, 6000, 1920))
        val (w, h) = AndroidWallpaperEngine.clampDimensions(4000, 2000, 1920)
        assertEquals(1920, w)
        assertEquals(960, h)
    }
}
