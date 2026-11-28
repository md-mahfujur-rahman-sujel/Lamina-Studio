package org.lamina.android.core.model

enum class CompatibilityStatus(val label: String) {
    SUPPORTED("Supported"),
    PARTIAL("Partial Support"),
    REQUIRES_PERMISSION("Requires Permission"),
    REQUIRES_ROOT("Requires Root"),
    DEVICE_SPECIFIC("Device-Specific"),
    UNVERIFIED("Unverified"),
    UNKNOWN("Unknown"),
    UNSUPPORTED("Unsupported"),
}

enum class VerificationTier(val label: String) {
    SIMULATED("Simulated"),
    DECLARED("Declared"),
    VALIDATED("Validated"),
    DEVICE_TESTED("Device-Tested"),
    UNVERIFIED("Unverified"),
}

enum class RootEnvironmentType(val displayName: String) {
    NONE("Not Detected / Standard Mode"),
    MAGISK("Magisk (Inspect Only)"),
    KERNEL_SU("KernelSU (Inspect Only)"),
    APATCH("APatch (Inspect Only)"),
    UNKNOWN_SU("Unknown su Binary (Unverified)"),
}

enum class ThemeLifecycleState(val label: String) {
    IMPORTED("Imported (Staged & Validated)"),
    INSTALLED("Installed (App Storage)"),
    ACTIVE_IN_LAMINA("Active in Lamina"),
    APPLIED_TO_ANDROID_RESOURCE("Applied to Android Resource"),
}

data class InstalledTheme(
    val packageId: String,
    val name: String,
    val version: String,
    val category: String,
    val author: String,
    val description: String,
    val appearance: String,
    val minimumAndroidApi: Int,
    val verificationTier: VerificationTier,
    val compatibilityLabel: String,
    val installRootPath: String,
    val homeWallpaperPath: String?,
    val lockWallpaperPath: String?,
    val bundledFontPath: String?,
    val verifiedAssetCount: Int,
    val unsignedIntegrityNote: String,
    val isFavorite: Boolean,
    val isActive: Boolean,
    val isSamplePreset: Boolean,
    val installedAtEpochMs: Long,
    val launcherConfig: LauncherConfig,
    val surfaceConfig: SurfaceConfig,
    val typographyConfig: TypographyConfig,
    val animationConfig: AnimationConfig,
    val iconPackConfig: IconPackConfig,
    val fontDescriptor: FontDescriptor,
    val compatibilityConfig: CompatibilityConfig,
    val lifecycleState: ThemeLifecycleState = if (isActive) {
        ThemeLifecycleState.ACTIVE_IN_LAMINA
    } else {
        ThemeLifecycleState.INSTALLED
    },
    val androidAppliedResources: List<String> = emptyList(),
    val fontRenderableOnAndroid: Boolean = false,
    val fontCompatibilityNote: String = "",
    val wallpaperRasterCompatible: Boolean = false,
)

data class DeviceHardwareInfo(
    val manufacturer: String,
    val model: String,
    val androidVersionRelease: String,
    val apiLevel: Int,
    val buildFingerprint: String,
    val securityPatch: String,
    val isRealDeviceData: Boolean = true,
)

data class FeatureCompatibilityItem(
    val id: String,
    val title: String,
    val scope: String,
    val status: CompatibilityStatus,
    val verificationTier: VerificationTier,
    val explanation: String,
    val requiredAction: String,
)

data class DeviceCompatibilityReport(
    val deviceInfo: DeviceHardwareInfo,
    val declaredThemeMinApi: Int?,
    val apiCompatible: Boolean,
    val rootEnvironment: RootEnvironmentType,
    val rootAvailabilitySummary: String,
    val items: List<FeatureCompatibilityItem>,
)

data class RootModificationCategory(
    val id: String,
    val title: String,
    val layer: String,
    val phaseStatus: String,
    val summary: String,
    val safetyPolicy: String,
)

data class RootStudioState(
    val rootEnvironment: RootEnvironmentType,
    val rootAvailable: Boolean,
    val executionBlockedPhase1: Boolean = false,
    val phaseNotice: String,
    val categories: List<RootModificationCategory>,
    val backupReadinessSummary: String,
    val capabilityReport: RootCapabilityReport? = null,
    val installedModifications: List<InstalledSystemModificationRecord> = emptyList(),
    val auditLogs: List<RootAuditLogEntry> = emptyList(),
)

data class BackupRecord(
    val id: String,
    val label: String,
    val createdAtEpochMs: Long,
    val activePackageId: String?,
    val activeThemeName: String,
    val sha256Hex: String,
    val scopeNote: String,
    val serializedPayloadJson: String,
)

data class OperationLogEntry(
    val id: Long = 0,
    val timestampEpochMs: Long,
    val category: String,
    val message: String,
    val severity: String,
)

data class LaminaAppSettings(
    val onboardingCompleted: Boolean = false,
    val darkModeOverride: String = "system",
    val reducedTransparency: Boolean = false,
    val reducedMotion: Boolean = false,
    val autoVerifySha256OnPreview: Boolean = true,
)

enum class ComponentSupportLevel(val label: String) {
    SUPPORTED_ANDROID_API("Supported (Android API)"),
    SUPPORTED_IN_LAMINA("Supported (In-App Preview)"),
    FALLBACK_ONLY("Fallback Only"),
    UNSUPPORTED_IN_STANDARD_MODE("Unsupported"),
}

data class ThemeComponentSupportItem(
    val id: String,
    val title: String,
    val level: ComponentSupportLevel,
    val summary: String,
    val limitation: String,
)

