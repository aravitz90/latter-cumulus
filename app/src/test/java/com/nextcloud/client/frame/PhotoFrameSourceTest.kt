/*
 * Latter Cumulus - Android TV app for Nextcloud servers, built on the Nextcloud Android client
 *
 * SPDX-FileCopyrightText: 2026 aravitz90
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package com.nextcloud.client.frame

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.nextcloud.client.account.UserAccountManager
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.mockkStatic
import io.mockk.unmockkAll
import io.mockk.verify
import org.junit.After
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.security.MessageDigest
import java.util.Optional

class PhotoFrameSourceTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val context = mockk<Context>(relaxed = true)
    private val accounts = mockk<UserAccountManager>()
    private val picture = mockk<Bitmap>()

    @Before
    fun setUp() {
        mockkObject(PhotoFrame)
        every { PhotoFrame.choice(any(), any()) } returns PhotoFrame.Choice("me", "/Photos/", true, "Photos", 1L)
        every { PhotoFrame.cacheDir(any(), any()) } returns folder.root
        // No account means the server can't be asked: any attempt shows up here.
        every { accounts.getUser(any<String>()) } returns Optional.empty()
        mockkStatic(BitmapFactory::class)
        every { BitmapFactory.decodeFile(any(), any()) } answers {
            secondArg<BitmapFactory.Options>().apply {
                outWidth = 100
                outHeight = 100
            }
            picture
        }
    }

    @After
    fun tearDown() = unmockkAll()

    private fun source() = PhotoFrameSource(context, PhotoFrame.Use.SCREENSAVER, accounts, mockk(), 100, 100)

    private fun savePhoto() {
        File(folder.root, "list.json").writeText("""[{"p":"/Photos/a.jpg","e":"1","i":1,"m":"image/jpeg"}]""")
        val name = MessageDigest.getInstance("SHA-1").digest("/Photos/a.jpg\n1".toByteArray())
            .joinToString("") { "%02x".format(it) }
        File(folder.root, "$name.jpg").writeText("photo")
    }

    @Test
    fun `a saved photo is shown before the server is asked`() {
        savePhoto()
        val source = source()

        assertSame(picture, source.next())
        verify(exactly = 0) { accounts.getUser(any<String>()) }

        assertSame(picture, source.next())
        verify(exactly = 1) { accounts.getUser(any<String>()) }
    }

    @Test
    fun `with nothing saved the server is asked at once`() {
        assertNull(source().next())
        verify(atLeast = 1) { accounts.getUser(any<String>()) }
    }
}
