package org.lamina.android.core.rootruntime

import kotlinx.coroutines.flow.StateFlow
import org.lamina.android.core.model.InstalledSystemModificationRecord
import org.lamina.android.core.model.ModificationExecutionOutcome
import org.lamina.android.core.model.ModificationExecutionStage
import org.lamina.android.core.model.ModificationPlan
import org.lamina.android.core.model.RootAuditLogEntry
import org.lamina.android.core.model.RootAuthorizationState
import org.lamina.android.core.model.RootCapabilityReport
import org.lamina.android.core.model.RootCommandRequest
import org.lamina.android.core.model.RootEnvironmentType
import org.lamina.android.core.model.SystemModificationCategory
import org.lamina.android.core.model.SystemModificationPackageManifest
import java.io.File
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class RootRuntimeCoordinator @Inject constructor(
    private val capabilityDetector: RootCapabilityDetector,
    private val packageVerifier: RootPackageVerifier,
    private val trustedRegistry: TrustedRootSourceRegistry,
    private val store: RootAuditAndBackupGateway,
    private val overlayCompiler: OverlayCompilerBridge,
    private val targetPackageProvider: TargetPackageMetadataProvider,
) {
    val authorizationState: StateFlow<RootAuthorizationState> = capabilityDetector.authorizationState
    val auditLogs: StateFlow<List<RootAuditLogEntry>> = store.auditLogs
    val installedModifications: StateFlow<List<InstalledSystemModificationRecord>> = store.installedMods

    fun listTrustedPublishers(): List<TrustedRootPublisher> = trustedRegistry.listPublishers()

    fun registerTrustedPublisher(publisher: TrustedRootPublisher) {
        trustedRegistry.registerTrustedPublisher(publisher)
        store.appendAuditLog(
            environment = RootEnvironmentType.NONE,
            action = "register_trusted_publisher",
            targetId = publisher.sourceId,
            dryRun = false,
            authorizedByUser = true,
            outcome = "REGISTERED",
            detail = "Pinned ${publisher.algorithm} public key for ${publisher.publisherName}.",
        )
    }

    fun removeTrustedPublisher(sourceId: String) {
        trustedRegistry.removePublisher(sourceId)
        store.appendAuditLog(
            environment = RootEnvironmentType.NONE,
            action = "remove_trusted_publisher",
            targetId = sourceId,
            dryRun = false,
            authorizedByUser = true,
            outcome = "REMOVED",
            detail = "Removed pinned publisher key for $sourceId.",
        )
    }

    suspend fun inspectCapabilitiesReadOnly(): RootCapabilityReport =
        capabilityDetector.inspectCapabilitiesReadOnly()

    suspend fun requestExplicitAuthorization(
        preferredEnvironment: RootEnvironmentType? = null,
    ): RootAuthorizationResult {
        val result = capabilityDetector.requestExplicitAuthorization(preferredEnvironment)
        store.appendAuditLog(
            environment = result.environment,
            action = "request_authorization",
            targetId = result.environment.name,
            dryRun = false,
            authorizedByUser = result.state == RootAuthorizationState.GRANTED,
            exitCode = if (result.state == RootAuthorizationState.GRANTED) 0 else 1,
            outcome = result.state.name,
            detail = result.message,
        )
        return result
    }

    suspend fun reverifyLiveAuthorization(): RootAuthorizationState {
        val state = capabilityDetector.reverifyLiveAuthorization()
        if (state == RootAuthorizationState.REVOKED || state == RootAuthorizationState.MANAGER_REMOVED) {
            store.appendAuditLog(
                environment = RootEnvironmentType.NONE,
                action = "reverify_authorization",
                targetId = "root_session",
                dryRun = false,
                authorizedByUser = false,
                outcome = state.name,
                detail = "Detected external root revocation or root manager removal.",
            )
        }
        return state
    }

    fun revokeAuthorization() {
        capabilityDetector.revokeInAppAuthorization()
        store.appendAuditLog(
            environment = RootEnvironmentType.NONE,
            action = "revoke_authorization",
            targetId = "root_session",
            dryRun = false,
            authorizedByUser = false,
            outcome = RootAuthorizationState.REVOKED.name,
            detail = "User revoked in-app root session.",
        )
    }

    /**
     * Generates a comprehensive dry-run [ModificationPlan] without touching system files or executing root writes.
     */
    suspend fun planModificationDryRun(
        manifest: SystemModificationPackageManifest,
        assetBytesByPath: Map<String, ByteArray>,
    ): ModificationPlan {
        val caps = capabilityDetector.inspectCapabilitiesReadOnly()
        val trust = packageVerifier.verifyPackageTrustAndAssets(manifest, assetBytesByPath)
        val installedVersions = manifest.compatibility.requiredResourcePackageVersions.keys.associateWith { pkg ->
            targetPackageProvider.getPackageVersionCode(pkg).orEmpty()
        }.filterValues { it.isNotEmpty() }

        val compat = packageVerifier.evaluateCompatibility(
            declaration = manifest.compatibility,
            capabilities = caps,
            installedResourcePackageVersions = installedVersions,
        )

        val categoryErrors = validateCategoryPayload(manifest, assetBytesByPath)
        val conflicts = detectConflicts(manifest)
        val storageEnough = caps.filesystemCapabilities.freeAppStorageBytes >= manifest.requiredStorageBytes

        val dryRunLogs = mutableListOf<String>()
        dryRunLogs.add("[DRY-RUN] Package ${manifest.id} v${manifest.version} (${manifest.category.label})")
        dryRunLogs.add("[DRY-RUN] Trust: ${trust.identityNote}")
        dryRunLogs.add("[DRY-RUN] Compatibility: ${compat.summary}")
        if (!storageEnough) {
            dryRunLogs.add("[DRY-RUN] BLOCKED: Insufficient storage (${caps.filesystemCapabilities.freeAppStorageBytes} < ${manifest.requiredStorageBytes}).")
        }
        categoryErrors.forEach { dryRunLogs.add("[DRY-RUN] Payload Error: $it") }
        conflicts.forEach { dryRunLogs.add("[DRY-RUN] Conflict Detected: $it") }

        val canExecute = trust.trusted &&
            compat.compatible &&
            categoryErrors.isEmpty() &&
            conflicts.isEmpty() &&
            storageEnough &&
            caps.authorizationState == RootAuthorizationState.GRANTED

        val steps = listOf(
            "1. Verify cryptographic signature (${manifest.signatureAlgorithm}) & SHA-256 asset digests",
            "2. Confirm device (${caps.deviceManufacturer} ${caps.deviceModel}, API ${caps.apiLevel}) & ${caps.primaryManager.name} compatibility",
            "3. Create SHA-256 verified backup (${manifest.backupStrategy})",
            "4. Stage declarative payload into ${caps.primaryManager.name} without executing author scripts",
            "5. Verify post-install state; auto-rollback if verification fails",
        )

        val recovery = buildRecoveryInstructions(manifest.id, caps.primaryManager)

        store.appendAuditLog(
            environment = caps.primaryManager,
            action = "dry_run_plan",
            targetId = manifest.id,
            dryRun = true,
            authorizedByUser = caps.authorizationState == RootAuthorizationState.GRANTED,
            exitCode = if (canExecute) 0 else 1,
            outcome = if (canExecute) "PLAN_READY" else "PLAN_BLOCKED",
            detail = dryRunLogs.joinToString(" | "),
        )

        return ModificationPlan(
            planId = "plan-${UUID.randomUUID().toString().take(8)}",
            manifest = manifest,
            rootEnvironment = caps.primaryManager,
            trustResult = trust,
            compatibilityResult = compat,
            conflicts = conflicts + categoryErrors + if (!storageEnough) listOf("Insufficient app storage.") else emptyList(),
            plannedSteps = steps,
            dryRunLogs = dryRunLogs,
            backupTargetDescription = manifest.backupStrategy,
            riskAndEffectSummary = "${manifest.description} · Target: ${manifest.targetResources.joinToString(", ")}. SELinux and Verified Boot remain untouched.",
            recoveryInstructions = recovery,
            executable = canExecute,
        )
    }

    /**
     * Executes an explicitly confirmed, verified, compatible modification plan.
     * Enforces:
     * - Explicit user confirmation (`userConfirmed == true`)
     * - Live root authorization (`GRANTED`)
     * - Valid cryptographic signature & SHA-256 verification
     * - Pre-install backup before any write (aborts cleanly if backup fails)
     * - Post-install verification & automatic rollback on any failure
     */
    suspend fun executePlan(
        plan: ModificationPlan,
        assetBytesByPath: Map<String, ByteArray>,
        userConfirmed: Boolean,
    ): ModificationExecutionOutcome {
        val manifest = plan.manifest
        if (!userConfirmed) {
            store.appendAuditLog(
                environment = plan.rootEnvironment,
                action = "execute_blocked",
                targetId = manifest.id,
                dryRun = false,
                authorizedByUser = false,
                outcome = "UNCONFIRMED",
                detail = "Execution blocked: user confirmation was not granted.",
            )
            return ModificationExecutionOutcome(
                stage = ModificationExecutionStage.AWAITING_CONFIRMATION,
                success = false,
                summary = "Explicit user confirmation is required before applying any root modification.",
                errors = listOf("Installation not confirmed by user."),
                recoveryInstructions = plan.recoveryInstructions,
            )
        }

        val liveAuth = reverifyLiveAuthorization()
        if (liveAuth != RootAuthorizationState.GRANTED) {
            store.appendAuditLog(
                environment = plan.rootEnvironment,
                action = "execute_blocked",
                targetId = manifest.id,
                dryRun = false,
                authorizedByUser = false,
                outcome = liveAuth.name,
                detail = "Root authorization unavailable ($liveAuth).",
            )
            return ModificationExecutionOutcome(
                stage = ModificationExecutionStage.CHECKING_COMPATIBILITY,
                success = false,
                summary = "Root authorization is ${liveAuth.label}.",
                errors = listOf("Root authorization required (${liveAuth.label})."),
                recoveryInstructions = plan.recoveryInstructions,
            )
        }

        val freshTrust = packageVerifier.verifyPackageTrustAndAssets(manifest, assetBytesByPath)
        if (!freshTrust.trusted) {
            store.appendAuditLog(
                environment = plan.rootEnvironment,
                action = "execute_rejected_trust",
                targetId = manifest.id,
                dryRun = false,
                authorizedByUser = true,
                outcome = "UNTRUSTED_PACKAGE",
                detail = freshTrust.errors.joinToString("; "),
            )
            return ModificationExecutionOutcome(
                stage = ModificationExecutionStage.VERIFYING_PACKAGE,
                success = false,
                summary = "Blocked untrusted or corrupted modification package.",
                errors = freshTrust.errors,
                recoveryInstructions = plan.recoveryInstructions,
            )
        }

        if (!plan.compatibilityResult.compatible || plan.conflicts.isNotEmpty()) {
            val allErrs = plan.compatibilityResult.failedChecks + plan.conflicts
            store.appendAuditLog(
                environment = plan.rootEnvironment,
                action = "execute_rejected_compat",
                targetId = manifest.id,
                dryRun = false,
                authorizedByUser = true,
                outcome = "INCOMPATIBLE",
                detail = allErrs.joinToString("; "),
            )
            return ModificationExecutionOutcome(
                stage = ModificationExecutionStage.CHECKING_COMPATIBILITY,
                success = false,
                summary = "Modification is incompatible with this device or conflicts with active modules.",
                errors = allErrs,
                recoveryInstructions = plan.recoveryInstructions,
            )
        }

        val adapter = capabilityDetector.adapterFor(plan.rootEnvironment)
            ?: return ModificationExecutionOutcome(
                stage = ModificationExecutionStage.CHECKING_COMPATIBILITY,
                success = false,
                summary = "No root adapter available for ${plan.rootEnvironment.displayName}.",
                errors = listOf("Root manager adapter unavailable."),
                recoveryInstructions = plan.recoveryInstructions,
            )

        // Step 1: Pre-install Backup (abort cleanly if backup fails!)
        val backupInputs = mutableMapOf<String, ByteArray>()
        val prevGlobals = linkedMapOf<String, String>()
        if (manifest.category == SystemModificationCategory.SYSTEM_ANIMATION) {
            for (key in SystemAnimationModificationEngine.ALLOWED_GLOBAL_KEYS) {
                val res = adapter.execute(
                    RootCommandRequest(
                        operationTag = "read_$key",
                        executable = "settings",
                        arguments = listOf("get", "global", key),
                        timeoutMs = 5_000L,
                    ),
                )
                prevGlobals[key] = res.stdout.takeIf { res.succeeded && it.isNotBlank() && it != "null" } ?: "1.0"
            }
            backupInputs["animation_scales_snapshot.txt"] = prevGlobals.entries
                .joinToString("\n") { "${it.key}=${it.value}" }
                .toByteArray(Charsets.UTF_8)
        } else {
            val markerInfo = "pre_install_target=${manifest.targetResources.joinToString(",")}\nenv=${adapter.environment.name}\n"
            backupInputs["target_snapshot_meta.txt"] = markerInfo.toByteArray(Charsets.UTF_8)
        }

        val backupResult = store.createBackup(
            modificationId = manifest.id,
            filesToBackup = backupInputs,
            previousGlobalSettings = prevGlobals,
            notes = manifest.backupStrategy,
        )
        if (backupResult !is RootBackupCreateResult.Created) {
            val reason = (backupResult as RootBackupCreateResult.Failed).reason
            store.appendAuditLog(
                environment = adapter.environment,
                action = "backup_failed",
                targetId = manifest.id,
                dryRun = false,
                authorizedByUser = true,
                outcome = "BACKUP_FAILED",
                detail = reason,
            )
            return ModificationExecutionOutcome(
                stage = ModificationExecutionStage.CREATING_BACKUP,
                success = false,
                summary = "Aborted before modifying system state: pre-install backup failed.",
                errors = listOf(reason),
                recoveryInstructions = plan.recoveryInstructions,
            )
        }

        // Step 2: Build / Stage & Execute Category Modification
        val stagingDir = store.stagingDirFor(manifest.id)
        val moduleId = "lamina_${manifest.id.replace(Regex("[^a-zA-Z0-9_]"), "_").take(36)}"
        val moduleInstallPath = "${adapter.moduleRootDir}/$moduleId"
        val commands = mutableListOf<RootCommandRequest>()
        var overlayPkgName: String? = null

        when (manifest.category) {
            SystemModificationCategory.SYSTEM_FONT -> {
                val fontSpec = manifest.payload.fontSpec!!
                val stagedDir = SystemFontModificationEngine.stageSystemlessFontModule(
                    stagingDir = stagingDir,
                    moduleId = moduleId,
                    name = manifest.name,
                    version = manifest.version,
                    spec = fontSpec,
                    assetBytesByPath = assetBytesByPath,
                )
                commands += buildCopyModuleCommands(stagedDir, moduleInstallPath)
            }
            SystemModificationCategory.BOOT_ANIMATION -> {
                val bootSpec = manifest.payload.bootAnimationSpec!!
                val modDir = File(stagingDir, moduleId).apply {
                    if (exists()) deleteRecursively()
                    mkdirs()
                }
                File(modDir, "module.prop").writeText(
                    "id=$moduleId\nname=${manifest.name}\nversion=${manifest.version}\nversionCode=1\nauthor=Lamina Verified Root Engine\n",
                )
                val relTarget = bootSpec.targetInstallPath.trimStart('/')
                val destZip = File(modDir, relTarget).apply { parentFile?.mkdirs() }
                destZip.writeBytes(assetBytesByPath[bootSpec.archiveRelativePath]!!)
                commands += buildCopyModuleCommands(modDir, moduleInstallPath)
            }
            SystemModificationCategory.SYSTEM_ANIMATION -> {
                val animSpec = manifest.payload.animationSpec!!
                commands += SystemAnimationModificationEngine.buildApplyScaleSettingsRequests(animSpec)
            }
            SystemModificationCategory.RESOURCE_OVERLAY,
            SystemModificationCategory.STATUS_NAV_APPEARANCE,
            SystemModificationCategory.SYSTEM_ICON_RESOURCES -> {
                val overlaySpec = when (manifest.category) {
                    SystemModificationCategory.RESOURCE_OVERLAY -> manifest.payload.overlaySpec!!
                    SystemModificationCategory.STATUS_NAV_APPEARANCE -> manifest.payload.statusNavSpec!!.overlaySpec
                    else -> manifest.payload.systemIconSpec!!.overlaySpec!!
                }
                overlayPkgName = overlaySpec.overlayPackageName
                val manifestXml = RroOverlayEngine.generateOverlayManifestXml(overlaySpec)
                val valuesMap = RroOverlayEngine.generateValuesXml(overlaySpec)
                val drawables = overlaySpec.drawableAssetPaths.mapNotNull { (resName, assetPath) ->
                    assetBytesByPath[assetPath]?.let { "res/drawable/$resName.png" to it }
                }.toMap()
                val compileRes = overlayCompiler.compileAndSignOverlay(
                    stagingDir = File(stagingDir, moduleId),
                    manifestXml = manifestXml,
                    resourcesByRelativePath = valuesMap,
                    drawableAssets = drawables,
                )
                if (!compileRes.success || compileRes.compiledApkFile == null) {
                    store.appendAuditLog(
                        environment = adapter.environment,
                        action = "overlay_compile_failed",
                        targetId = manifest.id,
                        dryRun = false,
                        authorizedByUser = true,
                        outcome = "COMPILATION_FAILED",
                        detail = compileRes.errors.joinToString("; "),
                    )
                    return ModificationExecutionOutcome(
                        stage = ModificationExecutionStage.INSTALLING,
                        success = false,
                        summary = "Overlay compilation/signing failed cleanly before installation.",
                        errors = compileRes.errors,
                        recoveryInstructions = plan.recoveryInstructions,
                    )
                }
                val modDir = File(stagingDir, "${moduleId}_rro").apply {
                    if (exists()) deleteRecursively()
                    mkdirs()
                }
                File(modDir, "module.prop").writeText(
                    "id=$moduleId\nname=${manifest.name}\nversion=${manifest.version}\nversionCode=1\nauthor=Lamina Verified Root Engine\n",
                )
                val overlayOut = File(modDir, "system/product/overlay/${overlaySpec.overlayPackageName}.apk")
                overlayOut.parentFile?.mkdirs()
                compileRes.compiledApkFile.copyTo(overlayOut, overwrite = true)
                commands += buildCopyModuleCommands(modDir, moduleInstallPath)
                commands += RootCommandRequest(
                    operationTag = "enable_rro_overlay",
                    executable = "cmd",
                    arguments = listOf("overlay", "enable", "--user", "0", overlaySpec.overlayPackageName),
                )
            }
        }

        // Execute installation commands sequentially; rollback on first error/timeout
        for (cmd in commands) {
            val res = adapter.execute(cmd)
            store.appendAuditLog(
                environment = adapter.environment,
                action = cmd.operationTag,
                targetId = manifest.id,
                dryRun = false,
                authorizedByUser = true,
                exitCode = res.exitCode,
                outcome = if (res.succeeded) "OK" else if (res.timedOut) "TIMEOUT" else "FAILED",
                detail = res.stderr.ifBlank { res.stdout },
            )
            if (!res.succeeded) {
                val rolledBack = performRollbackCommands(
                    adapter = adapter,
                    moduleInstallPath = moduleInstallPath,
                    prevGlobals = prevGlobals,
                    overlayPkgName = overlayPkgName,
                    targetId = manifest.id,
                )
                return ModificationExecutionOutcome(
                    stage = if (rolledBack) {
                        ModificationExecutionStage.ROLLED_BACK
                    } else {
                        ModificationExecutionStage.FAILED_RECOVERY_NEEDED
                    },
                    success = false,
                    summary = if (res.timedOut) {
                        "Root command timed out during ${cmd.operationTag}; rollback ${if (rolledBack) "succeeded" else "needs manual recovery"}."
                    } else {
                        "Modification failed at ${cmd.operationTag}; rollback ${if (rolledBack) "completed cleanly" else "incomplete"}."
                    },
                    errors = listOf(res.stderr.ifBlank { "Exit code ${res.exitCode}" }),
                    rolledBackOnFailure = rolledBack,
                    recoveryInstructions = plan.recoveryInstructions,
                )
            }
        }

        // Step 3: Post-install verification
        val verifyReq = when (manifest.category) {
            SystemModificationCategory.SYSTEM_ANIMATION -> RootCommandRequest(
                operationTag = "verify_animation_scales",
                executable = "settings",
                arguments = listOf("get", "global", "window_animation_scale"),
            )
            else -> RootCommandRequest(
                operationTag = "verify_module_dir",
                executable = "ls",
                arguments = listOf(moduleInstallPath),
            )
        }
        val verifyRes = adapter.execute(verifyReq)
        if (!verifyRes.succeeded) {
            val rolledBack = performRollbackCommands(
                adapter = adapter,
                moduleInstallPath = moduleInstallPath,
                prevGlobals = prevGlobals,
                overlayPkgName = overlayPkgName,
                targetId = manifest.id,
            )
            store.appendAuditLog(
                environment = adapter.environment,
                action = "post_install_verify_failed",
                targetId = manifest.id,
                dryRun = false,
                authorizedByUser = true,
                exitCode = verifyRes.exitCode,
                outcome = if (rolledBack) "ROLLED_BACK" else "RECOVERY_NEEDED",
                detail = verifyRes.stderr,
            )
            return ModificationExecutionOutcome(
                stage = if (rolledBack) {
                    ModificationExecutionStage.ROLLED_BACK
                } else {
                    ModificationExecutionStage.FAILED_RECOVERY_NEEDED
                },
                success = false,
                summary = "Post-install verification failed; automatic rollback executed.",
                errors = listOf(verifyRes.stderr.ifBlank { "Verification check returned exit code ${verifyRes.exitCode}." }),
                rolledBackOnFailure = rolledBack,
                recoveryInstructions = plan.recoveryInstructions,
            )
        }

        val record = InstalledSystemModificationRecord(
            modificationId = manifest.id,
            name = manifest.name,
            version = manifest.version,
            category = manifest.category,
            rootEnvironment = adapter.environment,
            systemlessModulePath = if (manifest.category == SystemModificationCategory.SYSTEM_ANIMATION) null else moduleInstallPath,
            backupDirectoryPath = backupResult.backupDir.absolutePath,
            backupManifestSha256 = backupResult.manifestSha256,
            enabled = true,
            verifiedPostInstall = true,
            installedAtEpochMs = System.currentTimeMillis(),
            targetResources = manifest.targetResources,
            previousGlobalSettings = prevGlobals,
            overlayPackageName = overlayPkgName,
            recoveryInstructions = plan.recoveryInstructions,
        )
        store.recordInstalledModification(record)
        store.appendAuditLog(
            environment = adapter.environment,
            action = "install_verified",
            targetId = manifest.id,
            dryRun = false,
            authorizedByUser = true,
            exitCode = 0,
            outcome = "COMPLETED",
            detail = "Installed & verified ${manifest.name} v${manifest.version} safely.",
        )

        return ModificationExecutionOutcome(
            stage = ModificationExecutionStage.COMPLETED,
            success = true,
            summary = "Installed and verified \"${manifest.name}\" (${manifest.category.label}).",
            installedRecord = record,
            recoveryInstructions = plan.recoveryInstructions,
        )
    }

    suspend fun toggleModificationEnabled(modificationId: String, enable: Boolean): ModificationExecutionOutcome {
        val record = store.installedMods.value.firstOrNull { it.modificationId == modificationId }
            ?: return ModificationExecutionOutcome(
                stage = ModificationExecutionStage.FAILED_RECOVERY_NEEDED,
                success = false,
                summary = "Modification \"$modificationId\" is not installed.",
            )
        val liveAuth = reverifyLiveAuthorization()
        if (liveAuth != RootAuthorizationState.GRANTED) {
            return ModificationExecutionOutcome(
                stage = ModificationExecutionStage.AWAITING_CONFIRMATION,
                success = false,
                summary = "Root authorization required (${liveAuth.label}).",
                errors = listOf("Root authorization is ${liveAuth.label}."),
            )
        }
        val adapter = capabilityDetector.adapterFor(record.rootEnvironment)
            ?: return ModificationExecutionOutcome(
                stage = ModificationExecutionStage.FAILED_RECOVERY_NEEDED,
                success = false,
                summary = "Adapter for ${record.rootEnvironment.displayName} unavailable.",
            )

        val moduleFolderName = record.systemlessModulePath?.substringAfterLast('/')
        val requests = buildList {
            if (moduleFolderName != null) {
                addAll(adapter.buildModuleControlPlan(moduleFolderName, enable))
            }
            record.overlayPackageName?.let { pkg ->
                add(
                    RootCommandRequest(
                        operationTag = if (enable) "enable_rro" else "disable_rro",
                        executable = "cmd",
                        arguments = listOf("overlay", if (enable) "enable" else "disable", "--user", "0", pkg),
                    ),
                )
            }
        }
        for (req in requests) {
            val res = adapter.execute(req)
            if (!res.succeeded) {
                return ModificationExecutionOutcome(
                    stage = ModificationExecutionStage.FAILED_RECOVERY_NEEDED,
                    success = false,
                    summary = "Failed to ${if (enable) "enable" else "disable"} ${record.name}.",
                    errors = listOf(res.stderr),
                    recoveryInstructions = record.recoveryInstructions,
                )
            }
        }
        store.updateModificationEnabled(modificationId, enable)
        store.appendAuditLog(
            environment = adapter.environment,
            action = if (enable) "enable_modification" else "disable_modification",
            targetId = modificationId,
            dryRun = false,
            authorizedByUser = true,
            exitCode = 0,
            outcome = "OK",
            detail = "${if (enable) "Enabled" else "Disabled"} ${record.name}.",
        )
        return ModificationExecutionOutcome(
            stage = ModificationExecutionStage.COMPLETED,
            success = true,
            summary = "${if (enable) "Enabled" else "Disabled"} \"${record.name}\".",
            installedRecord = record.copy(enabled = enable),
        )
    }

    suspend fun rollbackAndRemoveModification(modificationId: String): ModificationExecutionOutcome {
        val record = store.installedMods.value.firstOrNull { it.modificationId == modificationId }
            ?: return ModificationExecutionOutcome(
                stage = ModificationExecutionStage.FAILED_RECOVERY_NEEDED,
                success = false,
                summary = "Modification \"$modificationId\" not found.",
            )

        val backupCheck = store.verifyAndReadBackup(modificationId, record.backupManifestSha256)
        if (backupCheck.isFailure) {
            return ModificationExecutionOutcome(
                stage = ModificationExecutionStage.FAILED_RECOVERY_NEEDED,
                success = false,
                summary = "Backup verification failed during rollback: ${backupCheck.exceptionOrNull()?.message}",
                errors = listOf(backupCheck.exceptionOrNull()?.message ?: "Backup integrity error"),
                recoveryInstructions = record.recoveryInstructions,
            )
        }

        val liveAuth = reverifyLiveAuthorization()
        if (liveAuth != RootAuthorizationState.GRANTED) {
            return ModificationExecutionOutcome(
                stage = ModificationExecutionStage.AWAITING_CONFIRMATION,
                success = false,
                summary = "Root authorization required to roll back (${liveAuth.label}).",
                errors = listOf("Root authorization is ${liveAuth.label}."),
                recoveryInstructions = record.recoveryInstructions,
            )
        }

        val adapter = capabilityDetector.adapterFor(record.rootEnvironment)
            ?: return ModificationExecutionOutcome(
                stage = ModificationExecutionStage.FAILED_RECOVERY_NEEDED,
                success = false,
                summary = "Root adapter unavailable for ${record.rootEnvironment.displayName}.",
                recoveryInstructions = record.recoveryInstructions,
            )

        val ok = performRollbackCommands(
            adapter = adapter,
            moduleInstallPath = record.systemlessModulePath,
            prevGlobals = backupCheck.getOrThrow().previousGlobalSettings,
            overlayPkgName = record.overlayPackageName,
            targetId = modificationId,
        )

        if (!ok) {
            return ModificationExecutionOutcome(
                stage = ModificationExecutionStage.FAILED_RECOVERY_NEEDED,
                success = false,
                summary = "Rollback command failed; follow Safe Mode / ADB recovery instructions.",
                recoveryInstructions = record.recoveryInstructions,
            )
        }

        store.removeInstalledModification(modificationId)
        store.appendAuditLog(
            environment = adapter.environment,
            action = "rollback_completed",
            targetId = modificationId,
            dryRun = false,
            authorizedByUser = true,
            exitCode = 0,
            outcome = "ROLLED_BACK",
            detail = "Verified backup SHA-256 and rolled back ${record.name}.",
        )
        return ModificationExecutionOutcome(
            stage = ModificationExecutionStage.ROLLED_BACK,
            success = true,
            summary = "Rolled back and removed \"${record.name}\" cleanly.",
            recoveryInstructions = record.recoveryInstructions,
        )
    }

    private suspend fun performRollbackCommands(
        adapter: RootEcosystemAdapter,
        moduleInstallPath: String?,
        prevGlobals: Map<String, String>,
        overlayPkgName: String?,
        targetId: String,
    ): Boolean {
        var allOk = true
        if (prevGlobals.isNotEmpty()) {
            for (req in SystemAnimationModificationEngine.buildRestoreScaleSettingsRequests(prevGlobals)) {
                val res = adapter.execute(req)
                if (!res.succeeded) allOk = false
            }
        }
        if (!overlayPkgName.isNullOrBlank()) {
            val res = adapter.execute(
                RootCommandRequest(
                    operationTag = "rollback_disable_overlay",
                    executable = "cmd",
                    arguments = listOf("overlay", "disable", "--user", "0", overlayPkgName),
                ),
            )
            if (!res.succeeded) allOk = false
        }
        if (!moduleInstallPath.isNullOrBlank()) {
            val res = adapter.execute(
                RootCommandRequest(
                    operationTag = "rollback_remove_module",
                    executable = "rm",
                    arguments = listOf("-rf", moduleInstallPath),
                ),
            )
            if (!res.succeeded) allOk = false
        }
        store.appendAuditLog(
            environment = adapter.environment,
            action = "rollback_execute",
            targetId = targetId,
            dryRun = false,
            authorizedByUser = true,
            exitCode = if (allOk) 0 else 1,
            outcome = if (allOk) "ROLLED_BACK" else "ROLLBACK_INCOMPLETE",
            detail = if (allOk) "Automatic rollback restored baseline state." else "Rollback encountered an error.",
        )
        return allOk
    }

    private fun validateCategoryPayload(
        manifest: SystemModificationPackageManifest,
        assetBytesByPath: Map<String, ByteArray>,
    ): List<String> = when (manifest.category) {
        SystemModificationCategory.SYSTEM_FONT -> {
            val spec = manifest.payload.fontSpec ?: return listOf("Missing fontSpec payload.")
            SystemFontModificationEngine.validateFontSpec(spec, assetBytesByPath).second
        }
        SystemModificationCategory.RESOURCE_OVERLAY -> {
            val spec = manifest.payload.overlaySpec ?: return listOf("Missing overlaySpec payload.")
            RroOverlayEngine.validateOverlaySpec(spec, targetPackageProvider).second
        }
        SystemModificationCategory.SYSTEM_ANIMATION -> {
            val spec = manifest.payload.animationSpec ?: return listOf("Missing animationSpec payload.")
            SystemAnimationModificationEngine.validateAnimationSpec(spec).second
        }
        SystemModificationCategory.BOOT_ANIMATION -> {
            val spec = manifest.payload.bootAnimationSpec ?: return listOf("Missing bootAnimationSpec payload.")
            val bytes = assetBytesByPath[spec.archiveRelativePath]
                ?: return listOf("Missing bootanimation archive \"${spec.archiveRelativePath}\".")
            BootAnimationEngine.validateBootAnimationArchive(bytes, spec).errors
        }
        SystemModificationCategory.STATUS_NAV_APPEARANCE -> {
            val spec = manifest.payload.statusNavSpec ?: return listOf("Missing statusNavSpec payload.")
            RroOverlayEngine.validateOverlaySpec(spec.overlaySpec, targetPackageProvider).second
        }
        SystemModificationCategory.SYSTEM_ICON_RESOURCES -> {
            val spec = manifest.payload.systemIconSpec ?: return listOf("Missing systemIconSpec payload.")
            val overlay = spec.overlaySpec ?: return listOf("Missing icon overlaySpec payload.")
            RroOverlayEngine.validateOverlaySpec(overlay, targetPackageProvider, spec.targetScope).second
        }
    }

    private fun detectConflicts(manifest: SystemModificationPackageManifest): List<String> {
        val active = store.installedMods.value.filter { it.enabled && it.modificationId != manifest.id }
        val conflicts = mutableListOf<String>()
        for (existing in active) {
            val overlap = existing.targetResources.intersect(manifest.targetResources.toSet())
            if (overlap.isNotEmpty()) {
                conflicts.add("Conflicts with installed module \"${existing.name}\" on ${overlap.joinToString(", ")}.")
            }
            if (existing.category == manifest.category &&
                (manifest.category == SystemModificationCategory.SYSTEM_FONT ||
                    manifest.category == SystemModificationCategory.BOOT_ANIMATION)
            ) {
                conflicts.add("Another ${manifest.category.label} module (\"${existing.name}\") is already active; disable or roll back first.")
            }
        }
        return conflicts
    }

    private fun buildCopyModuleCommands(stagedDir: File, moduleInstallPath: String): List<RootCommandRequest> = listOf(
        RootCommandRequest(
            operationTag = "prepare_module_dir",
            executable = "mkdir",
            arguments = listOf("-p", moduleInstallPath),
        ),
        RootCommandRequest(
            operationTag = "stage_module_tree",
            executable = "cp",
            arguments = listOf("-r", "${stagedDir.absolutePath}/.", moduleInstallPath),
        ),
        RootCommandRequest(
            operationTag = "set_module_permissions",
            executable = "chmod",
            arguments = listOf("-R", "0644", moduleInstallPath),
        ),
    )

    fun buildRecoveryInstructions(modId: String, env: RootEnvironmentType): String = when (env) {
        RootEnvironmentType.MAGISK ->
            "Magisk Recovery: Boot into Android Safe Mode (auto-disables all modules) or run `adb wait-for-device shell su -c 'rm -rf /data/adb/modules/lamina_*'`."
        RootEnvironmentType.KERNEL_SU ->
            "KernelSU Recovery: Press Volume Down 3x during boot to trigger KernelSU Safe Mode, or remove `/data/adb/modules/lamina_*` via `ksud`/ADB."
        RootEnvironmentType.APATCH ->
            "APatch Recovery: Trigger APatch Safe Mode or remove `/data/adb/modules/lamina_*` via APatch Manager / ADB."
        else ->
            "Standard Recovery: Remove module directory for $modId under `/data/adb/modules/` if systemless mount fails."
    }
}
