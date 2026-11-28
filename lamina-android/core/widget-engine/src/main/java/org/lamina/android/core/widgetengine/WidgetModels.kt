package org.lamina.android.core.widgetengine

import android.content.ComponentName

data class WidgetProviderDescriptor(
    val providerPackage: String,
    val providerClass: String,
    val appName: String,
    val label: String,
    val defaultColSpan: Int,
    val defaultRowSpan: Int,
    val minColSpan: Int,
    val minRowSpan: Int,
    val resizableHorizontal: Boolean,
    val resizableVertical: Boolean,
    val hasConfigureActivity: Boolean,
    val configureOptional: Boolean,
    val description: String,
) {
    val componentKey: String
        get() = "$providerPackage/$providerClass"

    fun toComponentName(): ComponentName = ComponentName(providerPackage, providerClass)
}

sealed class WidgetBindOutcome {
    data class BoundReady(
        val appWidgetId: Int,
        val descriptor: WidgetProviderDescriptor,
        val needsUserConfiguration: Boolean,
    ) : WidgetBindOutcome()

    data class NeedsSystemBindPermission(
        val appWidgetId: Int,
        val descriptor: WidgetProviderDescriptor,
    ) : WidgetBindOutcome()

    data class Failed(val reason: String) : WidgetBindOutcome()
}

data class WidgetHostDiagnostics(
    val hostListening: Boolean,
    val discoveredProviderCount: Int,
    val boundWidgetIds: List<Int>,
    val hostId: Int,
)
