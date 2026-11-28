package org.lamina.android.core.compatibility

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.lamina.android.core.model.CapabilityValidationStepResult
import org.lamina.android.core.model.CommunityCompatibilitySubmission
import org.lamina.android.core.model.CommunityReviewStatus
import org.lamina.android.core.model.DeviceCapabilityFeature
import org.lamina.android.core.model.DeviceCompatibilityTestReport
import org.lamina.android.core.model.ExpandedDeviceProfile
import org.lamina.android.core.model.FeatureSupportState
import org.lamina.android.core.model.FirmwareCompatibilityRecord
import org.lamina.android.core.model.FirmwareUpdateMonitorState
import org.lamina.android.core.model.ModificationCompatibilityDeclaration
import org.lamina.android.core.model.ModificationTestRecord
import org.lamina.android.core.model.OemCompatibilityProfile
import org.lamina.android.core.model.PreModificationValidationResult
import org.lamina.android.core.model.RootEnvironmentType
import org.lamina.android.core.model.SystemModificationCategory
import org.lamina.android.core.model.SystemModificationPackageManifest
import org.lamina.android.core.runtime.Sha256IntegrityChecker
import java.io.File
import java.security.KeyFactory
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import java.util.Base64
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

interface FirmwareCompatibilityStore {
    fun listRecords(): List<FirmwareCompatibilityRecord>
    fun findExactMatch(
        manufacturer: String,
        model: String,
        fingerprint: String,
        modificationPackageVersion: String? = null,
    ): FirmwareCompatibilityRecord?
    fun upsertRecord(record: FirmwareCompatibilityRecord)
    fun markRecordsRequiringReviewForPreviousFingerprint(previousFingerprint: String): List<String>
    fun readUpdateBaseline(): Pair<String, String>?
    fun writeUpdateBaseline(fingerprint: String, oemVersion: String)
    fun listCommunitySubmissions(): List<CommunityCompatibilitySubmission>
    fun saveCommunitySubmission(submission: CommunityCompatibilitySubmission)
}

@Singleton
class FileFirmwareCompatibilityDatabase(
    private val storageDir: File,
) : FirmwareCompatibilityStore {

    @Inject
    constructor(@ApplicationContext context: Context) : this(File(context.filesDir, "device_intelligence"))

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = true
    }

    init {
        storageDir.mkdirs()
    }

    private val dbFile = File(storageDir, "firmware_compatibility_db_v1.json")
    private val baselineFile = File(storageDir, "firmware_baseline_v1.json")
    private val communityFile = File(storageDir, "community_submissions_v1.json")

    @Volatile
    private var recordsCache: MutableList<FirmwareCompatibilityRecord> = loadOrSeedRecords()

    @Volatile
    private var communityCache: MutableList<CommunityCompatibilitySubmission> = loadCommunitySubmissions()

    override fun listRecords(): List<FirmwareCompatibilityRecord> = recordsCache.toList()

    /**
     * Never generalizes across a manufacturer's entire device range:
     * requires exact manufacturer, exact model, AND exact build fingerprint match.
     */
    override fun findExactMatch(
        manufacturer: String,
        model: String,
        fingerprint: String,
        modificationPackageVersion: String?,
    ): FirmwareCompatibilityRecord? = recordsCache.firstOrNull { rec ->
        rec.manufacturer.equals(manufacturer, ignoreCase = true) &&
            rec.model.equals(model, ignoreCase = true) &&
            rec.firmwareFingerprint == fingerprint &&
            (modificationPackageVersion == null || rec.modificationPackageVersion == modificationPackageVersion)
    }

    override fun upsertRecord(record: FirmwareCompatibilityRecord) {
        recordsCache.removeAll { it.recordId == record.recordId }
        recordsCache.add(0, record)
        persistRecords()
    }

    override fun markRecordsRequiringReviewForPreviousFingerprint(previousFingerprint: String): List<String> {
        val affected = mutableListOf<String>()
        recordsCache = recordsCache.map { rec ->
            if (rec.firmwareFingerprint == previousFingerprint && !rec.requiresReviewAfterUpdate) {
                affected.add(rec.recordId)
                rec.copy(requiresReviewAfterUpdate = true, updatedAtEpochMs = System.currentTimeMillis())
            } else {
                rec
            }
        }.toMutableList()
        if (affected.isNotEmpty()) persistRecords()
        return affected
    }

    override fun readUpdateBaseline(): Pair<String, String>? {
        if (!baselineFile.exists()) return null
        return runCatching {
            val map = json.decodeFromString<Map<String, String>>(baselineFile.readText())
            val fp = map["fingerprint"] ?: return@runCatching null
            val oem = map["oemVersion"] ?: "Unknown"
            fp to oem
        }.getOrNull()
    }

    override fun writeUpdateBaseline(fingerprint: String, oemVersion: String) {
        runCatching {
            baselineFile.writeText(
                json.encodeToString(mapOf("fingerprint" to fingerprint, "oemVersion" to oemVersion)),
            )
        }
    }

    override fun listCommunitySubmissions(): List<CommunityCompatibilitySubmission> = communityCache.toList()

    override fun saveCommunitySubmission(submission: CommunityCompatibilitySubmission) {
        communityCache.removeAll { it.submissionId == submission.submissionId }
        communityCache.add(0, submission)
        runCatching {
            communityFile.writeText(json.encodeToString(communityCache))
        }
    }

    private fun loadOrSeedRecords(): MutableList<FirmwareCompatibilityRecord> {
        if (dbFile.exists()) {
            val loaded = runCatching {
                json.decodeFromString<List<FirmwareCompatibilityRecord>>(dbFile.readText())
            }.getOrNull()
            if (loaded != null) {
                val verified = loaded.filterNot {
                    it.recordId in LEGACY_UNVERIFIED_SEED_IDS || it.sourceAttribution == "Lamina Reference Hardware Lab"
                }
                if (verified.size != loaded.size) runCatching { dbFile.writeText(json.encodeToString(verified)) }
                return verified.toMutableList()
            }
        }
        // Compatibility records are written only after a real test/review. Never seed
        // device builds that could be mistaken for verified hardware results.
        return mutableListOf()
    }

    private fun loadCommunitySubmissions(): MutableList<CommunityCompatibilitySubmission> {
        if (!communityFile.exists()) return mutableListOf()
        return runCatching {
            json.decodeFromString<List<CommunityCompatibilitySubmission>>(communityFile.readText()).toMutableList()
        }.getOrDefault(mutableListOf())
    }

    private fun persistRecords() {
        runCatching { dbFile.writeText(json.encodeToString(recordsCache)) }
    }

    companion object {
        private val LEGACY_UNVERIFIED_SEED_IDS = setOf("fw-pixel9pro-ap3a", "fw-s24ultra-oneui7")

        fun createForTesting(dir: File): FileFirmwareCompatibilityDatabase = FileFirmwareCompatibilityDatabase(dir)
    }
}

/**
 * Monitors Android/OEM firmware fingerprint transitions across boots/updates.
 * Marks previously tested records as requiring review, blocks unsafe modifications,
 * and preserves existing user configuration cleanly.
 */
@Singleton
class FirmwareUpdateMonitor @Inject constructor(
    private val store: FirmwareCompatibilityStore,
) {
    fun evaluateFirmwareTransition(
        profile: ExpandedDeviceProfile,
        installedModificationIds: List<String> = emptyList(),
    ): FirmwareUpdateMonitorState {
        val previous = store.readUpdateBaseline()
        val now = System.currentTimeMillis()
        if (previous == null) {
            store.writeUpdateBaseline(profile.buildFingerprint, profile.oemSoftwareVersion)
            return FirmwareUpdateMonitorState(
                baselineFingerprint = profile.buildFingerprint,
                currentFingerprint = profile.buildFingerprint,
                baselineOemVersion = profile.oemSoftwareVersion,
                currentOemVersion = profile.oemSoftwareVersion,
                firmwareChanged = false,
                userConfigPreserved = true,
                lastCheckedEpochMs = now,
            )
        }

        val (prevFp, prevOem) = previous
        if (prevFp == profile.buildFingerprint) {
            return FirmwareUpdateMonitorState(
                baselineFingerprint = prevFp,
                currentFingerprint = profile.buildFingerprint,
                baselineOemVersion = prevOem,
                currentOemVersion = profile.oemSoftwareVersion,
                firmwareChanged = false,
                userConfigPreserved = true,
                lastCheckedEpochMs = now,
            )
        }

        // Firmware changed! Mark prior build's tested compatibility records as requiring review.
        store.markRecordsRequiringReviewForPreviousFingerprint(prevFp)

        return FirmwareUpdateMonitorState(
            baselineFingerprint = prevFp,
            currentFingerprint = profile.buildFingerprint,
            baselineOemVersion = prevOem,
            currentOemVersion = profile.oemSoftwareVersion,
            firmwareChanged = true,
            flaggedModificationIds = installedModificationIds,
            blockedUnsafeModificationIds = installedModificationIds,
            userConfigPreserved = true,
            warningMessage = "Firmware update detected (${profile.buildId}). Previously tested system modifications are marked for review and blocked until revalidated; your theme configuration is preserved.",
            lastCheckedEpochMs = now,
        )
    }

    fun acknowledgeRevalidatedBaseline(profile: ExpandedDeviceProfile) {
        store.writeUpdateBaseline(profile.buildFingerprint, profile.oemSoftwareVersion)
    }
}

/**
 * Enforces the 9-step Pre-Modification Capability Validation workflow.
 * Unknown compatibility NEVER becomes automatic approval.
 */
@Singleton
class PreModificationCapabilityValidator @Inject constructor(
    private val deviceInspector: ExpandedDeviceInfoProvider,
    private val oemRegistry: OemAdapterRegistry,
    private val firmwareStore: FirmwareCompatibilityStore,
    private val updateMonitor: FirmwareUpdateMonitor,
) {
    fun validate9Step(
        manifest: SystemModificationPackageManifest,
        rootAuthorized: Boolean,
        backupReady: Boolean,
        integrityVerified: Boolean,
        userConfirmed: Boolean,
    ): PreModificationValidationResult {
        val steps = mutableListOf<CapabilityValidationStepResult>()
        val blockers = mutableListOf<String>()

        // 1. Inspect the device
        val profile = deviceInspector.readExpandedDeviceProfile()
        val rootEnv = deviceInspector.inspectRootEnvironmentReadOnly()
        steps += CapabilityValidationStepResult(
            1,
            "Inspect Device",
            true,
            "${profile.manufacturer} ${profile.model} (${profile.oemFamily.displayName}, API ${profile.apiLevel})",
        )

        // 2. Identify the exact build
        val updateState = updateMonitor.evaluateFirmwareTransition(profile, listOf(manifest.id))
        val exactRecord = firmwareStore.findExactMatch(
            manufacturer = profile.manufacturer,
            model = profile.model,
            fingerprint = profile.buildFingerprint,
        )
        val buildKnownAndFresh = exactRecord != null && !exactRecord.requiresReviewAfterUpdate && !updateState.firmwareChanged
        steps += CapabilityValidationStepResult(
            2,
            "Identify Exact Build",
            buildKnownAndFresh,
            when {
                updateState.firmwareChanged -> "Firmware changed since baseline (${profile.buildFingerprint}); review required."
                exactRecord == null -> "No tested firmware record found for ${profile.buildFingerprint}."
                exactRecord.requiresReviewAfterUpdate -> "Record ${exactRecord.recordId} marked as requiring review."
                else -> "Matched exact firmware record ${exactRecord.recordId}."
            },
        )
        if (!buildKnownAndFresh) {
            blockers += "Exact firmware build (${profile.buildFingerprint}) is unverified/unknown or pending post-update review; unknown compatibility is never auto-approved."
        }

        // 3. Retrieve modification requirements
        val compat: ModificationCompatibilityDeclaration = manifest.compatibility
        val reqMatch = profile.apiLevel in compat.minApiLevel..compat.maxApiLevel &&
            (!compat.requireExactDeviceMatch ||
                (compat.manufacturers.any { it.equals(profile.manufacturer, ignoreCase = true) } &&
                    compat.models.any { it.equals(profile.model, ignoreCase = true) } &&
                    compat.firmwareFingerprints.any { it == profile.buildFingerprint }))
        steps += CapabilityValidationStepResult(
            3,
            "Retrieve Modification Requirements",
            reqMatch,
            if (reqMatch) "Package requirements match ${profile.model} API ${profile.apiLevel}."
            else "Package does not declare exact verified support for ${profile.model} / ${profile.buildFingerprint}.",
        )
        if (!reqMatch) blockers += "Modification requirements do not match this exact device/firmware."

        // 4. Compare required capabilities via OEM adapter
        val oemProfile = oemRegistry.adapterFor(profile.oemFamily).evaluateProfile(
            device = profile,
            rootEnvironment = rootEnv,
            exactBuildRecord = exactRecord,
            isDefaultLauncher = true,
            hasNotificationAccess = false,
            hasWriteSettings = false,
        )
        val mappedFeature = categoryToFeature(manifest.category)
        val featureAssess = oemProfile.featureAssessments.firstOrNull { it.feature == mappedFeature }
        val capabilityAllowed = featureAssess != null &&
            featureAssess.state != FeatureSupportState.UNSUPPORTED &&
            featureAssess.state != FeatureSupportState.UNKNOWN &&
            featureAssess.state != FeatureSupportState.UNVERIFIED &&
            featureAssess.state != FeatureSupportState.REQUIRES_SPECIFIC_FIRMWARE
        steps += CapabilityValidationStepResult(
            4,
            "Compare Required Capabilities",
            capabilityAllowed,
            "${mappedFeature.displayName}: ${featureAssess?.state?.label ?: "Unknown"} (${featureAssess?.rationale ?: ""})",
        )
        if (!capabilityAllowed) {
            blockers += "Feature ${mappedFeature.displayName} is ${featureAssess?.state?.label ?: "Unknown"} on this build."
        }

        // 5. Verify root availability where applicable
        val rootOk = rootEnv != RootEnvironmentType.NONE &&
            rootEnv != RootEnvironmentType.UNKNOWN_SU &&
            rootAuthorized
        steps += CapabilityValidationStepResult(
            5,
            "Verify Root Availability",
            rootOk,
            if (rootOk) "Explicit root authorized via ${rootEnv.displayName}."
            else "Root environment (${rootEnv.displayName}) unavailable or not explicitly authorized.",
        )
        if (!rootOk) blockers += "Authorized compatible root environment required."

        // 6. Verify backup status
        steps += CapabilityValidationStepResult(
            6,
            "Verify Backup Status",
            backupReady,
            if (backupReady) "Pre-install SHA-256 backup verified." else "Pre-install backup not verified.",
        )
        if (!backupReady) blockers += "Pre-install backup must succeed before modification."

        // 7. Verify modification package integrity & publisher signature
        steps += CapabilityValidationStepResult(
            7,
            "Verify Modification Package Integrity",
            integrityVerified,
            if (integrityVerified) "SHA-256 digests and cryptographic publisher signature verified."
            else "Package failed integrity or publisher signature verification.",
        )
        if (!integrityVerified) blockers += "Modification package integrity/signature check failed."

        // 8. Present compatibility result
        val resolvedState = when {
            exactRecord == null -> FeatureSupportState.UNKNOWN
            featureAssess != null -> featureAssess.state
            else -> FeatureSupportState.UNVERIFIED
        }
        val canConfirm = blockers.isEmpty()
        steps += CapabilityValidationStepResult(
            8,
            "Present Compatibility Result",
            canConfirm,
            if (canConfirm) "All technical compatibility & safety gates passed."
            else "Blocked: ${blockers.first()}",
        )

        // 9. Require user confirmation
        steps += CapabilityValidationStepResult(
            9,
            "Require User Confirmation",
            canConfirm && userConfirmed,
            if (canConfirm && userConfirmed) "User explicitly confirmed modification."
            else if (!canConfirm) "Confirmation locked until blocking compatibility checks resolve."
            else "Awaiting explicit user confirmation.",
        )
        if (canConfirm && !userConfirmed) {
            blockers += "Explicit user confirmation required."
        }

        val recovery = exactRecord?.recoveryProcedures?.takeIf { it.isNotEmpty() }
            ?: listOf("Boot Android Safe Mode or remove /data/adb/modules/lamina_* via ADB.")

        return PreModificationValidationResult(
            allowedToConfirm = canConfirm,
            resolvedState = resolvedState,
            matchedFirmwareRecordId = exactRecord?.recordId,
            steps = steps,
            blockingReasons = blockers,
            recoveryProcedures = recovery,
            summary = if (blockers.isEmpty()) {
                "Validated for ${profile.model} (${profile.buildId})."
            } else {
                blockers.first()
            },
        )
    }

    private fun categoryToFeature(category: SystemModificationCategory): DeviceCapabilityFeature = when (category) {
        SystemModificationCategory.SYSTEM_FONT -> DeviceCapabilityFeature.SYSTEM_FONT_REPLACEMENT
        SystemModificationCategory.RESOURCE_OVERLAY -> DeviceCapabilityFeature.RRO
        SystemModificationCategory.SYSTEM_ANIMATION -> DeviceCapabilityFeature.SYSTEM_ANIMATIONS
        SystemModificationCategory.BOOT_ANIMATION -> DeviceCapabilityFeature.BOOT_ANIMATION
        SystemModificationCategory.STATUS_NAV_APPEARANCE -> DeviceCapabilityFeature.STATUS_BAR_RESOURCES
        SystemModificationCategory.SYSTEM_ICON_RESOURCES -> DeviceCapabilityFeature.STATUS_BAR_RESOURCES
    }
}

@Singleton
class DeviceTestingAndCommunityEngine @Inject constructor(
    private val firmwareStore: FirmwareCompatibilityStore,
) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = true
    }

    fun buildReusableTestReport(
        profile: ExpandedDeviceProfile,
        oemProfile: OemCompatibilityProfile,
        testRecords: List<ModificationTestRecord>,
        monitorState: FirmwareUpdateMonitorState,
    ): DeviceCompatibilityTestReport = DeviceCompatibilityTestReport(
        reportId = "dtr-${UUID.randomUUID().toString().take(8)}",
        generatedAtEpochMs = System.currentTimeMillis(),
        deviceProfile = profile,
        oemCompatibility = oemProfile,
        testRecords = testRecords,
        firmwareMonitorStatus = monitorState,
    )

    fun exportTestReportJson(report: DeviceCompatibilityTestReport): String =
        json.encodeToString(report)

    /**
     * Validates a community-contributed compatibility profile:
     * - Checks schemaVersion, attribution, non-empty evidence, SHA-256 report hex, and ECDSA/RSA signature.
     * - NEVER sets `autoTrustedForRoot = true` for community-submitted root modifications.
     */
    fun validateAndStageCommunitySubmission(
        submission: CommunityCompatibilitySubmission,
        trustedCommunityKeysById: Map<String, String>,
    ): Pair<Boolean, CommunityCompatibilitySubmission> {
        val errors = mutableListOf<String>()
        if (submission.schemaVersion < 1) errors.add("Invalid schemaVersion.")
        if (submission.submitterHandle.isBlank() || submission.sourceUrl.isBlank()) {
            errors.add("Source attribution (submitter handle & source URL) is required.")
        }
        if (submission.testEvidenceSummary.isBlank() ||
            !Sha256IntegrityChecker.isValidSha256Hex(submission.testReportSha256)
        ) {
            errors.add("Valid test evidence summary and SHA-256 evidence digest are required.")
        }
        if (submission.firmwareRecord.firmwareFingerprint.isBlank() ||
            submission.firmwareRecord.model.isBlank()
        ) {
            errors.add("Exact device model and firmware fingerprint are required.")
        }
        if (submission.versionHistory.isEmpty()) {
            errors.add("Version history is required.")
        }

        val pubKeySpki = trustedCommunityKeysById[submission.publisherKeyId]
        val sigOk = if (pubKeySpki.isNullOrBlank() || submission.signatureBase64.isBlank()) {
            false
        } else {
            verifySignature(
                payload = canonicalSubmissionPayload(submission),
                signatureBase64 = submission.signatureBase64,
                algorithm = submission.signatureAlgorithm,
                publicKeySpkiBase64 = pubKeySpki,
            )
        }
        if (!sigOk) {
            errors.add("Missing or invalid cryptographic signature for community compatibility profile.")
        }

        val normalized = submission.copy(
            // Critical safety policy: community submissions NEVER auto-trust root modifications.
            autoTrustedForRoot = false,
            reviewStatus = if (errors.isEmpty()) {
                CommunityReviewStatus.SIGNATURE_VERIFIED_EVIDENCE
            } else {
                CommunityReviewStatus.PENDING_REVIEW
            },
        )
        if (errors.isEmpty()) {
            firmwareStore.saveCommunitySubmission(normalized)
        }
        return (errors.isEmpty()) to normalized
    }

    fun canonicalSubmissionPayload(submission: CommunityCompatibilitySubmission): ByteArray {
        val unsigned = submission.copy(
            signatureBase64 = "",
            reviewStatus = CommunityReviewStatus.PENDING_REVIEW,
            autoTrustedForRoot = false,
        )
        return json.encodeToString(unsigned).toByteArray(Charsets.UTF_8)
    }

    private fun verifySignature(
        payload: ByteArray,
        signatureBase64: String,
        algorithm: String,
        publicKeySpkiBase64: String,
    ): Boolean = runCatching {
        val keyBytes = Base64.getDecoder().decode(publicKeySpkiBase64)
        val sigBytes = Base64.getDecoder().decode(signatureBase64)
        val keyAlgo = if (algorithm.contains("ECDSA", ignoreCase = true)) "EC" else "RSA"
        val key = KeyFactory.getInstance(keyAlgo).generatePublic(X509EncodedKeySpec(keyBytes))
        val sig = Signature.getInstance(algorithm)
        sig.initVerify(key)
        sig.update(payload)
        sig.verify(sigBytes)
    }.getOrDefault(false)
}
