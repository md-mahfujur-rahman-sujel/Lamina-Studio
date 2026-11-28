package org.lamina.android.core.widgetengine

import android.app.Activity
import android.app.PendingIntent
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Bundle
import android.os.UserHandle
import android.view.ViewGroup
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

const val LAMINA_APP_WIDGET_HOST_ID = 0x4C414D49 // "LAMI"

class LaminaAppWidgetHost(
    context: Context,
    hostId: Int = LAMINA_APP_WIDGET_HOST_ID,
) : AppWidgetHost(context, hostId) {

    override fun onCreateView(
        context: Context,
        appWidgetId: Int,
        appWidget: AppWidgetProviderInfo?,
    ): AppWidgetHostView {
        return LaminaHostView(context)
    }
}

class LaminaHostView(context: Context) : AppWidgetHostView(context) {
    override fun getDescendantFocusability(): Int = ViewGroup.FOCUS_BLOCK_DESCENDANTS
}

@Singleton
class LaminaWidgetHostManager @Inject constructor(
    @ApplicationContext private val appContext: Context,
) {
    private val appWidgetManager: AppWidgetManager = AppWidgetManager.getInstance(appContext)
    private val appWidgetHost = LaminaAppWidgetHost(appContext, LAMINA_APP_WIDGET_HOST_ID)
    private var listening = false

    private val _providersFlow = MutableStateFlow<List<WidgetProviderDescriptor>>(emptyList())
    val providersFlow: StateFlow<List<WidgetProviderDescriptor>> = _providersFlow.asStateFlow()

    fun startListening() {
        if (listening) return
        runCatching {
            appWidgetHost.startListening()
            listening = true
        }
    }

    fun stopListening() {
        if (!listening) return
        runCatching {
            appWidgetHost.stopListening()
        }
        listening = false
    }

    fun isListening(): Boolean = listening

    suspend fun refreshInstalledProviders(gridColumns: Int = 4): List<WidgetProviderDescriptor> =
        withContext(Dispatchers.IO) {
            val pm = appContext.packageManager
            val rawProviders = runCatching { appWidgetManager.installedProviders }.getOrDefault(emptyList())
            val descriptors = rawProviders.mapNotNull { info ->
                val provider = info.provider ?: return@mapNotNull null
                val appLabel = runCatching {
                    val appInfo = pm.getApplicationInfo(provider.packageName, 0)
                    pm.getApplicationLabel(appInfo).toString()
                }.getOrDefault(provider.packageName)
                val widgetLabel = runCatching { info.loadLabel(pm) }.getOrNull().orEmpty().ifBlank {
                    provider.shortClassName.substringAfterLast('.')
                }
                val (defCols, defRows) = WidgetLayoutEngine.computeGridSpan(
                    minWidthDp = info.minWidth,
                    minHeightDp = info.minHeight,
                    gridColumns = gridColumns,
                )
                val (minCols, minRows) = if (info.minResizeWidth > 0 && info.minResizeHeight > 0) {
                    WidgetLayoutEngine.computeGridSpan(
                        minWidthDp = info.minResizeWidth,
                        minHeightDp = info.minResizeHeight,
                        gridColumns = gridColumns,
                    )
                } else {
                    1 to 1
                }
                val configOptional = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    (info.widgetFeatures and AppWidgetProviderInfo.WIDGET_FEATURE_CONFIGURATION_OPTIONAL) != 0
                } else {
                    false
                }
                val descText = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    runCatching { info.loadDescription(appContext)?.toString() }.getOrNull().orEmpty()
                } else {
                    ""
                }

                WidgetProviderDescriptor(
                    providerPackage = provider.packageName,
                    providerClass = provider.className,
                    appName = appLabel,
                    label = widgetLabel,
                    defaultColSpan = defCols,
                    defaultRowSpan = defRows,
                    minColSpan = minCols.coerceAtMost(defCols),
                    minRowSpan = minRows.coerceAtMost(defRows),
                    resizableHorizontal = (info.resizeMode and AppWidgetProviderInfo.RESIZE_HORIZONTAL) != 0,
                    resizableVertical = (info.resizeMode and AppWidgetProviderInfo.RESIZE_VERTICAL) != 0,
                    hasConfigureActivity = info.configure != null,
                    configureOptional = configOptional,
                    description = descText,
                )
            }.sortedWith(
                compareBy<WidgetProviderDescriptor> { it.appName.lowercase() }
                    .thenBy { it.label.lowercase() },
            )
            _providersFlow.value = descriptors
            descriptors
        }

    fun loadProviderPreviewDrawable(
        descriptor: WidgetProviderDescriptor,
    ): Drawable? {
        val info = findProviderInfo(descriptor.toComponentName()) ?: return null
        val densityDpi = appContext.resources.displayMetrics.densityDpi
        return runCatching {
            info.loadPreviewImage(appContext, densityDpi)
                ?: info.loadIcon(appContext, densityDpi)
        }.getOrNull()
    }

    fun findProviderInfo(component: ComponentName): AppWidgetProviderInfo? =
        runCatching { appWidgetManager.installedProviders }
            .getOrDefault(emptyList())
            .firstOrNull { it.provider == component }

    fun getAppWidgetInfo(appWidgetId: Int): AppWidgetProviderInfo? =
        runCatching { appWidgetManager.getAppWidgetInfo(appWidgetId) }.getOrNull()

    fun allocateAndAttemptBind(descriptor: WidgetProviderDescriptor): WidgetBindOutcome {
        val info = findProviderInfo(descriptor.toComponentName())
            ?: return WidgetBindOutcome.Failed("Widget provider ${descriptor.label} is unavailable.")

        val widgetId = runCatching { appWidgetHost.allocateAppWidgetId() }.getOrElse { ex ->
            return WidgetBindOutcome.Failed("Unable to allocate AppWidget ID: ${ex.message}")
        }

        val boundDirectly = runCatching {
            appWidgetManager.bindAppWidgetIdIfAllowed(widgetId, info.provider)
        }.getOrDefault(false)

        return if (boundDirectly) {
            WidgetBindOutcome.BoundReady(
                appWidgetId = widgetId,
                descriptor = descriptor,
                needsUserConfiguration = info.configure != null && !descriptor.configureOptional,
            )
        } else {
            WidgetBindOutcome.NeedsSystemBindPermission(
                appWidgetId = widgetId,
                descriptor = descriptor,
            )
        }
    }

    fun createBindPermissionIntent(
        appWidgetId: Int,
        provider: ComponentName,
    ): Intent = Intent(AppWidgetManager.ACTION_APPWIDGET_BIND).apply {
        putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
        putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, provider)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER_PROFILE, android.os.Process.myUserHandle())
        }
    }

    fun startWidgetConfigureActivity(
        activity: Activity,
        appWidgetId: Int,
        requestCode: Int,
    ): Boolean {
        val info = getAppWidgetInfo(appWidgetId) ?: return false
        if (info.configure == null) return false
        return runCatching {
            appWidgetHost.startAppWidgetConfigureActivityForResult(
                activity,
                appWidgetId,
                0,
                requestCode,
                null,
            )
            true
        }.getOrDefault(false)
    }

    fun deleteAppWidgetId(appWidgetId: Int) {
        if (appWidgetId <= 0) return
        runCatching {
            appWidgetHost.deleteAppWidgetId(appWidgetId)
        }
    }

    fun createHostView(
        uiContext: Context,
        appWidgetId: Int,
        info: AppWidgetProviderInfo,
        colSpan: Int,
        rowSpan: Int,
    ): AppWidgetHostView? {
        val hostView = runCatching {
            appWidgetHost.createView(uiContext, appWidgetId, info)
        }.getOrNull() ?: return null
        hostView.setAppWidget(appWidgetId, info)
        updateWidgetSize(hostView, colSpan, rowSpan)
        return hostView
    }

    fun updateWidgetSize(
        hostView: AppWidgetHostView,
        colSpan: Int,
        rowSpan: Int,
        cellWidthDp: Int = 78,
        cellHeightDp: Int = 88,
    ) {
        val minW = (colSpan * cellWidthDp).coerceAtLeast(60)
        val minH = (rowSpan * cellHeightDp).coerceAtLeast(60)
        val maxW = (minW + 24)
        val maxH = (minH + 24)
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                hostView.updateAppWidgetSize(
                    Bundle(),
                    listOf(android.util.SizeF(minW.toFloat(), minH.toFloat())),
                )
            } else {
                @Suppress("DEPRECATION")
                hostView.updateAppWidgetSize(null, minW, minH, maxW, maxH)
            }
        }
    }

    fun getDiagnostics(): WidgetHostDiagnostics {
        val boundIds = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            runCatching { appWidgetHost.appWidgetIds.toList() }.getOrDefault(emptyList())
        } else {
            emptyList()
        }
        return WidgetHostDiagnostics(
            hostListening = listening,
            discoveredProviderCount = _providersFlow.value.size,
            boundWidgetIds = boundIds,
            hostId = LAMINA_APP_WIDGET_HOST_ID,
        )
    }
}
