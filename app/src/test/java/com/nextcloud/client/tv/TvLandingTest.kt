/*
 * Latter Cumulus - Android TV app for Nextcloud servers, built on the Nextcloud Android client
 *
 * SPDX-FileCopyrightText: 2026 Ravitz Computers
 * SPDX-FileCopyrightText: 2026 aravitz90
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package com.nextcloud.client.tv

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TvLandingTest {

    private val before = listOf("/a/", "/b.jpg", "/c.jpg", "/d.jpg")

    @Test
    fun `a file still in the list keeps the remote`() {
        assertEquals("/c.jpg", TvLanding.afterChange(before, "/c.jpg", null, before))
    }

    @Test
    fun `a renamed file is followed to its new place`() {
        assertEquals("/z.jpg", TvLanding.afterChange(before, "/b.jpg", "/z.jpg", listOf("/a/", "/c.jpg", "/d.jpg", "/z.jpg")))
    }

    @Test
    fun `after a delete the remote goes to the next file, or the one before at the end`() {
        assertEquals("/d.jpg", TvLanding.afterChange(before, "/c.jpg", null, listOf("/a/", "/b.jpg", "/d.jpg")))
        assertEquals("/c.jpg", TvLanding.afterChange(before, "/d.jpg", null, listOf("/a/", "/b.jpg", "/c.jpg")))
    }

    @Test
    fun `deleting the only file leaves nowhere to land`() {
        assertNull(TvLanding.afterChange(listOf("/b.jpg"), "/b.jpg", null, emptyList()))
    }

    @Test
    fun `opening a folder lands on its first file, going back up on the folder just left`() {
        assertEquals("/a/1.jpg", TvLanding.afterOpening("/", listOf("/a/1.jpg", "/a/2.jpg")))
        assertEquals("/a/", TvLanding.afterOpening("/a/", listOf("/0/", "/a/", "/b.jpg")))
        assertNull(TvLanding.afterOpening("/", emptyList()))
    }
}
