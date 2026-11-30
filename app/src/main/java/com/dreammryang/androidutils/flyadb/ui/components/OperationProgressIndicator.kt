package com.dreammryang.androidutils.flyadb.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import com.dreammryang.androidutils.flyadb.core.R
import com.dreammryang.androidutils.flyadb.core.model.OperationStatus
import com.dreammryang.androidutils.flyadb.ui.theme.AppDimens
import com.dreammryang.androidutils.flyadb.ui.theme.AppTheme

/**
 * 统一进度指示条：当 [progress] 为 `null` 时展示不确定进度动画，否则展示 `0.0..1.0` 确定进度。
 */
@Composable
fun OperationProgressIndicator(
    progress: Float?,
    modifier: Modifier = Modifier,
) {
    if (progress == null) {
        LinearProgressIndicator(modifier = modifier.fillMaxWidth())
    } else {
        LinearProgressIndicator(
            progress = { progress.coerceIn(0f, 1f) },
            modifier = modifier.fillMaxWidth(),
        )
    }
}

/**
 * 统一操作状态反馈组件。
 *
 * - [OperationStatus.Running]：内联展示加载圈、进度条与状态文本；
 * - [OperationStatus.Success] / [OperationStatus.Failed]：在顶部以悬浮横幅形式展示并支持手动关闭。
 */
@Composable
fun OperationStatusMessage(
    status: OperationStatus,
    modifier: Modifier = Modifier,
    showProgress: Boolean = true,
) {
    var dismissed by remember(status) { mutableStateOf(false) }

    AnimatedVisibility(
        visible = status is OperationStatus.Running,
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = modifier,
    ) {
        val runningStatus = status as? OperationStatus.Running ?: return@AnimatedVisibility
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(AppDimens.ControlRadius),
            color = MaterialTheme.colorScheme.surfaceContainer,
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                    )
                    if (runningStatus.text.isNotBlank()) {
                        Text(
                            text = runningStatus.text,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }
                if (showProgress && runningStatus.progress != null) {
                    OperationProgressIndicator(progress = runningStatus.progress)
                }
            }
        }
    }

    if (!dismissed && (status is OperationStatus.Success || status is OperationStatus.Failed)) {
        val semantic = AppTheme.semanticColors
        Popup(
            alignment = Alignment.TopCenter,
            properties =
                PopupProperties(
                    focusable = false,
                    dismissOnBackPress = false,
                    dismissOnClickOutside = false,
                ),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = AppDimens.ScreenPadding, vertical = 60.dp),
            ) {
                when (status) {
                    is OperationStatus.Success ->
                        StatusToastBanner(
                            title = status.text,
                            suggestion = null,
                            icon = AppIcons.CheckCircle,
                            containerColor = semantic.successContainer,
                            borderColor = semantic.success.copy(alpha = 0.35f),
                            contentColor = semantic.onSuccessContainer,
                            onDismiss = { dismissed = true },
                        )
                    is OperationStatus.Failed ->
                        StatusToastBanner(
                            title = status.text,
                            suggestion = status.suggestion.takeIf { it.isNotBlank() },
                            icon = AppIcons.Warning,
                            containerColor = MaterialTheme.colorScheme.errorContainer,
                            borderColor = MaterialTheme.colorScheme.error.copy(alpha = 0.35f),
                            contentColor = MaterialTheme.colorScheme.onErrorContainer,
                            onDismiss = { dismissed = true },
                        )
                    OperationStatus.Idle, is OperationStatus.Running -> Unit
                }
            }
        }
    }
}

/**
 * 顶部状态提示浮层横幅（供成功与失败状态复用）。
 */
@Composable
private fun StatusToastBanner(
    title: String,
    suggestion: String?,
    icon: ImageVector,
    containerColor: Color,
    borderColor: Color,
    contentColor: Color,
    onDismiss: () -> Unit,
) {
    val hasSuggestion = !suggestion.isNullOrBlank()
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(AppDimens.CardRadius),
        color = containerColor,
        border = BorderStroke(1.dp, borderColor),
        shadowElevation = 8.dp,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, top = 10.dp, bottom = 10.dp, end = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = if (hasSuggestion) Alignment.Top else Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier =
                    Modifier
                        .then(if (hasSuggestion) Modifier.padding(top = 2.dp) else Modifier)
                        .size(18.dp),
                tint = contentColor,
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = if (hasSuggestion) FontWeight.SemiBold else FontWeight.Medium,
                    color = contentColor,
                )
                if (hasSuggestion) {
                    Text(
                        text = suggestion,
                        style = MaterialTheme.typography.bodySmall,
                        color = contentColor.copy(alpha = 0.88f),
                    )
                }
            }
            IconButton(
                onClick = onDismiss,
                modifier = Modifier.size(32.dp),
            ) {
                Icon(
                    imageVector = AppIcons.Close,
                    contentDescription = stringResource(R.string.action_cancel),
                    modifier = Modifier.size(16.dp),
                    tint = contentColor,
                )
            }
        }
    }
}
