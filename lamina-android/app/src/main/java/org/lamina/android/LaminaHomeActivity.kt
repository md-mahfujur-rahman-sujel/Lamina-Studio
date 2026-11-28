package org.lamina.android

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.window.layout.FoldingFeature
import androidx.window.layout.WindowInfoTracker
import dagger.hilt.android.AndroidEntryPoint
import org.lamina.android.core.designsystem.LaminaTheme
import org.lamina.android.core.widgetengine.LaminaWidgetHostManager
import org.lamina.android.core.widgetengine.WidgetProviderDescriptor
import org.lamina.android.feature.companion.AndroidSystemControlBridge
import org.lamina.android.feature.companion.EXTRA_LAMINA_ROUTE
import org.lamina.android.feature.launcher.HomeRoleHelper
import org.lamina.android.feature.launcher.LaminaFoldPosture
import org.lamina.android.feature.launcher.LauncherHomeScreen
import org.lamina.android.feature.launcher.LauncherViewModel
import javax.inject.Inject

private const val REQUEST_CODE_CONFIGURE_WIDGET = 7004

@AndroidEntryPoint
class LaminaHomeActivity : ComponentActivity() {

    @Inject
    lateinit var widgetHostManager: LaminaWidgetHostManager

    private val launcherViewModel: LauncherViewModel by viewModels()
    private var pendingBindWidget: Pair<Int, WidgetProviderDescriptor>? = null
    private var pendingConfigureWidget: Pair<Int, WidgetProviderDescriptor>? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            val state by launcherViewModel.uiState.collectAsStateWithLifecycle()
            var foldPosture by remember { mutableStateOf(LaminaFoldPosture.FLAT) }
            LaunchedEffect(this@LaminaHomeActivity) {
                WindowInfoTracker.getOrCreate(this@LaminaHomeActivity)
                    .windowLayoutInfo(this@LaminaHomeActivity)
                    .collect { info ->
                        val folding = info.displayFeatures.filterIsInstance<FoldingFeature>().firstOrNull()
                        foldPosture = when {
                            folding == null || folding.state != FoldingFeature.State.HALF_OPENED ->
                                LaminaFoldPosture.FLAT
                            folding.orientation == FoldingFeature.Orientation.VERTICAL ->
                                LaminaFoldPosture.HALF_OPENED_BOOK
                            else -> LaminaFoldPosture.HALF_OPENED_TABLETOP
                        }
                    }
            }
            val roleLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.StartActivityForResult(),
            ) {
                launcherViewModel.refreshRoleAndApps()
            }
            val widgetBindLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.StartActivityForResult(),
            ) { result ->
                val pending = pendingBindWidget
                pendingBindWidget = null
                if (pending != null) {
                    launcherViewModel.onSystemWidgetBindResult(
                        appWidgetId = pending.first,
                        descriptor = pending.second,
                        granted = result.resultCode == Activity.RESULT_OK,
                    )
                }
            }

            val darkMode = when (state.appSettings.darkModeOverride) {
                "dark" -> true
                "light" -> false
                else -> isSystemInDarkTheme()
            }
            val lightIcons = state.gridConfig.lightStatusBarIcons ?: !darkMode

            LaunchedEffect(state.gridConfig.windowImmersiveMode, lightIcons) {
                AndroidSystemControlBridge.applyWindowSystemBarAppearance(
                    activity = this@LaminaHomeActivity,
                    immersiveBars = state.gridConfig.windowImmersiveMode,
                    lightBarIcons = lightIcons,
                )
            }

            LaminaTheme(
                darkModeOverride = state.appSettings.darkModeOverride,
                accentTintHex = state.themeAppState.userAccentOverrideHex
                    ?: state.activeTheme?.surfaceConfig?.accentTintHex
                    ?: "#007AFF",
            ) {
                LauncherHomeScreen(
                    viewModel = launcherViewModel,
                    foldPosture = foldPosture,
                    onRequestSetDefaultLauncher = {
                        roleLauncher.launch(HomeRoleHelper.createUserDefaultHomeSelectionIntent(this))
                    },
                    onOpenSystemHomeSettings = {
                        roleLauncher.launch(HomeRoleHelper.createHomeSettingsSwitchIntent(this))
                    },
                    onOpenLaminaStudio = { openMainAppRoute(null) },
                    onRequestWidgetBind = { appWidgetId, descriptor ->
                        pendingBindWidget = appWidgetId to descriptor
                        val intent = widgetHostManager.createBindPermissionIntent(
                            appWidgetId = appWidgetId,
                            provider = descriptor.toComponentName(),
                        )
                        widgetBindLauncher.launch(intent)
                    },
                    onLaunchWidgetConfigure = { appWidgetId, descriptor ->
                        pendingConfigureWidget = appWidgetId to descriptor
                        val started = widgetHostManager.startWidgetConfigureActivity(
                            activity = this,
                            appWidgetId = appWidgetId,
                            requestCode = REQUEST_CODE_CONFIGURE_WIDGET,
                        )
                        if (!started) {
                            pendingConfigureWidget = null
                            launcherViewModel.onWidgetConfigureResult(appWidgetId, descriptor, ok = true)
                        }
                    },
                    onOpenControlCenter = { openMainAppRoute("control_center") },
                    onOpenNotificationsCompanion = { openMainAppRoute("notifications") },
                )
            }
        }
    }

    private fun openMainAppRoute(route: String?) {
        startActivity(
            Intent(this, MainActivity::class.java).apply {
                if (!route.isNullOrBlank()) {
                    putExtra(EXTRA_LAMINA_ROUTE, route)
                }
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            },
        )
    }

    override fun onStart() {
        super.onStart()
        widgetHostManager.startListening()
    }

    override fun onStop() {
        super.onStop()
        widgetHostManager.stopListening()
    }

    override fun onResume() {
        super.onResume()
        launcherViewModel.refreshRoleAndApps()
    }

    @Deprecated("Required by AppWidgetHost.startAppWidgetConfigureActivityForResult")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQUEST_CODE_CONFIGURE_WIDGET) {
            val pending = pendingConfigureWidget
            pendingConfigureWidget = null
            if (pending != null) {
                launcherViewModel.onWidgetConfigureResult(
                    appWidgetId = pending.first,
                    descriptor = pending.second,
                    ok = resultCode == Activity.RESULT_OK,
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        // Pressing the system Home button while already on Lamina Home returns to Page 1 cleanly.
        launcherViewModel.handleHomeButtonOrBackPress()
    }
}
