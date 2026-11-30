package com.dreammryang.androidutils.flyadb.ui.mirror

import android.graphics.SurfaceTexture
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.Surface
import android.view.TextureView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dreammryang.androidutils.flyadb.core.R
import com.dreammryang.androidutils.flyadb.core.model.OperationStatus
import com.dreammryang.androidutils.flyadb.ui.components.AppIcons
import com.dreammryang.androidutils.flyadb.ui.theme.AppDimens

private val OverlayBg = Color(0xFF0F172A).copy(alpha = 0.80f)
private val OverlayBorder = Color.White.copy(alpha = 0.16f)

@Composable
fun MirrorScreen(
    onBackClick: () -> Unit,
    viewModel: MirrorViewModel = viewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    var surface by remember { mutableStateOf<Surface?>(null) }
    var inputText by remember { mutableStateOf("") }
    var controlsVisible by rememberSaveable { mutableStateOf(true) }
    var keyboardVisible by rememberSaveable { mutableStateOf(false) }
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = LocalFocusManager.current
    val hideKeyboard: () -> Unit = {
        keyboardVisible = false
        focus.clearFocus()
        keyboard?.hide()
    }

    DisposableEffect(Unit) {
        onDispose { viewModel.stop() }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black),
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .background(Color.Black),
            contentAlignment = Alignment.Center,
        ) {
            val surfaceModifier = Modifier.mirrorSurface(
                containerWidth = maxWidth.value,
                containerHeight = maxHeight.value,
                videoWidth = uiState.videoWidth,
                videoHeight = uiState.videoHeight,
            )
            AndroidView(
                modifier = surfaceModifier,
                factory = { context ->
                    object : TextureView(context) {
                        override fun performClick(): Boolean {
                            super.performClick()
                            return true
                        }
                    }.apply {
                        surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                            override fun onSurfaceTextureAvailable(texture: SurfaceTexture, width: Int, height: Int) {
                                val videoSurface = Surface(texture)
                                surface = videoSurface
                                viewModel.onSurfaceCreated(videoSurface)
                            }

                            override fun onSurfaceTextureSizeChanged(texture: SurfaceTexture, width: Int, height: Int) = Unit

                            override fun onSurfaceTextureDestroyed(texture: SurfaceTexture): Boolean {
                                val oldSurface = surface
                                surface = null
                                viewModel.onSurfaceDestroyed()
                                oldSurface?.release()
                                return true
                            }

                            override fun onSurfaceTextureUpdated(texture: SurfaceTexture) = Unit
                        }
                        setOnTouchListener { view, event ->
                            if (event.actionMasked == MotionEvent.ACTION_UP) view.performClick()
                            if (surface != null) {
                                viewModel.sendTouch(event, view.width, view.height)
                            }
                            true
                        }
                    }
                },
            )
        }

        MirrorTopActions(
            modifier = Modifier.align(Alignment.TopEnd),
            controlsVisible = controlsVisible,
            onToggleControls = {
                controlsVisible = !controlsVisible
                if (!controlsVisible) hideKeyboard()
            },
            onToggleKeyboard = {
                if (keyboardVisible) {
                    hideKeyboard()
                } else {
                    controlsVisible = true
                    keyboardVisible = true
                }
            },
            onClose = onBackClick,
        )

        uiState.audioError?.let { error ->
            Surface(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(top = 60.dp, start = 16.dp, end = 16.dp),
                shape = RoundedCornerShape(AppDimens.PillRadius),
                color = OverlayBg,
                border = BorderStroke(1.dp, OverlayBorder),
            ) {
                Text(
                    text = error,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                    color = Color.White,
                    style = MaterialTheme.typography.labelMedium,
                )
            }
        }

        AnimatedVisibility(
            visible = controlsVisible,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .imePadding(),
            enter = fadeIn(tween(150)),
            exit = fadeOut(tween(100)),
        ) {
            MirrorControls(
                keyboardVisible = keyboardVisible,
                onHideKeyboard = hideKeyboard,
                inputText = inputText,
                onInputTextChange = { inputText = it.take(2000) },
                onSendText = {
                    if (inputText.isNotBlank()) {
                        viewModel.sendText(inputText)
                        inputText = ""
                    }
                },
                onKey = viewModel::sendKey,
            )
        }

        if (uiState.status is OperationStatus.Running || uiState.status is OperationStatus.Failed) {
            MirrorStatusCard(
                modifier = Modifier.align(Alignment.Center),
                status = uiState.status,
            )
        }
    }
}

private fun Modifier.mirrorSurface(
    containerWidth: Float,
    containerHeight: Float,
    videoWidth: Int,
    videoHeight: Int,
): Modifier {
    if (containerWidth <= 0f || containerHeight <= 0f || videoWidth <= 0 || videoHeight <= 0) {
        return fillMaxSize()
    }
    val videoRatio = videoWidth.toFloat() / videoHeight.toFloat()
    val containerRatio = containerWidth / containerHeight
    return if (containerRatio > videoRatio) {
        fillMaxHeight().aspectRatio(videoRatio)
    } else {
        fillMaxWidth().aspectRatio(videoRatio)
    }
}

@Composable
private fun MirrorTopActions(
    modifier: Modifier = Modifier,
    controlsVisible: Boolean,
    onToggleControls: () -> Unit,
    onToggleKeyboard: () -> Unit,
    onClose: () -> Unit,
) {
    Surface(
        modifier = modifier
            .statusBarsPadding()
            .padding(12.dp),
        shape = RoundedCornerShape(AppDimens.PillRadius),
        color = OverlayBg,
        border = BorderStroke(1.dp, OverlayBorder),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MirrorIconButton(
                icon = AppIcons.Keyboard,
                contentDescription = stringResource(R.string.mirror_toggle_keyboard),
                onClick = onToggleKeyboard,
            )
            MirrorIconButton(
                icon = if (controlsVisible) AppIcons.ChevronDown else AppIcons.ChevronUp,
                contentDescription = stringResource(
                    if (controlsVisible) R.string.mirror_hide_controls_desc
                    else R.string.mirror_show_controls_desc,
                ),
                onClick = onToggleControls,
            )
            MirrorIconButton(
                icon = AppIcons.Close,
                contentDescription = stringResource(R.string.mirror_close_desc),
                onClick = onClose,
            )
        }
    }
}

@Composable
private fun MirrorControls(
    keyboardVisible: Boolean,
    onHideKeyboard: () -> Unit,
    inputText: String,
    onInputTextChange: (String) -> Unit,
    onSendText: () -> Unit,
    onKey: (Int) -> Unit,
) {
    Surface(
        modifier = Modifier
            .widthIn(max = 520.dp)
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        shape = RoundedCornerShape(24.dp),
        color = OverlayBg,
        border = BorderStroke(1.dp, OverlayBorder),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MirrorIconButton(AppIcons.Back, stringResource(R.string.action_back)) {
                    onKey(KeyEvent.KEYCODE_BACK)
                }
                MirrorIconButton(AppIcons.Home, stringResource(R.string.remote_key_home)) {
                    onKey(KeyEvent.KEYCODE_HOME)
                }
                MirrorIconButton(AppIcons.RecentTasks, stringResource(R.string.mirror_recent_tasks_desc)) {
                    onKey(KeyEvent.KEYCODE_APP_SWITCH)
                }
                MirrorIconButton(AppIcons.Power, stringResource(R.string.remote_key_power)) {
                    onKey(KeyEvent.KEYCODE_POWER)
                }
                MirrorIconButton(AppIcons.VolumeDown, stringResource(R.string.mirror_volume_down_desc)) {
                    onKey(KeyEvent.KEYCODE_VOLUME_DOWN)
                }
                MirrorIconButton(AppIcons.VolumeUp, stringResource(R.string.mirror_volume_up_desc)) {
                    onKey(KeyEvent.KEYCODE_VOLUME_UP)
                }
            }

            if (keyboardVisible) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedTextField(
                        modifier = Modifier.weight(1f),
                        value = inputText,
                        onValueChange = onInputTextChange,
                        singleLine = true,
                        placeholder = {
                            Text(
                                stringResource(R.string.mirror_send_text),
                                color = Color.White.copy(alpha = 0.6f),
                            )
                        },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White,
                            cursorColor = Color.White,
                            focusedBorderColor = Color.White.copy(alpha = 0.65f),
                            unfocusedBorderColor = Color.White.copy(alpha = 0.25f),
                        ),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(onSend = { onSendText() }),
                        shape = RoundedCornerShape(AppDimens.ControlRadius),
                    )
                    MirrorIconButton(
                        icon = AppIcons.Send,
                        contentDescription = stringResource(R.string.mirror_send_text),
                        enabled = inputText.isNotBlank(),
                        onClick = onSendText,
                    )
                    MirrorIconButton(
                        icon = AppIcons.Close,
                        contentDescription = stringResource(R.string.mirror_hide_keyboard),
                        onClick = onHideKeyboard,
                    )
                }
            }
        }
    }
}

@Composable
private fun MirrorIconButton(
    icon: ImageVector,
    contentDescription: String,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    IconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.size(42.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            modifier = Modifier.size(20.dp),
            tint = if (enabled) Color.White else Color.White.copy(alpha = 0.38f),
        )
    }
}

@Composable
private fun MirrorStatusCard(
    modifier: Modifier,
    status: OperationStatus,
) {
    Surface(
        modifier = modifier
            .widthIn(max = 360.dp)
            .padding(24.dp),
        shape = RoundedCornerShape(AppDimens.CardRadius),
        color = OverlayBg,
        border = BorderStroke(1.dp, OverlayBorder),
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            when (status) {
                is OperationStatus.Running -> {
                    CircularProgressIndicator(
                        modifier = Modifier.size(28.dp),
                        color = Color.White,
                        strokeWidth = 2.5.dp,
                    )
                    Text(
                        text = status.text,
                        color = Color.White,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                is OperationStatus.Failed -> {
                    Text(
                        text = status.text,
                        color = Color(0xFFFCA5A5),
                        fontWeight = FontWeight.SemiBold,
                        style = MaterialTheme.typography.titleSmall,
                    )
                    Text(
                        text = status.suggestion,
                        color = Color.White.copy(alpha = 0.82f),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                else -> Unit
            }
        }
    }
}
