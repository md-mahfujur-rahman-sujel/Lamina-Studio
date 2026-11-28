package org.lamina.android.core.compatibility

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.lamina.android.core.model.AnimationConfig
import org.lamina.android.core.model.CompatibilityConfig
import org.lamina.android.core.model.CompatibilityStatus
import org.lamina.android.core.model.ComponentSupportLevel
import org.lamina.android.core.model.DeviceHardwareInfo
import org.lamina.android.core.model.FontDescriptor
import org.lamina.android.core.model.IconEntrySpec
import org.lamina.android.core.model.IconPackConfig
import org.lamina.android.core.model.InstalledTheme
import org.lamina.android.core.model.LauncherConfig
import org.lamina.android.core.model.RootEnvironmentType
import org.lamina.android.core.model.SurfaceConfig
import org.lamina.android.core.model.TypographyConfig
import org.lamina.android.core.model.VerificationTier

class CompatibilityEvaluatorTest {

    private fun fakeProvider(
        manufacturer: String,
        model: String,
        apiLevel: Int,
        rootEnv: RootEnvironmentType,
    ): DeviceInfoProvider = object : DeviceInfoProvider {
        override fun readDeviceInfo() = DeviceHardwareInfo(
            manufacturer = manufacturer,
            model = model,
            androidVersionRelease = "15",
            apiLevel = apiLevel,
            buildFingerprint = "google/husky/husky:15/AP3A/123:user/release-keys",
            securityPatch = "2026-11-05",
            isRealDeviceData = true,
        )

        override fun inspectRootEnvironmentReadOnly() = rootEnv
    }

    @Test
    fun `never infers root availability from manufacturer or model alone`() {
        val evaluator = CompatibilityEvaluator(
            fakeProvider("Google", "Pixel 9 Pro", 35, RootEnvironmentType.NONE),
        )
        val report = evaluator.evaluateDevice(declaredThemeMinApi = 34)
        assertEquals(RootEnvironmentType.NONE, report.rootEnvironment)
        assertTrue(report.apiCompatible)
        val sysFont = report.items.first { it.id == "system-fonts-mount" }
        assertEquals(CompatibilityStatus.REQUIRES_ROOT, sysFont.status)
    }

    @Test
    fun `distinguishes supported, unsupported, unverified, and unknown states`() {
        val evaluator = CompatibilityEvaluator(
            fakeProvider("Samsung", "Galaxy S25", 35, RootEnvironmentType.MAGISK),
        )
        val report = evaluator.evaluateDevice(declaredThemeMinApi = 36)
        assertFalse(report.apiCompatible)

        val runtime = report.items.first { it.id == "package-runtime-v2" }
        val sysFont = report.items.first { it.id == "system-fonts-mount" }
        val systemUi = report.items.first { it.id == "oem-systemui-rro" }
        val lockAuth = report.items.first { it.id == "lockscreen-auth-boundary" }

        assertEquals(CompatibilityStatus.SUPPORTED, runtime.status)
        assertEquals(CompatibilityStatus.UNVERIFIED, sysFont.status)
        assertEquals(CompatibilityStatus.UNKNOWN, systemUi.status)
        assertEquals(CompatibilityStatus.UNSUPPORTED, lockAuth.status)
    }

    @Test
    fun `root studio state blocks root execution in phase 1`() {
        val evaluator = CompatibilityEvaluator(
            fakeProvider("OnePlus", "OnePlus 13", 35, RootEnvironmentType.KERNEL_SU),
        )
        val rootState = evaluator.buildRootStudioState(backupCount = 2)
        assertTrue(rootState.rootAvailable)
        assertTrue(rootState.executionBlockedPhase1)
        assertTrue(rootState.categories.all { it.phaseStatus.contains("Phase 2") })
    }

    @Test
    fun `evaluatePackageComponents identifies supported, fallback-only, and unsupported components`() {
        val evaluator = CompatibilityEvaluator(
            fakeProvider("Google", "Pixel 9", 34, RootEnvironmentType.NONE),
        )
        val svgNoFontTheme = InstalledTheme(
            packageId = "org.lamina.theme.cupertino-frost",
            name = "Cupertino Frost",
            version = "1.0.0",
            category = "iOS-Inspired",
            author = "Lamina Design System",
            description = "Test",
            appearance = "light",
            minimumAndroidApi = 35,
            verificationTier = VerificationTier.DECLARED,
            compatibilityLabel = "Declared · API 35+",
            installRootPath = "/tmp/frost",
            homeWallpaperPath = "/tmp/frost/assets/wallpapers/home.svg",
            lockWallpaperPath = "/tmp/frost/assets/wallpapers/lock.svg",
            bundledFontPath = null,
            verifiedAssetCount = 22,
            unsignedIntegrityNote = "Unsigned SHA-256",
            isFavorite = false,
            isActive = true,
            isSamplePreset = false,
            installedAtEpochMs = 1_000L,
            launcherConfig = LauncherConfig(),
            surfaceConfig = SurfaceConfig(),
            typographyConfig = TypographyConfig(),
            animationConfig = AnimationConfig(),
            iconPackConfig = IconPackConfig(icons = listOf(IconEntrySpec("messages", "Messages", "assets/icons/messages.svg"))),
            fontDescriptor = FontDescriptor(),
            compatibilityConfig = CompatibilityConfig(),
            fontRenderableOnAndroid = false,
            wallpaperRasterCompatible = false,
        )

        val items = evaluator.evaluatePackageComponents(svgNoFontTheme, deviceApiLevel = 34, rootEnv = RootEnvironmentType.NONE)
        assertEquals(ComponentSupportLevel.UNSUPPORTED_IN_STANDARD_MODE, items.first { it.id == "pkg-android-api" }.level)
        assertEquals(ComponentSupportLevel.FALLBACK_ONLY, items.first { it.id == "pkg-wallpapers" }.level)
        assertEquals(ComponentSupportLevel.FALLBACK_ONLY, items.first { it.id == "pkg-typography" }.level)
        assertEquals(ComponentSupportLevel.SUPPORTED_IN_LAMINA, items.first { it.id == "pkg-launcher-icons" }.level)
        assertEquals(ComponentSupportLevel.UNSUPPORTED_IN_STANDARD_MODE, items.first { it.id == "pkg-system-boundary" }.level)

        val rasterTtfTheme = svgNoFontTheme.copy(
            minimumAndroidApi = 33,
            homeWallpaperPath = "/tmp/frost/assets/wallpapers/home.jpg",
            bundledFontPath = "/tmp/frost/assets/fonts/Display.ttf",
            fontRenderableOnAndroid = true,
            wallpaperRasterCompatible = true,
        )
        val okItems = evaluator.evaluatePackageComponents(rasterTtfTheme, deviceApiLevel = 35, rootEnv = RootEnvironmentType.NONE)
        assertEquals(ComponentSupportLevel.SUPPORTED_ANDROID_API, okItems.first { it.id == "pkg-android-api" }.level)
        assertEquals(ComponentSupportLevel.SUPPORTED_ANDROID_API, okItems.first { it.id == "pkg-wallpapers" }.level)
        assertEquals(ComponentSupportLevel.SUPPORTED_IN_LAMINA, okItems.first { it.id == "pkg-typography" }.level)
    }
}
