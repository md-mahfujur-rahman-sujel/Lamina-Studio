package org.lamina.android

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dagger.hilt.android.AndroidEntryPoint
import org.lamina.android.core.designsystem.LaminaTheme
import org.lamina.android.feature.companion.AndroidSystemControlBridge
import org.lamina.android.feature.companion.EXTRA_LAMINA_ROUTE
import org.lamina.android.ui.LaminaNavHost
import org.lamina.android.ui.MainViewModel

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    private var requestedRoute by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        requestedRoute = intent?.getStringExtra(EXTRA_LAMINA_ROUTE)

        setContent {
            val viewModel: MainViewModel = hiltViewModel()
            val state by viewModel.uiState.collectAsStateWithLifecycle()

            val darkMode = when (state.settings.darkModeOverride) {
                "dark" -> true
                "light" -> false
                else -> isSystemInDarkTheme()
            }
            val lightIcons = state.gridConfig.lightStatusBarIcons ?: !darkMode

            LaunchedEffect(lightIcons) {
                AndroidSystemControlBridge.applyWindowSystemBarAppearance(
                    activity = this@MainActivity,
                    immersiveBars = false,
                    lightBarIcons = lightIcons,
                )
            }

            LaminaTheme(
                darkModeOverride = state.settings.darkModeOverride,
                accentTintHex = state.themeAppState.userAccentOverrideHex
                    ?: state.activeTheme?.surfaceConfig?.accentTintHex
                    ?: "#007AFF",
            ) {
                LaminaNavHost(
                    viewModel = viewModel,
                    requestedRoute = requestedRoute,
                    onConsumeRequestedRoute = { requestedRoute = null },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val route = intent.getStringExtra(EXTRA_LAMINA_ROUTE)
        if (!route.isNullOrBlank()) {
            requestedRoute = route
        }
    }
}
