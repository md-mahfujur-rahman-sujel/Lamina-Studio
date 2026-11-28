package org.lamina.android.core.compatibility

import org.lamina.android.core.model.DeviceCapabilityFeature
import org.lamina.android.core.model.ExpandedDeviceProfile
import org.lamina.android.core.model.FeatureSupportState
import org.lamina.android.core.model.FirmwareCompatibilityRecord
import org.lamina.android.core.model.OemCompatibilityProfile
import org.lamina.android.core.model.OemFamily
import org.lamina.android.core.model.OemFeatureAssessment
import org.lamina.android.core.model.RootEnvironmentType
import org.lamina.android.core.model.VerificationTier
import javax.inject.Inject
import javax.inject.Singleton

interface OemCompatibilityAdapter {
    val oemFamily: OemFamily
    val adapterName: String

    fun evaluateProfile(
        device: ExpandedDeviceProfile,
        rootEnvironment: RootEnvironmentType,
        exactBuildRecord: FirmwareCompatibilityRecord?,
        isDefaultLauncher: Boolean,
        hasNotificationAccess: Boolean,
        hasWriteSettings: Boolean,
    ): OemCompatibilityProfile
}

abstract class BaseOemCompatibilityAdapter : OemCompatibilityAdapter {
    protected abstract val oemRestrictionsSummary: String
    protected abstract val systemFontNote: String
    protected abstract val rroNote: String
    protected abstract val bootAnimationNote: String
    protected abstract val statusBarNote: String

    override fun evaluateProfile(
        device: ExpandedDeviceProfile,
        rootEnvironment: RootEnvironmentType,
        exactBuildRecord: FirmwareCompatibilityRecord?,
        isDefaultLauncher: Boolean,
        hasNotificationAccess: Boolean,
        hasWriteSettings: Boolean,
    ): OemCompatibilityProfile {
        val exactMatch = exactBuildRecord != null &&
            exactBuildRecord.firmwareFingerprint == device.buildFingerprint &&
            !exactBuildRecord.requiresReviewAfterUpdate

        val hasRoot = rootEnvironment == RootEnvironmentType.MAGISK ||
            rootEnvironment == RootEnvironmentType.KERNEL_SU ||
            rootEnvironment == RootEnvironmentType.APATCH

        val assessments = DeviceCapabilityFeature.entries.map { feature ->
            val recordedState = if (exactMatch) {
                exactBuildRecord?.testedCapabilities?.get(feature.id)
            } else {
                null
            }

            if (recordedState != null) {
                OemFeatureAssessment(
                    feature = feature,
                    state = recordedState,
                    verificationTier = VerificationTier.DEVICE_TESTED,
                    rationale = "Verified in firmware record ${exactBuildRecord!!.recordId} for ${device.model} (${device.buildId}).",
                    requiredAction = if (recordedState == FeatureSupportState.SUPPORTED) {
                        "Verified for this exact firmware build."
                    } else {
                        "See firmware record constraints."
                    },
                )
            } else {
                evaluateFeatureBaseline(
                    feature = feature,
                    device = device,
                    rootEnvironment = rootEnvironment,
                    hasRoot = hasRoot,
                    isDefaultLauncher = isDefaultLauncher,
                    hasNotificationAccess = hasNotificationAccess,
                    hasWriteSettings = hasWriteSettings,
                )
            }
        }

        return OemCompatibilityProfile(
            oemFamily = oemFamily,
            adapterName = adapterName,
            detectedOemVersion = device.oemSoftwareVersion,
            exactBuildMatched = exactMatch,
            oemRestrictionsSummary = oemRestrictionsSummary,
            featureAssessments = assessments,
        )
    }

    protected open fun evaluateFeatureBaseline(
        feature: DeviceCapabilityFeature,
        device: ExpandedDeviceProfile,
        rootEnvironment: RootEnvironmentType,
        hasRoot: Boolean,
        isDefaultLauncher: Boolean,
        hasNotificationAccess: Boolean,
        hasWriteSettings: Boolean,
    ): OemFeatureAssessment = when (feature) {
        DeviceCapabilityFeature.LAUNCHER_CUSTOMIZATION -> OemFeatureAssessment(
            feature = feature,
            state = if (isDefaultLauncher) FeatureSupportState.SUPPORTED else FeatureSupportState.REQUIRES_USER_PERMISSION,
            verificationTier = VerificationTier.VALIDATED,
            rationale = if (isDefaultLauncher) {
                "Lamina Launcher is active as default Home app on ${device.oemSoftwareVersion}."
            } else {
                "LaminaHomeActivity supports ROLE_HOME / Home intent selection without modifying the stock launcher."
            },
            requiredAction = if (isDefaultLauncher) "" else "Select Lamina in Android Default Home Apps.",
        )

        DeviceCapabilityFeature.CONTROL_CENTER_COMPANION -> OemFeatureAssessment(
            feature = feature,
            state = if (hasWriteSettings) FeatureSupportState.PARTIALLY_SUPPORTED else FeatureSupportState.REQUIRES_USER_PERMISSION,
            verificationTier = VerificationTier.VALIDATED,
            rationale = "Companion surface + Quick Settings tiles operate cleanly; brightness/rotation sliders require WRITE_SETTINGS, and OEM stock Control Center remains untouched.",
            requiredAction = if (hasWriteSettings) "Optional QS tiles available." else "Grant WRITE_SETTINGS for direct brightness control.",
        )

        DeviceCapabilityFeature.NOTIFICATION_PRESENTATION -> OemFeatureAssessment(
            feature = feature,
            state = if (hasNotificationAccess) FeatureSupportState.PARTIALLY_SUPPORTED else FeatureSupportState.REQUIRES_USER_PERMISSION,
            verificationTier = VerificationTier.VALIDATED,
            rationale = "Renders notifications in Lamina companion surface when NotificationListenerService is enabled; does not replace OEM system shade.",
            requiredAction = if (hasNotificationAccess) "" else "Enable Notification Access in Android Settings.",
        )

        DeviceCapabilityFeature.SYSTEM_FONT_REPLACEMENT -> OemFeatureAssessment(
            feature = feature,
            state = when {
                !hasRoot -> FeatureSupportState.REQUIRES_ROOT
                else -> FeatureSupportState.UNVERIFIED
            },
            verificationTier = VerificationTier.UNVERIFIED,
            rationale = systemFontNote,
            requiredAction = if (!hasRoot) "Requires verified Magisk/KernelSU/APatch root + exact build check." else "Run Root Studio dry-run + signed SFNT verification.",
        )

        DeviceCapabilityFeature.RRO -> OemFeatureAssessment(
            feature = feature,
            state = when {
                device.apiLevel < 29 -> FeatureSupportState.REQUIRES_SPECIFIC_FIRMWARE
                !hasRoot -> FeatureSupportState.REQUIRES_ROOT
                else -> FeatureSupportState.UNVERIFIED
            },
            verificationTier = VerificationTier.UNVERIFIED,
            rationale = rroNote,
            requiredAction = "Requires exact build fingerprint verification and signed RRO APK.",
        )

        DeviceCapabilityFeature.BOOT_ANIMATION -> OemFeatureAssessment(
            feature = feature,
            state = if (!hasRoot) FeatureSupportState.REQUIRES_ROOT else FeatureSupportState.UNVERIFIED,
            verificationTier = VerificationTier.UNVERIFIED,
            rationale = bootAnimationNote,
            requiredAction = "Requires STORE-compressed bootanimation.zip and pre-install backup.",
        )

        DeviceCapabilityFeature.STATUS_BAR_RESOURCES -> OemFeatureAssessment(
            feature = feature,
            state = if (!hasRoot) FeatureSupportState.REQUIRES_ROOT else FeatureSupportState.UNKNOWN,
            verificationTier = VerificationTier.UNVERIFIED,
            rationale = statusBarNote,
            requiredAction = "Unknown until target build SystemUI resource IDs are tested.",
        )

        DeviceCapabilityFeature.SYSTEM_ANIMATIONS -> OemFeatureAssessment(
            feature = feature,
            state = if (!hasRoot) FeatureSupportState.REQUIRES_ROOT else FeatureSupportState.PARTIALLY_SUPPORTED,
            verificationTier = if (hasRoot) VerificationTier.DECLARED else VerificationTier.UNVERIFIED,
            rationale = "Launcher spring physics work in Standard Mode; global Settings.Global window/transition scales require authorized root or ADB WRITE_SECURE_SETTINGS.",
            requiredAction = if (!hasRoot) "Authorize root or use Lamina Launcher motion presets." else "Preview reversible Settings.Global scale profile.",
        )
    }
}

@Singleton
class GooglePixelAospAdapter @Inject constructor() : BaseOemCompatibilityAdapter() {
    override val oemFamily = OemFamily.GOOGLE_PIXEL_AOSP
    override val adapterName = "Google Pixel / AOSP Adapter"
    override val oemRestrictionsSummary =
        "Near-canonical AOSP SystemUI and RRO overlayable resources, though exact build fingerprint and API level checks remain mandatory."
    override val systemFontNote = "AOSP /system/fonts bind-mounts via Magisk/KernelSU/APatch when signed SFNT package matches."
    override val rroNote = "Supports dynamic non-static RRO targeting verified SystemUI overlayables on API 29+."
    override val bootAnimationNote = "Targets /system/product/media/bootanimation.zip via systemless mount."
    override val statusBarNote = "Standard AOSP SystemUI metrics; verify per-QPR security patch."
}

@Singleton
class SamsungOneUiAdapter @Inject constructor() : BaseOemCompatibilityAdapter() {
    override val oemFamily = OemFamily.SAMSUNG_ONE_UI
    override val adapterName = "Samsung One UI Adapter"
    override val oemRestrictionsSummary =
        "Samsung One UI uses proprietary SystemUI resource namespaces, Knox warranty/security boundaries, and custom .qmg boot media on stock builds."
    override val systemFontNote = "One UI uses custom font layout paths; stock .qmg/OEM packages differ from AOSP Roboto mapping."
    override val rroNote = "One UI SystemUI overlays require One UI-specific overlayable resource names; AOSP RROs are blocked unless build-verified."
    override val bootAnimationNote = "Many Samsung builds expect proprietary .qmg boot media rather than standard bootanimation.zip."
    override val statusBarNote = "Samsung QuickStar / One UI SystemUI structures differ per One UI major release."
}

@Singleton
class XiaomiHyperOsAdapter @Inject constructor() : BaseOemCompatibilityAdapter() {
    override val oemFamily = OemFamily.XIAOMI_HYPER_OS
    override val adapterName = "Xiaomi HyperOS Adapter"
    override val oemRestrictionsSummary =
        "HyperOS enforces strict OEM theme signature verification, miui/hyperos font tables, and background execution restrictions for companion tiles."
    override val systemFontNote = "HyperOS uses MiSans / Miui-specific font fallback tables; verify font mount on exact HyperOS build."
    override val rroNote = "HyperOS SystemUI uses MIUI/HyperOS resource IDs; standard AOSP RRO targets are unverified."
    override val bootAnimationNote = "HyperOS typically supports standard bootanimation.zip at /product/media/bootanimation.zip on rooted builds."
    override val statusBarNote = "HyperOS Control Center & status bar layouts differ significantly from AOSP."
}

@Singleton
class OnePlusOxygenOsAdapter @Inject constructor() : BaseOemCompatibilityAdapter() {
    override val oemFamily = OemFamily.ONEPLUS_OXYGEN_OS
    override val adapterName = "OnePlus OxygenOS Adapter"
    override val oemRestrictionsSummary =
        "Modern OxygenOS shares OPlus framework extensions; regional firmware (IN/EU/NA/CN) exposes distinct resource identifiers."
    override val systemFontNote = "OPlus font manager uses /system/fonts plus OPlus Sans overrides; verify exact build."
    override val rroNote = "Requires OxygenOS/OPlus-specific overlay targets per regional build fingerprint."
    override val bootAnimationNote = "OPlus media partitions vary by model generation; verify exact bootanimation path."
    override val statusBarNote = "OxygenOS status bar & Shelf integrations vary across OxygenOS 13–15 builds."
}

@Singleton
class OppoColorOsAdapter @Inject constructor() : BaseOemCompatibilityAdapter() {
    override val oemFamily = OemFamily.OPPO_COLOR_OS
    override val adapterName = "Oppo ColorOS Adapter"
    override val oemRestrictionsSummary =
        "ColorOS utilizes OPlus framework extensions, strict autostart rules for companion services, and region-specific SystemUI packages."
    override val systemFontNote = "ColorOS font engine separates theme-store fonts from /system/fonts; requires build verification."
    override val rroNote = "OPlus ColorOS SystemUI resources differ from AOSP; unverified until tested on exact build."
    override val bootAnimationNote = "ColorOS media paths vary between /my_product/media and /product/media."
    override val statusBarNote = "ColorOS Quick Settings & status bar drawables require ColorOS-matched overlays."
}

@Singleton
class VivoFuntouchOsAdapter @Inject constructor() : BaseOemCompatibilityAdapter() {
    override val oemFamily = OemFamily.VIVO_FUNTOUCH_OS
    override val adapterName = "Vivo Funtouch OS Adapter"
    override val oemRestrictionsSummary =
        "Funtouch OS / OriginOS applies strict OEM signing and protected SystemUI overlays; never assume compatibility without build testing."
    override val systemFontNote = "Vivo framework includes custom iTheme font hooks; requires exact build validation."
    override val rroNote = "Vivo SystemUI overlays frequently fail on unverified builds due to OEM resource stripping."
    override val bootAnimationNote = "Boot media format and partition vary across Vivo/iQOO series."
    override val statusBarNote = "Vivo status bar resources require Funtouch-specific testing."
}

@Singleton
class RealmeUiAdapter @Inject constructor() : BaseOemCompatibilityAdapter() {
    override val oemFamily = OemFamily.REALME_UI
    override val adapterName = "Realme UI Adapter"
    override val oemRestrictionsSummary =
        "Realme UI runs on OPlus architecture with Realme-specific overlayables and aggressive battery optimization on companion services."
    override val systemFontNote = "Realme UI font fallbacks share OPlus tables; verify per build."
    override val rroNote = "Requires Realme UI build-specific overlayable checks."
    override val bootAnimationNote = "Media partition paths vary by Realme firmware version."
    override val statusBarNote = "Realme UI status bar metrics differ from stock AOSP."
}

@Singleton
class MotorolaAdapter @Inject constructor() : BaseOemCompatibilityAdapter() {
    override val oemFamily = OemFamily.MOTOROLA
    override val adapterName = "Motorola Adapter"
    override val oemRestrictionsSummary =
        "Motorola Hello UI / MyUX stays relatively close to AOSP, with Motorola-specific Moto Actions & Peek/Lock customizations."
    override val systemFontNote = "Near-AOSP font paths; verify signed SFNT package against device build."
    override val rroNote = "Closer to AOSP RRO structure, still requires exact build verification."
    override val bootAnimationNote = "Motorola boot media paths vary between carrier and retail SKUs."
    override val statusBarNote = "Mostly AOSP-aligned status bar metrics; verify per firmware build."
}

@Singleton
class GenericAndroidAdapter @Inject constructor() : BaseOemCompatibilityAdapter() {
    override val oemFamily = OemFamily.GENERIC_ANDROID
    override val adapterName = "Generic Android Adapter"
    override val oemRestrictionsSummary =
        "Unclassified vendor firmware: Lamina treats all system-level modifications as Unknown/Unverified until a device-tested firmware profile exists."
    override val systemFontNote = "Vendor font table unknown; dry-run & exact build testing required."
    override val rroNote = "Target OEM overlayables unknown; RROs blocked until exact firmware verification."
    override val bootAnimationNote = "Boot animation path unverified on generic vendor firmware."
    override val statusBarNote = "SystemUI resource identifiers unknown on unclassified firmware."
}

@Singleton
class OemAdapterRegistry @Inject constructor(
    pixel: GooglePixelAospAdapter,
    samsung: SamsungOneUiAdapter,
    xiaomi: XiaomiHyperOsAdapter,
    onePlus: OnePlusOxygenOsAdapter,
    oppo: OppoColorOsAdapter,
    vivo: VivoFuntouchOsAdapter,
    realme: RealmeUiAdapter,
    motorola: MotorolaAdapter,
    generic: GenericAndroidAdapter,
) {
    private val adapters: Map<OemFamily, OemCompatibilityAdapter> = mapOf(
        OemFamily.GOOGLE_PIXEL_AOSP to pixel,
        OemFamily.SAMSUNG_ONE_UI to samsung,
        OemFamily.XIAOMI_HYPER_OS to xiaomi,
        OemFamily.ONEPLUS_OXYGEN_OS to onePlus,
        OemFamily.OPPO_COLOR_OS to oppo,
        OemFamily.VIVO_FUNTOUCH_OS to vivo,
        OemFamily.REALME_UI to realme,
        OemFamily.MOTOROLA to motorola,
        OemFamily.GENERIC_ANDROID to generic,
    )

    fun adapterFor(oemFamily: OemFamily): OemCompatibilityAdapter =
        adapters[oemFamily] ?: adapters.getValue(OemFamily.GENERIC_ANDROID)

    fun allAdapters(): List<OemCompatibilityAdapter> = OemFamily.entries.map { adapterFor(it) }
}
