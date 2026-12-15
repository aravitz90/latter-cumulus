/*
 * Latter Cumulus - Android TV app for Nextcloud servers, built on the Nextcloud Android client
 *
 * SPDX-FileCopyrightText: 2026 Ravitz Computers
 * SPDX-FileCopyrightText: 2026 aravitz90
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package com.nextcloud.client.tv

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.owncloud.android.R

/**
 * "Sign alex out of this TV?" in the TV's own look. Cancel has the focus,
 * so a stray OK signs nobody out. Only this account leaves; its files stay
 * on the server, and any other account on the TV stays signed in.
 */
@Composable
fun TvSignOutDialog(name: String, othersStay: Boolean, onSignOut: () -> Unit, onDismiss: () -> Unit) {
    val cancel = remember { FocusRequester() }
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .width(640.dp)
                .clip(RoundedCornerShape(28.dp))
                .background(TvColors.dusk)
                .padding(28.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(stringResource(R.string.tv_sign_out_title, name), style = MaterialTheme.typography.headlineSmall, color = TvColors.text)
            Text(stringResource(R.string.tv_sign_out_explain), style = MaterialTheme.typography.bodyLarge, color = TvColors.text)
            if (othersStay) {
                Text(stringResource(R.string.tv_sign_out_others), style = MaterialTheme.typography.bodyLarge, color = TvColors.text)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                TvOutlinedButton(onClick = onDismiss, modifier = Modifier.focusRequester(cancel)) {
                    Text(stringResource(R.string.tv_sign_out_cancel))
                }
                TvButton(onClick = onSignOut) { Text(stringResource(R.string.tv_sign_out_confirm)) }
            }
        }
        LaunchedEffect(Unit) { runCatching { cancel.requestFocus() } }
    }
}
