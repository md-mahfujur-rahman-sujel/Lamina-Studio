package org.lamina.android.ui

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.lamina.android.core.compatibility.CompatibilityEvaluator
import org.lamina.android.core.database.BackupRestoreResult
import org.lamina.android.core.database.LaminaPreferencesDataStore
import org.lamina.android.core.database.LauncherRepository
import org.lamina.android.core.database.ThemeRepository
import org.lamina.android.core.model.ActiveThemeApplicationState
import org.lamina.android.core.model.BackupRecord
import org.lamina.android.core.model.DefaultHomeRoleStatus
import org.lamina.android.core.model.DeviceCompatibilityReport
import org.lamina.android.core.model.InstalledTheme
import org.lamina.android.core.model.LaminaAppSettings
import org.lamina.android.core.model.LauncherAppInfo
import org.lamina.android.core.model.LauncherGridConfig
import org.lamina.android.core.model.LauncherWorkspaceState
import org.lamina.android.core.model.OperationLogEntry
import org.lamina.android.core.model.RootStudioState
import org.lamina.android.core.model.ThemeApplyComponentSelection
import org.lamina.android.core.model.ThemeComponentSupportItem
import org.lamina.android.core.model.WallpaperApplyTarget
import org.lamina.android.core.model.WallpaperCropMode
import org.lamina.android.core.model.WallpaperResolutionCap
import org.lamina.android.core.model.DeclarativeModificationPayload
import org.lamina.android.core.model.InstalledSystemModificationRecord
import org.lamina.android.core.model.ModificationCompatibilityDeclaration
import org.lamina.android.core.model.ModificationPlan
import org.lamina.android.core.model.RootAuditLogEntry
import org.lamina.android.core.model.RootAuthorizationState
import org.lamina.android.core.model.RootCapabilityReport
import org.lamina.android.core.model.RootEnvironmentType
import org.lamina.android.core.model.RroOverlayModificationSpec
import org.lamina.android.core.model.StatusNavAppearanceSpec
import org.lamina.android.core.model.SystemAnimationModificationSpec
import org.lamina.android.core.model.SystemFontModificationSpec
import org.lamina.android.core.model.SystemIconModificationSpec
import org.lamina.android.core.model.SystemIconTargetScope
import org.lamina.android.core.model.SystemModificationCategory
import org.lamina.android.core.model.SystemModificationPackageManifest
import org.lamina.android.core.model.BootAnimationModificationSpec
import org.lamina.android.core.compatibility.DeviceTestingAndCommunityEngine
import org.lamina.android.core.compatibility.ExpandedDeviceInfoProvider
import org.lamina.android.core.compatibility.FirmwareCompatibilityStore
import org.lamina.android.core.compatibility.FirmwareUpdateMonitor
import org.lamina.android.core.compatibility.PreModificationCapabilityValidator
import org.lamina.android.core.model.DeviceCapabilityFeature
import org.lamina.android.core.model.DeviceIntelligenceReport
import org.lamina.android.core.model.FeatureSupportState
import org.lamina.android.core.model.FirmwareCompatibilityRecord
import org.lamina.android.core.model.ModificationTestRecord
import org.lamina.android.core.model.PreModificationValidationResult
import org.lamina.android.core.rootruntime.FileOverlaySigningConfigProvider
import org.lamina.android.core.rootruntime.OverlaySigningConfig
import org.lamina.android.core.rootruntime.RootModificationPackageImporter
import org.lamina.android.core.rootruntime.RootPackageImportOutcome
import org.lamina.android.core.rootruntime.RootRuntimeCoordinator
import org.lamina.android.core.rootruntime.TrustedRootPublisher
import org.lamina.android.core.runtime.PackageImportResult
import org.lamina.android.core.themeengine.FavoriteWallpaper
import org.lamina.android.core.themeengine.FavoriteWallpaperImportResult
import org.lamina.android.core.themeengine.FavoriteWallpaperLibrary
import org.lamina.android.core.themeengine.IconCoverageReport
import org.lamina.android.core.themeengine.ThemeApplicationEngine
import org.lamina.android.core.themeengine.ThemeApplicationResult
import org.lamina.android.core.themeengine.ThemeIconEngine
import org.lamina.android.core.themeengine.WallpaperApplyOutcome
import org.lamina.android.core.themeengine.WallpaperPlatformGateway
import org.lamina.android.feature.launcher.AppDiscoveryGateway
import org.lamina.android.feature.launcher.HomeRoleHelper
import javax.inject.Inject

sealed class ImportUiState {
    data object Idle : ImportUiState()
    data object Importing : ImportUiState()
    data class Succeeded(
        val themeName: String,
        val packageId: String,
        val verifiedFiles: Int,
        val warnings: List<String>,
    ) : ImportUiState()

    data class Failed(
        val stage: String,
        val errors: List<String>,
        val isDuplicatePackage: Boolean = false,
    ) : ImportUiState()
}

data class LaminaUiState(
    val themes: List<InstalledTheme> = emptyList(),
    val activeTheme: InstalledTheme? = null,
    val themeAppState: ActiveThemeApplicationState = ActiveThemeApplicationState(),
    val gridConfig: LauncherGridConfig = LauncherGridConfig(),
    val iconCoverage: IconCoverageReport? = null,
    val backups: List<BackupRecord> = emptyList(),
    val logs: List<OperationLogEntry> = emptyList(),
    val settings: LaminaAppSettings = LaminaAppSettings(),
    val compatibilityReport: DeviceCompatibilityReport? = null,
    val rootStudioState: RootStudioState? = null,
    val homeRoleStatus: DefaultHomeRoleStatus = DefaultHomeRoleStatus(false, null, false, ""),
    val importState: ImportUiState = ImportUiState.Idle,
    val storageBytes: Long = 0L,
    val statusMessage: String? = null,
    val rootCapabilityReport: RootCapabilityReport? = null,
    val rootAuthorizationState: RootAuthorizationState = RootAuthorizationState.UNCHECKED,
    val installedRootMods: List<InstalledSystemModificationRecord> = emptyList(),
    val rootAuditLogs: List<RootAuditLogEntry> = emptyList(),
    val activeRootPlan: ModificationPlan? = null,
    val deviceIntelligenceReport: DeviceIntelligenceReport? = null,
    val capabilityValidationPreview: PreModificationValidationResult? = null,
    val exportedTestReportJson: String? = null,
    val trustedRootPublishers: List<TrustedRootPublisher> = emptyList(),
    val rroSigningConfigured: Boolean = false,
)

@HiltViewModel
class MainViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val repository: ThemeRepository,
    private val launcherRepository: LauncherRepository,
    private val preferences: LaminaPreferencesDataStore,
    private val compatibilityEvaluator: CompatibilityEvaluator,
    private val expandedDeviceInspector: ExpandedDeviceInfoProvider,
    private val firmwareStore: FirmwareCompatibilityStore,
    private val firmwareUpdateMonitor: FirmwareUpdateMonitor,
    private val preModCapabilityValidator: PreModificationCapabilityValidator,
    private val deviceTestingEngine: DeviceTestingAndCommunityEngine,
    private val themeApplicationEngine: ThemeApplicationEngine,
    private val appDiscovery: AppDiscoveryGateway,
    private val rootRuntime: RootRuntimeCoordinator,
    private val rootPackageImporter: RootModificationPackageImporter,
    private val rroSigningProvider: FileOverlaySigningConfigProvider,
    private val favoriteWallpaperLibrary: FavoriteWallpaperLibrary,
    private val wallpaperGateway: WallpaperPlatformGateway,
    private val bundledLibrarySeeder: BundledThemeLibrarySeeder,
) : ViewModel() {

    /** User-uploaded favorite wallpapers (newest first). */
    val favoriteWallpapers: StateFlow<List<FavoriteWallpaper>> = favoriteWallpaperLibrary.wallpapers

    private val importStateFlow = MutableStateFlow<ImportUiState>(ImportUiState.Idle)
    private val storageBytesFlow = MutableStateFlow(0L)
    private val statusMessageFlow = MutableStateFlow<String?>(null)
    private val homeRoleFlow = MutableStateFlow(HomeRoleHelper.inspectHomeRoleStatus(context))
    private val rootCapabilityFlow = MutableStateFlow<RootCapabilityReport?>(null)
    private val activeRootPlanFlow = MutableStateFlow<ModificationPlan?>(null)
    private val activeRootAssetsFlow = MutableStateFlow<Map<String, ByteArray>>(emptyMap())
    private val capabilityValidationFlow = MutableStateFlow<PreModificationValidationResult?>(null)
    private val exportedTestReportFlow = MutableStateFlow<String?>(null)
    private val trustedPublishersFlow = MutableStateFlow(rootRuntime.listTrustedPublishers())
    private val rroSigningConfiguredFlow = MutableStateFlow(rroSigningProvider.getSigningConfig() != null)
    private val firmwareRefreshTickFlow = MutableStateFlow(0)

    private val baseDataFlow = combine(
        repository.themesFlow,
        repository.backupsFlow,
        repository.operationLogsFlow,
        preferences.settingsFlow,
        homeRoleFlow,
    ) { themes, backups, logs, settings, homeRole ->
        BaseDataBundle(themes, backups, logs, settings, homeRole)
    }

    private val launcherThemeBundleFlow = combine(
        themeApplicationEngine.applicationStateFlow,
        preferences.launcherGridConfigFlow,
        launcherRepository.workspaceFlow,
        appDiscovery.appsFlow,
    ) { appState, gridConfig, workspace, apps ->
        LauncherThemeBundle(appState, gridConfig, workspace, apps)
    }

    private val rootBundleFlow = combine(
        rootCapabilityFlow,
        rootRuntime.authorizationState,
        rootRuntime.installedModsOrEmpty(),
        rootRuntime.auditLogs,
        activeRootPlanFlow,
    ) { capReport, authState, installedMods, auditLogs, activePlan ->
        RootRuntimeBundle(capReport, authState, installedMods, auditLogs, activePlan)
    }

    private val phase5IntelligenceFlow = combine(
        capabilityValidationFlow,
        exportedTestReportFlow,
        trustedPublishersFlow,
        rroSigningConfiguredFlow,
        firmwareRefreshTickFlow,
    ) { validationPreview, testReportJson, trustedPubs, rroConfigured, _ ->
        Phase5AndRootMetaBundle(validationPreview, testReportJson, trustedPubs, rroConfigured)
    }

    val uiState: StateFlow<LaminaUiState> = combine(
        baseDataFlow,
        launcherThemeBundleFlow,
        rootBundleFlow,
        combine(importStateFlow, storageBytesFlow, statusMessageFlow) { imp, bytes, msg ->
            Triple(imp, bytes, msg)
        },
        phase5IntelligenceFlow,
    ) { bundle, launcherBundle, rootBundle, uiMeta, phase5Meta ->
        val activeTheme = bundle.themes.firstOrNull { it.isActive } ?: bundle.themes.firstOrNull()
        val compat = compatibilityEvaluator.evaluateDevice(activeTheme?.minimumAndroidApi)
        val hasNotifAccess = runCatching {
            NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)
        }.getOrDefault(false)
        val hasWriteSettings = runCatching { Settings.System.canWrite(context) }.getOrDefault(false)
        val deviceIntelligence = compatibilityEvaluator.evaluateDeviceIntelligence(
            isDefaultLauncher = bundle.homeRole.isDefaultHome,
            hasNotificationAccess = hasNotifAccess,
            hasWriteSettings = hasWriteSettings,
            installedModificationIds = rootBundle.installedMods.map { it.modificationId },
        )
        val rootState = compatibilityEvaluator.buildRootStudioState(bundle.backups.size).copy(
            executionBlockedPhase1 = rootBundle.authState != RootAuthorizationState.GRANTED,
            phaseNotice = if (rootBundle.authState == RootAuthorizationState.GRANTED) {
                "Authorized Root Runtime Active (${rootBundle.capReport?.primaryManager?.displayName ?: "Verified"}): Every modification requires package trust verification, device fingerprint check, pre-install backup, and explicit user confirmation."
            } else {
                "Safe Read-Only Root Inspection: Root commands never execute at startup. Request explicit authorization below to unlock verified dry-run plans & rollback-protected modifications."
            },
            capabilityReport = rootBundle.capReport,
            installedModifications = rootBundle.installedMods,
            auditLogs = rootBundle.auditLogs,
        )
        val appliedTheme = launcherBundle.appState.activeAppliedThemeId?.let { id ->
            bundle.themes.firstOrNull { it.packageId == id }
        } ?: activeTheme

        val coverage = ThemeIconEngine.computeIconCoverageReport(
            apps = launcherBundle.apps,
            theme = appliedTheme,
            activeMappings = launcherBundle.workspace.iconMappings,
            manualOverrides = launcherBundle.appState.manualIconOverrides,
        )

        LaminaUiState(
            themes = bundle.themes,
            activeTheme = activeTheme,
            themeAppState = launcherBundle.appState,
            gridConfig = launcherBundle.gridConfig,
            iconCoverage = coverage,
            backups = bundle.backups,
            logs = bundle.logs,
            settings = bundle.settings,
            compatibilityReport = compat,
            rootStudioState = rootState,
            homeRoleStatus = bundle.homeRole,
            importState = uiMeta.first,
            storageBytes = uiMeta.second,
            statusMessage = uiMeta.third,
            rootCapabilityReport = rootBundle.capReport,
            rootAuthorizationState = rootBundle.authState,
            installedRootMods = rootBundle.installedMods,
            rootAuditLogs = rootBundle.auditLogs,
            activeRootPlan = rootBundle.activePlan,
            deviceIntelligenceReport = deviceIntelligence,
            capabilityValidationPreview = phase5Meta.validationPreview,
            exportedTestReportJson = phase5Meta.exportedTestReportJson,
            trustedRootPublishers = phase5Meta.trustedPublishers,
            rroSigningConfigured = phase5Meta.rroSigningConfigured,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = LaminaUiState(),
    )

    init {
        viewModelScope.launch {
            val report = repository.reconcileStorageWithDatabase()
            repository.ensureSamplePresetsSeeded()
            favoriteWallpaperLibrary.refresh()
            appDiscovery.refreshDiscoveredApps()
            refreshStorageStats()
            // Pure read-only filesystem probe: NEVER invokes `su` at startup.
            rootCapabilityFlow.value = rootRuntime.inspectCapabilitiesReadOnly()
            if (report.totalCleanedCount > 0) {
                statusMessageFlow.value =
                    "Recovered from interrupted storage state (${report.totalCleanedCount} orphaned artifact(s) cleaned)."
            }
            // Runs last, after the sample presets exist, and never changes the active theme.
            val seeded = bundledLibrarySeeder.seedIfNeeded()
            if (seeded.installed > 0) {
                refreshStorageStats()
                statusMessageFlow.value = "Installed ${seeded.installed} themes from the built-in library."
            }
        }
    }

    fun completeOnboarding() {
        viewModelScope.launch { preferences.setOnboardingCompleted(true) }
    }

    fun importThemeArchive(uri: Uri, replaceExisting: Boolean = false) {
        viewModelScope.launch {
            importStateFlow.value = ImportUiState.Importing
            when (val result = repository.importStandardThemeZip(uri, replaceExisting)) {
                is PackageImportResult.Success -> {
                    importStateFlow.value = ImportUiState.Succeeded(
                        themeName = result.installedTheme.name,
                        packageId = result.installedTheme.packageId,
                        verifiedFiles = result.verifiedAssetCount,
                        warnings = result.warnings,
                    )
                    refreshStorageStats()
                }
                is PackageImportResult.Failure -> {
                    importStateFlow.value = ImportUiState.Failed(
                        stage = result.stage,
                        errors = result.errors,
                        isDuplicatePackage = result.errors.any {
                            it.contains("Duplicate package identifier", ignoreCase = true)
                        },
                    )
                }
            }
        }
    }

    fun evaluateThemeComponents(theme: InstalledTheme): List<ThemeComponentSupportItem> =
        compatibilityEvaluator.evaluatePackageComponents(theme)

    fun resetImportState() {
        importStateFlow.value = ImportUiState.Idle
    }

    fun activateTheme(packageId: String) {
        viewModelScope.launch {
            repository.setActiveTheme(packageId)
            statusMessageFlow.value = "Selected theme for Lamina preview. Use Apply to update native launcher."
        }
    }

    fun applyThemeToLauncher(
        packageId: String,
        selection: ThemeApplyComponentSelection = ThemeApplyComponentSelection(),
    ) {
        viewModelScope.launch {
            val apps = appDiscovery.refreshDiscoveredApps()
            when (val res = themeApplicationEngine.applyThemeToLauncher(packageId, selection, apps)) {
                is ThemeApplicationResult.Applied -> {
                    val note = res.skippedNotes.firstOrNull()?.let { " ($it)" }.orEmpty()
                    statusMessageFlow.value =
                        "Applied ${res.appliedComponents.size} component(s) from \"${res.themeName}\" to Lamina Launcher$note."
                }
                is ThemeApplicationResult.NotFound -> {
                    statusMessageFlow.value = "Theme package \"${res.packageId}\" not found."
                }
                is ThemeApplicationResult.NothingSelected -> {
                    statusMessageFlow.value = res.reason
                }
            }
        }
    }

    fun restorePreviousLauncherAppearance() {
        viewModelScope.launch {
            val restored = themeApplicationEngine.restorePreviousSnapshot()
            statusMessageFlow.value = if (restored) {
                "Restored previous Lamina Launcher visual snapshot."
            } else {
                "No previous visual snapshot available."
            }
        }
    }

    fun resetLauncherToDefaults() {
        viewModelScope.launch {
            themeApplicationEngine.resetToLauncherDefaults()
            statusMessageFlow.value = "Reset Lamina Launcher appearance, grid, and icon overrides to defaults."
        }
    }

    fun applyWallpaperWithOptions(
        theme: InstalledTheme,
        target: WallpaperApplyTarget,
        cropMode: WallpaperCropMode,
        resolutionCap: WallpaperResolutionCap,
    ) {
        viewModelScope.launch {
            when (val res = themeApplicationEngine.applySystemWallpaper(theme, target, cropMode, resolutionCap)) {
                is WallpaperApplyOutcome.Applied -> statusMessageFlow.value = res.message
                is WallpaperApplyOutcome.BlockedUnsupportedFormat -> statusMessageFlow.value = res.reason
                is WallpaperApplyOutcome.Failed -> statusMessageFlow.value = res.reason
            }
        }
    }

    fun favoriteWallpaperFile(wallpaper: FavoriteWallpaper): java.io.File? =
        favoriteWallpaperLibrary.resolveFile(wallpaper)

    fun importFavoriteWallpaper(uri: Uri) {
        viewModelScope.launch {
            val displayName = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                        ?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
                }.getOrNull()
            }
            val stream = runCatching { context.contentResolver.openInputStream(uri) }.getOrNull()
            if (stream == null) {
                statusMessageFlow.value = "Unable to open the selected image."
                return@launch
            }
            statusMessageFlow.value = when (val res = favoriteWallpaperLibrary.importFrom(stream, displayName)) {
                is FavoriteWallpaperImportResult.Saved ->
                    "Saved \"${res.wallpaper.displayName}\" to your favorite wallpapers."
                is FavoriteWallpaperImportResult.Rejected -> res.reason
            }
        }
    }

    fun applyFavoriteWallpaper(
        wallpaper: FavoriteWallpaper,
        target: WallpaperApplyTarget,
        cropMode: WallpaperCropMode,
        resolutionCap: WallpaperResolutionCap,
    ) {
        viewModelScope.launch {
            val file = favoriteWallpaperLibrary.resolveFile(wallpaper)
            // Applies through WallpaperManager only; this never changes any theme lifecycle state.
            statusMessageFlow.value = when (val res = wallpaperGateway.applyWallpaperFile(file, target, cropMode, resolutionCap)) {
                is WallpaperApplyOutcome.Applied -> res.message
                is WallpaperApplyOutcome.BlockedUnsupportedFormat -> res.reason
                is WallpaperApplyOutcome.Failed -> res.reason
            }
        }
    }

    fun deleteFavoriteWallpaper(id: String) {
        viewModelScope.launch {
            val removed = favoriteWallpaperLibrary.delete(id)
            statusMessageFlow.value = if (removed) {
                "Removed favorite wallpaper."
            } else {
                "Could not remove that wallpaper."
            }
        }
    }

    fun clearSystemWallpaper(target: WallpaperApplyTarget) {
        viewModelScope.launch {
            when (val res = themeApplicationEngine.resetSystemWallpaper(target)) {
                is WallpaperApplyOutcome.Applied -> statusMessageFlow.value = res.message
                is WallpaperApplyOutcome.BlockedUnsupportedFormat -> statusMessageFlow.value = res.reason
                is WallpaperApplyOutcome.Failed -> statusMessageFlow.value = res.reason
            }
        }
    }

    fun setAccentOverride(hexOrNull: String?) {
        viewModelScope.launch { themeApplicationEngine.setAccentOverride(hexOrNull) }
    }

    fun setDynamicSystemAccent(enabled: Boolean) {
        viewModelScope.launch { themeApplicationEngine.setDynamicSystemAccent(enabled) }
    }

    fun setReducedEffectsMode(enabled: Boolean) {
        viewModelScope.launch { themeApplicationEngine.setReducedEffectsMode(enabled) }
    }

    fun setAdaptiveIconBackground(enabled: Boolean, hex: String? = null) {
        viewModelScope.launch { themeApplicationEngine.setAdaptiveIconBackground(enabled, hex) }
    }

    fun toggleFavorite(packageId: String, currentlyFavorite: Boolean) {
        viewModelScope.launch {
            repository.toggleFavorite(packageId, !currentlyFavorite)
        }
    }

    fun deleteTheme(packageId: String) {
        viewModelScope.launch {
            val result = repository.deleteTheme(packageId)
            refreshStorageStats()
            statusMessageFlow.value = result.message
        }
    }

    fun saveCustomization(updated: InstalledTheme) {
        viewModelScope.launch {
            repository.updateThemeCustomization(updated)
            statusMessageFlow.value = "Customization changes saved locally."
        }
    }

    fun applyHomeWallpaperIfRaster(theme: InstalledTheme) {
        val currentState = uiState.value.themeAppState
        applyWallpaperWithOptions(
            theme = theme,
            target = WallpaperApplyTarget.HOME,
            cropMode = currentState.wallpaperCropMode,
            resolutionCap = currentState.wallpaperResolutionCap,
        )
    }

    fun createBackupSnapshot(label: String) {
        viewModelScope.launch {
            val active = uiState.value.activeTheme
            repository.createBackupSnapshot(label, active)
            statusMessageFlow.value = "Local configuration snapshot saved with SHA-256 checksum."
        }
    }

    fun restoreBackup(record: BackupRecord) {
        viewModelScope.launch {
            when (val res = repository.restoreBackup(record)) {
                is BackupRestoreResult.Restored -> {
                    statusMessageFlow.value = "Verified SHA-256 and restored \"${res.themeName}\" with saved overrides."
                }
                is BackupRestoreResult.IntegrityMismatch -> {
                    statusMessageFlow.value = res.reason
                }
                is BackupRestoreResult.ThemeMissing -> {
                    statusMessageFlow.value = "Original package \"${res.themeName}\" is no longer installed."
                }
            }
        }
    }

    fun deleteBackup(id: String) {
        viewModelScope.launch { repository.deleteBackup(id) }
    }

    fun updateDarkModeOverride(mode: String) {
        viewModelScope.launch { preferences.setDarkModeOverride(mode) }
    }

    fun updateReducedTransparency(enabled: Boolean) {
        viewModelScope.launch { preferences.setReducedTransparency(enabled) }
    }

    fun updateReducedMotion(enabled: Boolean) {
        viewModelScope.launch { preferences.setReducedMotion(enabled) }
    }

    fun updateAutoVerifySha256(enabled: Boolean) {
        viewModelScope.launch { preferences.setAutoVerifySha256(enabled) }
    }

    fun clearLogs() {
        viewModelScope.launch { repository.clearLogs() }
    }

    fun dismissStatusMessage() {
        statusMessageFlow.value = null
    }

    fun refreshHomeRoleStatus() {
        homeRoleFlow.value = HomeRoleHelper.inspectHomeRoleStatus(context)
    }

    fun refreshRootCapabilities() {
        viewModelScope.launch {
            rootCapabilityFlow.value = rootRuntime.inspectCapabilitiesReadOnly()
        }
    }

    fun requestRootAuthorization(preferredEnvironment: RootEnvironmentType? = null) {
        viewModelScope.launch {
            val res = rootRuntime.requestExplicitAuthorization(preferredEnvironment)
            rootCapabilityFlow.value = rootRuntime.inspectCapabilitiesReadOnly()
            statusMessageFlow.value = res.message
        }
    }

    fun revokeRootAuthorization() {
        rootRuntime.revokeAuthorization()
        viewModelScope.launch {
            rootCapabilityFlow.value = rootRuntime.inspectCapabilitiesReadOnly()
        }
        statusMessageFlow.value = "Revoked in-app root authorization."
    }

    fun previewCategoryDryRun(category: SystemModificationCategory) {
        viewModelScope.launch {
            val caps = rootRuntime.inspectCapabilitiesReadOnly()
            rootCapabilityFlow.value = caps
            val active = uiState.value.activeTheme
            val manifest = buildInspectionManifestForCategory(category, caps, active)
            val assets = if (category == SystemModificationCategory.SYSTEM_FONT && !active?.bundledFontPath.isNullOrBlank()) {
                val f = java.io.File(active!!.bundledFontPath!!)
                if (f.exists()) mapOf("assets/fonts/${f.name}" to f.readBytes()) else emptyMap()
            } else {
                emptyMap()
            }
            activeRootAssetsFlow.value = assets
            activeRootPlanFlow.value = rootRuntime.planModificationDryRun(manifest, assets)
        }
    }

    fun dismissRootPlan() {
        activeRootPlanFlow.value = null
        activeRootAssetsFlow.value = emptyMap()
    }

    fun executeConfirmedRootPlan(plan: ModificationPlan) {
        viewModelScope.launch {
            val assets = activeRootAssetsFlow.value
            val outcome = rootRuntime.executePlan(plan, assetBytesByPath = assets, userConfirmed = true)
            activeRootPlanFlow.value = null
            activeRootAssetsFlow.value = emptyMap()
            rootCapabilityFlow.value = rootRuntime.inspectCapabilitiesReadOnly()
            statusMessageFlow.value = outcome.summary
        }
    }

    fun toggleInstalledRootMod(modificationId: String, enable: Boolean) {
        viewModelScope.launch {
            val outcome = rootRuntime.toggleModificationEnabled(modificationId, enable)
            statusMessageFlow.value = outcome.summary
        }
    }

    fun rollbackInstalledRootMod(modificationId: String) {
        viewModelScope.launch {
            val outcome = rootRuntime.rollbackAndRemoveModification(modificationId)
            statusMessageFlow.value = outcome.summary
        }
    }

    fun previewNineStepCapabilityCheck(category: SystemModificationCategory) {
        viewModelScope.launch {
            val caps = rootRuntime.inspectCapabilitiesReadOnly()
            val active = uiState.value.activeTheme
            val manifest = buildInspectionManifestForCategory(category, caps, active)
            val result = preModCapabilityValidator.validate9Step(
                manifest = manifest,
                rootAuthorized = uiState.value.rootAuthorizationState == RootAuthorizationState.GRANTED,
                backupReady = uiState.value.backups.isNotEmpty(),
                integrityVerified = false,
                userConfirmed = false,
            )
            capabilityValidationFlow.value = result
        }
    }

    fun dismissCapabilityValidationPreview() {
        capabilityValidationFlow.value = null
    }

    fun acknowledgeFirmwareUpdateBaseline() {
        val profile = expandedDeviceInspector.readExpandedDeviceProfile()
        firmwareUpdateMonitor.acknowledgeRevalidatedBaseline(profile)
        statusMessageFlow.value = "Updated firmware baseline to ${profile.buildId}; user theme configuration preserved."
    }

    fun exportDeviceTestReport() {
        val intel = uiState.value.deviceIntelligenceReport ?: return
        val records = uiState.value.installedRootMods.map { mod ->
            ModificationTestRecord(
                deviceModel = intel.profile.model,
                firmwareBuild = intel.profile.buildFingerprint,
                androidVersion = intel.profile.androidRelease,
                rootEnvironment = mod.rootEnvironment,
                modificationTested = "${mod.name} v${mod.version}",
                testResult = if (mod.verifiedPostInstall) "Verified" else "Unverified",
                recoveryResult = mod.recoveryInstructions,
                testedAtEpochMs = mod.installedAtEpochMs,
            )
        }
        val report = deviceTestingEngine.buildReusableTestReport(
            profile = intel.profile,
            oemProfile = intel.oemProfile,
            testRecords = records,
            monitorState = intel.updateMonitor,
        )
        exportedTestReportFlow.value = deviceTestingEngine.exportTestReportJson(report)
    }

    fun dismissExportedTestReport() {
        exportedTestReportFlow.value = null
    }

    fun registerTrustedRootPublisher(sourceId: String, publisherName: String, publicKeySpkiBase64: String) {
        val cleanId = sourceId.trim()
        val cleanName = publisherName.trim()
        val cleanKey = publicKeySpkiBase64.trim()
        if (cleanId.isBlank() || cleanName.isBlank() || cleanKey.isBlank()) {
            statusMessageFlow.value = "Source ID, publisher name, and ECDSA SPKI Base64 key are required."
            return
        }
        rootRuntime.registerTrustedPublisher(
            TrustedRootPublisher(
                sourceId = cleanId,
                publisherName = cleanName,
                algorithm = "SHA256withECDSA",
                publicKeySpkiBase64 = cleanKey,
            ),
        )
        trustedPublishersFlow.value = rootRuntime.listTrustedPublishers()
        statusMessageFlow.value = "Pinned trusted root publisher \"$cleanName\" ($cleanId)."
    }

    fun removeTrustedRootPublisher(sourceId: String) {
        rootRuntime.removeTrustedPublisher(sourceId)
        trustedPublishersFlow.value = rootRuntime.listTrustedPublishers()
        statusMessageFlow.value = "Removed trusted publisher \"$sourceId\"."
    }

    fun configureRroSigningKeystore(keystorePath: String, keystorePassword: String, keyAlias: String) {
        val result = rroSigningProvider.saveSigningConfig(
            OverlaySigningConfig(
                keystorePath = keystorePath.trim(),
                keystorePassword = keystorePassword,
                keyAlias = keyAlias.trim(),
            ),
        )
        rroSigningConfiguredFlow.value = rroSigningProvider.getSigningConfig() != null
        statusMessageFlow.value = result.fold(
            onSuccess = { "Saved on-device RRO signing keystore configuration." },
            onFailure = { "Invalid RRO keystore configuration: ${it.message}" },
        )
    }

    fun importSignedRootPackage(uri: Uri) {
        viewModelScope.launch {
            val stream = context.contentResolver.openInputStream(uri)
            if (stream == null) {
                statusMessageFlow.value = "Unable to open selected root modification package."
                return@launch
            }
            val parsed = stream.use { rootPackageImporter.parseDeclarativePackageZip(it) }
            when (parsed) {
                is RootPackageImportOutcome.Rejected -> {
                    statusMessageFlow.value = parsed.errors.firstOrNull() ?: "Root package rejected."
                }
                is RootPackageImportOutcome.ReadyForPlan -> {
                    activeRootAssetsFlow.value = parsed.assetsByPath
                    activeRootPlanFlow.value = rootRuntime.planModificationDryRun(parsed.manifest, parsed.assetsByPath)
                }
            }
        }
    }

    fun recordCurrentDeviceBuildVerified(featureId: String, state: FeatureSupportState, notes: String) {
        val profile = expandedDeviceInspector.readExpandedDeviceProfile()
        val feature = DeviceCapabilityFeature.entries.firstOrNull { it.id == featureId } ?: return
        val existing = firmwareStore.findExactMatch(profile.manufacturer, profile.model, profile.buildFingerprint)
        val mergedCaps = (existing?.testedCapabilities ?: emptyMap()) + (feature.id to state)
        val record = FirmwareCompatibilityRecord(
            recordId = existing?.recordId ?: "fw-${profile.buildId.lowercase().replace(Regex("[^a-z0-9]+"), "-")}",
            manufacturer = profile.manufacturer,
            model = profile.model,
            firmwareFingerprint = profile.buildFingerprint,
            androidApiLevel = profile.apiLevel,
            oemSoftwareVersion = profile.oemSoftwareVersion,
            modificationPackageVersion = existing?.modificationPackageVersion ?: "1.0.0",
            testedCapabilities = mergedCaps,
            knownFailures = if (notes.isNotBlank()) (existing?.knownFailures.orEmpty() + notes.trim()).distinct() else existing?.knownFailures.orEmpty(),
            recoveryProcedures = existing?.recoveryProcedures?.takeIf { it.isNotEmpty() }
                ?: listOf("Boot Android Safe Mode or remove /data/adb/modules/lamina_* via ADB."),
            requiresReviewAfterUpdate = false,
            sourceAttribution = "On-Device Verification Log",
            updatedAtEpochMs = System.currentTimeMillis(),
        )
        firmwareStore.upsertRecord(record)
        firmwareUpdateMonitor.acknowledgeRevalidatedBaseline(profile)
        firmwareRefreshTickFlow.value += 1
        statusMessageFlow.value = "Recorded ${feature.displayName} = ${state.label} for build ${profile.buildId}."
    }

    private fun buildInspectionManifestForCategory(
        category: SystemModificationCategory,
        caps: RootCapabilityReport,
        activeTheme: InstalledTheme?,
    ): SystemModificationPackageManifest {
        val compat = ModificationCompatibilityDeclaration(
            manufacturers = listOf(caps.deviceManufacturer),
            models = listOf(caps.deviceModel),
            firmwareFingerprints = listOf(caps.buildFingerprint),
            minApiLevel = caps.apiLevel,
            maxApiLevel = caps.apiLevel,
            requireExactDeviceMatch = true,
        )
        return when (category) {
            SystemModificationCategory.SYSTEM_FONT -> SystemModificationPackageManifest(
                id = "lamina.mod.font.${activeTheme?.packageId ?: "default"}",
                name = "Systemless Font (${activeTheme?.fontDescriptor?.displayName ?: "SF Pro Style"})",
                description = "Bind-mounts a cryptographically signed SFNT (.ttf/.otf) package without editing /system directly.",
                version = "1.0.0",
                category = category,
                targetResources = listOf("/system/fonts/Roboto-Regular.ttf"),
                compatibility = compat.copy(requiredCapabilities = listOf("systemless_module_mount")),
                backupStrategy = "Record original font mount state & SHA-256 baseline",
                installationProcedure = "Stage Magisk/KernelSU/APatch systemless module",
                verificationProcedure = "Verify module files under /data/adb/modules",
                removalProcedure = "Remove systemless module directory",
                rollbackProcedure = "Remove systemless module & reboot",
                trustedSourceId = "lamina-signed-package-required",
                publisherName = "Requires Signed Package",
                payload = DeclarativeModificationPayload(
                    fontSpec = SystemFontModificationSpec(
                        familyName = activeTheme?.fontDescriptor?.displayName ?: "SF Pro Style",
                        fontFiles = listOfNotNull(
                            activeTheme?.bundledFontPath?.let { "assets/fonts/${java.io.File(it).name}" },
                        ),
                    ),
                ),
            )
            SystemModificationCategory.RESOURCE_OVERLAY -> SystemModificationPackageManifest(
                id = "lamina.mod.rro.systemui",
                name = "SystemUI Accent & Surface RRO",
                description = "Dynamic non-static RRO targeting verified SystemUI overlayable resources.",
                version = "1.0.0",
                category = category,
                targetResources = listOf("com.android.systemui/color/system_accent1_500"),
                compatibility = compat.copy(requiredCapabilities = listOf("cmd_overlay", "aapt2")),
                backupStrategy = "Record baseline overlay enabled state",
                installationProcedure = "Compile signed RRO via AAPT2 & enable via cmd overlay",
                verificationProcedure = "Verify cmd overlay state",
                removalProcedure = "cmd overlay disable & remove module",
                rollbackProcedure = "Disable overlay & remove module",
                trustedSourceId = "lamina-signed-package-required",
                publisherName = "Requires Signed Package",
                payload = DeclarativeModificationPayload(
                    overlaySpec = RroOverlayModificationSpec(
                        overlayPackageName = "org.lamina.overlay.systemui",
                        targetPackage = "com.android.systemui",
                        colorResources = mapOf("lamina_accent_tint" to (activeTheme?.surfaceConfig?.accentTintHex ?: "#007AFF")),
                    ),
                ),
            )
            SystemModificationCategory.SYSTEM_ANIMATION -> SystemModificationPackageManifest(
                id = "lamina.mod.anim.scales",
                name = "Framework Animation Scale Profile",
                description = "Reversible Settings.Global window, transition, and animator scale tuning.",
                version = "1.0.0",
                category = category,
                targetResources = listOf(
                    "settings.global/window_animation_scale",
                    "settings.global/transition_animation_scale",
                    "settings.global/animator_duration_scale",
                ),
                compatibility = compat,
                backupStrategy = "Snapshot existing Settings.Global animation scales",
                installationProcedure = "Apply Settings.Global scale presets",
                verificationProcedure = "Read Settings.Global animation scale",
                removalProcedure = "Restore original Settings.Global scale snapshot",
                rollbackProcedure = "Restore original Settings.Global scale snapshot",
                trustedSourceId = "lamina-signed-package-required",
                publisherName = "Requires Signed Package",
                payload = DeclarativeModificationPayload(
                    animationSpec = SystemAnimationModificationSpec(
                        profileName = activeTheme?.animationConfig?.preset ?: "cupertino-smooth",
                        windowAnimationScale = 0.85f,
                        transitionAnimationScale = 0.85f,
                        animatorDurationScale = 0.9f,
                    ),
                ),
            )
            SystemModificationCategory.BOOT_ANIMATION -> SystemModificationPackageManifest(
                id = "lamina.mod.boot.cupertino",
                name = "Systemless Boot Animation",
                description = "Installs a validated STORE bootanimation.zip after backing up media path state.",
                version = "1.0.0",
                category = category,
                targetResources = listOf("/system/product/media/bootanimation.zip"),
                compatibility = compat.copy(requiredCapabilities = listOf("bootanimation_zip")),
                backupStrategy = "Verify & store original bootanimation metadata before staging",
                installationProcedure = "Stage STORE bootanimation.zip into systemless module",
                verificationProcedure = "Verify module archive & checksum",
                removalProcedure = "Remove systemless bootanimation module",
                rollbackProcedure = "Restore original bootanimation state",
                trustedSourceId = "lamina-signed-package-required",
                publisherName = "Requires Signed Package",
                payload = DeclarativeModificationPayload(
                    bootAnimationSpec = BootAnimationModificationSpec(
                        archiveRelativePath = "assets/bootanimation.zip",
                    ),
                ),
            )
            SystemModificationCategory.STATUS_NAV_APPEARANCE -> SystemModificationPackageManifest(
                id = "lamina.mod.statusnav.metrics",
                name = "Status & Navigation Metrics RRO",
                description = "Applies safe status/navigation spacing RROs without touching keyguard security.",
                version = "1.0.0",
                category = category,
                targetResources = listOf("com.android.systemui/dimen/status_bar_padding_start"),
                compatibility = compat.copy(requiredCapabilities = listOf("cmd_overlay", "aapt2")),
                backupStrategy = "Snapshot overlay state",
                installationProcedure = "Compile signed status/nav RRO",
                verificationProcedure = "Verify overlay enabled state",
                removalProcedure = "Disable overlay & remove module",
                rollbackProcedure = "Disable overlay & remove module",
                trustedSourceId = "lamina-signed-package-required",
                publisherName = "Requires Signed Package",
                payload = DeclarativeModificationPayload(
                    statusNavSpec = StatusNavAppearanceSpec(
                        overlaySpec = RroOverlayModificationSpec(
                            overlayPackageName = "org.lamina.overlay.statusnav",
                            targetPackage = "com.android.systemui",
                            dimenResources = mapOf("status_bar_padding_start" to "12dp"),
                        ),
                    ),
                ),
            )
            SystemModificationCategory.SYSTEM_ICON_RESOURCES -> SystemModificationPackageManifest(
                id = "lamina.mod.icons.framework",
                name = "Framework & SystemUI Icon Resources",
                description = "Targets verified framework/SystemUI resources only; third-party internal app icons remain unsupported.",
                version = "1.0.0",
                category = category,
                targetResources = listOf("com.android.systemui/drawable/ic_qs_wifi"),
                compatibility = compat.copy(requiredCapabilities = listOf("cmd_overlay", "aapt2")),
                backupStrategy = "Snapshot overlay state",
                installationProcedure = "Compile signed SystemUI icon RRO",
                verificationProcedure = "Verify overlay state",
                removalProcedure = "Disable overlay & remove module",
                rollbackProcedure = "Disable overlay & remove module",
                trustedSourceId = "lamina-signed-package-required",
                publisherName = "Requires Signed Package",
                payload = DeclarativeModificationPayload(
                    systemIconSpec = SystemIconModificationSpec(
                        targetScope = SystemIconTargetScope.SYSTEM_UI,
                        overlaySpec = RroOverlayModificationSpec(
                            overlayPackageName = "org.lamina.overlay.sysicons",
                            targetPackage = "com.android.systemui",
                            colorResources = mapOf("qs_icon_tint" to "#007AFF"),
                        ),
                    ),
                ),
            )
        }
    }

    private suspend fun refreshStorageStats() {
        storageBytesFlow.value = repository.getInstalledStorageBytes()
    }
}

private fun RootRuntimeCoordinator.installedModsOrEmpty() = installedModifications

private data class BaseDataBundle(
    val themes: List<InstalledTheme>,
    val backups: List<BackupRecord>,
    val logs: List<OperationLogEntry>,
    val settings: LaminaAppSettings,
    val homeRole: DefaultHomeRoleStatus,
)

private data class LauncherThemeBundle(
    val appState: ActiveThemeApplicationState,
    val gridConfig: LauncherGridConfig,
    val workspace: LauncherWorkspaceState,
    val apps: List<LauncherAppInfo>,
)

private data class RootRuntimeBundle(
    val capReport: RootCapabilityReport?,
    val authState: RootAuthorizationState,
    val installedMods: List<InstalledSystemModificationRecord>,
    val auditLogs: List<RootAuditLogEntry>,
    val activePlan: ModificationPlan?,
)

private data class Phase5AndRootMetaBundle(
    val validationPreview: PreModificationValidationResult?,
    val exportedTestReportJson: String?,
    val trustedPublishers: List<TrustedRootPublisher>,
    val rroSigningConfigured: Boolean,
)
