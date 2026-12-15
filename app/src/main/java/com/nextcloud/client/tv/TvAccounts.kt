/*
 * Latter Cumulus - Android TV app for Nextcloud servers, built on the Nextcloud Android client
 *
 * SPDX-FileCopyrightText: 2026 Ravitz Computers
 * SPDX-FileCopyrightText: 2026 aravitz90
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package com.nextcloud.client.tv

import android.accounts.AccountManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Glow
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.nextcloud.client.account.User
import com.nextcloud.common.NextcloudClient
import com.owncloud.android.R
import com.owncloud.android.lib.common.accounts.AccountUtils
import com.owncloud.android.lib.common.utils.Log_OC
import com.owncloud.android.utils.BitmapUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request

/*
 * The account bubble at the top right of Home, like the phone app's: the person's
 * picture (or initial), and OK opens a list of the accounts on this TV to switch to.
 */

/** The account's own picture in a circle, or its initial on its usual colour. */
@Composable
fun TvAvatar(user: User, client: NextcloudClient?, size: Dp) {
    val context = LocalContext.current
    val label = user.accountName
    val picture by produceState<Bitmap?>(null, user.accountName, client) {
        value = client?.let { withContext(Dispatchers.IO) { TvAvatars.picture(context, it, user) } }
    }
    val tint = remember(label) {
        val c = BitmapUtils.usernameToColor(label)
        Color(c.r, c.g, c.b)
    }
    Box(
        Modifier.size(size).clip(CircleShape).background(tint),
        contentAlignment = Alignment.Center
    ) {
        val shown = picture
        if (shown != null) {
            Image(shown.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        } else {
            Text(
                label.take(1).uppercase(),
                color = Color.White,
                fontWeight = FontWeight.Bold,
                fontSize = (size.value * 0.45f).sp
            )
        }
    }
}

/** The focusable bubble: grows and glows like every other TV control. */
@Composable
fun TvAccountBubble(user: User, client: NextcloudClient?, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val c = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = ClickableSurfaceDefaults.shape(CircleShape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.15f),
        glow = ClickableSurfaceDefaults.glow(focusedGlow = Glow(elevationColor = c.primary, elevation = 12.dp)),
        border = ClickableSurfaceDefaults.border(
            border = Border(BorderStroke(2.dp, c.onSurfaceVariant.copy(alpha = 0.5f)), shape = CircleShape),
            focusedBorder = Border(BorderStroke(3.dp, Color.White), shape = CircleShape)
        ),
        colors = ClickableSurfaceDefaults.colors(containerColor = Color.Transparent, focusedContainerColor = Color.Transparent)
    ) {
        TvAvatar(user, client, 56.dp)
    }
}

/**
 * The accounts on this TV, the current one first and marked. Picking another switches
 * to it; "Add an account" starts the phone or TV sign-in. Back closes the list.
 */
@Composable
fun TvAccountPicker(
    current: User?,
    everyone: List<User>,
    client: NextcloudClient?,
    onPick: (User) -> Unit,
    onAdd: () -> Unit,
    onDismiss: () -> Unit
) {
    val first = remember { FocusRequester() }
    val ordered = remember(everyone, current) { everyone.sortedByDescending { it.nameEquals(current) } }
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .width(520.dp)
                .clip(RoundedCornerShape(28.dp))
                .background(TvColors.dusk)
                .padding(28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(stringResource(R.string.tv_accounts), style = MaterialTheme.typography.headlineSmall, color = TvColors.text)
            ordered.forEachIndexed { index, user ->
                val isCurrent = user.nameEquals(current)
                PickerRow(
                    onClick = { if (isCurrent) onDismiss() else onPick(user) },
                    modifier = if (index == 0) Modifier.focusRequester(first) else Modifier
                ) {
                    TvAvatar(user, client, 44.dp)
                    Column(Modifier.weight(1f)) {
                        Text(user.accountName, style = MaterialTheme.typography.titleMedium)
                        if (isCurrent) {
                            Text(stringResource(R.string.tv_account_current), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
            PickerRow(onClick = onAdd) {
                Box(Modifier.size(44.dp).clip(CircleShape).background(TvColors.raised), contentAlignment = Alignment.Center) {
                    Text("+", fontSize = 26.sp, color = TvColors.text)
                }
                Text(stringResource(R.string.tv_add_account), style = MaterialTheme.typography.titleMedium)
            }
        }
        LaunchedEffect(Unit) { runCatching { first.requestFocus() } }
    }
}

@Composable
private fun PickerRow(onClick: () -> Unit, modifier: Modifier = Modifier, content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit) {
    val c = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(18.dp)
    Surface(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        shape = ClickableSurfaceDefaults.shape(shape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.03f),
        border = ClickableSurfaceDefaults.border(focusedBorder = Border(BorderStroke(3.dp, Color.White), shape = shape)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = TvColors.card,
            contentColor = TvColors.text,
            focusedContainerColor = c.primary,
            focusedContentColor = Color.White
        )
    ) {
        Row(
            Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            content = content
        )
    }
}

/** Account pictures from the server, kept for the life of the app. */
object TvAvatars {
    private const val TAG = "TvAvatars"
    private const val SIZE = 128
    private val pictures = mutableMapOf<String, Bitmap?>()

    fun picture(context: android.content.Context, client: NextcloudClient, user: User): Bitmap? {
        synchronized(pictures) { if (pictures.containsKey(user.accountName)) return pictures[user.accountName] }
        val id = runCatching {
            AccountManager.get(context).getUserData(user.toPlatformAccount(), AccountUtils.Constants.KEY_USER_ID)
        }.getOrNull() ?: user.accountName
        val url = client.baseUri.buildUpon()
            .appendEncodedPath("index.php/avatar")
            .appendPath(id)
            .appendPath(SIZE.toString())
            .build().toString()
        val bitmap = try {
            val request = Request.Builder().url(url).header("Authorization", client.credentials).build()
            client.client.newCall(request).execute().use { response ->
                // Nextcloud answers X-NC-IsCustomAvatar: 0 for its generated letter picture;
                // the TV draws its own initial then, in the TV's style.
                if (response.isSuccessful && response.header("X-NC-IsCustomAvatar") != "0") {
                    response.body.bytes().let { BitmapFactory.decodeByteArray(it, 0, it.size) }
                } else {
                    null
                }
            }
        } catch (e: Exception) {
            Log_OC.w(TAG, "no picture for an account: ${e.message}")
            return null // not remembered: a network hiccup should not hide the picture for good
        }
        synchronized(pictures) { pictures[user.accountName] = bitmap }
        return bitmap
    }
}
