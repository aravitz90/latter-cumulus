/*
 * Latter Cumulus - Android TV app for Nextcloud servers, built on the Nextcloud Android client
 *
 * SPDX-FileCopyrightText: 2026 Ravitz Computers
 * SPDX-FileCopyrightText: 2026 aravitz90
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package com.nextcloud.client.files

import android.content.Context
import com.nextcloud.client.account.User
import com.owncloud.android.R
import com.owncloud.android.lib.common.operations.RemoteOperationResult
import com.owncloud.android.lib.resources.files.SearchRemoteOperation
import com.owncloud.android.lib.resources.files.model.RemoteFile
import com.owncloud.android.lib.resources.status.OCCapability

/** The file a link points at, as one account sees it. */
object LinkedFile {
    /** Where the file is in this account, or null if the account doesn't have it. Asks the server. */
    fun pathIn(user: User, fileId: String, capabilities: OCCapability, context: Context): String? =
        path(
            SearchRemoteOperation(fileId, SearchRemoteOperation.SearchType.FILE_ID_SEARCH, false, capabilities)
                .execute(user, context)
        ) { it.getLogMessage(context) }

    /** The server answers "207, nothing found" for a file the account can't see: a success with an empty list. */
    fun <T> path(result: RemoteOperationResult<T>, describe: (RemoteOperationResult<T>) -> String?): String? {
        check(result.isSuccess) { "Search operation failed: ${describe(result)}" }
        return (result.data?.firstOrNull() as? RemoteFile)?.remotePath
    }

    fun notInAccount(user: User, context: Context): String =
        context.getString(R.string.link_not_in_account, user.accountName)
}
