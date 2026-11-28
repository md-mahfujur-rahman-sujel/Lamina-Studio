package org.lamina.android.feature.launcher

import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import org.lamina.android.core.model.DefaultHomeRoleStatus

/**
 * Handles Android Default Home Launcher inspection and user-controlled opt-in selection.
 * Uses RoleManager (ROLE_HOME) on Android 10+ (API 29+) and falls back gracefully to
 * Settings.ACTION_HOME_SETTINGS on older Android releases (API 26-28).
 * Never attempts to force default launcher status.
 */
object HomeRoleHelper {

    fun inspectHomeRoleStatus(context: Context): DefaultHomeRoleStatus {
        val homeIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val resolvedPkg = runCatching {
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.resolveActivity(
                    homeIntent,
                    PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong()),
                )
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.resolveActivity(homeIntent, PackageManager.MATCH_DEFAULT_ONLY)
            }
            info?.activityInfo?.packageName
        }.getOrNull()

        val supportsRoleManager = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
        val heldByRoleManager = if (supportsRoleManager) {
            runCatching {
                val rm = context.getSystemService(RoleManager::class.java)
                rm != null && rm.isRoleAvailable(RoleManager.ROLE_HOME) && rm.isRoleHeld(RoleManager.ROLE_HOME)
            }.getOrDefault(false)
        } else {
            false
        }

        val isDefault = heldByRoleManager || resolvedPkg == context.packageName
        val note = when {
            isDefault -> "Lamina is active as your user-selected Default Home app. You can switch back anytime via Android Home Settings."
            supportsRoleManager -> "Another launcher (${resolvedPkg ?: "system default"}) is currently active. Choose Lamina voluntarily via RoleManager or Android Default Apps."
            else -> "Android ${Build.VERSION.RELEASE} uses Settings > Home App for launcher switching."
        }

        return DefaultHomeRoleStatus(
            isDefaultHome = isDefault,
            currentDefaultPackage = resolvedPkg,
            supportsRoleManager = supportsRoleManager,
            statusNote = note,
        )
    }

    /**
     * Returns an intent to request ROLE_HOME via RoleManager (API 29+) when not yet held,
     * or opens Android's Default Home Settings so users can switch to or away from Lamina anytime.
     */
    fun createUserDefaultHomeSelectionIntent(context: Context): Intent {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val rm = runCatching { context.getSystemService(RoleManager::class.java) }.getOrNull()
            if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_HOME) && !rm.isRoleHeld(RoleManager.ROLE_HOME)) {
                return rm.createRequestRoleIntent(RoleManager.ROLE_HOME)
            }
        }
        val homeSettings = Intent(Settings.ACTION_HOME_SETTINGS)
        if (context.packageManager.resolveActivity(homeSettings, 0) != null) {
            return homeSettings
        }
        return Intent(Settings.ACTION_SETTINGS)
    }

    fun createHomeSettingsSwitchIntent(context: Context): Intent {
        val homeSettings = Intent(Settings.ACTION_HOME_SETTINGS)
        if (context.packageManager.resolveActivity(homeSettings, 0) != null) {
            return homeSettings
        }
        return Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS).takeIf {
            context.packageManager.resolveActivity(it, 0) != null
        } ?: Intent(Settings.ACTION_SETTINGS)
    }
}
