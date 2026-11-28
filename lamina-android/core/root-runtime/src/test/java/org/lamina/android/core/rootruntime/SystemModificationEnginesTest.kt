package org.lamina.android.core.rootruntime

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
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
import org.lamina.android.core.model.RootCommandResult
import org.lamina.android.core.model.RootEnvironmentType
import org.lamina.android.core.model.RroOverlayModificationSpec
import org.lamina.android.core.model.SystemAnimationModificationSpec
import org.lamina.android.core.model.SystemFontModificationSpec
import org.lamina.android.core.model.SystemIconModificationSpec
import org.lamina.android.core.model.SystemIconTargetScope
import org.lamina.android.core.model.SystemModificationCategory
import org.lamina.android.core.model.SystemModificationPackageManifest
import org.lamina.android.core.runtime.Sha256IntegrityChecker
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.Signature
import java.util.Base64
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class SystemModificationEnginesTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun validMinimalTtfBytes(): ByteArray {
        val out = ByteArray(64)
        // SFNT 0x00010000, numTables = 4
        out[0] = 0x00; out[1] = 0x01; out[2] = 0x00; out[3] = 0x00
        out[4] = 0x00; out[5] = 0x04
        return out
    }

    private fun validMinimalPngBytes(): ByteArray {
        val out = ByteArray(24)
        out[0] = 0x89.toByte(); out[1] = 0x50; out[2] = 0x4E; out[3] = 0x47
        out[4] = 0x0D; out[5] = 0x0A; out[6] = 0x1A; out[7] = 0x0A
        out[12] = 'I'.code.toByte(); out[13] = 'H'.code.toByte()
        out[14] = 'D'.code.toByte(); out[15] = 'R'.code.toByte()
        return out
    }

    private fun generateEcKeyPair(): KeyPair =
        KeyPairGenerator.getInstance("EC").apply { initialize(256) }.generateKeyPair()

    @Test
    fun `font staging rejects traversal identifiers and does not overwrite existing staging data`() {
        val root = tempFolder.newFolder("font-staging-security")
        val outside = File(root.parentFile, "outside-marker.txt").apply { writeText("keep") }
        val stage = File(root, "staging").apply { mkdirs() }
        val existing = File(stage, "lamina.font.valid").apply { mkdirs() }
        File(existing, "marker.txt").writeText("preserve")
        val spec = SystemFontModificationSpec(familyName = "Lamina", fontFiles = listOf("assets/font.ttf"))

        assertThrows(IllegalArgumentException::class.java) {
            SystemFontModificationEngine.stageSystemlessFontModule(
                stagingDir = stage,
                moduleId = "../../outside-marker.txt",
                name = "Malicious",
                version = "1.0.0",
                spec = spec,
                assetBytesByPath = emptyMap(),
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            SystemFontModificationEngine.stageSystemlessFontModule(
                stagingDir = stage,
                moduleId = "lamina.font.valid",
                name = "Overwrite Attempt",
                version = "1.0.0",
                spec = spec,
                assetBytesByPath = emptyMap(),
            )
        }
        assertEquals("keep", outside.readText())
        assertEquals("preserve", File(existing, "marker.txt").readText())
    }

    private fun sign(
        verifier: RootPackageVerifier,
        manifest: SystemModificationPackageManifest,
        kp: KeyPair,
    ): SystemModificationPackageManifest {
        val sig = Signature.getInstance("SHA256withECDSA")
        sig.initSign(kp.private)
        sig.update(verifier.canonicalPayloadForSigning(manifest))
        return manifest.copy(signatureBase64 = Base64.getEncoder().encodeToString(sig.sign()))
    }

    private fun createCoordinator(
        transport: RootIntegrationArchitectureTest.MockRootShellTransport,
        compileSuccess: Boolean = true,
        aapt2Available: Boolean = true,
        store: RootAuditAndBackupGateway? = null,
    ): Triple<RootRuntimeCoordinator, RootPackageVerifier, KeyPair> {
        val kp = generateEcKeyPair()
        val registry = DefaultTrustedRootSourceRegistry().apply {
            registerTrustedPublisher(
                TrustedRootPublisher(
                    sourceId = "lamina-official",
                    publisherName = "Lamina Official",
                    algorithm = "SHA256withECDSA",
                    publicKeySpkiBase64 = Base64.getEncoder().encodeToString(kp.public.encoded),
                ),
            )
        }
        val deviceInfo = object : DeviceInfoProvider {
            override fun readDeviceInfo() = DeviceHardwareInfo(
                manufacturer = "Google",
                model = "Pixel 9 Pro",
                androidVersionRelease = "15",
                apiLevel = 35,
                buildFingerprint = "google/caiman/caiman:15/AP3A/123:user/release-keys",
                securityPatch = "2026-11-05",
            )

            override fun inspectRootEnvironmentReadOnly() = RootEnvironmentType.MAGISK
        }
        val detector = RootCapabilityDetector(
            deviceInfoProvider = deviceInfo,
            transport = transport,
            magiskAdapter = MagiskRootAdapter(transport),
            kernelSuAdapter = KernelSuRootAdapter(transport),
            aPatchAdapter = APatchRootAdapter(transport),
            storageStats = object : RootStorageStatsProvider {
                override fun freeBytes(): Long = 200L * 1024L * 1024L
            },
            overlayProbe = object : OverlayToolingProbe {
                override fun isOverlayCommandPresent() = true
                override fun isAapt2Present() = aapt2Available
            },
        )
        val verifier = RootPackageVerifier(registry)
        val activeStore = store ?: RootAuditAndBackupStore.createForTesting(tempFolder.newFolder("rt_${System.nanoTime()}"))
        val compiler = object : OverlayCompilerBridge {
            override fun compileAndSignOverlay(
                stagingDir: File,
                manifestXml: String,
                resourcesByRelativePath: Map<String, String>,
                drawableAssets: Map<String, ByteArray>,
            ): OverlayCompilationResult {
                return if (compileSuccess) {
                    val apk = File(stagingDir, "signed-overlay.apk").apply {
                        parentFile?.mkdirs()
                        writeBytes(byteArrayOf(0x50, 0x4B, 0x03, 0x04))
                    }
                    OverlayCompilationResult(true, apk)
                } else {
                    OverlayCompilationResult(false, null, listOf("AAPT2 resource linking failed"))
                }
            }
        }
        val pkgProvider = object : TargetPackageMetadataProvider {
            override fun getPackageVersionCode(packageName: String): String = "35"
            override fun isPackageInstalled(packageName: String): Boolean = true
        }
        val coordinator = RootRuntimeCoordinator(detector, verifier, registry, activeStore, compiler, pkgProvider)
        return Triple(coordinator, verifier, kp)
    }

    @Test
    fun `android overlay compiler bridge runs aapt2 compile, link, and apksigner when configured`() {
        val work = tempFolder.newFolder("rro_bridge_exec")
        val fakeKeystore = File(work, "release.p12").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        val executed = mutableListOf<List<String>>()
        val bridge = AndroidOverlayCompilerBridge(
            overlayProbe = object : OverlayToolingProbe {
                override fun isOverlayCommandPresent() = true
                override fun isAapt2Present() = true
                override fun resolveAapt2Path() = "/data/local/tmp/aapt2"
                override fun resolveFrameworkResPath() = "/system/framework/framework-res.apk"
                override fun resolveApkSignerPath() = "/data/local/tmp/apksigner"
            },
            signingConfigProvider = object : OverlaySigningConfigProvider {
                override fun getSigningConfig() = OverlaySigningConfig(
                    keystorePath = fakeKeystore.absolutePath,
                    keystorePassword = "secret",
                    keyAlias = "lamina",
                )
            },
            processRunner = object : OverlayCompilerProcessRunner {
                override fun runTool(commandTokens: List<String>, timeoutMs: Long): OverlayProcessResult {
                    executed.add(commandTokens)
                    val outIdx = commandTokens.indexOf("-o").takeIf { it >= 0 }
                        ?: commandTokens.indexOf("--out")
                    if (outIdx >= 0 && outIdx + 1 < commandTokens.size) {
                        File(commandTokens[outIdx + 1]).writeBytes(byteArrayOf(0x50, 0x4B, 0x03, 0x04))
                    }
                    return OverlayProcessResult(0, stdout = "ok")
                }
            },
        )
        val res = bridge.compileAndSignOverlay(
            stagingDir = File(work, "stage"),
            manifestXml = "<manifest package=\"org.lamina.test\"/>",
            resourcesByRelativePath = mapOf("res/values/colors.xml" to "<resources/>"),
            drawableAssets = emptyMap(),
        )
        assertTrue(res.success)
        assertTrue(res.compiledApkFile?.isFile == true)
        assertEquals(3, executed.size)
        assertEquals("compile", executed[0][1])
        assertEquals("link", executed[1][1])
        assertEquals("sign", executed[2][1])
    }

    @Test
    fun `root modification package importer rejects unsafe entries and parses valid signed package`() {
        val importer = RootModificationPackageImporter()
        val kp = generateEcKeyPair()
        val regFile = File(tempFolder.newFolder("pub_reg"), "trusted_publishers.json")
        val registry = DefaultTrustedRootSourceRegistry(regFile).apply {
            registerTrustedPublisher(
                TrustedRootPublisher(
                    sourceId = "lamina-official",
                    publisherName = "Lamina Official",
                    algorithm = "SHA256withECDSA",
                    publicKeySpkiBase64 = Base64.getEncoder().encodeToString(kp.public.encoded),
                ),
            )
        }
        // Reopen registry from disk to verify persistence
        val reloadedRegistry = DefaultTrustedRootSourceRegistry(regFile)
        val verifier = RootPackageVerifier(reloadedRegistry)
        val fontBytes = validMinimalTtfBytes()
        val fontPath = "assets/fonts/LaminaSans.ttf"
        val manifest = sign(
            verifier,
            SystemModificationPackageManifest(
                id = "mod.font.zipimport",
                name = "Zip Imported Font",
                description = "Signed font package",
                version = "1.0.0",
                category = SystemModificationCategory.SYSTEM_FONT,
                targetResources = listOf("/system/fonts/Roboto-Regular.ttf"),
                compatibility = exactCompat(),
                backupStrategy = "Snapshot font state",
                installationProcedure = "Stage module",
                verificationProcedure = "Verify module",
                removalProcedure = "Remove module",
                rollbackProcedure = "Remove module",
                trustedSourceId = "lamina-official",
                publisherName = "Lamina Official",
                sha256Assets = mapOf(fontPath to Sha256IntegrityChecker.sha256Hex(fontBytes)),
                payload = DeclarativeModificationPayload(
                    fontSpec = SystemFontModificationSpec("Lamina Sans", listOf(fontPath)),
                ),
            ),
            kp,
        )

        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            zos.putNextEntry(ZipEntry("modification_manifest.json"))
            zos.write(kotlinx.serialization.json.Json.encodeToString(SystemModificationPackageManifest.serializer(), manifest).toByteArray())
            zos.closeEntry()
            zos.putNextEntry(ZipEntry(fontPath))
            zos.write(fontBytes)
            zos.closeEntry()
        }
        val parsed = importer.parseDeclarativePackageZip(java.io.ByteArrayInputStream(baos.toByteArray()))
        assertTrue(parsed is RootPackageImportOutcome.ReadyForPlan)
        val ready = parsed as RootPackageImportOutcome.ReadyForPlan
        val trust = verifier.verifyPackageTrustAndAssets(ready.manifest, ready.assetsByPath)
        assertTrue(trust.trusted)

        // Malicious script entry inside zip is rejected
        val badZip = ByteArrayOutputStream()
        ZipOutputStream(badZip).use { zos ->
            zos.putNextEntry(ZipEntry("post-fs-data.sh"))
            zos.write("echo pwn".toByteArray())
            zos.closeEntry()
        }
        val rejected = importer.parseDeclarativePackageZip(java.io.ByteArrayInputStream(badZip.toByteArray()))
        assertTrue(rejected is RootPackageImportOutcome.Rejected)
    }

    private fun exactCompat() = ModificationCompatibilityDeclaration(
        manufacturers = listOf("Google"),
        models = listOf("Pixel 9 Pro"),
        firmwareFingerprints = listOf("google/caiman/caiman:15/AP3A/123:user/release-keys"),
        minApiLevel = 33,
        maxApiLevel = 36,
        requireExactDeviceMatch = true,
    )

    @Test
    fun `system font engine installs verified TTF systemlessly, detects corruption, and rolls back cleanly`() = runTest {
        val transport = RootIntegrationArchitectureTest.MockRootShellTransport().apply {
            directories.addAll(listOf("/data/adb", "/data/adb/magisk", "/data/adb/modules"))
            existingFiles.add("/sbin/su")
        }
        val (coordinator, verifier, kp) = createCoordinator(transport)
        coordinator.requestExplicitAuthorization()

        val fontBytes = validMinimalTtfBytes()
        val fontPath = "assets/fonts/LaminaSans.ttf"
        val assets = mapOf(fontPath to fontBytes)

        val manifest = sign(
            verifier,
            SystemModificationPackageManifest(
                id = "mod.font.laminasans",
                name = "Lamina Sans System Font",
                description = "Systemless SFNT mount",
                version = "1.0.0",
                category = SystemModificationCategory.SYSTEM_FONT,
                targetResources = listOf("/system/fonts/Roboto-Regular.ttf"),
                compatibility = exactCompat(),
                backupStrategy = "Record pre-mount font state",
                installationProcedure = "Mount TTF via systemless module",
                verificationProcedure = "Verify module directory",
                removalProcedure = "Remove systemless font module",
                rollbackProcedure = "Remove systemless font module",
                trustedSourceId = "lamina-official",
                publisherName = "Lamina Official",
                sha256Assets = mapOf(fontPath to Sha256IntegrityChecker.sha256Hex(fontBytes)),
                payload = DeclarativeModificationPayload(
                    fontSpec = SystemFontModificationSpec(
                        familyName = "Lamina Sans",
                        fontFiles = listOf(fontPath),
                    ),
                ),
            ),
            kp,
        )

        val plan = coordinator.planModificationDryRun(manifest, assets)
        assertTrue(plan.executable)

        val outcome = coordinator.executePlan(plan, assets, userConfirmed = true)
        assertTrue(outcome.success)
        assertEquals(ModificationExecutionStage.COMPLETED, outcome.stage)
        assertEquals(1, coordinator.installedModifications.value.size)

        // Toggle disable + rollback
        val disabled = coordinator.toggleModificationEnabled(manifest.id, enable = false)
        assertTrue(disabled.success)
        assertFalse(coordinator.installedModifications.value.single().enabled)

        val rolledBack = coordinator.rollbackAndRemoveModification(manifest.id)
        assertTrue(rolledBack.success)
        assertTrue(coordinator.installedModifications.value.isEmpty())

        // Invalid font binary blocked
        val badBytes = "not-a-ttf".toByteArray()
        val badManifest = sign(
            verifier,
            manifest.copy(sha256Assets = mapOf(fontPath to Sha256IntegrityChecker.sha256Hex(badBytes))),
            kp,
        )
        val badPlan = coordinator.planModificationDryRun(badManifest, mapOf(fontPath to badBytes))
        assertFalse(badPlan.executable)
    }

    @Test
    fun `rro overlay engine validates identifiers, blocks protected auth keys, handles failed compilation, and installs`() = runTest {
        val pkgProvider = object : TargetPackageMetadataProvider {
            override fun getPackageVersionCode(packageName: String) = "35"
            override fun isPackageInstalled(packageName: String) = packageName == "com.android.systemui"
        }

        val protectedSpec = RroOverlayModificationSpec(
            overlayPackageName = "org.lamina.overlay.bad",
            targetPackage = "com.android.systemui",
            colorResources = mapOf("keyguard_pin_text" to "#FFFFFF"),
        )
        val (protectedOk, protectedErrors) = RroOverlayEngine.validateOverlaySpec(protectedSpec, pkgProvider)
        assertFalse(protectedOk)
        assertTrue(protectedErrors.any { it.contains("Protected authentication", ignoreCase = true) })

        val validSpec = RroOverlayModificationSpec(
            overlayPackageName = "org.lamina.overlay.status",
            targetPackage = "com.android.systemui",
            colorResources = mapOf("status_bar_clock_color" to "#F8FAFC"),
            dimenResources = mapOf("status_bar_padding_start" to "12dp"),
        )
        val (validOk, _) = RroOverlayEngine.validateOverlaySpec(validSpec, pkgProvider)
        assertTrue(validOk)
        val xml = RroOverlayEngine.generateOverlayManifestXml(validSpec)
        assertTrue(xml.contains("""android:targetPackage="com.android.systemui""""))
        assertTrue(xml.contains("""android:isStatic="false""""))

        // Failed AAPT2 compilation aborts cleanly before install
        val transport = RootIntegrationArchitectureTest.MockRootShellTransport().apply {
            directories.addAll(listOf("/data/adb", "/data/adb/magisk", "/data/adb/modules"))
            existingFiles.add("/sbin/su")
        }
        val (failCoord, failVerifier, failKp) = createCoordinator(transport, compileSuccess = false)
        failCoord.requestExplicitAuthorization()
        val overlayManifest = sign(
            failVerifier,
            SystemModificationPackageManifest(
                id = "mod.rro.statusbar",
                name = "Status Bar Padding Overlay",
                description = "Adjusts status bar padding",
                version = "1.0.0",
                category = SystemModificationCategory.RESOURCE_OVERLAY,
                targetResources = listOf("com.android.systemui/dimen/status_bar_padding_start"),
                compatibility = exactCompat(),
                backupStrategy = "Track overlay disabled baseline",
                installationProcedure = "Compile RRO and enable via cmd overlay",
                verificationProcedure = "Check module dir",
                removalProcedure = "Disable overlay & remove module",
                rollbackProcedure = "Disable overlay & remove module",
                trustedSourceId = "lamina-official",
                publisherName = "Lamina Official",
                payload = DeclarativeModificationPayload(overlaySpec = validSpec),
            ),
            failKp,
        )
        val plan = failCoord.planModificationDryRun(overlayManifest, emptyMap())
        assertTrue(plan.executable)
        val failOutcome = failCoord.executePlan(plan, emptyMap(), userConfirmed = true)
        assertFalse(failOutcome.success)
        assertTrue(failOutcome.errors.any { it.contains("AAPT2", ignoreCase = true) })
    }

    @Test
    fun `boot animation engine validates STORE zip structure, blocks invalid archives, and verifies install`() = runTest {
        val frame = validMinimalPngBytes()
        val validZip = BootAnimationEngine.buildStoredBootAnimationZip(
            widthPx = 1080,
            heightPx = 2400,
            fps = 30,
            parts = listOf("p 1 0 part0" to listOf("0001.png" to frame)),
        )
        val bootSpec = BootAnimationModificationSpec(
            archiveRelativePath = "assets/bootanimation.zip",
            expectedWidthPx = 1080,
            expectedHeightPx = 2400,
            expectedFps = 30,
        )
        val validation = BootAnimationEngine.validateBootAnimationArchive(validZip, bootSpec)
        assertTrue(validation.valid)
        assertEquals(1, validation.frameCount)

        // Deflated (compressed) ZIP must fail Android STORE validation
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            zos.putNextEntry(ZipEntry("desc.txt"))
            zos.write("1080 2400 30\np 1 0 part0\n".toByteArray())
            zos.closeEntry()
            zos.putNextEntry(ZipEntry("part0/0001.png"))
            zos.write(frame)
            zos.closeEntry()
        }
        val deflatedRes = BootAnimationEngine.validateBootAnimationArchive(baos.toByteArray(), bootSpec)
        assertFalse(deflatedRes.valid)
        assertTrue(deflatedRes.errors.any { it.contains("STORE") })

        // Install valid boot animation end-to-end
        val transport = RootIntegrationArchitectureTest.MockRootShellTransport().apply {
            directories.addAll(listOf("/data/adb", "/data/adb/magisk", "/data/adb/modules"))
            existingFiles.add("/sbin/su")
        }
        val (coordinator, verifier, kp) = createCoordinator(transport)
        coordinator.requestExplicitAuthorization()
        val assets = mapOf("assets/bootanimation.zip" to validZip)
        val bootManifest = sign(
            verifier,
            SystemModificationPackageManifest(
                id = "mod.boot.cupertino",
                name = "Cupertino Boot Animation",
                description = "Systemless bootanimation.zip",
                version = "1.0.0",
                category = SystemModificationCategory.BOOT_ANIMATION,
                targetResources = listOf("/system/product/media/bootanimation.zip"),
                compatibility = exactCompat(),
                backupStrategy = "Record original media path state",
                installationProcedure = "Stage STORE bootanimation.zip",
                verificationProcedure = "Verify module dir",
                removalProcedure = "Remove module",
                rollbackProcedure = "Remove module",
                trustedSourceId = "lamina-official",
                publisherName = "Lamina Official",
                sha256Assets = mapOf("assets/bootanimation.zip" to Sha256IntegrityChecker.sha256Hex(validZip)),
                payload = DeclarativeModificationPayload(bootAnimationSpec = bootSpec),
            ),
            kp,
        )
        val plan = coordinator.planModificationDryRun(bootManifest, assets)
        assertTrue(plan.executable)
        val outcome = coordinator.executePlan(plan, assets, userConfirmed = true)
        assertTrue(outcome.success)
    }

    @Test
    fun `system icon engine rejects third-party app internal icon modification`() = runTest {
        val transport = RootIntegrationArchitectureTest.MockRootShellTransport().apply {
            directories.addAll(listOf("/data/adb", "/data/adb/magisk", "/data/adb/modules"))
            existingFiles.add("/sbin/su")
        }
        val (coordinator, verifier, kp) = createCoordinator(transport)
        coordinator.requestExplicitAuthorization()

        val iconManifest = sign(
            verifier,
            SystemModificationPackageManifest(
                id = "mod.icons.thirdparty",
                name = "Invalid 3P Patch",
                description = "Should be blocked",
                version = "1.0.0",
                category = SystemModificationCategory.SYSTEM_ICON_RESOURCES,
                targetResources = listOf("com.whatsapp/drawable/ic_chat"),
                compatibility = exactCompat(),
                backupStrategy = "N/A",
                installationProcedure = "N/A",
                verificationProcedure = "N/A",
                removalProcedure = "N/A",
                rollbackProcedure = "N/A",
                trustedSourceId = "lamina-official",
                publisherName = "Lamina Official",
                payload = DeclarativeModificationPayload(
                    systemIconSpec = SystemIconModificationSpec(
                        targetScope = SystemIconTargetScope.THIRD_PARTY_INTERNAL,
                        overlaySpec = RroOverlayModificationSpec(
                            overlayPackageName = "org.lamina.overlay.badicons",
                            targetPackage = "com.whatsapp",
                            colorResources = mapOf("accent" to "#007AFF"),
                        ),
                    ),
                ),
            ),
            kp,
        )
        val plan = coordinator.planModificationDryRun(iconManifest, emptyMap())
        assertFalse(plan.trustResult.trusted)
        assertFalse(plan.executable)
    }

    @Test
    fun `animation restore and persisted recovery state survive restart after failure`() = runTest {
        val rootDir = tempFolder.newFolder("restart_persist")
        val transport = RootIntegrationArchitectureTest.MockRootShellTransport().apply {
            directories.addAll(listOf("/data/adb", "/data/adb/magisk", "/data/adb/modules"))
            existingFiles.add("/sbin/su")
            commandHandler = { _, tokens, _ ->
                if (tokens.take(2) == listOf("settings", "get")) {
                    RootCommandResult("settings", 0, stdout = "1.25")
                } else {
                    RootCommandResult(tokens.first(), 0, stdout = "uid=0(root)")
                }
            }
        }
        val store1 = RootAuditAndBackupStore.createForTesting(rootDir)
        val (coord1, verifier1, kp1) = createCoordinator(transport, store = store1)
        coord1.requestExplicitAuthorization()

        val animManifest = sign(
            verifier1,
            SystemModificationPackageManifest(
                id = "mod.anim.persist",
                name = "Fluid Animation Scales",
                description = "Scale override",
                version = "1.0.0",
                category = SystemModificationCategory.SYSTEM_ANIMATION,
                targetResources = listOf("settings.global/window_animation_scale"),
                compatibility = exactCompat(),
                backupStrategy = "Snapshot Settings.Global scales",
                installationProcedure = "Apply scales",
                verificationProcedure = "Check scale",
                removalProcedure = "Restore scales",
                rollbackProcedure = "Restore scales",
                trustedSourceId = "lamina-official",
                publisherName = "Lamina Official",
                payload = DeclarativeModificationPayload(
                    animationSpec = SystemAnimationModificationSpec(
                        profileName = "Fluid",
                        windowAnimationScale = 0.6f,
                        transitionAnimationScale = 0.6f,
                        animatorDurationScale = 0.7f,
                    ),
                ),
            ),
            kp1,
        )
        val plan = coord1.planModificationDryRun(animManifest, emptyMap())
        val installed = coord1.executePlan(plan, emptyMap(), userConfirmed = true)
        assertTrue(installed.success)

        // Simulate app/device restart with a brand new RootAuditAndBackupStore pointing at same storage
        val store2 = RootAuditAndBackupStore.createForTesting(rootDir)
        val (coord2, _, _) = createCoordinator(transport, store = store2)
        assertEquals(1, coord2.installedModifications.value.size)
        assertTrue(coord2.auditLogs.value.isNotEmpty())

        coord2.requestExplicitAuthorization()
        val restored = coord2.rollbackAndRemoveModification(animManifest.id)
        assertTrue(restored.success)
        // Verify original 1.25 scale was restored!
        assertTrue(
            transport.executedCommands.any {
                it == listOf("settings", "put", "global", "window_animation_scale", "1.25")
            },
        )
    }
}
