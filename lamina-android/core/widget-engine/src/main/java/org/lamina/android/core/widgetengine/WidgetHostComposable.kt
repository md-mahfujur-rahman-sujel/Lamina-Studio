package org.lamina.android.core.widgetengine

import android.appwidget.AppWidgetHostView
import android.view.ViewGroup
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BrokenImage
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.OpenWith
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import org.lamina.android.core.designsystem.AmberWarning
import org.lamina.android.core.designsystem.LaminaVisualTokens
import org.lamina.android.core.designsystem.laminaBackdropBlur
import org.lamina.android.core.model.LauncherSlotItem

@Composable
fun LaminaAndroidWidgetCard(
    widgetItem: LauncherSlotItem.WidgetItem,
    hostManager: LaminaWidgetHostManager,
    tokens: LaminaVisualTokens,
    editMode: Boolean,
    isDropTargetHighlighted: Boolean = false,
    onOpenResizeSheet: () -> Unit,
    onOpenConfigure: () -> Unit,
    onRemoveWidget: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val providerInfo = remember(widgetItem.appWidgetId, widgetItem.providerPackage, widgetItem.providerClass) {
        hostManager.getAppWidgetInfo(widgetItem.appWidgetId)
    }
    val cardHeightDp = (widgetItem.rowSpan.coerceIn(1, 4) * 92 + (widgetItem.rowSpan - 1) * 10).dp
    val cornerRadius = tokens.cardCornerRadius

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(cardHeightDp)
            .padding(widgetItem.spacingDp.coerceIn(2, 16).dp)
            .semantics {
                contentDescription = "Android widget ${widgetItem.label}, ${widgetItem.colSpan} by ${widgetItem.rowSpan} cells"
            },
    ) {
        if (widgetItem.backgroundTintEnabled) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .clip(RoundedCornerShape(cornerRadius))
                    .laminaBackdropBlur(tokens)
                    .background(tokens.glassContainerColor.copy(alpha = (tokens.glassOpacity * 0.78f).coerceIn(0.24f, 0.88f))),
            )
        }

        Surface(
            modifier = Modifier.fillMaxSize(),
            shape = RoundedCornerShape(cornerRadius),
            color = Color.Transparent,
            border = BorderStroke(
                width = if (isDropTargetHighlighted || editMode) 1.5.dp else 0.75.dp,
                color = if (isDropTargetHighlighted || editMode) tokens.accentColor else tokens.glassBorderColor,
            ),
        ) {
            if (providerInfo == null) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.BrokenImage,
                        contentDescription = null,
                        tint = AmberWarning,
                        modifier = Modifier.size(22.dp),
                    )
                    Text(
                        text = "${widgetItem.label} unavailable",
                        color = tokens.textPrimary,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "Widget provider removed or unbound.",
                        color = tokens.textSecondary,
                        fontSize = 11.sp,
                        maxLines = 1,
                    )
                    OutlinedButton(onClick = onRemoveWidget) {
                        Text("Remove", fontSize = 11.sp)
                    }
                }
            } else {
                Box(modifier = Modifier.fillMaxSize()) {
                    AndroidView(
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(RoundedCornerShape(cornerRadius)),
                        factory = { viewCtx ->
                            hostManager.createHostView(
                                uiContext = viewCtx,
                                appWidgetId = widgetItem.appWidgetId,
                                info = providerInfo,
                                colSpan = widgetItem.colSpan,
                                rowSpan = widgetItem.rowSpan,
                            ) ?: LaminaHostView(viewCtx)
                        },
                        update = { view ->
                            if (view is AppWidgetHostView) {
                                hostManager.updateWidgetSize(view, widgetItem.colSpan, widgetItem.rowSpan)
                            }
                        },
                        onRelease = { view ->
                            (view.parent as? ViewGroup)?.removeView(view)
                        },
                    )

                    if (editMode) {
                        Row(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(6.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            if (providerInfo.configure != null) {
                                FilledTonalIconButton(
                                    onClick = onOpenConfigure,
                                    modifier = Modifier.size(34.dp),
                                ) {
                                    Icon(
                                        Icons.Rounded.Settings,
                                        contentDescription = "Configure ${widgetItem.label}",
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            }
                            FilledTonalIconButton(
                                onClick = onOpenResizeSheet,
                                modifier = Modifier.size(34.dp),
                            ) {
                                Icon(
                                    Icons.Rounded.OpenWith,
                                    contentDescription = "Resize ${widgetItem.label}",
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                            FilledTonalIconButton(
                                onClick = onRemoveWidget,
                                modifier = Modifier.size(34.dp),
                            ) {
                                Icon(
                                    Icons.Rounded.DeleteOutline,
                                    contentDescription = "Remove ${widgetItem.label}",
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
