package com.dreammryang.androidutils.flyadb.ui.remote

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dreammryang.androidutils.flyadb.core.R
import com.dreammryang.androidutils.flyadb.core.model.OperationStatus
import com.dreammryang.androidutils.flyadb.ui.components.AppIcons
import com.dreammryang.androidutils.flyadb.ui.theme.AdbManagerTheme

@Composable
fun RemoteControlScreen(
    bottomPadding: Dp = 0.dp,
    onBackClick: () -> Unit,
    viewModel: RemoteControlViewModel = viewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    RemoteControlContent(bottomPadding, uiState, onBackClick, viewModel::sendKey)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun RemoteControlContent(
    bottomPadding: Dp = 0.dp,
    uiState: RemoteControlUiState,
    onBackClick: () -> Unit,
    onKeyClick: (RemoteKey) -> Unit,
) {
    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.remote_title),
                        fontWeight = FontWeight.SemiBold,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBackClick) {
                        Icon(AppIcons.Back, stringResource(R.string.action_back))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(bottom = bottomPadding),
        ) {
            RemoteStatus(uiState.status)
            RemotePanel(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                onKeyClick = onKeyClick,
            )
        }
    }
}

@Composable
internal fun RemotePanel(
    modifier: Modifier = Modifier,
    onKeyClick: (RemoteKey) -> Unit,
) {
    BoxWithConstraints(
        modifier = modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        val landscape = maxWidth >= 480.dp && maxWidth > maxHeight
        val directionSize = (maxHeight - if (landscape) 80.dp else 272.dp).coerceIn(148.dp, 228.dp)
        Surface(
            modifier = if (landscape) {
                Modifier
                    .widthIn(max = 640.dp)
                    .fillMaxSize()
            } else {
                Modifier
                    .widthIn(max = 340.dp)
                    .fillMaxHeight()
                    .fillMaxWidth()
            },
            shape = RoundedCornerShape(32.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
        ) {
            if (landscape) {
                Row(
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(24.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                        verticalArrangement = Arrangement.SpaceEvenly,
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        RemoteRow(powerKeys, onKeyClick)
                        DirectionPad(directionSize, onKeyClick)
                    }
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                        verticalArrangement = Arrangement.SpaceEvenly,
                    ) {
                        RemoteRow(navigationKeys, onKeyClick)
                        RemoteRow(volumeKeys, onKeyClick)
                        RemoteRow(mediaKeys, onKeyClick)
                    }
                }
            } else {
                Column(
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.SpaceEvenly,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    RemoteRow(powerKeys, onKeyClick)
                    DirectionPad(directionSize, onKeyClick)
                    RemoteRow(navigationKeys, onKeyClick)
                    RemoteRow(volumeKeys, onKeyClick)
                    RemoteRow(mediaKeys, onKeyClick)
                }
            }
        }
    }
}

@Composable
private fun DirectionPad(diameter: Dp, onKeyClick: (RemoteKey) -> Unit) {
    val keySize = (diameter.value / 3).toInt().dp
    Box(
        modifier = Modifier
            .size(diameter)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh, CircleShape),
    ) {
        DirectionKey(
            key = RemoteKey.Up,
            icon = AppIcons.ChevronUp,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .size(keySize),
            onKeyClick = onKeyClick,
        )
        DirectionKey(
            key = RemoteKey.Left,
            icon = AppIcons.ChevronLeft,
            modifier = Modifier
                .align(Alignment.CenterStart)
                .size(keySize),
            onKeyClick = onKeyClick,
        )
        DirectionKey(
            key = RemoteKey.Right,
            icon = AppIcons.ChevronRight,
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .size(keySize),
            onKeyClick = onKeyClick,
        )
        DirectionKey(
            key = RemoteKey.Down,
            icon = AppIcons.ChevronDown,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .size(keySize),
            onKeyClick = onKeyClick,
        )
        RemoteKeySurface(
            key = RemoteKey.Center,
            modifier = Modifier
                .align(Alignment.Center)
                .size(keySize),
            onKeyClick = onKeyClick,
            shape = CircleShape,
            color = MaterialTheme.colorScheme.primaryContainer,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
        ) {
            Text(
                text = stringResource(RemoteKey.Center.labelRes),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun DirectionKey(
    key: RemoteKey,
    icon: ImageVector,
    modifier: Modifier,
    onKeyClick: (RemoteKey) -> Unit,
) {
    RemoteKeySurface(
        key = key,
        modifier = modifier,
        onKeyClick = onKeyClick,
        shape = CircleShape,
        color = Color.Transparent,
    ) {
        Icon(icon, null, Modifier.size(26.dp))
    }
}

@Composable
private fun RemoteRow(keys: List<KeyAction>, onKeyClick: (RemoteKey) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        keys.forEach { (key, icon) ->
            RemoteKeySurface(
                key = key,
                modifier = Modifier
                    .weight(1f)
                    .height(58.dp),
                onKeyClick = onKeyClick,
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                        tint = if (key == RemoteKey.Power) MaterialTheme.colorScheme.error
                        else MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = stringResource(key.labelRes),
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun RemoteKeySurface(
    key: RemoteKey,
    modifier: Modifier,
    onKeyClick: (RemoteKey) -> Unit,
    shape: Shape = RoundedCornerShape(18.dp),
    color: Color,
    border: BorderStroke? = null,
    content: @Composable () -> Unit,
) {
    val label = stringResource(key.labelRes)
    Surface(
        onClick = { onKeyClick(key) },
        modifier = modifier.semantics { contentDescription = label },
        shape = shape,
        color = color,
        border = border,
    ) {
        Box(contentAlignment = Alignment.Center) {
            content()
        }
    }
}

@Composable
private fun RemoteStatus(status: OperationStatus) {
    var showDetails by remember(status) { mutableStateOf(false) }
    val text = when (status) {
        OperationStatus.Idle -> ""
        is OperationStatus.Running -> status.text
        is OperationStatus.Success -> status.text
        is OperationStatus.Failed -> stringResource(R.string.device_status_error_format, status.text, status.suggestion)
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(28.dp)
            .padding(horizontal = 20.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(
                enabled = status is OperationStatus.Failed,
                role = Role.Button,
            ) {
                showDetails = true
            },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = if (status is OperationStatus.Failed) MaterialTheme.colorScheme.error
            else MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.labelMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
    if (showDetails && status is OperationStatus.Failed) {
        AlertDialog(
            onDismissRequest = { showDetails = false },
            title = { Text(status.text) },
            text = { Text(status.suggestion) },
            confirmButton = {
                Button(onClick = { showDetails = false }) {
                    Text(stringResource(R.string.action_confirm))
                }
            },
        )
    }
}

private data class KeyAction(val key: RemoteKey, val icon: ImageVector)

private val powerKeys = listOf(
    KeyAction(RemoteKey.Wakeup, AppIcons.Wake),
    KeyAction(RemoteKey.Power, AppIcons.Power),
    KeyAction(RemoteKey.Sleep, AppIcons.Sleep),
)
private val navigationKeys = listOf(
    KeyAction(RemoteKey.Back, AppIcons.Back),
    KeyAction(RemoteKey.Home, AppIcons.Home),
    KeyAction(RemoteKey.Menu, AppIcons.More),
)
private val volumeKeys = listOf(
    KeyAction(RemoteKey.VolumeDown, AppIcons.VolumeDown),
    KeyAction(RemoteKey.Mute, AppIcons.VolumeOff),
    KeyAction(RemoteKey.VolumeUp, AppIcons.VolumeUp),
)
private val mediaKeys = listOf(
    KeyAction(RemoteKey.Previous, AppIcons.SkipPrevious),
    KeyAction(RemoteKey.PlayPause, AppIcons.PlayPause),
    KeyAction(RemoteKey.Next, AppIcons.SkipNext),
)

@Preview(name = "遥控器", showBackground = true, widthDp = 390, heightDp = 844)
@Preview(name = "横屏遥控器", showBackground = true, widthDp = 640, heightDp = 360)
@Composable
private fun RemoteControlContentPreview() {
    AdbManagerTheme {
        RemoteControlContent(uiState = RemoteControlUiState(), onBackClick = {}, onKeyClick = {})
    }
}
