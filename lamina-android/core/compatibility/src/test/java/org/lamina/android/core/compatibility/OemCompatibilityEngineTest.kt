package org.lamina.android.core.compatibility

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.lamina.android.core.model.CommunityCompatibilitySubmission
import org.lamina.android.core.model.CommunityReviewStatus
import org.lamina.android.core.model.DeclarativeModificationPayload
import org.lamina.android.core.model.DeviceCapabilityFeature
import org.lamina.android.core.model.DeviceHardwareInfo
import org.lamina.android.core.model.DisplayCharacteristics
import org.lamina.android.core.model.ExpandedDeviceProfile
import org.lamina.android.core.model.FeatureSupportState
import org.lamina.android.core.model.FirmwareCompatibilityRecord
import org.lamina.android.core.model.ModificationCompatibilityDeclaration
import org.lamina.android.core.model.ModificationTestRecord
import org.lamina.android.core.model.OemFamily
import org.lamina.android.core.model.RootEnvironmentType
import org.lamina.android.core.model.SystemAnimationModificationSpec
import org.lamina.android.core.model.SystemModificationCategory
import org.lamina.android.core.model.SystemModificationPackageManifest
import java.io.File
import org.lamina.android.core.runtime.Sha256IntegrityChecker
import java.security.KeyPairGenerator
import java.security.Signature
import java.util.Base64

class OemCompatibilityEngineTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun testRegistry() = OemAdapterRegistry(
        GooglePixelAospAdapter(),
        SamsungOneUiAdapter(),
        XiaomiHyperOsAdapter(),
        OnePlusOxygenOsAdapter(),
        OppoColorOsAdapter(),
        VivoFuntouchOsAdapter(),
        RealmeUiAdapter(),
        MotorolaAdapter(),
        GenericAndroidAdapter(),
    )

    private fun fakeExpandedProvider(profile: ExpandedDeviceProfile, rootEnv: RootEnvironmentType) =
        object : ExpandedDeviceInfoProvider {
            override fun readDeviceInfo() = DeviceHardwareInfo(
                manufacturer = profile.manufacturer,
                model = profile.model,
                androidVersionRelease = profile.androidRelease,
                apiLevel = profile.apiLevel,
                buildFingerprint = profile.buildFingerprint,
                securityPatch = profile.securityPatch,
            )

            override fun inspectRootEnvironmentReadOnly() = rootEnv
            override fun readExpandedDeviceProfile() = profile
        }

    @Test
    fun `classifies all 9 OEM targets independently and never generalizes across same manufacturer models`() {
        val registry = testRegistry()
        assertEquals(9, registry.allAdapters().size)
        assertEquals(OemFamily.GOOGLE_PIXEL_AOSP, AndroidDeviceInspector.classifyOemFamily("Google", "google", "fp"))
        assertEquals(OemFamily.SAMSUNG_ONE_UI, AndroidDeviceInspector.classifyOemFamily("samsung", "samsung", "fp"))
        assertEquals(OemFamily.XIAOMI_HYPER_OS, AndroidDeviceInspector.classifyOemFamily("Xiaomi", "Redmi", "hyperos"))
        assertEquals(OemFamily.ONEPLUS_OXYGEN_OS, AndroidDeviceInspector.classifyOemFamily("OnePlus", "OnePlus", "fp"))
        assertEquals(OemFamily.OPPO_COLOR_OS, AndroidDeviceInspector.classifyOemFamily("OPPO", "OPPO", "fp"))
        assertEquals(OemFamily.VIVO_FUNTOUCH_OS, AndroidDeviceInspector.classifyOemFamily("vivo", "iQOO", "fp"))
        assertEquals(OemFamily.REALME_UI, AndroidDeviceInspector.classifyOemFamily("realme", "realme", "fp"))
        assertEquals(OemFamily.MOTOROLA, AndroidDeviceInspector.classifyOemFamily("motorola", "motorola", "fp"))
        assertEquals(OemFamily.GENERIC_ANDROID, AndroidDeviceInspector.classifyOemFamily("Fairphone", "Fairphone", "fp"))

        val db = FileFirmwareCompatibilityDatabase.createForTesting(tempFolder.newFolder("db_oem"))
        // Device records are only present after a real reviewed test; an exact-looking build is not enough.
        assertNull(
            db.findExactMatch(
                "Google",
                "Pixel 9 Pro",
                "google/caiman/caiman:15/AP3A.241105.008/12485168:user/release-keys",
            ),
        )
        assertNull(
            db.findExactMatch(
                "Google",
                "Pixel 7a",
                "google/lynx/lynx:15/AP3A.241105.008/12485168:user/release-keys",
            ),
        )
    }

    @Test
    fun `legacy unverified hardware lab seed records are removed from persisted compatibility data`() {
        val dir = tempFolder.newFolder("db_legacy_seed")
        val legacyRecord = FirmwareCompatibilityRecord(
            recordId = "fw-pixel9pro-ap3a",
            manufacturer = "Google",
            model = "Pixel 9 Pro",
            firmwareFingerprint = "google/example/build:fingerprint",
            androidApiLevel = 35,
            oemSoftwareVersion = "Android",
            modificationPackageVersion = "1.0.0",
            sourceAttribution = "Lamina Reference Hardware Lab",
        )
        File(dir, "firmware_compatibility_db_v1.json").writeText(Json { encodeDefaults = true }.encodeToString(listOf(legacyRecord)))

        val database = FileFirmwareCompatibilityDatabase.createForTesting(dir)

        assertTrue(database.listRecords().isEmpty())
        assertEquals("[]", File(dir, "firmware_compatibility_db_v1.json").readText())
    }

    @Test
    fun `9-step capability validator blocks unknown firmware builds even with authorized root`() {
        val db = FileFirmwareCompatibilityDatabase.createForTesting(tempFolder.newFolder("db_gate"))
        val unknownBuildProfile = ExpandedDeviceProfile(
            manufacturer = "Google",
            brand = "google",
            model = "Pixel 9 Pro",
            deviceName = "caiman",
            buildFingerprint = "google/caiman/caiman:15/UNVERIFIED.CUSTOM/999:user/release-keys",
            buildId = "UNVERIFIED.CUSTOM",
            androidRelease = "15",
            apiLevel = 35,
            securityPatch = "2026-11-05",
            oemFamily = OemFamily.GOOGLE_PIXEL_AOSP,
            oemSoftwareVersion = "Pixel / AOSP Android 15",
            display = DisplayCharacteristics(1280, 2856, 480, 120f),
        )
        val validator = PreModificationCapabilityValidator(
            deviceInspector = fakeExpandedProvider(unknownBuildProfile, RootEnvironmentType.MAGISK),
            oemRegistry = testRegistry(),
            firmwareStore = db,
            updateMonitor = FirmwareUpdateMonitor(db),
        )
        val manifest = SystemModificationPackageManifest(
            id = "mod.anim.test",
            name = "Anim",
            description = "Anim",
            version = "1.0.0",
            category = SystemModificationCategory.SYSTEM_ANIMATION,
            targetResources = listOf("settings.global/window_animation_scale"),
            compatibility = ModificationCompatibilityDeclaration(
                manufacturers = listOf("Google"),
                models = listOf("Pixel 9 Pro"),
                firmwareFingerprints = listOf(unknownBuildProfile.buildFingerprint),
            ),
            backupStrategy = "Snapshot",
            installationProcedure = "Apply",
            verificationProcedure = "Verify",
            removalProcedure = "Restore",
            rollbackProcedure = "Restore",
            trustedSourceId = "lamina-official",
            publisherName = "Lamina",
            payload = DeclarativeModificationPayload(animationSpec = SystemAnimationModificationSpec("Cupertino")),
        )

        val blocked = validator.validate9Step(
            manifest = manifest,
            rootAuthorized = true,
            backupReady = true,
            integrityVerified = true,
            userConfirmed = true,
        )
        assertFalse(blocked.allowedToConfirm)
        assertEquals(FeatureSupportState.UNKNOWN, blocked.resolvedState)
        assertEquals(9, blocked.steps.size)
        assertTrue(blocked.blockingReasons.any { it.contains("unknown", ignoreCase = true) })
    }

    @Test
    fun `firmware update monitor flags prior tested records for review and preserves user config`() {
        val db = FileFirmwareCompatibilityDatabase.createForTesting(tempFolder.newFolder("db_upd"))
        val monitor = FirmwareUpdateMonitor(db)
        val initialFp = "google/caiman/caiman:15/AP3A.241105.008/12485168:user/release-keys"
        val updatedFp = "google/caiman/caiman:16/BP1A.260105.001/13000000:user/release-keys"
        db.upsertRecord(
            FirmwareCompatibilityRecord(
                recordId = "test-reviewed-pixel-record",
                manufacturer = "Google",
                model = "Pixel 9 Pro",
                firmwareFingerprint = initialFp,
                androidApiLevel = 35,
                oemSoftwareVersion = "Test fixture",
                modificationPackageVersion = "test-fixture",
                sourceAttribution = "Automated test fixture",
            ),
        )

        val baseProfile = ExpandedDeviceProfile(
            manufacturer = "Google",
            brand = "google",
            model = "Pixel 9 Pro",
            deviceName = "caiman",
            buildFingerprint = initialFp,
            buildId = "AP3A",
            androidRelease = "15",
            apiLevel = 35,
            securityPatch = "2026-11-05",
            oemFamily = OemFamily.GOOGLE_PIXEL_AOSP,
        )
        val firstCheck = monitor.evaluateFirmwareTransition(baseProfile, listOf("mod.font"))
        assertFalse(firstCheck.firmwareChanged)

        // Simulate OTA update
        val otaProfile = baseProfile.copy(buildFingerprint = updatedFp, buildId = "BP1A", androidRelease = "16", apiLevel = 36)
        val otaCheck = monitor.evaluateFirmwareTransition(otaProfile, listOf("mod.font"))
        assertTrue(otaCheck.firmwareChanged)
        assertTrue(otaCheck.userConfigPreserved)
        assertTrue(otaCheck.blockedUnsafeModificationIds.contains("mod.font"))
        assertNotNull(otaCheck.warningMessage)

        val oldRecord = db.findExactMatch("Google", "Pixel 9 Pro", initialFp)
        assertTrue(oldRecord?.requiresReviewAfterUpdate == true)
    }

    @Test
    fun `reusable test report and community compatibility submission enforce cryptographic signing and never auto-trust root`() {
        val db = FileFirmwareCompatibilityDatabase.createForTesting(tempFolder.newFolder("db_comm"))
        val engine = DeviceTestingAndCommunityEngine(db)
        val registry = testRegistry()

        val profile = ExpandedDeviceProfile(
            manufacturer = "OnePlus",
            brand = "OnePlus",
            model = "CPH2581",
            deviceName = "aston",
            buildFingerprint = "OnePlus/CPH2581/OP5958L1:15/AP3A.240617.008/S.1a2b3c:user/release-keys",
            buildId = "AP3A.240617.008",
            androidRelease = "15",
            apiLevel = 35,
            securityPatch = "2026-11-05",
            oemFamily = OemFamily.ONEPLUS_OXYGEN_OS,
            oemSoftwareVersion = "OxygenOS 15",
        )
        val oemProfile = registry.adapterFor(profile.oemFamily).evaluateProfile(
            device = profile,
            rootEnvironment = RootEnvironmentType.KERNEL_SU,
            exactBuildRecord = null,
            isDefaultLauncher = true,
            hasNotificationAccess = false,
            hasWriteSettings = true,
        )
        val monitor = FirmwareUpdateMonitor(db).evaluateFirmwareTransition(profile)
        val report = engine.buildReusableTestReport(
            profile = profile,
            oemProfile = oemProfile,
            testRecords = listOf(
                ModificationTestRecord(
                    deviceModel = profile.model,
                    firmwareBuild = profile.buildFingerprint,
                    androidVersion = "15",
                    rootEnvironment = RootEnvironmentType.KERNEL_SU,
                    modificationTested = "System Animation Scales",
                    testResult = "PASSED",
                    recoveryResult = "VERIFIED",
                    testedAtEpochMs = 1764000000000L,
                ),
            ),
            monitorState = monitor,
        )
        val json = engine.exportTestReportJson(report)
        assertTrue(json.contains(profile.buildFingerprint))

        val kp = KeyPairGenerator.getInstance("EC").apply { initialize(256) }.generateKeyPair()
        val pubB64 = Base64.getEncoder().encodeToString(kp.public.encoded)
        val evidenceSha = Sha256IntegrityChecker.sha256Hex(json.toByteArray())

        val unsigned = CommunityCompatibilitySubmission(
            submissionId = "comm-oneplus-1",
            submitterHandle = "@community-tester",
            sourceUrl = "https://example.org/reports/comm-oneplus-1",
            firmwareRecord = FirmwareCompatibilityRecord(
                recordId = "fw-oneplus-cph2581",
                manufacturer = "OnePlus",
                model = profile.model,
                firmwareFingerprint = profile.buildFingerprint,
                androidApiLevel = 35,
                oemSoftwareVersion = "OxygenOS 15",
                modificationPackageVersion = "1.0.0",
                testedCapabilities = mapOf(
                    DeviceCapabilityFeature.LAUNCHER_CUSTOMIZATION.id to FeatureSupportState.SUPPORTED,
                ),
                sourceAttribution = "@community-tester",
            ),
            testEvidenceSummary = "Tested launcher + animation scales with rollback.",
            testReportSha256 = evidenceSha,
            publisherKeyId = "comm-key-1",
            includesRootModification = true,
            versionHistory = listOf("1.0.0 initial device lab run"),
            autoTrustedForRoot = true, // Even if maliciously claimed true, engine MUST reset to false
        )
        val sig = Signature.getInstance("SHA256withECDSA").apply {
            initSign(kp.private)
            update(engine.canonicalSubmissionPayload(unsigned))
        }.sign()
        val signed = unsigned.copy(signatureBase64 = Base64.getEncoder().encodeToString(sig))

        val (valid, staged) = engine.validateAndStageCommunitySubmission(
            signed,
            mapOf("comm-key-1" to pubB64),
        )
        assertTrue(valid)
        assertEquals(CommunityReviewStatus.SIGNATURE_VERIFIED_EVIDENCE, staged.reviewStatus)
        assertFalse(staged.autoTrustedForRoot)
    }
}
