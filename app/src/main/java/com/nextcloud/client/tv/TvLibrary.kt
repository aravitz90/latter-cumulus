/*
 * Latter Cumulus - Android TV app for Nextcloud servers, built on the Nextcloud Android client
 *
 * SPDX-FileCopyrightText: 2026 Ravitz Computers
 * SPDX-FileCopyrightText: 2026 aravitz90
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package com.nextcloud.client.tv

import android.content.Context
import com.nextcloud.client.account.User
import com.owncloud.android.datamodel.FileDataStorageManager
import com.owncloud.android.datamodel.OCFile
import com.owncloud.android.lib.common.utils.Log_OC
import com.owncloud.android.lib.resources.files.ReadFolderRemoteOperation
import com.owncloud.android.lib.resources.files.SearchRemoteOperation
import com.owncloud.android.lib.resources.files.model.RemoteFile
import com.owncloud.android.lib.resources.status.OCCapability
import com.owncloud.android.utils.FileStorageUtils
import java.io.IOException

/**
 * Where the TV's lists come from: the server's own search, newest first, and
 * folder listings. Everything here blocks, so it runs off the main thread.
 */
object TvLibrary {

    private const val TAG = "TvLibrary"

    /** What a home row or a section shows. */
    enum class Shelf(val mimeLike: String?) {
        PHOTOS("image/%"),
        VIDEOS("video/%"),
        MUSIC("audio/%"),
        DOCUMENTS(null),
        FAVORITES(null)
    }

    /** The newest files of one kind, at most [limit]. */
    @Suppress("DEPRECATION")
    @Throws(IOException::class)
    fun shelf(
        context: Context,
        user: User,
        storage: FileDataStorageManager,
        capability: OCCapability,
        shelf: Shelf,
        limit: Int
    ): List<OCFile> {
        val search = when (shelf) {
            Shelf.FAVORITES -> SearchRemoteOperation("", SearchRemoteOperation.SearchType.FAVORITE_SEARCH, false, capability)
            Shelf.DOCUMENTS -> SearchRemoteOperation(
                "",
                SearchRemoteOperation.SearchType.RECENTLY_MODIFIED_SEARCH,
                false,
                capability
            ).apply {
                val now = System.currentTimeMillis() / MILLIS
                startDate = now - DOCUMENT_DAYS * SECONDS_PER_DAY
                endDate = now
            }
            else -> SearchRemoteOperation(shelf.mimeLike, SearchRemoteOperation.SearchType.PHOTO_SEARCH, false, capability)
        }.apply { this.limit = if (shelf == Shelf.DOCUMENTS) limit * DOCUMENT_OVERFETCH else limit }

        val result = search.execute(user, context)
        if (!result.isSuccess) throw IOException("search failed: ${result.code}")
        var found = result.resultData.orEmpty().filterIsInstance<RemoteFile>()
        if (shelf == Shelf.DOCUMENTS) {
            val editable = capability.richDocumentsMimeTypeList.orEmpty().toSet()
            found = found.filter { it.mimeType in editable || TvFileKinds.of(it.mimeType, it.remotePath) == TvFileKinds.Kind.PDF }
        }
        return found
            .sortedByDescending { it.modifiedTimestamp }
            .take(limit)
            .mapNotNull { record(it, user, storage, context) }
            .filterNot { it.isEncrypted }
    }

    /** One folder's contents: folders first, then files, each by name. */
    @Suppress("DEPRECATION")
    @Throws(IOException::class)
    fun folder(context: Context, user: User, storage: FileDataStorageManager, path: String): List<OCFile> {
        val result = ReadFolderRemoteOperation(path).execute(user, context)
        if (!result.isSuccess) throw IOException("listing failed: ${result.code}")
        val entries = result.data.orEmpty().filterIsInstance<RemoteFile>()
        // The first entry is the folder itself.
        return entries.drop(1)
            .mapNotNull { record(it, user, storage, context) }
            .filterNot { it.isEncrypted || it.isHidden }
            .sortedWith(compareBy<OCFile>({ !it.isFolder }, { it.fileName.lowercase() }))
    }

    /* The app opens, plays and edits a file by its record in the local file
       list. A file already listed and unchanged keeps its record (and any copy
       on the device); one new or changed is recorded the way search records it. */
    @Suppress("TooGenericExceptionCaught")
    private fun record(remote: RemoteFile, user: User, storage: FileDataStorageManager, context: Context): OCFile? {
        val existing = storage.getFileByPath(remote.remotePath)
        if (existing != null && existing.etag == remote.etag) return existing
        return try {
            val file = FileStorageUtils.fillOCFile(remote)
            FileStorageUtils.searchForLocalFileInDefaultPath(file, user.accountName)
            storage.saveFileWithParent(file, context)
        } catch (e: Exception) {
            Log_OC.w(TAG, "could not record ${remote.remotePath}: ${e.message}")
            existing
        }
    }

    private const val MILLIS = 1000L
    private const val SECONDS_PER_DAY = 24L * 60 * 60
    private const val DOCUMENT_DAYS = 120L
    private const val DOCUMENT_OVERFETCH = 4
}
