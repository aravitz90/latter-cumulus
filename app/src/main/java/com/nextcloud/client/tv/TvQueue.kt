/*
 * Latter Cumulus - Android TV app for Nextcloud servers, built on the Nextcloud Android client
 *
 * SPDX-FileCopyrightText: 2026 Ravitz Computers
 * SPDX-FileCopyrightText: 2026 aravitz90
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package com.nextcloud.client.tv

import com.owncloud.android.datamodel.OCFile

/**
 * What the viewer or player was opened on, and the files next to it, so
 * left and right move through the row the person came from. A row can hold
 * hundreds of files, too many for an Intent, so it is handed over here.
 */
object TvQueue {

    @Volatile
    var files: List<OCFile> = emptyList()
        private set

    @Volatile
    var start: Int = 0
        private set

    fun set(files: List<OCFile>, current: OCFile) {
        this.files = files.ifEmpty { listOf(current) }
        start = this.files.indexOfFirst { it.remotePath == current.remotePath }.coerceAtLeast(0)
        if (this.files.getOrNull(start)?.remotePath != current.remotePath) {
            this.files = listOf(current)
            start = 0
        }
    }
}
