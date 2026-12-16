/*
 * Latter Cumulus - Android TV app for Nextcloud servers, built on the Nextcloud Android client
 *
 * SPDX-FileCopyrightText: 2026 Ravitz Computers
 * SPDX-FileCopyrightText: 2026 aravitz90
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package com.nextcloud.client.frame

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.nextcloud.client.account.UserAccountManager
import com.nextcloud.client.network.ClientFactory
import com.nextcloud.common.NextcloudClient
import com.owncloud.android.datamodel.OCFile
import com.owncloud.android.lib.common.utils.Log_OC
import com.owncloud.android.lib.resources.files.ReadFileRemoteOperation
import com.owncloud.android.lib.resources.files.ReadFolderRemoteOperation
import com.owncloud.android.lib.resources.files.model.RemoteFile
import com.nextcloud.client.tv.TvImages
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest

/**
 * The photos for one use of [PhotoFrame], one after another in a shuffled
 * order. Each is fetched once, one at a time (never a burst of requests at the
 * server), scaled to the screen and saved, so later rounds and a
 * screensaver with no network use the saved copy. Everything here blocks:
 * call it off the main thread.
 */
class PhotoFrameSource(
    private val context: Context,
    private val use: PhotoFrame.Use,
    private val accounts: UserAccountManager,
    private val clients: ClientFactory,
    private val width: Int,
    private val height: Int
) {

    private data class Entry(val path: String, val etag: String, val fileId: Long, val mime: String)

    private var version = Long.MIN_VALUE
    private var entries: List<Entry> = emptyList()
    private var listedAt = 0L
    private val deck = ArrayDeque<Entry>()
    private var client: NextcloudClient? = null

    /** True when the server answered and the chosen folder has no photos in it. */
    @Volatile
    var empty = false
        private set

    /** Whether anything is chosen for this use. */
    val chosen: Boolean
        get() = PhotoFrame.choice(context, use) != null

    /** The next photo, or null when nothing is chosen or nothing could be shown. */
    @Synchronized
    fun next(): Bitmap? {
        val choice = PhotoFrame.choice(context, use) ?: return null
        if (choice.version != version) {
            version = choice.version
            entries = emptyList()
            deck.clear()
            listedAt = 0L
            client = null
            // Saved photos first: the server can take over a minute to answer or
            // give up, and the screen would stay black. The next call asks it.
            firstSaved(choice)?.let { return it }
        }
        if (entries.isEmpty() || System.currentTimeMillis() - listedAt > RELIST_MS) list(choice)
        repeat(entries.size.coerceAtMost(MAX_TRIES)) {
            if (deck.isEmpty()) deck.addAll(entries.shuffled())
            val entry = deck.removeFirstOrNull() ?: return null
            show(choice, entry)?.let { return it }
        }
        return null
    }

    private fun firstSaved(choice: PhotoFrame.Choice): Bitmap? {
        val entry = saved().randomOrNull() ?: return null
        return show(choice, entry)
    }

    // region The list of photos

    private fun list(choice: PhotoFrame.Choice) {
        listedAt = System.currentTimeMillis()
        val fresh = listFromServer(choice)
        empty = fresh != null && fresh.isEmpty()
        if (fresh != null) {
            entries = fresh
            save(fresh)
            tidy(fresh)
        } else if (entries.isEmpty()) {
            entries = saved()
        }
    }

    @Suppress("DEPRECATION", "TooGenericExceptionCaught")
    private fun listFromServer(choice: PhotoFrame.Choice): List<Entry>? {
        val user = accounts.getUser(choice.accountName).orElse(null) ?: return null
        return try {
            val result = if (choice.isFolder) {
                ReadFolderRemoteOperation(choice.path).execute(user, context)
            } else {
                ReadFileRemoteOperation(choice.path).execute(user, context)
            }
            if (!result.isSuccess) return null
            val found = result.data.orEmpty().filterIsInstance<RemoteFile>()
            // A folder's listing starts with the folder itself.
            (if (choice.isFolder) found.drop(1) else found)
                .filter { showable(it) }
                .map { Entry(it.remotePath.orEmpty(), it.etag.orEmpty(), it.localId, it.mimeType.orEmpty()) }
        } catch (e: Exception) {
            Log_OC.w(TAG, "listing ${use.key}: ${e.message}")
            null
        }
    }

    private fun showable(file: RemoteFile): Boolean {
        val mime = file.mimeType.orEmpty()
        return mime.startsWith("image/") && !mime.contains("svg") && !file.isEncrypted && !file.remotePath.isNullOrEmpty()
    }

    private fun listFile() = File(PhotoFrame.cacheDir(context, use), LIST_FILE)

    private fun save(list: List<Entry>) {
        val json = JSONArray()
        list.forEach { json.put(JSONObject().put("p", it.path).put("e", it.etag).put("i", it.fileId).put("m", it.mime)) }
        listFile().parentFile?.mkdirs()
        listFile().writeText(json.toString())
    }

    @Suppress("TooGenericExceptionCaught")
    private fun saved(): List<Entry> = try {
        val json = JSONArray(listFile().readText())
        (0 until json.length()).map { json.getJSONObject(it) }
            .map { Entry(it.getString("p"), it.getString("e"), it.getLong("i"), it.getString("m")) }
            // Only the ones already here: with no network, nothing else can be shown.
            .filter { photoFile(it).exists() }
    } catch (e: Exception) {
        emptyList()
    }

    /* Saved photos no longer in the folder go; so do the oldest past the limit. */
    private fun tidy(list: List<Entry>) {
        val keep = list.map { photoFile(it).name }.toSet()
        val photos = PhotoFrame.cacheDir(context, use).listFiles { f -> f.name.endsWith(".jpg") }.orEmpty()
        photos.filter { it.name !in keep }.forEach { it.delete() }
        photos.filter { it.exists() }.sortedByDescending { it.lastModified() }.drop(MAX_SAVED).forEach { it.delete() }
    }

    // endregion

    // region One photo

    private fun photoFile(entry: Entry): File {
        val digest = MessageDigest.getInstance("SHA-1").digest("${entry.path}\n${entry.etag}".toByteArray())
        val name = digest.joinToString("") { "%02x".format(it) }
        return File(PhotoFrame.cacheDir(context, use), "$name.jpg")
    }

    @Suppress("TooGenericExceptionCaught")
    private fun show(choice: PhotoFrame.Choice, entry: Entry): Bitmap? {
        val saved = photoFile(entry)
        if (saved.exists()) {
            decode(saved)?.let { return it }
            saved.delete()
        }
        val client = clientFor(choice) ?: return null
        val file = OCFile(entry.path).apply {
            mimeType = entry.mime
            etag = entry.etag
            localId = entry.fileId
        }
        val bitmap = try {
            TvImages.full(client, file, width, height)
        } catch (e: Exception) {
            Log_OC.w(TAG, "photo: ${e.message}")
            null
        } ?: return null
        try {
            saved.parentFile?.mkdirs()
            saved.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, it) }
        } catch (e: Exception) {
            Log_OC.w(TAG, "could not keep photo: ${e.message}")
            saved.delete()
        }
        return bitmap
    }

    @Suppress("TooGenericExceptionCaught")
    private fun clientFor(choice: PhotoFrame.Choice): NextcloudClient? {
        client?.let { return it }
        val user = accounts.getUser(choice.accountName).orElse(null) ?: return null
        return try {
            clients.createNextcloudClient(user).also { client = it }
        } catch (e: Exception) {
            Log_OC.w(TAG, "client: ${e.message}")
            null
        }
    }

    private fun decode(file: File): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        if (bounds.outWidth <= 0) return null
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= width && bounds.outHeight / (sample * 2) >= height) sample *= 2
        return BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample })
    }

    // endregion

    companion object {
        private const val TAG = "PhotoFrameSource"
        private const val LIST_FILE = "list.json"
        private const val RELIST_MS = 6L * 60 * 60 * 1000
        private const val MAX_TRIES = 5
        private const val MAX_SAVED = 300
        private const val JPEG_QUALITY = 90
    }
}
