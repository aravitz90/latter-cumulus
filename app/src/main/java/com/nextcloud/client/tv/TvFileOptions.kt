/*
 * Latter Cumulus - Android TV app for Nextcloud servers, built on the Nextcloud Android client
 *
 * SPDX-FileCopyrightText: 2026 Ravitz Computers
 * SPDX-FileCopyrightText: 2026 aravitz90
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package com.nextcloud.client.tv

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.text.format.DateUtils
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.core.content.FileProvider
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nextcloud.common.NextcloudClient
import com.owncloud.android.R
import com.owncloud.android.datamodel.OCFile
import android.text.format.Formatter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** One line in the options box. */
data class TvFileOption(val label: String, val run: () -> Unit)

/**
 * What holding OK on a file or folder offers, like the phone's file menu:
 * the name, a line of details, then the actions, the first one focused.
 */
@Composable
fun TvFileOptionsDialog(name: String, details: String, options: List<TvFileOption>, onDismiss: () -> Unit) {
    val first = remember { FocusRequester() }
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .width(480.dp)
                .clip(RoundedCornerShape(28.dp))
                .background(TvColors.dusk)
                .padding(28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(name, style = MaterialTheme.typography.titleLarge, color = TvColors.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(details, style = MaterialTheme.typography.bodyMedium, color = TvColors.text.copy(alpha = 0.7f), modifier = Modifier.padding(bottom = 6.dp))
            options.forEachIndexed { index, option ->
                val modifier = Modifier.fillMaxWidth().let { if (index == 0) it.focusRequester(first) else it }
                if (index == 0) {
                    TvButton(onClick = option.run, modifier = modifier) { Text(option.label) }
                } else {
                    TvOutlinedButton(onClick = option.run, modifier = modifier) { Text(option.label) }
                }
            }
            TvOutlinedButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.frame_tv_ask_no))
            }
        }
        LaunchedEffect(Unit) { runCatching { first.requestFocus() } }
    }
}

/** "Folder · Changed 3 days ago" or "2.4 MB · Changed 3 days ago". */
fun tvFileDetails(context: Context, file: OCFile): String {
    val what = if (file.isFolder) context.getString(R.string.tv_option_folder) else Formatter.formatShortFileSize(context, file.fileLength)
    val changed = file.modificationTimestamp.takeIf { it > 0 }?.let {
        context.getString(R.string.tv_option_changed, DateUtils.getRelativeTimeSpanString(it, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS))
    }
    return listOfNotNull(what, changed).joinToString(" · ")
}

/** Rename: the current name to edit, then Rename or Cancel. */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
fun TvRenameDialog(current: String, onRename: (String) -> Unit, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf(current) }
    val rename = remember { FocusRequester() }
    val ok = name.isNotBlank() && name != current && !name.contains('/')
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .width(640.dp)
                .clip(RoundedCornerShape(28.dp))
                .background(TvColors.dusk)
                .padding(28.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            TvTextField(
                value = name,
                onValueChange = { name = it },
                label = stringResource(R.string.tv_option_rename),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { if (ok) onRename(name.trim()) })
            )
            Row(
                // Down from the name goes to Rename, not to whichever button is nearer its middle.
                Modifier
                    .focusProperties { enter = { if (ok) rename else FocusRequester.Default } }
                    .focusGroup(),
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                TvButton(onClick = { onRename(name.trim()) }, modifier = Modifier.focusRequester(rename), enabled = ok) { Text(stringResource(R.string.tv_option_rename)) }
                TvOutlinedButton(onClick = onDismiss) { Text(stringResource(R.string.frame_tv_ask_no)) }
            }
        }
    }
}

/** "Delete Vacation?" with Cancel focused, so a stray OK never deletes. */
@Composable
fun TvDeleteDialog(name: String, onDelete: () -> Unit, onDismiss: () -> Unit) {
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
            Text(stringResource(R.string.tv_option_delete_ask, name), style = MaterialTheme.typography.headlineSmall, color = TvColors.text)
            Text(stringResource(R.string.tv_option_delete_note), style = MaterialTheme.typography.bodyMedium, color = TvColors.text.copy(alpha = 0.7f))
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                TvOutlinedButton(onClick = onDismiss, modifier = Modifier.focusRequester(cancel)) { Text(stringResource(R.string.frame_tv_ask_no)) }
                TvButton(onClick = onDelete) { Text(stringResource(R.string.tv_option_delete)) }
            }
        }
        LaunchedEffect(Unit) { runCatching { cancel.requestFocus() } }
    }
}

/* Copies the file to the app's private cache and hands it over through the
   app's own FileProvider, read-only, to whichever app the person picks. */
suspend fun openWithAnotherApp(context: Context, client: NextcloudClient, file: OCFile) {
    val target = File(File(context.cacheDir, TV_SHARE_DIR), file.fileName)
    val ok = withContext(Dispatchers.IO) { TvImages.download(client, file, target) }
    if (!ok) {
        Toast.makeText(context, R.string.tv_could_not_load, Toast.LENGTH_LONG).show()
        return
    }
    val uri = FileProvider.getUriForFile(context, context.getString(R.string.file_provider_authority), target)
    val view = Intent(Intent.ACTION_VIEW)
        .setDataAndType(uri, file.mimeType?.takeIf { it.contains('/') } ?: "*/*")
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    try {
        context.startActivity(Intent.createChooser(view, context.getString(R.string.tv_open_with)))
    } catch (e: ActivityNotFoundException) {
        Toast.makeText(context, R.string.tv_cannot_open, Toast.LENGTH_LONG).show()
    }
}

private const val TV_SHARE_DIR = "attachments/tv"
