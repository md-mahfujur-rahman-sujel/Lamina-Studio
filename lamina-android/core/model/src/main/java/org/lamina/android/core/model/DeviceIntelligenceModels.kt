package org.lamina.android.core.model

import kotlinx.serialization.Serializable

@Serializable
enum class OemFamily(val displayName: String) {
    GOOGLE_PIXEL_AOSP("Google Pixel / AOSP"),
    SAMSUNG_ONE_UI("Samsung One UI"),
    XIAOMI_HYPER_OS("Xiaomi HyperOS"),
    ONEPLUS_OXYGEN_OS("OnePlus OxygenOS"),
    OPPO_COLOR_OS("Oppo ColorOS"),
    VIVO_FUNTOUCH_OS("Vivo Funtouch OS"),
    REALME_UI("Realme UI"),
    MOTOROLA("Motorola"),
    GENERIC_ANDROID("Generic Android"),
}

@Serializable
enum class FeatureSupportState(val label: String) {
    SUPPORTED("Supported"),
    PARTIALLY_SUPPORTED("Partially Supported"),
    UNSUPPORTED("Unsupported"),
    UNVERIFIED("Unverified"),
    UNKNOWN("Unknown"),
    REQUIRES_ROOT("Requires Root"),
    REQUIRES_USER_PERMISSION("Requires User Permission"),
    REQUIRES_SPECIFIC_FIRMWARE("Requires Specific Firmware"),
}

@Serializable
enum class DeviceCapabilityFeature(val id: String, val displayName: String) {
    LAUNCHER_CUSTOMIZATION("launcher_customization", "Launcher Customization"),
    SYSTEM_FONT_REPLACEMENT("system_font_replacement", "System Font Replacement"),
    RRO("rro", "Runtime Resource Overlays (RRO)"),
    BOOT_ANIMATION("boot_animation", "Boot Animation"),
    CONTROL_CENTER_COMPANION("control_center_companion", "Control Center Companion"),
    STATUS_BAR_RESOURCES("status_bar_resources", "Status Bar Resources"),
    NOTIFICATION_PRESENTATION("notification_presentation", "Notification Presentation"),
    SYSTEM_ANIMATIONS("system_animations", "System Animations"),
}

@Serializable
data class DisplayCharacteristics(
    val widthPx: Int = 1080,
    val heightPx: Int = 2400,
    val densityDpi: Int = 420,
    val refreshRateHz: Float = 60f,
)

@Serializable
data class ExpandedDeviceProfile(
    val manufacturer: String,
    val brand: String,
    val model: String,
    val deviceName: String,
    val buildFingerprint: String,
    val buildId: String,
    val androidRelease: String,
    val apiLevel: Int,
    val securityPatch: String,
    val oemFamily: OemFamily,
    val oemSoftwareVersion: String = "Unknown",
    val hardwareFeatures: List<String> = emptyList(),
    val display: DisplayCharacteristics = DisplayCharacteristics(),
)

@Serializable
data class OemFeatureAssessment(
    val feature: DeviceCapabilityFeature,
    val state: FeatureSupportState,
    val verificationTier: VerificationTier,
    val rationale: String,
    val requiredAction: String = "",
)

@Serializable
data class OemCompatibilityProfile(
    val oemFamily: OemFamily,
    val adapterName: String,
    val detectedOemVersion: String,
    val exactBuildMatched: Boolean,
    val oemRestrictionsSummary: String,
    val featureAssessments: List<OemFeatureAssessment>,
)

@Serializable
data class FirmwareCompatibilityRecord(
    val recordId: String,
    val schemaVersion: Int = 1,
    val manufacturer: String,
    val model: String,
    val firmwareFingerprint: String,
    val androidApiLevel: Int,
    val oemSoftwareVersion: String,
    val modificationPackageVersion: String,
    val testedCapabilities: Map<String, FeatureSupportState> = emptyMap(),
    val knownFailures: List<String> = emptyList(),
    val recoveryProcedures: List<String> = emptyList(),
    val requiresReviewAfterUpdate: Boolean = false,
    val sourceAttribution: String = "Lamina Device Lab",
    val updatedAtEpochMs: Long = 0L,
)

@Serializable
data class CapabilityValidationStepResult(
    val stepNumber: Int,
    val title: String,
    val passed: Boolean,
    val detail: String,
)

@Serializable
data class PreModificationValidationResult(
    val allowedToConfirm: Boolean,
    val resolvedState: FeatureSupportState,
    val matchedFirmwareRecordId: String? = null,
    val steps: List<CapabilityValidationStepResult>,
    val blockingReasons: List<String> = emptyList(),
    val recoveryProcedures: List<String> = emptyList(),
    val summary: String,
)

@Serializable
data class ModificationTestRecord(
    val deviceModel: String,
    val firmwareBuild: String,
    val androidVersion: String,
    val rootEnvironment: RootEnvironmentType,
    val modificationTested: String,
    val testResult: String,
    val recoveryResult: String,
    val knownIssues: List<String> = emptyList(),
    val testedAtEpochMs: Long = 0L,
)

@Serializable
data class DeviceCompatibilityTestReport(
    val reportId: String,
    val generatedAtEpochMs: Long,
    val deviceProfile: ExpandedDeviceProfile,
    val oemCompatibility: OemCompatibilityProfile,
    val testRecords: List<ModificationTestRecord>,
    val firmwareMonitorStatus: FirmwareUpdateMonitorState,
)

@Serializable
data class FirmwareUpdateMonitorState(
    val baselineFingerprint: String? = null,
    val currentFingerprint: String,
    val baselineOemVersion: String? = null,
    val currentOemVersion: String = "Unknown",
    val firmwareChanged: Boolean = false,
    val flaggedModificationIds: List<String> = emptyList(),
    val blockedUnsafeModificationIds: List<String> = emptyList(),
    val userConfigPreserved: Boolean = true,
    val warningMessage: String? = null,
    val lastCheckedEpochMs: Long = 0L,
)

@Serializable
enum class CommunityReviewStatus(val label: String) {
    PENDING_REVIEW("Pending Review"),
    SIGNATURE_VERIFIED_EVIDENCE("Signature Verified — Awaiting Maintainer Review"),
    APPROVED("Approved"),
    REJECTED("Rejected"),
}

@Serializable
data class CommunityCompatibilitySubmission(
    val submissionId: String,
    val schemaVersion: Int = 1,
    val submitterHandle: String,
    val sourceUrl: String,
    val firmwareRecord: FirmwareCompatibilityRecord,
    val testEvidenceSummary: String,
    val testReportSha256: String,
    val signatureAlgorithm: String = "SHA256withECDSA",
    val signatureBase64: String = "",
    val publisherKeyId: String = "",
    val includesRootModification: Boolean = false,
    val versionHistory: List<String> = emptyList(),
    val reviewStatus: CommunityReviewStatus = CommunityReviewStatus.PENDING_REVIEW,
    val autoTrustedForRoot: Boolean = false,
)

@Serializable
data class DeviceIntelligenceReport(
    val profile: ExpandedDeviceProfile,
    val oemProfile: OemCompatibilityProfile,
    val matchedFirmwareRecord: FirmwareCompatibilityRecord? = null,
    val updateMonitor: FirmwareUpdateMonitorState,
    val rootEnvironment: RootEnvironmentType,
    val communitySubmissions: List<CommunityCompatibilitySubmission> = emptyList(),
)
