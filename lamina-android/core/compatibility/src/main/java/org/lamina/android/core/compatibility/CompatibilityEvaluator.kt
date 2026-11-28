package org.lamina.android.core.compatibility

import org.lamina.android.core.model.CompatibilityStatus
import org.lamina.android.core.model.ComponentSupportLevel
import org.lamina.android.core.model.DeviceCompatibilityReport
import org.lamina.android.core.model.DeviceHardwareInfo
import org.lamina.android.core.model.DeviceIntelligenceReport
import org.lamina.android.core.model.ExpandedDeviceProfile
import org.lamina.android.core.model.FeatureCompatibilityItem
import org.lamina.android.core.model.InstalledTheme
import org.lamina.android.core.model.RootEnvironmentType
import org.lamina.android.core.model.RootModificationCategory
import org.lamina.android.core.model.RootStudioState
import org.lamina.android.core.model.ThemeComponentSupportItem
import org.lamina.android.core.model.VerificationTier
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class CompatibilityEvaluator @Inject constructor(
    private val deviceInspector: DeviceInfoProvider,
    private val expandedInspector: ExpandedDeviceInfoProvider?,
    private val oemRegistry: OemAdapterRegistry?,
    private val firmwareStore: FirmwareCompatibilityStore?,
    private val updateMonitor: FirmwareUpdateMonitor?,
) {
    constructor(deviceInspector: DeviceInfoProvider) : this(
        deviceInspector = deviceInspector,
        expandedInspector = deviceInspector as? ExpandedDeviceInfoProvider,
        oemRegistry = null,
        firmwareStore = null,
        updateMonitor = null,
    )

    fun evaluateDeviceIntelligence(
        isDefaultLauncher: Boolean = false,
        hasNotificationAccess: Boolean = false,
        hasWriteSettings: Boolean = false,
        installedModificationIds: List<String> = emptyList(),
    ): DeviceIntelligenceReport? {
        val exp = expandedInspector ?: (deviceInspector as? ExpandedDeviceInfoProvider) ?: return null
        val registry = oemRegistry ?: return null
        val store = firmwareStore ?: return null
        val monitor = updateMonitor ?: return null

        val profile: ExpandedDeviceProfile = exp.readExpandedDeviceProfile()
        val rootEnv = exp.inspectRootEnvironmentReadOnly()
        val exactRecord = store.findExactMatch(
            manufacturer = profile.manufacturer,
            model = profile.model,
            fingerprint = profile.buildFingerprint,
        )
        val oemProfile = registry.adapterFor(profile.oemFamily).evaluateProfile(
            device = profile,
            rootEnvironment = rootEnv,
            exactBuildRecord = exactRecord,
            isDefaultLauncher = isDefaultLauncher,
            hasNotificationAccess = hasNotificationAccess,
            hasWriteSettings = hasWriteSettings,
        )
        val updateState = monitor.evaluateFirmwareTransition(profile, installedModificationIds)
        return DeviceIntelligenceReport(
            profile = profile,
            oemProfile = oemProfile,
            matchedFirmwareRecord = exactRecord,
            updateMonitor = updateState,
            rootEnvironment = rootEnv,
            communitySubmissions = store.listCommunitySubmissions(),
        )
    }
    fun evaluateDevice(declaredThemeMinApi: Int? = null): DeviceCompatibilityReport {
        val info = deviceInspector.readDeviceInfo()
        val rootEnv = deviceInspector.inspectRootEnvironmentReadOnly()
        return evaluateFromInputs(info, rootEnv, declaredThemeMinApi)
    }

    fun evaluateFromInputs(
        info: DeviceHardwareInfo,
        rootEnv: RootEnvironmentType,
        declaredThemeMinApi: Int? = null,
    ): DeviceCompatibilityReport {
        val apiCompatible = declaredThemeMinApi == null || info.apiLevel >= declaredThemeMinApi

        val items = listOf(
            FeatureCompatibilityItem(
                id = "package-runtime-v2",
                title = "Standard Theme Package v2 Importer",
                scope = "Lamina App Storage",
                status = CompatibilityStatus.SUPPORTED,
                verificationTier = VerificationTier.VALIDATED,
                explanation = "Validates manifests, extracts assets transactionally to app-private storage, and checks SHA-256 digests.",
                requiredAction = "Select a .zip package exported from Lamina Studio.",
            ),
            FeatureCompatibilityItem(
                id = "wallpaper-manager",
                title = "Home & Lock Wallpaper Assignment",
                scope = "Standard Android API",
                status = CompatibilityStatus.SUPPORTED,
                verificationTier = VerificationTier.DECLARED,
                explanation = "Uses Android WallpaperManager APIs (Android 7.0+ / API 24+) when user chooses to apply.",
                requiredAction = "Optional wallpaper action in Wallpapers screen.",
            ),
            FeatureCompatibilityItem(
                id = "in-app-preview",
                title = "Simulated Launcher, Icons & Typography Preview",
                scope = "Lamina Compose Runtime",
                status = CompatibilityStatus.SUPPORTED,
                verificationTier = VerificationTier.SIMULATED,
                explanation = "Renders icons, glassmorphism tokens, lock clock styles, and spring physics inside Lamina Android without altering OS apps.",
                requiredAction = "No special OS permissions required.",
            ),
            FeatureCompatibilityItem(
                id = "launcher-home-role",
                title = "Default Home Launcher Role",
                scope = "Android RoleManager / HOME Intent",
                status = CompatibilityStatus.REQUIRES_PERMISSION,
                verificationTier = VerificationTier.VALIDATED,
                explanation = "LaminaHomeActivity supports opt-in Default Home selection via RoleManager ROLE_HOME (Android 10+) or System Home Settings.",
                requiredAction = "Optional user selection in Android Default Home Apps.",
            ),
            FeatureCompatibilityItem(
                id = "android-widget-host",
                title = "Android AppWidgetHost & Widget Picker",
                scope = "AppWidgetManager / ACTION_APPWIDGET_BIND",
                status = CompatibilityStatus.SUPPORTED,
                verificationTier = VerificationTier.VALIDATED,
                explanation = "Hosts real third-party AppWidgetProvider views with system-mediated bind authorization, configuration activities, resize spans, and persistence.",
                requiredAction = "Approve system bind prompt when adding a widget.",
            ),
            FeatureCompatibilityItem(
                id = "system-ui-companion",
                title = "Control Center, Quick Settings Tiles & Notification Companion",
                scope = "TileService · CameraManager · Opt-In Listeners",
                status = CompatibilityStatus.REQUIRES_PERMISSION,
                verificationTier = VerificationTier.VALIDATED,
                explanation = "Direct torch & audio sliders work directly; brightness/auto-rotate require WRITE_SETTINGS; DND requires policy access; Wi-Fi/Bluetooth open official Android panels.",
                requiredAction = "Grant optional permissions in Permissions Dashboard.",
            ),
            FeatureCompatibilityItem(
                id = "system-fonts-mount",
                title = "System-Wide Font Replacement (/system/etc/fonts.xml)",
                scope = "Root / Systemless Mount",
                status = if (rootEnv == RootEnvironmentType.NONE) {
                    CompatibilityStatus.REQUIRES_ROOT
                } else {
                    CompatibilityStatus.UNVERIFIED
                },
                verificationTier = VerificationTier.UNVERIFIED,
                explanation = "Root commands are intentionally disabled in Phase 1; device build compatibility has not been verified.",
                requiredAction = "Phase 2 root integration + device testing required.",
            ),
            FeatureCompatibilityItem(
                id = "oem-systemui-rro",
                title = "SystemUI & Framework RRO Overlays",
                scope = "Android Framework",
                status = CompatibilityStatus.UNKNOWN,
                verificationTier = VerificationTier.UNVERIFIED,
                explanation = "OEM framework resource IDs and signature rules on ${info.manufacturer} ${info.model} cannot be verified without Phase 2 testing.",
                requiredAction = "Unknown until target build RRO verification.",
            ),
            FeatureCompatibilityItem(
                id = "lockscreen-auth-boundary",
                title = "Lock Screen PIN, Pattern & Biometric Auth",
                scope = "Protected Android Security Boundary",
                status = CompatibilityStatus.UNSUPPORTED,
                verificationTier = VerificationTier.DECLARED,
                explanation = "Lamina Android never weakens, bypasses, or replaces Android secure lock-screen authentication.",
                requiredAction = "Permanently disabled by security architecture.",
            ),
        )

        val rootSummary = when (rootEnv) {
            RootEnvironmentType.NONE -> "No root manager directory detected (Standard non-root mode)."
            else -> "Detected indicator for ${rootEnv.displayName} via read-only check. Root execution is disabled in Phase 1."
        }

        return DeviceCompatibilityReport(
            deviceInfo = info,
            declaredThemeMinApi = declaredThemeMinApi,
            apiCompatible = apiCompatible,
            rootEnvironment = rootEnv,
            rootAvailabilitySummary = rootSummary,
            items = items,
        )
    }

    fun buildRootStudioState(backupCount: Int): RootStudioState {
        val rootEnv = deviceInspector.inspectRootEnvironmentReadOnly()
        val categories = listOf(
            RootModificationCategory(
                id = "cat-rro",
                title = "Framework & SystemUI RRO Overlays",
                layer = "RRO Overlay",
                phaseStatus = "Phase 2 (Disabled in Phase 1)",
                summary = "Requires compiled & signed RRO APKs matching target firmware resource IDs.",
                safetyPolicy = "Requires pre-apply backup and explicit build fingerprint verification.",
            ),
            RootModificationCategory(
                id = "cat-fonts",
                title = "Systemless Font Bind-Mount",
                layer = "Systemless Module",
                phaseStatus = "Phase 2 (Disabled in Phase 1)",
                summary = "Bind-mounts validated TTF/OTF typography without modifying /system partition.",
                safetyPolicy = "Never alters Verified Boot or SELinux policies.",
            ),
            RootModificationCategory(
                id = "cat-window-anim",
                title = "WindowManager Animation Scale Hooks",
                layer = "Settings.Global",
                phaseStatus = "Phase 2 (Disabled in Phase 1)",
                summary = "Applies reversible duration scales aligned with Lamina spring curves.",
                safetyPolicy = "Reversible rollback recorded prior to any modification.",
            ),
        )

        return RootStudioState(
            rootEnvironment = rootEnv,
            rootAvailable = rootEnv != RootEnvironmentType.NONE,
            executionBlockedPhase1 = true,
            phaseNotice = "Phase 1 Read-Only Architecture: Root command execution and system partition/overlay writes are disabled. Root access is never inferred from manufacturer or model.",
            categories = categories,
            backupReadinessSummary = if (backupCount > 0) {
                "$backupCount local app snapshot(s) indexed in Room (SHA-256 verified)."
            } else {
                "No local app snapshots created yet."
            },
        )
    }

    fun evaluatePackageComponents(theme: InstalledTheme): List<ThemeComponentSupportItem> {
        val info = deviceInspector.readDeviceInfo()
        val rootEnv = deviceInspector.inspectRootEnvironmentReadOnly()
        return evaluatePackageComponents(theme, info.apiLevel, rootEnv)
    }

    fun evaluatePackageComponents(
        theme: InstalledTheme,
        deviceApiLevel: Int,
        rootEnv: RootEnvironmentType,
    ): List<ThemeComponentSupportItem> {
        val apiSupported = deviceApiLevel >= theme.minimumAndroidApi
        val apiItem = ThemeComponentSupportItem(
            id = "pkg-android-api",
            title = "Android API Compatibility",
            level = if (apiSupported) {
                ComponentSupportLevel.SUPPORTED_ANDROID_API
            } else {
                ComponentSupportLevel.UNSUPPORTED_IN_STANDARD_MODE
            },
            summary = "Package declares API ${theme.minimumAndroidApi}+; detected device API is $deviceApiLevel.",
            limitation = if (apiSupported) {
                "Meets declared minimum Android SDK version."
            } else {
                "Unsupported on this Android build (requires API ${theme.minimumAndroidApi}+)."
            },
        )

        val homeWallPath = theme.homeWallpaperPath
        val wallpaperItem = when {
            theme.isSamplePreset || homeWallPath.isNullOrBlank() -> ThemeComponentSupportItem(
                id = "pkg-wallpapers",
                title = "Home & Lock Wallpapers",
                level = ComponentSupportLevel.FALLBACK_ONLY,
                summary = "Uses synthesized in-app gradient preview.",
                limitation = "Sample preset does not bundle physical image files for Android WallpaperManager.",
            )
            theme.wallpaperRasterCompatible -> ThemeComponentSupportItem(
                id = "pkg-wallpapers",
                title = "Home & Lock Wallpapers",
                level = ComponentSupportLevel.SUPPORTED_ANDROID_API,
                summary = "Raster wallpaper image extracted (${homeWallPath.substringAfterLast('/')}).",
                limitation = "Can be applied directly via Android WallpaperManager.",
            )
            else -> ThemeComponentSupportItem(
                id = "pkg-wallpapers",
                title = "Home & Lock Wallpapers",
                level = ComponentSupportLevel.FALLBACK_ONLY,
                summary = "Vector SVG wallpaper renders inside Lamina preview.",
                limitation = "Android WallpaperManager does not accept SVG; export with raster .jpg/.png/.webp for OS wallpaper.",
            )
        }

        val fontItem = when {
            theme.fontRenderableOnAndroid && !theme.bundledFontPath.isNullOrBlank() -> ThemeComponentSupportItem(
                id = "pkg-typography",
                title = "Typography & Font (${theme.fontDescriptor.displayName})",
                level = ComponentSupportLevel.SUPPORTED_IN_LAMINA,
                summary = "Validated TTF/OTF binary renders via Android Typeface inside Lamina.",
                limitation = "System-wide /system/etc/fonts.xml replacement is unsupported in Standard Mode (Phase 4A/4B root).",
            )
            !theme.bundledFontPath.isNullOrBlank() -> ThemeComponentSupportItem(
                id = "pkg-typography",
                title = "Typography & Font (${theme.fontDescriptor.displayName})",
                level = ComponentSupportLevel.FALLBACK_ONLY,
                summary = "Font container validated, but Android Typeface requires .ttf/.otf.",
                limitation = "Falls back to Android system family (${theme.fontDescriptor.androidFallbackFamily}).",
            )
            else -> ThemeComponentSupportItem(
                id = "pkg-typography",
                title = "Typography & Font (${theme.fontDescriptor.displayName})",
                level = ComponentSupportLevel.FALLBACK_ONLY,
                summary = "No TTF/OTF font binary bundled in package.",
                limitation = "Uses Android system ${theme.fontDescriptor.androidFallbackFamily} fallback in preview.",
            )
        }

        val iconsItem = ThemeComponentSupportItem(
            id = "pkg-launcher-icons",
            title = "Launcher Layout & Icon Pack (${theme.iconPackConfig.icons.size} icons)",
            level = ComponentSupportLevel.SUPPORTED_IN_LAMINA,
            summary = "${theme.launcherConfig.gridColumns}-column grid, ${theme.iconPackConfig.maskShape} mask (${theme.launcherConfig.squircleCurvature}%).",
            limitation = "Renders in Lamina preview only. Default Android Home launcher role (Phase 2A) and third-party/SystemUI icons are unsupported.",
        )

        val motionItem = ThemeComponentSupportItem(
            id = "pkg-motion-glass",
            title = "Glass Surface & Spring Motion",
            level = ComponentSupportLevel.SUPPORTED_IN_LAMINA,
            summary = "Glass opacity ${(theme.surfaceConfig.glassOpacity * 100).toInt()}%, stiffness ${theme.animationConfig.stiffness.toInt()}.",
            limitation = "Applies inside Lamina Compose runtime; global WindowManager animation scales require Phase 2+/Root.",
        )

        val systemBoundaryItem = ThemeComponentSupportItem(
            id = "pkg-system-boundary",
            title = "SystemUI, RRO Overlays & Lock-Screen Auth",
            level = ComponentSupportLevel.UNSUPPORTED_IN_STANDARD_MODE,
            summary = if (rootEnv == RootEnvironmentType.NONE) {
                "Standard Theme Package v2 (rootRequired = false)."
            } else {
                "Root indicator (${rootEnv.displayName}) detected, but execution is disabled in Phase 1.5."
            },
            limitation = "SystemUI overlays, /system modifications, boot animations, and lock-screen PIN/biometric changes are unsupported.",
        )

        return listOf(apiItem, wallpaperItem, fontItem, iconsItem, motionItem, systemBoundaryItem)
    }
}

