/*
 * Latter Cumulus - Android TV app for Nextcloud servers, built on the Nextcloud Android client
 *
 * SPDX-FileCopyrightText: 2026 Ravitz Computers
 * SPDX-FileCopyrightText: 2026 aravitz90
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package com.nextcloud.client.tv

import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import com.owncloud.android.datamodel.OCFile
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The card the remote goes to when a list is replaced by a newer one: [path],
 * in the list called [place]. Without it the card under the remote can vanish
 * and the remote falls back to the first card, a button, or the side menu.
 */
data class TvLanding(val place: Any, val path: String) {
    companion object {

        /**
         * After a change to one file: where it is now ([renamedTo], or still [changed]),
         * or, when it is gone from the list, the one that came after it, or failing
         * that the one before. Null when nothing of the old list is left.
         */
        fun afterChange(before: List<String>, changed: String, renamedTo: String?, now: List<String>): String? {
            val here = now.toSet()
            (renamedTo ?: changed).let { if (it in here) return it }
            val at = before.indexOf(changed)
            if (at < 0) return now.firstOrNull()
            return before.drop(at + 1).firstOrNull { it in here }
                ?: before.take(at).lastOrNull { it in here }
        }

        /** Opening a folder lands on its first file; going back up, on the folder just left. */
        fun afterOpening(leaving: String, now: List<String>): String? = leaving.takeIf { it in now } ?: now.firstOrNull()
    }
}

/** Puts the remote on the card for [landOn] once [items] has it, scrolling there if it is out of sight. */
class TvLander internal constructor(private val landOn: String?) {
    internal val card = FocusRequester()
    internal val view = BringIntoViewRequester()
    internal var landed by mutableStateOf(false)

    fun modifierFor(path: String): Modifier =
        if (path == landOn) {
            Modifier.bringIntoViewRequester(view).focusRequester(card).onFocusChanged { landed = it.hasFocus }
        } else {
            Modifier
        }
}

@Composable
fun rememberTvLander(
    landOn: String?,
    items: List<OCFile>,
    isShown: (Int) -> Boolean,
    scrollTo: suspend (Int) -> Unit,
    onLanded: () -> Unit
): TvLander {
    val lander = remember(landOn) { TvLander(landOn) }
    LaunchedEffect(landOn, items) {
        if (landOn == null) return@LaunchedEffect
        val at = items.indexOfFirst { it.remotePath == landOn }
        // Once the new list is laid out: before that there is no such card to go to.
        repeat(2) { withFrameNanos { } }
        if (at >= 0 && !isShown(at)) {
            scrollTo(at)
            withFrameNanos { }
        }
        var tries = 0
        while (at >= 0 && !lander.landed && tries++ < LAND_TRIES) {
            runCatching { lander.card.requestFocus() }
            withFrameNanos { }
        }
        // When the card under the remote goes (a renamed file is a new card), its neighbour has the
        // remote for a moment and the list scrolls to that one, leaving ours half off the screen.
        if (lander.landed) withTimeoutOrNull(SCROLL_MS) { lander.view.bringIntoView() }
        onLanded()
    }
    return lander
}

private const val LAND_TRIES = 20
private const val SCROLL_MS = 1000L
