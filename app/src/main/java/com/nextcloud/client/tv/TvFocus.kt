/*
 * Latter Cumulus - Android TV app for Nextcloud servers, built on the Nextcloud Android client
 *
 * SPDX-FileCopyrightText: 2026 Ravitz Computers
 * SPDX-FileCopyrightText: 2026 aravitz90
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package com.nextcloud.client.tv

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Border
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.Glow
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.NavigationDrawerItemDefaults

/*
 * Across a room, the thing the remote is on must be unmistakable. The stock TV
 * buttons go from light grey to slightly lighter grey; here everything that
 * can be focused turns brand colour with a white frame, grows, and glows, and
 * everything that isn't stays dark.
 */

private val pill = RoundedCornerShape(50)
private const val BUTTON_GROW = 1.1f
internal const val CARD_GROW = 1.1f

/** The main action: dark when resting, brand colour with a white frame when the remote is on it. */
@Composable
fun TvButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, content: @Composable RowScope.() -> Unit) {
    val c = MaterialTheme.colorScheme
    Button(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        scale = ButtonDefaults.scale(focusedScale = BUTTON_GROW),
        glow = ButtonDefaults.glow(focusedGlow = Glow(elevationColor = c.primary, elevation = 12.dp)),
        shape = ButtonDefaults.shape(shape = pill),
        colors = ButtonDefaults.colors(
            containerColor = c.surfaceVariant,
            contentColor = c.onSurface,
            focusedContainerColor = c.primary,
            focusedContentColor = Color.White,
            pressedContainerColor = c.primary,
            pressedContentColor = Color.White,
            disabledContainerColor = c.surface.copy(alpha = 0.5f),
            disabledContentColor = c.onSurfaceVariant.copy(alpha = 0.5f)
        ),
        border = ButtonDefaults.border(
            focusedBorder = Border(BorderStroke(3.dp, Color.White), shape = pill),
            pressedBorder = Border(BorderStroke(3.dp, Color.White), shape = pill)
        ),
        content = content
    )
}

/** A second choice: just an outline when resting, the same colour as [TvButton] when focused. */
@Composable
fun TvOutlinedButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, content: @Composable RowScope.() -> Unit) {
    val c = MaterialTheme.colorScheme
    Button(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        scale = ButtonDefaults.scale(focusedScale = BUTTON_GROW),
        glow = ButtonDefaults.glow(focusedGlow = Glow(elevationColor = c.primary, elevation = 12.dp)),
        shape = ButtonDefaults.shape(shape = pill),
        colors = ButtonDefaults.colors(
            containerColor = Color.Transparent,
            contentColor = c.onSurface,
            focusedContainerColor = c.primary,
            focusedContentColor = Color.White,
            pressedContainerColor = c.primary,
            pressedContentColor = Color.White,
            disabledContainerColor = Color.Transparent,
            disabledContentColor = c.onSurfaceVariant.copy(alpha = 0.5f)
        ),
        border = ButtonDefaults.border(
            border = Border(BorderStroke(2.dp, c.onSurfaceVariant.copy(alpha = 0.6f)), shape = pill),
            focusedBorder = Border(BorderStroke(3.dp, Color.White), shape = pill),
            pressedBorder = Border(BorderStroke(3.dp, Color.White), shape = pill)
        ),
        content = content
    )
}

/** Cards: a thick white frame and a glow around the focused one. */
object TvCardFocus {
    private val corner = RoundedCornerShape(10.dp)

    @Composable
    fun border() = CardDefaults.border(focusedBorder = Border(BorderStroke(4.dp, Color.White), shape = corner))

    @Composable
    fun glow() = CardDefaults.glow(focusedGlow = Glow(elevationColor = MaterialTheme.colorScheme.primary, elevation = 18.dp))

    @Composable
    fun scale(grow: Float = CARD_GROW) = CardDefaults.scale(focusedScale = grow)

    @Composable
    fun shape() = CardDefaults.shape(corner)
}

/** The side menu: the focused item is solid brand colour, the current section is marked even when not focused. */
@Composable
fun tvDrawerColors() = MaterialTheme.colorScheme.let { c ->
    NavigationDrawerItemDefaults.colors(
        containerColor = Color.Transparent,
        contentColor = c.onSurface,
        inactiveContentColor = c.onSurfaceVariant,
        focusedContainerColor = c.primary,
        focusedContentColor = Color.White,
        pressedContainerColor = c.primary,
        pressedContentColor = Color.White,
        selectedContainerColor = c.surfaceVariant,
        selectedContentColor = c.onSurface,
        focusedSelectedContainerColor = c.primary,
        focusedSelectedContentColor = Color.White,
        pressedSelectedContainerColor = c.primary,
        pressedSelectedContentColor = Color.White
    )
}
