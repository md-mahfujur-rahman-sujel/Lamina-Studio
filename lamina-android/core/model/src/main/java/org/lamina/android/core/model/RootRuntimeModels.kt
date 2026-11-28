package org.lamina.android.core.model

import kotlinx.serialization.Serializable

@Serializable
enum class RootAuthorizationState(val label: String) {
    UNCHECKED("Not Checked (Startup Safe)"),
    NOT_REQUESTED("Not Requested"),
    GRANTED("Explicitly Authorized"),
    DENIED("Authorization Denied"),
    REVOKED("Authorization Revoked"),
    MANAGER_REMOVED("Root Manager Removed"),
    BINARY_UNAVAILABLE("su Binary Unavailable"),
}

@Serializable
enum class SeLinuxMode(val label: String) {
    ENFORCING("Enforcing (Reporting Only)"),
    PERMISSIVE("Permissive (Reporting Only)"),
    DISABLED("Disabled (Reporting Only)"),
    UNKNOWN("Unknown (Read-Only)"),
}

@Serializable
enum class SystemModificationCategory(val label: String) {
    SYSTEM_FONT("System Font"),
    RESOURCE_OVERLAY("Runtime Resource Overlay (RRO)"),
    SYSTEM_ANIMATION("System Animation Resources & Scales"),
    BOOT_ANIMATION("Boot Animation"),
    STATUS_NAV_APPEARANCE("Status & Navigation Appearance"),
    SYSTEM_ICON_RESOURCES("System Resource Icons"),
}

@Serializable
data class FilesystemCapabilityReport(
    val dataAdbWritable: Boolean = false,
    val magiskModulesDirPresent: Boolean = false,
    val ksuModulesDirPresent: Boolean = false,
    val apatchModulesDirPresent: Boolean = false,
    val overlayCmdAvailable: Boolean = false,
    val aapt2Available: Boolean = false,
    val systemlessModuleSupported: Boolean = false,
    val freeAppStorageBytes: Long = 0L,
)

@Serializable
data class RootAdapterCompatibilityReport(
    val environment: RootEnvironmentType,
    val adapterName: String,
    val detected: Boolean,
    val versionLabel: String? = null,
    val moduleBasePath: String,
    val supportsSystemlessModules: Boolean,
    val supportsOverlayInjection: Boolean,
    val supportsSeLinuxReporting: Boolean,
    val authorizationMechanism: String,
    val compatibilitySummary: String,
)

@Serializable
data class RootCapabilityReport(
    val rootBinaryAvailable: Boolean = false,
    val rootBinaryPath: String? = null,
    val detectedManagers: List<RootEnvironmentType> = emptyList(),
    val primaryManager: RootEnvironmentType = RootEnvironmentType.NONE,
    val managerVersion: String? = null,
    val authorizationState: RootAuthorizationState = RootAuthorizationState.UNCHECKED,
    val seLinuxMode: SeLinuxMode = SeLinuxMode.UNKNOWN,
    val deviceManufacturer: String = "Unknown",
    val deviceModel: String = "Unknown",
    val androidVersionRelease: String = "Unknown",
    val apiLevel: Int = 26,
    val buildFingerprint: String = "Unknown",
    val securityPatch: String = "Unknown",
    val filesystemCapabilities: FilesystemCapabilityReport = FilesystemCapabilityReport(),
    val supportedCategories: List<SystemModificationCategory> = emptyList(),
    val blockedCategories: Map<SystemModificationCategory, String> = emptyMap(),
    val adapterReports: List<RootAdapterCompatibilityReport> = emptyList(),
    val checkedAtEpochMs: Long = 0L,
)

@Serializable
data class ModificationCompatibilityDeclaration(
    val manufacturers: List<String> = emptyList(),
    val models: List<String> = emptyList(),
    val firmwareFingerprints: List<String> = emptyList(),
    val minAndroidVersion: String = "8.0",
    val minApiLevel: Int = 26,
    val maxApiLevel: Int = 36,
    val requiredRootEnvironments: List<RootEnvironmentType> = listOf(
        RootEnvironmentType.MAGISK,
        RootEnvironmentType.KERNEL_SU,
        RootEnvironmentType.APATCH,
    ),
    val requiredResourcePackageVersions: Map<String, String> = emptyMap(),
    val requiredCapabilities: List<String> = emptyList(),
    val requireExactDeviceMatch: Boolean = true,
)

@Serializable
data class SystemFontModificationSpec(
    val familyName: String,
    val fontFiles: List<String>,
    val weightMappings: Map<Int, String> = emptyMap(),
    val targetSystemMountPath: String = "/system/fonts",
)

@Serializable
data class RroOverlayModificationSpec(
    val overlayPackageName: String,
    val targetPackage: String,
    val targetName: String? = null,
    val priority: Int = 10,
    val isStatic: Boolean = false,
    val colorResources: Map<String, String> = emptyMap(),
    val dimenResources: Map<String, String> = emptyMap(),
    val boolResources: Map<String, Boolean> = emptyMap(),
    val integerResources: Map<String, Int> = emptyMap(),
    val drawableAssetPaths: Map<String, String> = emptyMap(),
)

@Serializable
data class SystemAnimationModificationSpec(
    val profileName: String,
    val windowAnimationScale: Float = 1.0f,
    val transitionAnimationScale: Float = 1.0f,
    val animatorDurationScale: Float = 1.0f,
    val optionalFrameworkOverlay: RroOverlayModificationSpec? = null,
)

@Serializable
data class BootAnimationModificationSpec(
    val archiveRelativePath: String,
    val expectedWidthPx: Int = 1080,
    val expectedHeightPx: Int = 2400,
    val expectedFps: Int = 30,
    val maxArchiveBytes: Long = 64L * 1024L * 1024L,
    val targetInstallPath: String = "/system/product/media/bootanimation.zip",
)

@Serializable
data class StatusNavAppearanceSpec(
    val overlaySpec: RroOverlayModificationSpec,
    val notes: String = "Status/navigation metrics only; never alters keyguard auth.",
)

enum class SystemIconTargetScope(val label: String, val customizable: Boolean) {
    LAUNCHER_SHORTCUT("Launcher App Icons (Standard Mode)", true),
    ANDROID_FRAMEWORK("Android Framework Icons", true),
    SYSTEM_UI("System UI Icons", true),
    THIRD_PARTY_INTERNAL("Third-Party App Internal Icons", false),
}

@Serializable
data class SystemIconModificationSpec(
    val targetScope: SystemIconTargetScope,
    val overlaySpec: RroOverlayModificationSpec? = null,
)

@Serializable
data class DeclarativeModificationPayload(
    val fontSpec: SystemFontModificationSpec? = null,
    val overlaySpec: RroOverlayModificationSpec? = null,
    val animationSpec: SystemAnimationModificationSpec? = null,
    val bootAnimationSpec: BootAnimationModificationSpec? = null,
    val statusNavSpec: StatusNavAppearanceSpec? = null,
    val systemIconSpec: SystemIconModificationSpec? = null,
)

@Serializable
data class SystemModificationPackageManifest(
    val id: String,
    val name: String,
    val description: String,
    val version: String,
    val category: SystemModificationCategory,
    val targetResources: List<String>,
    val compatibility: ModificationCompatibilityDeclaration,
    val requiredPermissions: List<String> = emptyList(),
    val requiredStorageBytes: Long = 1024L * 1024L,
    val backupStrategy: String,
    val installationProcedure: String,
    val verificationProcedure: String,
    val removalProcedure: String,
    val rollbackProcedure: String,
    val trustedSourceId: String,
    val publisherName: String,
    val signatureAlgorithm: String = "SHA256withECDSA",
    val signatureBase64: String = "",
    val sha256Assets: Map<String, String> = emptyMap(),
    val payload: DeclarativeModificationPayload,
)

@Serializable
data class SystemModificationReference(
    val id: String,
    val category: SystemModificationCategory,
    val manifestPath: String,
    val description: String = "",
)

@Serializable
data class RootCommandRequest(
    val operationTag: String,
    val executable: String,
    val arguments: List<String> = emptyList(),
    val timeoutMs: Long = 10_000L,
    val dryRun: Boolean = false,
)

@Serializable
data class RootCommandResult(
    val operationTag: String,
    val exitCode: Int,
    val stdout: String = "",
    val stderr: String = "",
    val timedOut: Boolean = false,
    val durationMs: Long = 0L,
    val executedDryRun: Boolean = false,
) {
    val succeeded: Boolean
        get() = !timedOut && exitCode == 0
}

@Serializable
enum class ModificationExecutionStage(val label: String) {
    PLANNING("Planning"),
    VERIFYING_PACKAGE("Verifying Signature & SHA-256"),
    CHECKING_COMPATIBILITY("Checking Device Compatibility"),
    CREATING_BACKUP("Creating Pre-Install Backup"),
    STAGING_DRY_RUN("Dry-Run Validation"),
    AWAITING_CONFIRMATION("Awaiting Explicit User Confirmation"),
    INSTALLING("Applying Systemless Modification"),
    VERIFYING_POST_INSTALL("Verifying Installed State"),
    COMPLETED("Installed & Verified"),
    ROLLED_BACK("Rolled Back Cleanly"),
    FAILED_RECOVERY_NEEDED("Failed — Recovery Instructions Ready"),
}

@Serializable
data class TrustVerificationResult(
    val trusted: Boolean,
    val signatureValid: Boolean,
    val trustedSourceMatched: Boolean,
    val sha256Valid: Boolean,
    val errors: List<String> = emptyList(),
    val identityNote: String,
)

@Serializable
data class ModificationCompatibilityEvaluation(
    val compatible: Boolean,
    val matchedChecks: List<String> = emptyList(),
    val failedChecks: List<String> = emptyList(),
    val summary: String,
)

@Serializable
data class ModificationPlan(
    val planId: String,
    val manifest: SystemModificationPackageManifest,
    val rootEnvironment: RootEnvironmentType,
    val trustResult: TrustVerificationResult,
    val compatibilityResult: ModificationCompatibilityEvaluation,
    val conflicts: List<String> = emptyList(),
    val plannedSteps: List<String> = emptyList(),
    val dryRunLogs: List<String> = emptyList(),
    val backupTargetDescription: String,
    val riskAndEffectSummary: String,
    val recoveryInstructions: String,
    val executable: Boolean,
)

@Serializable
data class InstalledSystemModificationRecord(
    val modificationId: String,
    val name: String,
    val version: String,
    val category: SystemModificationCategory,
    val rootEnvironment: RootEnvironmentType,
    val systemlessModulePath: String?,
    val backupDirectoryPath: String,
    val backupManifestSha256: String,
    val enabled: Boolean = true,
    val verifiedPostInstall: Boolean = false,
    val installedAtEpochMs: Long,
    val targetResources: List<String> = emptyList(),
    val previousGlobalSettings: Map<String, String> = emptyMap(),
    val overlayPackageName: String? = null,
    val recoveryInstructions: String = "",
)

@Serializable
data class RootAuditLogEntry(
    val id: String,
    val timestampEpochMs: Long,
    val environment: RootEnvironmentType,
    val action: String,
    val targetId: String,
    val dryRun: Boolean,
    val authorizedByUser: Boolean,
    val exitCode: Int? = null,
    val outcome: String,
    val detail: String,
)

@Serializable
data class ModificationExecutionOutcome(
    val stage: ModificationExecutionStage,
    val success: Boolean,
    val summary: String,
    val errors: List<String> = emptyList(),
    val installedRecord: InstalledSystemModificationRecord? = null,
    val rolledBackOnFailure: Boolean = false,
    val recoveryInstructions: String = "",
)
