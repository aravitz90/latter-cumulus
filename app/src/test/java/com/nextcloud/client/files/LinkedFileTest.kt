/*
 * Latter Cumulus - Android TV app for Nextcloud servers, built on the Nextcloud Android client
 *
 * SPDX-FileCopyrightText: 2026 Ravitz Computers
 * SPDX-FileCopyrightText: 2026 aravitz90
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package com.nextcloud.client.files

import com.owncloud.android.lib.common.operations.RemoteOperationResult
import com.owncloud.android.lib.resources.files.model.RemoteFile
import io.mockk.every
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

/** A link to a file the account can't see isn't an error: the server says success, with nothing in it. */
class LinkedFileTest {
    private fun answer(success: Boolean, files: ArrayList<Any>?) = mockk<RemoteOperationResult<Any>> {
        every { isSuccess } returns success
        every { data } returns files
    }

    private fun path(result: RemoteOperationResult<Any>) = LinkedFile.path(result) { "why" }

    @Test
    fun `a file the account has gives its path`() {
        assertEquals("/hat.jpg", path(answer(true, arrayListOf(RemoteFile("/hat.jpg")))))
    }

    @Test
    fun `nothing found gives no path, and isn't a failure`() {
        assertNull(path(answer(true, arrayListOf())))
        assertNull(path(answer(true, null)))
    }

    @Test
    fun `a real failure is still a failure`() {
        val e = assertThrows(IllegalStateException::class.java) { path(answer(false, null)) }
        assertEquals("Search operation failed: why", e.message)
    }
}
