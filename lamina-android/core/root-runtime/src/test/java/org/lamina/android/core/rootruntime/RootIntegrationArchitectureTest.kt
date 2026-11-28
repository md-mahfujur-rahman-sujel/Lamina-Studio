package org.lamina.android.core.rootruntime

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.lamina.android.core.compatibility.DeviceInfoProvider
import org.lamina.android.core.model.BootAnimationModificationSpec
import org.lamina.android.core.model.DeclarativeModificationPayload
import org.lamina.android.core.model.DeviceHardwareInfo
import org.lamina.android.core.model.ModificationCompatibilityDeclaration
import org.lamina.android.core.model.ModificationExecutionStage
import org.lamina.android.core.model.RootAuthorizationState
import org.lamina.android.core.model.RootCommandRequest
import org.lamina.android.core.model.RootCommandResult
import org.lamina.android.core.model.RootEnvironmentType
import org.lamina.android.core.model.SystemAnimationModificationSpec
import org.lamina.android.core.model.SystemModificationCategory
import org.lamina.android.core.model.SystemModificationPackageManifest
import org.lamina.android.core.runtime.Sha256IntegrityChecker
import java.io.File
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.Signature
import java.util.Base64

class RootIntegrationArchitectureTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    internal class MockRootShellTransport : RootShellTransport {
        val existingFiles = linkedSetOf<String>()
        val directories = linkedSetOf<String>()
        val smallFiles = linkedMapOf<String, String>()
        val executedCommands = mutableListOf<List<String>>()
        var commandHandler: (suBinary: String?, tokens: List<String>, timeoutMs: Long) -> RootCommandResult =
            { _, tokens, _ ->
                RootCommandResult(
                    operationTag = tokens.firstOrNull().orEmpty(),
                    exitCode = 0,
                    stdout = if (tokens.firstOrNull() == "id") "uid=0(root) gid=0(root)" else "ok",
                )
            }

        override fun fileExists(path: String): Boolean = path in existingFiles || path in directories
        override fun isDirectory(path: String): Boolean = path in directories
        override fun readSmallTextFile(path: String): String? = smallFiles[path]
        override suspend fun executeCommand(
            suBinary: String?,
            commandTokens: List<String>,
            timeoutMs: Long,
        ): RootCommandResult {
            executedCommands.add(commandTokens)
            return commandHandler(suBinary, commandTokens, timeoutMs)
        }
    }

    private fun testDeviceProvider(
        manufacturer: String = "Google",
        model: String = "Pixel 9 Pro",
        apiLevel: Int = 35,
        fingerprint: String = "google/caiman/caiman:15/AP3A/123:user/release-keys",
    ) = object : DeviceInfoProvider {
        override fun readDeviceInfo() = DeviceHardwareInfo(
            manufacturer = manufacturer,
            model = model,
            androidVersionRelease = "15",
            apiLevel = apiLevel,
            buildFingerprint = fingerprint,
            securityPatch = "2026-11-05",
            isRealDeviceData = true,
        )

        override fun inspectRootEnvironmentReadOnly() = RootEnvironmentType.NONE
    }

    private fun generateEcKeyPair(): KeyPair =
        KeyPairGenerator.getInstance("EC").apply { initialize(256) }.generateKeyPair()

    private fun signManifest(
        verifier: RootPackageVerifier,
        manifest: SystemModificationPackageManifest,
        keyPair: KeyPair,
    ): SystemModificationPackageManifest {
        val canonical = verifier.canonicalPayloadForSigning(manifest)
        val sig = Signature.getInstance("SHA256withECDSA")
        sig.initSign(keyPair.private)
        sig.update(canonical)
        val encoded = Base64.getEncoder().encodeToString(sig.sign())
        return manifest.copy(signatureBase64 = encoded)
    }

    private fun buildHarness(
        transport: MockRootShellTransport,
        deviceProvider: DeviceInfoProvider = testDeviceProvider(),
        registry: DefaultTrustedRootSourceRegistry = DefaultTrustedRootSourceRegistry(),
        storeOverride: RootAuditAndBackupGateway? = null,
        overlayCompiler: OverlayCompilerBridge = object : OverlayCompilerBridge {
            override fun compileAndSignOverlay(
                stagingDir: File,
                manifestXml: String,
                resourcesByRelativePath: Map<String, String>,
                drawableAssets: Map<String, ByteArray>,
            ) = OverlayCompilationResult(false, null, listOf("not configured"))
        },
        aapt2Available: Boolean = false,
    ): Triple<RootRuntimeCoordinator, RootPackageVerifier, DefaultTrustedRootSourceRegistry> {
        val magisk = MagiskRootAdapter(transport)
        val ksu = KernelSuRootAdapter(transport)
        val apatch = APatchRootAdapter(transport)
        val storage = object : RootStorageStatsProvider {
            override fun freeBytes(): Long = 100L * 1024L * 1024L
        }
        val probe = object : OverlayToolingProbe {
            override fun isOverlayCommandPresent(): Boolean = true
            override fun isAapt2Present(): Boolean = aapt2Available
        }
        val detector = RootCapabilityDetector(
            deviceInfoProvider = deviceProvider,
            transport = transport,
            magiskAdapter = magisk,
            kernelSuAdapter = ksu,
            aPatchAdapter = apatch,
            storageStats = storage,
            overlayProbe = probe,
        )
        val verifier = RootPackageVerifier(registry)
        val store = storeOverride ?: RootAuditAndBackupStore.createForTesting(tempFolder.newFolder())
        val pkgProvider = object : TargetPackageMetadataProvider {
            override fun getPackageVersionCode(packageName: String): String? = "35"
            override fun isPackageInstalled(packageName: String): Boolean = true
        }
        val coordinator = RootRuntimeCoordinator(
            capabilityDetector = detector,
            packageVerifier = verifier,
            trustedRegistry = registry,
            store = store,
            overlayCompiler = overlayCompiler,
            targetPackageProvider = pkgProvider,
        )
        return Triple(coordinator, verifier, registry)
    }

    private fun sampleSignedAnimManifest(
        verifier: RootPackageVerifier,
        registry: DefaultTrustedRootSourceRegistry,
        keyPair: KeyPair,
        manufacturer: String = "Google",
        model: String = "Pixel 9 Pro",
        fingerprint: String = "google/caiman/caiman:15/AP3A/123:user/release-keys",
    ): SystemModificationPackageManifest {
        registry.registerTrustedPublisher(
            TrustedRootPublisher(
                sourceId = "lamina-official",
                publisherName = "Lamina Verified Publisher",
                algorithm = "SHA256withECDSA",
                publicKeySpkiBase64 = Base64.getEncoder().encodeToString(keyPair.public.encoded),
            ),
        )
        val base = SystemModificationPackageManifest(
            id = "mod.anim.test",
            name = "Cupertino Motion Scales",
            description = "Reversible animation duration scales",
            version = "1.0.0",
            category = SystemModificationCategory.SYSTEM_ANIMATION,
            targetResources = listOf("settings.global/window_animation_scale"),
            compatibility = ModificationCompatibilityDeclaration(
                manufacturers = listOf(manufacturer),
                models = listOf(model),
                firmwareFingerprints = listOf(fingerprint),
                minApiLevel = 26,
                maxApiLevel = 36,
                requireExactDeviceMatch = true,
            ),
            backupStrategy = "Snapshot Settings.Global animation scales",
            installationProcedure = "Apply Settings.Global scale overrides",
            verificationProcedure = "Read Settings.Global values post-apply",
            removalProcedure = "Restore original scale values",
            rollbackProcedure = "Restore original scale snapshot",
            trustedSourceId = "lamina-official",
            publisherName = "Lamina Verified Publisher",
            payload = DeclarativeModificationPayload(
                animationSpec = SystemAnimationModificationSpec(
                    profileName = "Cupertino Smooth",
                    windowAnimationScale = 0.75f,
                    transitionAnimationScale = 0.75f,
                    animatorDurationScale = 0.85f,
                ),
            ),
        )
        return signManifest(verifier, base, keyPair)
    }

    @Test
    fun `missing root reports NONE, never runs su on read-only scan, and blocks authorization`() = runTest {
        val transport = MockRootShellTransport()
        val (coordinator, _, _) = buildHarness(transport)

        val caps = coordinator.inspectCapabilitiesReadOnly()
        assertFalse(caps.rootBinaryAvailable)
        assertEquals(RootEnvironmentType.NONE, caps.primaryManager)
        assertEquals(RootAuthorizationState.BINARY_UNAVAILABLE, caps.authorizationState)
        assertTrue(transport.executedCommands.isEmpty())

        val auth = coordinator.requestExplicitAuthorization()
        assertEquals(RootAuthorizationState.BINARY_UNAVAILABLE, auth.state)
    }

    @Test
    fun `denied root authorization blocks installation and logs denial`() = runTest {
        val transport = MockRootShellTransport().apply {
            directories.addAll(listOf("/data/adb", "/data/adb/magisk", "/data/adb/modules"))
            existingFiles.add("/sbin/su")
            commandHandler = { _, tokens, _ ->
                if (tokens.firstOrNull() == "id") {
                    RootCommandResult("id", exitCode = 1, stderr = "Permission denied by Magisk")
                } else {
                    RootCommandResult(tokens.first(), exitCode = 0)
                }
            }
        }
        val (coordinator, verifier, registry) = buildHarness(transport)
        val manifest = sampleSignedAnimManifest(verifier, registry, generateEcKeyPair())

        val auth = coordinator.requestExplicitAuthorization()
        assertEquals(RootAuthorizationState.DENIED, auth.state)

        val plan = coordinator.planModificationDryRun(manifest, emptyMap())
        assertFalse(plan.executable)

        val outcome = coordinator.executePlan(plan, emptyMap(), userConfirmed = true)
        assertFalse(outcome.success)
        assertTrue(coordinator.auditLogs.value.any { it.outcome == "DENIED" })
    }

    @Test
    fun `revoked authorization and root manager removal are detected cleanly`() = runTest {
        val transport = MockRootShellTransport().apply {
            directories.addAll(listOf("/data/adb", "/data/adb/ksu", "/data/adb/modules"))
            existingFiles.add("/data/adb/ksu/bin/su")
        }
        val (coordinator, _, _) = buildHarness(transport)

        assertEquals(RootAuthorizationState.GRANTED, coordinator.requestExplicitAuthorization().state)

        // Simulate external revocation via KernelSU manager
        transport.commandHandler = { _, _, _ -> RootCommandResult("id", exitCode = 1, stderr = "Denied") }
        assertEquals(RootAuthorizationState.REVOKED, coordinator.reverifyLiveAuthorization())

        // Re-grant, then simulate manager removal
        transport.commandHandler = { _, _, _ -> RootCommandResult("id", exitCode = 0, stdout = "uid=0(root)") }
        assertEquals(RootAuthorizationState.GRANTED, coordinator.requestExplicitAuthorization().state)

        transport.directories.remove("/data/adb/ksu")
        transport.existingFiles.remove("/data/adb/ksu/bin/su")
        val afterRemoval = coordinator.inspectCapabilitiesReadOnly()
        assertEquals(RootAuthorizationState.MANAGER_REMOVED, afterRemoval.authorizationState)
    }

    @Test
    fun `invalid, dangerous, and shell-injected commands are blocked by safety guard`() = runTest {
        val transport = MockRootShellTransport().apply {
            directories.addAll(listOf("/data/adb", "/data/adb/magisk", "/data/adb/modules"))
            existingFiles.add("/sbin/su")
        }
        val adapter = MagiskRootAdapter(transport)

        val selinuxDisable = adapter.execute(RootCommandRequest("tamper", "setenforce", listOf("0")))
        assertFalse(selinuxDisable.succeeded)
        assertEquals(403, selinuxDisable.exitCode)

        val avbTamper = adapter.execute(RootCommandRequest("avb", "cmd", listOf("avbctl", "disable-verification")))
        assertFalse(avbTamper.succeeded)
        assertEquals(403, avbTamper.exitCode)

        val lockTamper = adapter.execute(RootCommandRequest("lock", "cmd", listOf("locksettings", "clear")))
        assertFalse(lockTamper.succeeded)
        assertEquals(403, lockTamper.exitCode)

        val shellChain = adapter.execute(RootCommandRequest("chain", "ls", listOf("/data; rm -rf /")))
        assertFalse(shellChain.succeeded)
        assertEquals(403, shellChain.exitCode)

        assertTrue(transport.executedCommands.isEmpty())
    }

    @Test
    fun `command timeout aborts installation and triggers rollback`() = runTest {
        val transport = MockRootShellTransport().apply {
            directories.addAll(listOf("/data/adb", "/data/adb/magisk", "/data/adb/modules"))
            existingFiles.add("/sbin/su")
            commandHandler = { _, tokens, _ ->
                when {
                    tokens.firstOrNull() == "id" -> RootCommandResult("id", 0, stdout = "uid=0(root)")
                    tokens.take(2) == listOf("settings", "get") -> RootCommandResult("settings", 0, stdout = "1.0")
                    tokens.take(2) == listOf("settings", "put") && tokens.getOrNull(3) == "window_animation_scale" && tokens.getOrNull(4) == "0.75" ->
                        RootCommandResult("settings", exitCode = 124, stderr = "Timed out", timedOut = true)
                    else -> RootCommandResult(tokens.first(), exitCode = 0)
                }
            }
        }
        val (coordinator, verifier, registry) = buildHarness(transport)
        val manifest = sampleSignedAnimManifest(verifier, registry, generateEcKeyPair())
        coordinator.requestExplicitAuthorization()
        val plan = coordinator.planModificationDryRun(manifest, emptyMap())

        val outcome = coordinator.executePlan(plan, emptyMap(), userConfirmed = true)
        assertFalse(outcome.success)
        assertTrue(outcome.rolledBackOnFailure)
        assertEquals(ModificationExecutionStage.ROLLED_BACK, outcome.stage)
        assertTrue(coordinator.auditLogs.value.any { it.outcome == "TIMEOUT" })
    }

    @Test
    fun `backup failure aborts before modifying system state`() = runTest {
        val transport = MockRootShellTransport().apply {
            directories.addAll(listOf("/data/adb", "/data/adb/ap", "/data/adb/modules"))
            existingFiles.add("/data/adb/ap/bin/su")
        }
        val realStore = RootAuditAndBackupStore.createForTesting(tempFolder.newFolder("bkp_fail"))
        val failingBackupStore = object : RootAuditAndBackupGateway by realStore {
            override fun createBackup(
                modificationId: String,
                filesToBackup: Map<String, ByteArray>,
                previousGlobalSettings: Map<String, String>,
                notes: String,
            ): RootBackupCreateResult = RootBackupCreateResult.Failed("Simulated I/O backup failure")
        }

        val (coordinator, verifier, registry) = buildHarness(transport, storeOverride = failingBackupStore)
        val manifest = sampleSignedAnimManifest(verifier, registry, generateEcKeyPair())
        coordinator.requestExplicitAuthorization()
        val plan = coordinator.planModificationDryRun(manifest, emptyMap())
        transport.executedCommands.clear()

        val outcome = coordinator.executePlan(plan, emptyMap(), userConfirmed = true)
        assertFalse(outcome.success)
        assertEquals(ModificationExecutionStage.CREATING_BACKUP, outcome.stage)
        // Verify no settings put command ran after backup failed
        assertFalse(transport.executedCommands.any { it.take(2) == listOf("settings", "put") })
    }

    @Test
    fun `corrupted packages, hash-only unsigned packages, and author shell scripts are rejected`() = runTest {
        val registry = DefaultTrustedRootSourceRegistry()
        val verifier = RootPackageVerifier(registry)
        val kp = generateEcKeyPair()
        registry.registerTrustedPublisher(
            TrustedRootPublisher(
                sourceId = "lamina-official",
                publisherName = "Lamina Verified Publisher",
                algorithm = "SHA256withECDSA",
                publicKeySpkiBase64 = Base64.getEncoder().encodeToString(kp.public.encoded),
            ),
        )

        val dummyBoot = byteArrayOf(1, 2, 3, 4)
        val validSha = Sha256IntegrityChecker.sha256Hex(dummyBoot)

        // 1. Hash-only (no signature) -> MUST NOT prove publisher identity
        val unsignedWithSha = SystemModificationPackageManifest(
            id = "mod.unsigned",
            name = "Unsigned Mod",
            description = "Missing signature",
            version = "1.0.0",
            category = SystemModificationCategory.BOOT_ANIMATION,
            targetResources = listOf("/system/product/media/bootanimation.zip"),
            compatibility = ModificationCompatibilityDeclaration(),
            backupStrategy = "Backup zip",
            installationProcedure = "Stage module",
            verificationProcedure = "Check zip",
            removalProcedure = "Delete module",
            rollbackProcedure = "Restore zip",
            trustedSourceId = "lamina-official",
            publisherName = "Lamina Verified Publisher",
            signatureBase64 = "",
            sha256Assets = mapOf("assets/bootanimation.zip" to validSha),
            payload = DeclarativeModificationPayload(
                bootAnimationSpec = BootAnimationModificationSpec("assets/bootanimation.zip"),
            ),
        )
        val trustUnsigned = verifier.verifyPackageTrustAndAssets(
            unsignedWithSha,
            mapOf("assets/bootanimation.zip" to dummyBoot),
        )
        assertFalse(trustUnsigned.trusted)
        assertTrue(trustUnsigned.sha256Valid)
        assertFalse(trustUnsigned.signatureValid)

        // 2. Corrupted asset (SHA-256 mismatch even if signed)
        val signed = signManifest(verifier, unsignedWithSha, kp)
        val trustCorrupted = verifier.verifyPackageTrustAndAssets(
            signed,
            mapOf("assets/bootanimation.zip" to byteArrayOf(9, 9, 9, 9)),
        )
        assertFalse(trustCorrupted.trusted)
        assertFalse(trustCorrupted.sha256Valid)

        // 3. Author shell script injection blocked
        val scriptManifest = signManifest(
            verifier,
            unsignedWithSha.copy(targetResources = listOf("/data/adb/service.sh")),
            kp,
        )
        val trustScript = verifier.verifyPackageTrustAndAssets(
            scriptManifest,
            mapOf("assets/bootanimation.zip" to dummyBoot),
        )
        assertFalse(trustScript.trusted)
        assertTrue(trustScript.errors.any { it.contains("script", ignoreCase = true) })
    }

    @Test
    fun `unauthorized install and same-manufacturer different-model devices are blocked`() = runTest {
        val transport = MockRootShellTransport().apply {
            directories.addAll(listOf("/data/adb", "/data/adb/magisk", "/data/adb/modules"))
            existingFiles.add("/sbin/su")
        }
        // Device is Google Pixel 8 (same manufacturer "Google", different model & fingerprint!)
        val pixel8 = testDeviceProvider(
            manufacturer = "Google",
            model = "Pixel 8",
            apiLevel = 35,
            fingerprint = "google/shiba/shiba:15/AP3A/999:user/release-keys",
        )
        val (coordinator, verifier, registry) = buildHarness(transport, deviceProvider = pixel8)
        val pixel9Manifest = sampleSignedAnimManifest(
            verifier = verifier,
            registry = registry,
            keyPair = generateEcKeyPair(),
            manufacturer = "Google",
            model = "Pixel 9 Pro",
            fingerprint = "google/caiman/caiman:15/AP3A/123:user/release-keys",
        )
        coordinator.requestExplicitAuthorization()

        val incompatiblePlan = coordinator.planModificationDryRun(pixel9Manifest, emptyMap())
        assertFalse(incompatiblePlan.compatibilityResult.compatible)
        assertFalse(incompatiblePlan.executable)

        // Also verify unconfirmed execution is blocked even for compatible plan
        val (compatCoord, compatVerifier, compatReg) = buildHarness(transport)
        val compatManifest = sampleSignedAnimManifest(compatVerifier, compatReg, generateEcKeyPair())
        compatCoord.requestExplicitAuthorization()
        val readyPlan = compatCoord.planModificationDryRun(compatManifest, emptyMap())
        assertTrue(readyPlan.executable)

        val unconfirmed = compatCoord.executePlan(readyPlan, emptyMap(), userConfirmed = false)
        assertFalse(unconfirmed.success)
        assertEquals(ModificationExecutionStage.AWAITING_CONFIRMATION, unconfirmed.stage)
    }
}
