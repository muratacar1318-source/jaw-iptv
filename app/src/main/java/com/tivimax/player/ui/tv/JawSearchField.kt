package com.tivimax.player.ui.tv

import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tivimax.player.ui.components.dpadFocusable
import com.tivimax.player.ui.components.tvKeyboardOptions
import com.tivimax.player.ui.components.tvOpenKeyboardOnOk
import com.tivimax.player.ui.design.JawColors
import com.tivimax.player.ui.design.JawShapes
import com.tivimax.player.ui.design.JawSizes
import com.tivimax.player.ui.design.JawText
import com.tivimax.player.util.LocalIsTvDevice

@Composable
internal fun JawSearchField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    onInputActiveChanged: ((Boolean) -> Unit)? = null
) {
    val isTv = LocalIsTvDevice.current
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val shellFocusRequester = remember { FocusRequester() }
    val inputFocusRequester = remember { FocusRequester() }

    var hasContainerFocus by remember { mutableStateOf(false) }
    var hasInputFocus by remember { mutableStateOf(false) }
    var acceptsInput by remember { mutableStateOf(false) }
    var pendingInputActivation by remember { mutableStateOf(false) }
    val currentOnInputActiveChanged by rememberUpdatedState(onInputActiveChanged)

    val isFocused = hasContainerFocus || hasInputFocus
    val isInputActive = if (isTv) (acceptsInput || hasInputFocus) else hasInputFocus

    LaunchedEffect(isInputActive) {
        currentOnInputActiveChanged?.invoke(isInputActive)
    }
    DisposableEffect(Unit) {
        onDispose {
            currentOnInputActiveChanged?.invoke(false)
        }
    }

    fun activateInput() {
        acceptsInput = true
        if (isTv) {
            pendingInputActivation = true
        } else {
            runCatching { inputFocusRequester.requestFocus() }
            keyboardController?.show()
        }
    }

    fun exitInput(moveDirection: FocusDirection? = null) {
        pendingInputActivation = false
        acceptsInput = false
        keyboardController?.hide()
        if (moveDirection != null) {
            val moved = focusManager.moveFocus(moveDirection)
            if (!moved) {
                runCatching { shellFocusRequester.requestFocus() }
            }
        } else {
            runCatching { shellFocusRequester.requestFocus() }
        }
    }

    LaunchedEffect(acceptsInput, pendingInputActivation) {
        if (!isTv || !acceptsInput || !pendingInputActivation) return@LaunchedEffect
        runCatching { inputFocusRequester.requestFocus() }
        keyboardController?.show()
        pendingInputActivation = false
    }

    BackHandler(enabled = isTv && acceptsInput) {
        exitInput()
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(JawSizes.MinTouch),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Surface(
            shape = JawShapes.Medium,
            color = if (isFocused) JawColors.SurfaceVariant else JawColors.SurfaceElevated.copy(alpha = 0.85f),
            border = if (hasContainerFocus) null else BorderStroke(
                width = if (hasInputFocus) 2.dp else 1.dp,
                color = if (hasInputFocus) JawColors.FocusBorder else JawColors.Border
            ),
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .focusRequester(shellFocusRequester)
                .dpadFocusable(
                    shape = JawShapes.Medium,
                    focusedBorderColor = JawColors.FocusBorder,
                    scale = 1.02f,
                    onClick = { activateInput() },
                    onFocusStateChange = { hasContainerFocus = it }
                )
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (value.isEmpty()) {
                        Text(
                            text = placeholder,
                            color = JawColors.TextMuted,
                            fontSize = JawText.Secondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    BasicTextField(
                        value = value,
                        onValueChange = onValueChange,
                        singleLine = true,
                        readOnly = isTv && !acceptsInput,
                        textStyle = TextStyle(
                            color = JawColors.TextPrimary,
                            fontSize = JawText.Secondary,
                            fontWeight = FontWeight.Medium
                        ),
                        cursorBrush = SolidColor(JawColors.Accent),
                        keyboardOptions = tvKeyboardOptions(KeyboardOptions(imeAction = ImeAction.Search)),
                        keyboardActions = KeyboardActions(
                            onSearch = {
                                if (isTv) {
                                    exitInput(FocusDirection.Down)
                                } else {
                                    keyboardController?.hide()
                                    focusManager.clearFocus()
                                }
                            }
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(inputFocusRequester)
                            .focusProperties {
                                canFocus = if (isTv) acceptsInput else true
                            }
                            .onFocusChanged { state ->
                                val wasInputFocused = hasInputFocus
                                hasInputFocus = state.hasFocus
                                if (wasInputFocused && !state.hasFocus && isTv) {
                                    pendingInputActivation = false
                                    acceptsInput = false
                                    keyboardController?.hide()
                                }
                            }
                            .tvOpenKeyboardOnOk()
                            .onPreviewKeyEvent { keyEvent ->
                                if (!isTv || !acceptsInput) return@onPreviewKeyEvent false
                                if (keyEvent.nativeKeyEvent.action == KeyEvent.ACTION_DOWN) {
                                    when (keyEvent.nativeKeyEvent.keyCode) {
                                        KeyEvent.KEYCODE_DPAD_DOWN -> {
                                            exitInput(FocusDirection.Down)
                                            return@onPreviewKeyEvent true
                                        }
                                        KeyEvent.KEYCODE_DPAD_UP -> {
                                            exitInput(FocusDirection.Up)
                                            return@onPreviewKeyEvent true
                                        }
                                    }
                                }
                                false
                            }
                    )
                }

                Icon(
                    imageVector = Icons.Default.Search,
                    contentDescription = null,
                    tint = if (isFocused) JawColors.Accent else JawColors.TextSecondary,
                    modifier = Modifier.size(16.dp)
                )
            }
        }

        if (value.isNotEmpty()) {
            Surface(
                shape = JawShapes.Medium,
                color = JawColors.SurfaceElevated,
                border = BorderStroke(1.dp, JawColors.Border),
                modifier = Modifier
                    .size(JawSizes.MinTouch)
                    .dpadFocusable(
                        shape = JawShapes.Medium,
                        focusedBorderColor = JawColors.FocusBorder,
                        scale = 1.04f,
                        onClick = { onValueChange("") }
                    )
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Temizle",
                        tint = JawColors.TextSecondary,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}

@Composable
internal fun JawProgressBar(
    progress: Float,
    modifier: Modifier = Modifier
) {
    val clamped = progress.coerceIn(0f, 1f)
    BoxWithConstraints(
        modifier = modifier.height(8.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(3.dp)
                .clip(JawShapes.Pill)
                .background(JawColors.SurfaceAccent)
        )
        Box(
            modifier = Modifier
                .fillMaxWidth(clamped)
                .height(3.dp)
                .clip(JawShapes.Pill)
                .background(JawColors.Accent)
        )
        Box(
            modifier = Modifier
                .offset(x = (maxWidth * clamped - 3.dp).coerceIn(0.dp, (maxWidth - 6.dp).coerceAtLeast(0.dp)))
                .size(6.dp)
                .clip(CircleShape)
                .background(JawColors.FocusBorder)
        )
    }
}
