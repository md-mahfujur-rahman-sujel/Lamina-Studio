package org.lamina.android.feature.launcher

import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.ContextCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.lamina.android.core.model.LauncherAppInfo
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

sealed class AppLaunchResult {
    data class Launched(val appLabel: String, val componentKey: String) : AppLaunchResult()
    data class Unavailable(val appLabel: String, val reason: String) : AppLaunchResult()
}

interface AppDiscoveryGateway {
    val appsFlow: StateFlow<List<LauncherAppInfo>>
    suspend fun refreshDiscoveredApps(): List<LauncherAppInfo>
    suspend fun loadAppIconBitmap(packageName: String, activityName: String): Bitmap?
    fun launchApplication(packageName: String, activityName: String, fallbackLabel: String): AppLaunchResult
    fun openApplicationInfo(packageName: String): Boolean
}

/**
 * Discovers launcher-visible Android applications using targeted ACTION_MAIN + CATEGORY_LAUNCHER
 * queries (respecting Android 11+ package visibility without requesting QUERY_ALL_PACKAGES),
 * caches icon bitmaps, handles disabled/removed activities gracefully, and listens to live package changes.
 */
@Singleton
class PackageManagerAppDiscoveryRepository @Inject constructor(
    @ApplicationContext private val context: Context,
) : AppDiscoveryGateway {

    private val _appsFlow = MutableStateFlow<List<LauncherAppInfo>>(emptyList())
    override val appsFlow: StateFlow<List<LauncherAppInfo>> = _appsFlow.asStateFlow()

    private val iconCache = ConcurrentHashMap<String, Bitmap>()
    @Volatile
    private var receiverRegistered = false

    private val packageChangeReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            refreshAppsSync()
        }
    }

    init {
        registerPackageObservers()
    }

    override suspend fun refreshDiscoveredApps(): List<LauncherAppInfo> = withContext(Dispatchers.IO) {
        refreshAppsSync()
    }

    private fun refreshAppsSync(): List<LauncherAppInfo> {
        val pm = context.packageManager
        val mainIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)

        val resolveInfos: List<ResolveInfo> = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.queryIntentActivities(
                    mainIntent,
                    PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_ALL.toLong()),
                )
            } else {
                @Suppress("DEPRECATION")
                pm.queryIntentActivities(mainIntent, 0)
            }
        }.getOrDefault(emptyList())

        val discovered = resolveInfos.mapNotNull { info ->
            val activityInfo = info.activityInfo ?: return@mapNotNull null
            val pkgName = activityInfo.packageName ?: return@mapNotNull null
            val actName = activityInfo.name ?: return@mapNotNull null
            val appInfo = activityInfo.applicationInfo

            val label = runCatching { info.loadLabel(pm).toString().trim() }
                .getOrNull()
                ?.takeIf { it.isNotEmpty() }
                ?: pkgName

            val isSystem = appInfo != null &&
                ((appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0 ||
                    (appInfo.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0)

            val pkgTimestamps = runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    pm.getPackageInfo(pkgName, PackageManager.PackageInfoFlags.of(0))
                } else {
                    @Suppress("DEPRECATION")
                    pm.getPackageInfo(pkgName, 0)
                }
            }.getOrNull()

            val enabled = activityInfo.enabled && (appInfo?.enabled ?: true)

            LauncherAppInfo(
                packageName = pkgName,
                activityName = actName,
                label = label,
                category = mapApplicationCategory(appInfo),
                isSystemApp = isSystem,
                isEnabled = enabled,
                isAvailable = enabled,
                lastUpdatedEpochMs = pkgTimestamps?.lastUpdateTime ?: 0L,
            )
        }
            .distinctBy { it.componentKey }
            .sortedBy { it.label.lowercase() }

        // Evict stale icons for uninstalled packages
        val validKeys = discovered.map { it.componentKey }.toSet()
        iconCache.keys.removeAll { it !in validKeys }

        _appsFlow.value = discovered
        return discovered
    }

    override suspend fun loadAppIconBitmap(packageName: String, activityName: String): Bitmap? =
        withContext(Dispatchers.IO) {
            val key = "$packageName/$activityName"
            iconCache[key]?.let { return@withContext it }

            val drawable: Drawable = runCatching {
                context.packageManager.getActivityIcon(ComponentName(packageName, activityName))
            }.getOrElse {
                runCatching { context.packageManager.getApplicationIcon(packageName) }.getOrNull()
            } ?: return@withContext null

            val bitmap = drawableToBitmap(drawable)
            if (bitmap != null) {
                iconCache[key] = bitmap
            }
            bitmap
        }

    override fun launchApplication(
        packageName: String,
        activityName: String,
        fallbackLabel: String,
    ): AppLaunchResult {
        val component = ComponentName(packageName, activityName)
        val launchIntent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
            this.component = component
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        }

        return try {
            val resolved = context.packageManager.resolveActivity(launchIntent, 0)
            if (resolved == null) {
                // Fall back to getLaunchIntentForPackage if activity component changed on app update
                val pkgFallback = context.packageManager.getLaunchIntentForPackage(packageName)
                if (pkgFallback != null) {
                    pkgFallback.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    context.startActivity(pkgFallback)
                    return AppLaunchResult.Launched(fallbackLabel, "$packageName/$activityName")
                }
                refreshAppsSync()
                return AppLaunchResult.Unavailable(
                    appLabel = fallbackLabel,
                    reason = "\"$fallbackLabel\" is no longer installed, hidden, or disabled on this device.",
                )
            }
            context.startActivity(launchIntent)
            AppLaunchResult.Launched(fallbackLabel, "$packageName/$activityName")
        } catch (_: ActivityNotFoundException) {
            refreshAppsSync()
            AppLaunchResult.Unavailable(
                appLabel = fallbackLabel,
                reason = "Activity for \"$fallbackLabel\" could not be found (removed or disabled).",
            )
        } catch (sec: SecurityException) {
            AppLaunchResult.Unavailable(
                appLabel = fallbackLabel,
                reason = "Android denied launch permission for \"$fallbackLabel\": ${sec.message ?: "security restriction"}.",
            )
        } catch (ex: Exception) {
            AppLaunchResult.Unavailable(
                appLabel = fallbackLabel,
                reason = "Unable to launch \"$fallbackLabel\": ${ex.message ?: "unexpected error"}.",
            )
        }
    }

    override fun openApplicationInfo(packageName: String): Boolean {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.fromParts("package", packageName, null)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    private fun registerPackageObservers() {
        if (receiverRegistered) return
        val pkgFilter = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_CHANGED)
            addAction(Intent.ACTION_PACKAGE_REPLACED)
            addDataScheme("package")
        }
        val extFilter = IntentFilter().apply {
            addAction(Intent.ACTION_EXTERNAL_APPLICATIONS_AVAILABLE)
            addAction(Intent.ACTION_EXTERNAL_APPLICATIONS_UNAVAILABLE)
        }
        runCatching {
            ContextCompat.registerReceiver(context, packageChangeReceiver, pkgFilter, ContextCompat.RECEIVER_EXPORTED)
            ContextCompat.registerReceiver(context, packageChangeReceiver, extFilter, ContextCompat.RECEIVER_EXPORTED)
            receiverRegistered = true
        }
    }

    private fun mapApplicationCategory(appInfo: ApplicationInfo?): String {
        if (appInfo == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return "Other"
        return when (appInfo.category) {
            ApplicationInfo.CATEGORY_GAME -> "Games"
            ApplicationInfo.CATEGORY_AUDIO -> "Audio"
            ApplicationInfo.CATEGORY_VIDEO -> "Video"
            ApplicationInfo.CATEGORY_IMAGE -> "Photography"
            ApplicationInfo.CATEGORY_SOCIAL -> "Social"
            ApplicationInfo.CATEGORY_NEWS -> "News"
            ApplicationInfo.CATEGORY_MAPS -> "Maps"
            ApplicationInfo.CATEGORY_PRODUCTIVITY -> "Productivity"
            else -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                appInfo.category == ApplicationInfo.CATEGORY_ACCESSIBILITY
            ) {
                "Accessibility"
            } else {
                "Utilities"
            }
        }
    }

    private fun drawableToBitmap(drawable: Drawable): Bitmap? {
        if (drawable is BitmapDrawable && drawable.bitmap != null) {
            return drawable.bitmap
        }
        val width = drawable.intrinsicWidth.takeIf { it > 0 } ?: 128
        val height = drawable.intrinsicHeight.takeIf { it > 0 } ?: 128
        return runCatching {
            val bitmap = Bitmap.createBitmap(width.coerceAtMost(256), height.coerceAtMost(256), Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            drawable.setBounds(0, 0, canvas.width, canvas.height)
            drawable.draw(canvas)
            bitmap
        }.getOrNull()
    }
}
