/*
 * Latter Cumulus - Android TV app for Nextcloud servers, built on the Nextcloud Android client
 *
 * SPDX-FileCopyrightText: 2026 Ravitz Computers
 * SPDX-FileCopyrightText: 2026 aravitz90
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package com.nextcloud.client.tv

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.unit.dp
import androidx.tv.material3.LocalContentColor
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.darkColorScheme
import com.nextcloud.common.NextcloudClient
import com.owncloud.android.R

/** The signed-in client, for pictures; null until it is ready. */
val LocalTvClient = staticCompositionLocalOf<NextcloudClient?> { null }

/** Google's TV guidance: keep everything inside the overscan-safe area. */
object TvSpacing {
    val screen = PaddingValues(start = 48.dp, end = 48.dp, top = 27.dp, bottom = 27.dp)
    val rowGap = 28.dp
    val cardGap = 20.dp
}

/**
 * The TV's look on the big screen: deep teal backgrounds under the
 * brand colour, never plain black. Focus is always the brightest thing on screen
 * (see TvFocus.kt).
 */
object TvColors {
    val night = Color(0xFF0B1418)
    val dusk = Color(0xFF12262C)
    val card = Color(0xFF16282E)
    val raised = Color(0xFF224048)
    val text = Color(0xFFF1FAFA)
    val soft = Color(0xFFC5DCDF)
    val peach = Color(0xFFFFC27A)

    /** The screen background: teal at the top fading into near-black. */
    val backdrop: Brush = Brush.verticalGradient(listOf(dusk, night))
}

/** The warm screen background; use instead of a flat background colour. */
fun Modifier.tvBackdrop(): Modifier = background(TvColors.backdrop)

@Composable
fun TvTheme(client: NextcloudClient? = null, content: @Composable () -> Unit) {
    val brand = colorResource(R.color.primary)
    val scheme = darkColorScheme(
        primary = brand,
        onPrimary = Color.White,
        secondary = TvColors.peach,
        onSecondary = TvColors.night,
        background = TvColors.night,
        onBackground = TvColors.text,
        surface = TvColors.card,
        onSurface = TvColors.text,
        surfaceVariant = TvColors.raised,
        onSurfaceVariant = TvColors.soft,
        inverseSurface = TvColors.text,
        inverseOnSurface = TvColors.night,
        border = Color.White,
        borderVariant = TvColors.soft
    )
    MaterialTheme(colorScheme = scheme) {
        // Text and icons default to light-on-dark everywhere, not black.
        CompositionLocalProvider(LocalTvClient provides client, LocalContentColor provides scheme.onSurface, content = content)
    }
}
