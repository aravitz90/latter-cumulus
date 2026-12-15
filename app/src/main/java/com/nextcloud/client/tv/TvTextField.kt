/*
 * Latter Cumulus - Android TV app for Nextcloud servers, built on the Nextcloud Android client
 *
 * SPDX-FileCopyrightText: 2026 Ravitz Computers
 * SPDX-FileCopyrightText: 2026 aravitz90
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package com.nextcloud.client.tv

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.utf16CodePoint
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import kotlinx.coroutines.delay
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text

/**
 * A text box for the remote, the way TV apps do it: the remote can rest on
 * the box, or pass over it, without the on-screen keyboard popping up. OK
 * opens the keyboard (so does typing on a real keyboard). While typing, Up
 * and Down always leave the box, and Left and Right too while it is empty,
 * so the remote never gets stuck inside.
 *
 * The box shows a white frame when the remote is on it and a coloured one while
 * typing. Bump [editRequest] to open the keyboard from code (the previous
 * box's Next key, for one).
 */
@Composable
fun TvTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    textStyle: androidx.compose.ui.text.TextStyle = MaterialTheme.typography.headlineSmall,
    editRequest: Int = 0
) {
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val field = remember { FocusRequester() }
    val shell = remember { FocusRequester() }
    var onBox by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }
    var startEditing by remember { mutableStateOf(0) }
    val c = MaterialTheme.colorScheme

    fun edit() {
        editing = true
        startEditing++
    }

    LaunchedEffect(startEditing) {
        if (startEditing > 0) {
            runCatching { field.requestFocus() }
            keyboard?.show()
        }
    }
    LaunchedEffect(editRequest) { if (editRequest > 0) edit() }

    // Back closes the on-screen keyboard; that ends typing too, so one Back
    // leaves the remote resting on the box, free to move on (to Send, say).
    // A real keyboard never shows the on-screen one, so this never fires there.
    val view = LocalView.current
    LaunchedEffect(editing) {
        if (!editing) return@LaunchedEffect
        var shown = false
        while (editing) {
            delay(KEYBOARD_CHECK_MS)
            val open = ViewCompat.getRootWindowInsets(view)?.isVisible(WindowInsetsCompat.Type.ime()) == true
            if (open) {
                shown = true
            } else if (shown) {
                editing = false
                runCatching { shell.requestFocus() }
            }
        }
    }

    Column(modifier) {
        Text(
            label,
            style = MaterialTheme.typography.titleMedium,
            color = if (onBox || editing) c.primary else c.onSurfaceVariant,
            modifier = Modifier.padding(bottom = 8.dp)
        )
        Box(
            Modifier
                .fillMaxWidth()
                .focusRequester(shell)
                .onFocusChanged { onBox = it.hasFocus }
                .onKeyEvent { event ->
                    // Only while the remote rests on the box, not while typing in it.
                    if (editing || event.type != KeyEventType.KeyDown) return@onKeyEvent false
                    when {
                        event.key == Key.DirectionCenter || event.key == Key.Enter || event.key == Key.NumPadEnter -> {
                            edit()
                            true
                        }
                        // A real keyboard: start typing straight away, keeping the first letter.
                        !event.isCtrlPressed && !event.isAltPressed && event.utf16CodePoint >= ' '.code -> {
                            onValueChange(value + event.utf16CodePoint.toChar())
                            edit()
                            true
                        }
                        else -> false
                    }
                }
                .focusable()
                .background(if (onBox || editing) c.surfaceVariant else c.surface, RoundedCornerShape(12.dp))
                .border(
                    when {
                        editing -> 4.dp
                        onBox -> 4.dp
                        else -> 1.dp
                    },
                    when {
                        editing -> c.primary
                        onBox -> Color.White
                        else -> c.onSurfaceVariant
                    },
                    RoundedCornerShape(12.dp)
                )
                .padding(horizontal = 24.dp, vertical = 18.dp)
        ) {
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = textStyle.copy(color = c.onSurface),
                cursorBrush = SolidColor(c.primary),
                keyboardOptions = keyboardOptions,
                keyboardActions = keyboardActions,
                visualTransformation = visualTransformation,
                modifier = Modifier
                    .fillMaxWidth()
                    // The text itself can only be focused once OK has been pressed.
                    .focusProperties { canFocus = editing }
                    .focusRequester(field)
                    .onFocusChanged { if (!it.isFocused && editing) editing = false }
                    .onPreviewKeyEvent { event ->
                        if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        fun leave(direction: FocusDirection): Boolean {
                            keyboard?.hide()
                            editing = false
                            // Out of the box altogether; if nothing lies that way, rest on the box.
                            if (!focus.moveFocus(direction)) runCatching { shell.requestFocus() }
                            return true
                        }
                        when (event.key) {
                            Key.DirectionUp -> leave(FocusDirection.Up)
                            Key.DirectionDown -> leave(FocusDirection.Down)
                            Key.DirectionLeft -> value.isEmpty() && leave(FocusDirection.Left)
                            Key.DirectionRight -> value.isEmpty() && leave(FocusDirection.Right)
                            // The keyboard was already closed: Back just stops typing.
                            Key.Back -> {
                                editing = false
                                runCatching { shell.requestFocus() }
                                true
                            }
                            else -> false
                        }
                    }
            )
            if (value.isEmpty() && placeholder.isNotEmpty() && !editing) {
                Text(placeholder, style = textStyle, color = c.onSurfaceVariant)
            }
        }
    }
}

private const val KEYBOARD_CHECK_MS = 150L
