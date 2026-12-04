package org.lamina.android.ui

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesomeMosaic
import androidx.compose.material.icons.rounded.CollectionsBookmark
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.PhonelinkSetup
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import org.lamina.android.feature.companion.CompanionViewModel
import org.lamina.android.feature.companion.ControlCenterScreen
import org.lamina.android.feature.companion.LockCompanionScreen
import org.lamina.android.feature.companion.NotificationCompanionScreen
import org.lamina.android.feature.companion.PermissionsDashboardScreen
import org.lamina.android.ui.screens.BackupRecoveryScreen
import org.lamina.android.ui.screens.CustomizationStudioScreen
import org.lamina.android.ui.screens.DeviceCompatibilityScreen
import org.lamina.android.ui.screens.HomeDashboardScreen
import org.lamina.android.ui.screens.IconsScreen
import org.lamina.android.ui.screens.ImportThemeScreen
import org.lamina.android.ui.screens.RootStudioScreen
import org.lamina.android.ui.screens.SettingsScreen
import org.lamina.android.ui.screens.ThemeDetailsScreen
import org.lamina.android.ui.screens.ThemeLibraryScreen
import org.lamina.android.ui.screens.ThemePreviewScreen
import org.lamina.android.ui.screens.TypographyScreen
import org.lamina.android.ui.screens.WallpapersScreen
import org.lamina.android.LaminaHomeActivity
import org.lamina.android.feature.launcher.HomeRoleHelper
import org.lamina.android.feature.marketplace.MarketplaceScreen
import org.lamina.android.feature.marketplace.MarketplaceViewModel
import org.lamina.android.ui.screens.WelcomeScreen

object LaminaRoutes {
    const val WELCOME = "welcome"
    const val HOME = "home"
    const val MARKETPLACE = "marketplace"
    const val LIBRARY = "library"
    const val IMPORT = "import"
    const val DETAILS = "details/{packageId}"
    const val PREVIEW = "preview"
    const val STUDIO = "studio"
    const val TYPOGRAPHY = "typography"
    const val WALLPAPERS = "wallpapers"
    const val ICONS = "icons"
    const val COMPATIBILITY = "compatibility"
    const val ROOT_STUDIO = "root_studio"
    const val BACKUP = "backup"
    const val SETTINGS = "settings"
    const val CONTROL_CENTER = "control_center"
    const val NOTIFICATIONS = "notifications"
    const val LOCK_COMPANION = "lock_companion"
    const val PERMISSIONS = "permissions"

    fun details(packageId: String): String = "details/${android.net.Uri.encode(packageId)}"
}

private data class BottomNavDest(
    val route: String,
    val label: String,
    val icon: ImageVector,
)

@Composable
fun LaminaNavHost(
    viewModel: MainViewModel,
    requestedRoute: String? = null,
    onConsumeRequestedRoute: () -> Unit = {},
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val favoriteWallpapers by viewModel.favoriteWallpapers.collectAsStateWithLifecycle()
    val companionViewModel: CompanionViewModel = hiltViewModel()
    val companionState by companionViewModel.uiState.collectAsStateWithLifecycle()
    val marketplaceViewModel: MarketplaceViewModel = hiltViewModel()
    val marketplaceState by marketplaceViewModel.uiState.collectAsStateWithLifecycle()
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    val homeRoleLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) {
        viewModel.refreshHomeRoleStatus()
    }

    LaunchedEffect(state.themes) {
        marketplaceViewModel.syncInstalledThemes(state.themes)
    }

    LaunchedEffect(marketplaceState.statusMessage) {
        val msg = marketplaceState.statusMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
        }
    }

    LaunchedEffect(state.statusMessage) {
        val msg = state.statusMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.dismissStatusMessage()
        }
    }

    LaunchedEffect(companionState.statusMessage) {
        val msg = companionState.statusMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            companionViewModel.dismissStatusMessage()
        }
    }

    LaunchedEffect(requestedRoute) {
        val target = when (requestedRoute) {
            LaminaRoutes.CONTROL_CENTER,
            LaminaRoutes.NOTIFICATIONS,
            LaminaRoutes.LOCK_COMPANION,
            LaminaRoutes.PERMISSIONS,
            LaminaRoutes.WALLPAPERS,
            LaminaRoutes.STUDIO,
            LaminaRoutes.LIBRARY,
            LaminaRoutes.HOME,
            -> requestedRoute
            else -> null
        }
        if (target != null) {
            navController.navigate(target) {
                launchSingleTop = true
            }
            onConsumeRequestedRoute()
        }
    }

    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route

    val bottomItems = remember {
        listOf(
            BottomNavDest(LaminaRoutes.HOME, "Home", Icons.Rounded.Home),
            BottomNavDest(LaminaRoutes.LIBRARY, "Library", Icons.Rounded.CollectionsBookmark),
            BottomNavDest(LaminaRoutes.STUDIO, "Studio", Icons.Rounded.AutoAwesomeMosaic),
            BottomNavDest(LaminaRoutes.COMPATIBILITY, "Device", Icons.Rounded.PhonelinkSetup),
            BottomNavDest(LaminaRoutes.SETTINGS, "Settings", Icons.Rounded.Settings),
        )
    }

    val showBottomBar = currentRoute in bottomItems.map { it.route }

    Scaffold(
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        bottomBar = {
            if (showBottomBar) {
                NavigationBar {
                    bottomItems.forEach { dest ->
                        NavigationBarItem(
                            selected = currentRoute == dest.route,
                            onClick = {
                                navController.navigate(dest.route) {
                                    popUpTo(LaminaRoutes.HOME) { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = { Icon(dest.icon, contentDescription = dest.label) },
                            label = { Text(dest.label) },
                        )
                    }
                }
            }
        },
    ) { innerPadding ->
        val startDestination = if (state.settings.onboardingCompleted) LaminaRoutes.HOME else LaminaRoutes.WELCOME

        NavHost(
            navController = navController,
            startDestination = startDestination,
            modifier = Modifier.padding(innerPadding),
            // Fade-through: the incoming screen settles in slightly after the outgoing one clears.
            enterTransition = {
                fadeIn(tween(240, delayMillis = 70, easing = LinearOutSlowInEasing)) +
                    scaleIn(tween(300, easing = FastOutSlowInEasing), initialScale = 0.97f)
            },
            exitTransition = { fadeOut(tween(110, easing = FastOutSlowInEasing)) },
            popEnterTransition = {
                fadeIn(tween(240, delayMillis = 70, easing = LinearOutSlowInEasing)) +
                    scaleIn(tween(300, easing = FastOutSlowInEasing), initialScale = 0.97f)
            },
            popExitTransition = { fadeOut(tween(110, easing = FastOutSlowInEasing)) },
        ) {
            composable(LaminaRoutes.WELCOME) {
                WelcomeScreen(
                    onGetStarted = {
                        viewModel.completeOnboarding()
                        navController.navigate(LaminaRoutes.HOME) {
                            popUpTo(LaminaRoutes.WELCOME) { inclusive = true }
                        }
                    },
                    onOpenImport = {
                        viewModel.completeOnboarding()
                        navController.navigate(LaminaRoutes.IMPORT) {
                            popUpTo(LaminaRoutes.WELCOME) { inclusive = true }
                        }
                    },
                )
            }

            composable(LaminaRoutes.HOME) {
                HomeDashboardScreen(
                    state = state,
                    onOpenImport = { navController.navigate(LaminaRoutes.IMPORT) },
                    onOpenMarketplace = { navController.navigate(LaminaRoutes.MARKETPLACE) },
                    onOpenLibrary = { navController.navigate(LaminaRoutes.LIBRARY) },
                    onOpenPreview = { navController.navigate(LaminaRoutes.PREVIEW) },
                    onOpenRootStudio = { navController.navigate(LaminaRoutes.ROOT_STUDIO) },
                    onOpenBackup = { navController.navigate(LaminaRoutes.BACKUP) },
                    onOpenCompatibility = { navController.navigate(LaminaRoutes.COMPATIBILITY) },
                    onOpenLauncherHome = {
                        context.startActivity(Intent(context, LaminaHomeActivity::class.java))
                    },
                    onSelectDefaultHome = {
                        homeRoleLauncher.launch(HomeRoleHelper.createUserDefaultHomeSelectionIntent(context))
                    },
                    onOpenControlCenter = { navController.navigate(LaminaRoutes.CONTROL_CENTER) },
                    onOpenNotifications = { navController.navigate(LaminaRoutes.NOTIFICATIONS) },
                    onOpenLockCompanion = { navController.navigate(LaminaRoutes.LOCK_COMPANION) },
                    onOpenPermissions = { navController.navigate(LaminaRoutes.PERMISSIONS) },
                )
            }

            composable(LaminaRoutes.MARKETPLACE) {
                MarketplaceScreen(
                    state = marketplaceState,
                    installedThemes = state.themes,
                    onBack = { navController.popBackStack() },
                    onQueryChange = marketplaceViewModel::updateQuery,
                    onSearchSubmit = marketplaceViewModel::refreshCatalog,
                    onSelectCategory = marketplaceViewModel::selectCategory,
                    onSelectSort = marketplaceViewModel::selectSort,
                    onUpdateServerUrl = marketplaceViewModel::updateBaseUrl,
                    onOpenDetail = marketplaceViewModel::openDetail,
                    onDismissDetail = marketplaceViewModel::dismissDetail,
                    onInstallTheme = marketplaceViewModel::installLatestVersion,
                    onRemoveTheme = marketplaceViewModel::removeTheme,
                )
            }

            composable(LaminaRoutes.LIBRARY) {
                ThemeLibraryScreen(
                    state = state,
                    onOpenImport = { navController.navigate(LaminaRoutes.IMPORT) },
                    onOpenDetails = { id -> navController.navigate(LaminaRoutes.details(id)) },
                    onActivateTheme = { id ->
                        viewModel.activateTheme(id)
                        navController.navigate(LaminaRoutes.PREVIEW)
                    },
                    onApplyThemeToLauncher = { id -> viewModel.applyThemeToLauncher(id) },
                    onToggleFavorite = viewModel::toggleFavorite,
                    onDeleteTheme = viewModel::deleteTheme,
                )
            }

            composable(LaminaRoutes.IMPORT) {
                ImportThemeScreen(
                    importState = state.importState,
                    onBack = { navController.popBackStack() },
                    onSelectZipUri = { uri, replace -> viewModel.importThemeArchive(uri, replace) },
                    onReset = viewModel::resetImportState,
                    onOpenPreview = { navController.navigate(LaminaRoutes.PREVIEW) },
                    onOpenDetails = { pkgId -> navController.navigate(LaminaRoutes.details(pkgId)) },
                )
            }

            composable(
                route = LaminaRoutes.DETAILS,
                arguments = listOf(navArgument("packageId") { type = NavType.StringType }),
            ) { entry ->
                val packageId = android.net.Uri.decode(entry.arguments?.getString("packageId").orEmpty())
                val theme = state.themes.firstOrNull { it.packageId == packageId }
                val componentSupport = remember(theme, state.compatibilityReport) {
                    theme?.let(viewModel::evaluateThemeComponents).orEmpty()
                }
                ThemeDetailsScreen(
                    theme = theme,
                    themeAppState = state.themeAppState,
                    componentSupport = componentSupport,
                    onBack = { navController.popBackStack() },
                    onActivate = {
                        viewModel.activateTheme(packageId)
                        navController.navigate(LaminaRoutes.PREVIEW)
                    },
                    onApplySelectedToLauncher = { sel ->
                        viewModel.applyThemeToLauncher(packageId, sel)
                    },
                    onRestorePreviousSnapshot = viewModel::restorePreviousLauncherAppearance,
                    onResetLauncherDefaults = viewModel::resetLauncherToDefaults,
                    onToggleFavorite = { fav -> viewModel.toggleFavorite(packageId, fav) },
                    onOpenPreview = {
                        viewModel.activateTheme(packageId)
                        navController.navigate(LaminaRoutes.PREVIEW)
                    },
                    onOpenLauncherHome = {
                        context.startActivity(Intent(context, LaminaHomeActivity::class.java))
                    },
                    onOpenReimport = {
                        viewModel.resetImportState()
                        navController.navigate(LaminaRoutes.IMPORT)
                    },
                    onDelete = {
                        viewModel.deleteTheme(packageId)
                        navController.popBackStack()
                    },
                )
            }

            composable(LaminaRoutes.PREVIEW) {
                ThemePreviewScreen(
                    theme = state.activeTheme,
                    settings = state.settings,
                    themeAppState = state.themeAppState,
                    gridConfig = state.gridConfig,
                    onBack = { navController.popBackStack() },
                    onOpenStudio = { navController.navigate(LaminaRoutes.STUDIO) },
                    onApplyThemeToLauncher = { id -> viewModel.applyThemeToLauncher(id) },
                )
            }

            composable(LaminaRoutes.STUDIO) {
                CustomizationStudioScreen(
                    theme = state.activeTheme,
                    themeAppState = state.themeAppState,
                    onSaveCustomization = viewModel::saveCustomization,
                    onApplyThemeToLauncher = { id -> viewModel.applyThemeToLauncher(id) },
                    onAccentOverrideChange = viewModel::setAccentOverride,
                    onDynamicAccentChange = viewModel::setDynamicSystemAccent,
                    onReducedEffectsChange = viewModel::setReducedEffectsMode,
                    onAdaptiveIconBgChange = viewModel::setAdaptiveIconBackground,
                    onOpenTypography = { navController.navigate(LaminaRoutes.TYPOGRAPHY) },
                    onOpenWallpapers = { navController.navigate(LaminaRoutes.WALLPAPERS) },
                    onOpenIcons = { navController.navigate(LaminaRoutes.ICONS) },
                    onOpenPreview = { navController.navigate(LaminaRoutes.PREVIEW) },
                )
            }

            composable(LaminaRoutes.TYPOGRAPHY) {
                TypographyScreen(
                    theme = state.activeTheme,
                    onBack = { navController.popBackStack() },
                    onSaveCustomization = viewModel::saveCustomization,
                )
            }

            composable(LaminaRoutes.WALLPAPERS) {
                WallpapersScreen(
                    theme = state.activeTheme,
                    themeAppState = state.themeAppState,
                    onBack = { navController.popBackStack() },
                    onApplyWallpaper = viewModel::applyWallpaperWithOptions,
                    onClearSystemWallpaper = viewModel::clearSystemWallpaper,
                    favorites = favoriteWallpapers,
                    favoriteFileResolver = viewModel::favoriteWallpaperFile,
                    onImportFavorite = viewModel::importFavoriteWallpaper,
                    onApplyFavorite = viewModel::applyFavoriteWallpaper,
                    onDeleteFavorite = viewModel::deleteFavoriteWallpaper,
                )
            }

            composable(LaminaRoutes.ICONS) {
                IconsScreen(
                    theme = state.activeTheme,
                    iconCoverage = state.iconCoverage,
                    onBack = { navController.popBackStack() },
                    onSaveCustomization = viewModel::saveCustomization,
                )
            }

            composable(LaminaRoutes.COMPATIBILITY) {
                DeviceCompatibilityScreen(
                    report = state.compatibilityReport,
                    activeTheme = state.activeTheme,
                    onOpenRootStudio = { navController.navigate(LaminaRoutes.ROOT_STUDIO) },
                    deviceIntelligence = state.deviceIntelligenceReport,
                    capabilityValidationPreview = state.capabilityValidationPreview,
                    exportedTestReportJson = state.exportedTestReportJson,
                    onAcknowledgeFirmwareUpdate = viewModel::acknowledgeFirmwareUpdateBaseline,
                    onExportTestReport = viewModel::exportDeviceTestReport,
                    onDismissTestReport = viewModel::dismissExportedTestReport,
                    onPreviewNineStepCheck = viewModel::previewNineStepCapabilityCheck,
                    onDismissValidationPreview = viewModel::dismissCapabilityValidationPreview,
                    onRecordDeviceVerification = viewModel::recordCurrentDeviceBuildVerified,
                )
            }

            composable(LaminaRoutes.ROOT_STUDIO) {
                RootStudioScreen(
                    rootStudioState = state.rootStudioState,
                    logs = state.logs,
                    onBack = { navController.popBackStack() },
                    onOpenBackup = { navController.navigate(LaminaRoutes.BACKUP) },
                    capabilityReport = state.rootCapabilityReport,
                    authorizationState = state.rootAuthorizationState,
                    installedModifications = state.installedRootMods,
                    rootAuditLogs = state.rootAuditLogs,
                    activePlan = state.activeRootPlan,
                    trustedPublishers = state.trustedRootPublishers,
                    rroSigningConfigured = state.rroSigningConfigured,
                    onRefreshCapabilities = viewModel::refreshRootCapabilities,
                    onRequestAuthorization = viewModel::requestRootAuthorization,
                    onRevokeAuthorization = viewModel::revokeRootAuthorization,
                    onPreviewCategoryDryRun = viewModel::previewCategoryDryRun,
                    onImportSignedRootPackage = viewModel::importSignedRootPackage,
                    onRegisterTrustedPublisher = viewModel::registerTrustedRootPublisher,
                    onRemoveTrustedPublisher = viewModel::removeTrustedRootPublisher,
                    onConfigureRroSigning = viewModel::configureRroSigningKeystore,
                    onDismissPlan = viewModel::dismissRootPlan,
                    onConfirmExecutePlan = viewModel::executeConfirmedRootPlan,
                    onToggleModEnabled = viewModel::toggleInstalledRootMod,
                    onRollbackMod = viewModel::rollbackInstalledRootMod,
                )
            }

            composable(LaminaRoutes.BACKUP) {
                BackupRecoveryScreen(
                    backups = state.backups,
                    activeTheme = state.activeTheme,
                    onBack = { navController.popBackStack() },
                    onCreateSnapshot = viewModel::createBackupSnapshot,
                    onRestoreSnapshot = viewModel::restoreBackup,
                    onDeleteSnapshot = viewModel::deleteBackup,
                )
            }

            composable(LaminaRoutes.SETTINGS) {
                SettingsScreen(
                    state = state,
                    onDarkModeChange = viewModel::updateDarkModeOverride,
                    onReducedTransparencyChange = viewModel::updateReducedTransparency,
                    onReducedMotionChange = viewModel::updateReducedMotion,
                    onAutoVerifyChange = viewModel::updateAutoVerifySha256,
                    onClearLogs = viewModel::clearLogs,
                    onOpenBackup = { navController.navigate(LaminaRoutes.BACKUP) },
                    onOpenRootStudio = { navController.navigate(LaminaRoutes.ROOT_STUDIO) },
                    onOpenLauncherHome = {
                        context.startActivity(Intent(context, LaminaHomeActivity::class.java))
                    },
                    onSwitchDefaultLauncher = {
                        homeRoleLauncher.launch(HomeRoleHelper.createHomeSettingsSwitchIntent(context))
                    },
                    onOpenPermissions = { navController.navigate(LaminaRoutes.PERMISSIONS) },
                    onOpenControlCenter = { navController.navigate(LaminaRoutes.CONTROL_CENTER) },
                )
            }

            composable(LaminaRoutes.CONTROL_CENTER) {
                ControlCenterScreen(
                    viewModel = companionViewModel,
                    onBack = { navController.popBackStack() },
                    onOpenNotifications = { navController.navigate(LaminaRoutes.NOTIFICATIONS) },
                    onOpenLockCompanion = { navController.navigate(LaminaRoutes.LOCK_COMPANION) },
                    onOpenPermissions = { navController.navigate(LaminaRoutes.PERMISSIONS) },
                )
            }

            composable(LaminaRoutes.NOTIFICATIONS) {
                NotificationCompanionScreen(
                    viewModel = companionViewModel,
                    onBack = { navController.popBackStack() },
                )
            }

            composable(LaminaRoutes.LOCK_COMPANION) {
                LockCompanionScreen(
                    viewModel = companionViewModel,
                    onBack = { navController.popBackStack() },
                    onOpenWallpapers = { navController.navigate(LaminaRoutes.WALLPAPERS) },
                )
            }

            composable(LaminaRoutes.PERMISSIONS) {
                PermissionsDashboardScreen(
                    viewModel = companionViewModel,
                    onBack = { navController.popBackStack() },
                )
            }
        }
    }
}
