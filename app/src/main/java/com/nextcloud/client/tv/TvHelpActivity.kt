/*
 * Latter Cumulus - Android TV app for Nextcloud servers, built on the Nextcloud Android client
 *
 * SPDX-FileCopyrightText: 2026 Ravitz Computers
 * SPDX-FileCopyrightText: 2026 aravitz90
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package com.nextcloud.client.tv

import android.os.Bundle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.owncloud.android.R
import kotlinx.coroutines.launch

/**
 * Help made for the TV: topics down the left (moving through them shows
 * each one), the answer on the right. Right goes into the answer, where Up
 * and Down scroll; Left or Back comes out again.
 */
class TvHelpActivity : AppCompatActivity() {

    private enum class Topic(@StringRes val title: Int, @StringRes val body: Int, @DrawableRes val icon: Int) {
        REMOTE(R.string.tv_help_remote_title, R.string.tv_help_remote, R.drawable.ic_home),
        ACCOUNTS(R.string.tv_help_accounts_title, R.string.tv_help_accounts, R.drawable.ic_user),
        WATCH(R.string.tv_help_watch_title, R.string.tv_help_watch, R.drawable.ic_movie_grey600),
        FILES(R.string.tv_help_files_title, R.string.tv_help_files, R.drawable.ic_document_grey600),
        PRIVACY(R.string.tv_help_privacy_title, R.string.tv_help_privacy, R.drawable.ic_lock),
        CONTACT(R.string.tv_help_contact_title, R.string.tv_help_contact, R.drawable.ic_email)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { TvTheme { HelpScreen() } }
    }

    @Composable
    private fun HelpScreen() {
        var shown by remember { mutableIntStateOf(0) }
        val topics = remember { Topic.entries.map { FocusRequester() } }
        val first = topics.first()
        val answer = remember { FocusRequester() }
        val scroll = rememberScrollState()
        val scope = rememberCoroutineScope()
        val stepPx = with(LocalDensity.current) { SCROLL_STEP.toPx() }

        LaunchedEffect(shown) { scroll.scrollTo(0) }

        Row(Modifier.fillMaxSize().tvBackdrop().padding(TvSpacing.screen), horizontalArrangement = Arrangement.spacedBy(40.dp)) {
            Column(
                Modifier.width(340.dp).fillMaxHeight().focusRestorer(first),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(stringResource(R.string.tv_help_title), style = MaterialTheme.typography.headlineMedium, modifier = Modifier.padding(bottom = 12.dp))
                Topic.entries.forEachIndexed { i, topic ->
                    TopicRow(
                        topic = topic,
                        current = shown == i,
                        onFocused = { shown = i },
                        onOpen = { runCatching { answer.requestFocus() } },
                        modifier = Modifier.focusRequester(topics[i])
                    )
                }
            }

            val ring = remember { MutableInteractionSource() }
            val reading by ring.collectIsFocusedAsState()
            val topic = Topic.entries[shown]
            BackHandler(enabled = reading) { runCatching { topics[shown].requestFocus() } }
            Column(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.7f), RoundedCornerShape(16.dp))
                    .border(BorderStroke(if (reading) 3.dp else 1.dp, if (reading) Color.White else MaterialTheme.colorScheme.surfaceVariant), RoundedCornerShape(16.dp))
                    .focusRequester(answer)
                    .onKeyEvent { event ->
                        if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
                        when (event.key) {
                            Key.DirectionDown, Key.PageDown -> {
                                scope.launch { scroll.animateScrollBy(if (event.key == Key.PageDown) stepPx * 4 else stepPx) }
                                true
                            }
                            Key.DirectionUp, Key.PageUp -> {
                                scope.launch { scroll.animateScrollBy(if (event.key == Key.PageUp) -stepPx * 4 else -stepPx) }
                                true
                            }
                            else -> false
                        }
                    }
                    .focusable(interactionSource = ring)
                    .padding(32.dp)
                    .verticalScroll(scroll)
            ) {
                Text(stringResource(topic.title), style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.height(16.dp))
                Text(
                    stringResource(topic.body),
                    style = MaterialTheme.typography.bodyLarge.copy(fontSize = 22.sp, lineHeight = 34.sp),
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.height(24.dp))
                Text(
                    stringResource(if (reading) R.string.tv_help_reading_hint else R.string.tv_help_open_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        LaunchedEffect(Unit) { runCatching { first.requestFocus() } }
    }

    @Composable
    private fun TopicRow(topic: Topic, current: Boolean, onFocused: () -> Unit, onOpen: () -> Unit, modifier: Modifier) {
        var focused by remember { androidx.compose.runtime.mutableStateOf(false) }
        val c = MaterialTheme.colorScheme
        Row(
            modifier
                .fillMaxWidth()
                .onFocusChanged {
                    focused = it.isFocused
                    if (it.isFocused) onFocused()
                }
                .onKeyEvent { event ->
                    if (event.type == KeyEventType.KeyUp && (event.key == Key.DirectionCenter || event.key == Key.Enter)) {
                        onOpen()
                        true
                    } else {
                        false
                    }
                }
                .focusable()
                .background(
                    when {
                        focused -> c.primary
                        current -> c.surfaceVariant
                        else -> Color.Transparent
                    },
                    RoundedCornerShape(12.dp)
                )
                .border(if (focused) 3.dp else 0.dp, if (focused) Color.White else Color.Transparent, RoundedCornerShape(12.dp))
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Icon(painterResource(topic.icon), contentDescription = null, tint = if (focused) Color.White else c.onSurfaceVariant, modifier = Modifier.size(28.dp))
            Text(stringResource(topic.title), style = MaterialTheme.typography.titleMedium, color = if (focused) Color.White else c.onSurface, maxLines = 1)
        }
    }

    companion object {
        private val SCROLL_STEP = 120.dp
    }
}
