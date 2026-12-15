/*
 * Latter Cumulus - Android TV app for Nextcloud servers, built on the Nextcloud Android client
 *
 * SPDX-FileCopyrightText: 2026 Ravitz Computers
 * SPDX-FileCopyrightText: 2026 aravitz90
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package com.nextcloud.client.tv

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.util.LruCache
import com.nextcloud.common.NextcloudClient
import com.owncloud.android.datamodel.OCFile
import com.owncloud.android.lib.common.utils.Log_OC
import okhttp3.Request
import java.io.IOException
import java.nio.ByteBuffer
import java.util.concurrent.Semaphore

/**
 * Pictures for the TV: the server's previews for cards and for files the TV
 * can't decode, the original for photos shown full screen. Requests go through
 * the app's own client, so they carry its sign-in.
 */
object TvImages {

    private const val TAG = "TvImages"
    private const val CACHE_BYTES = 48 * 1024 * 1024
    private const val BLANK_SPREAD = 10

    /* At most a few previews at a time: the server makes them on demand, and
       a screenful of new ones must not swamp a small home server. */
    private const val PREVIEWS_AT_ONCE = 3
    private val previewGate = Semaphore(PREVIEWS_AT_ONCE)

    private val cache = object : LruCache<String, Bitmap>(CACHE_BYTES) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.allocationByteCount
    }

    /** The server's preview of [file], at most [width]×[height]. Null when it has none. */
    fun preview(client: NextcloudClient, file: OCFile, width: Int, height: Int, crop: Boolean): Bitmap? {
        val key = "p:${file.localId}:${file.etag}:$width:$height:$crop"
        cache.get(key)?.let { return it }
        val url = client.baseUri.buildUpon()
            .appendEncodedPath("index.php/core/preview")
            .appendQueryParameter("fileId", file.localId.toString())
            .appendQueryParameter("x", width.toString())
            .appendQueryParameter("y", height.toString())
            .appendQueryParameter("a", if (crop) "0" else "1")
            .appendQueryParameter("mode", if (crop) "cover" else "fill")
            .appendQueryParameter("forceIcon", "0")
            .build().toString()
        previewGate.acquire()
        val bytes = try {
            cache.get(key)?.let { return it }
            fetch(client, url)
        } finally {
            previewGate.release()
        } ?: return null
        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
        cache.put(key, bitmap)
        return bitmap
    }

    /** True when [bitmap] is one flat colour (a blank page, a black first frame). */
    fun looksBlank(bitmap: Bitmap): Boolean {
        val steps = 8
        var low = 255
        var high = 0
        for (i in 0 until steps) {
            for (j in 0 until steps) {
                val px = bitmap.getPixel(bitmap.width * (2 * i + 1) / (2 * steps), bitmap.height * (2 * j + 1) / (2 * steps))
                val light = (android.graphics.Color.red(px) * 3 + android.graphics.Color.green(px) * 6 + android.graphics.Color.blue(px)) / 10
                low = minOf(low, light)
                high = maxOf(high, light)
            }
        }
        return high - low < BLANK_SPREAD
    }

    /** The photo itself, scaled to fit [maxWidth]×[maxHeight]; the preview when the TV can't decode it. */
    fun full(client: NextcloudClient, file: OCFile, maxWidth: Int, maxHeight: Int): Bitmap? {
        val key = "f:${file.localId}:${file.etag}:$maxWidth"
        cache.get(key)?.let { return it }
        val bitmap = if (TvFileKinds.decodesLocally(file.mimeType, file.remotePath)) {
            fetch(client, client.getFilesDavUri(file.remotePath))?.let { decodeScaled(it, maxWidth, maxHeight) }
        } else {
            null
        } ?: preview(client, file, maxWidth, maxHeight, crop = false)
        bitmap?.let { cache.put(key, it) }
        return bitmap
    }

    /** Copies [file] into [into], streaming; false when it couldn't. */
    fun download(client: NextcloudClient, file: OCFile, into: java.io.File): Boolean {
        val request = Request.Builder()
            .url(client.getFilesDavUri(file.remotePath))
            .header("Authorization", client.credentials)
            .build()
        return try {
            client.client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return false
                val body = response.body
                into.parentFile?.mkdirs()
                into.outputStream().use { out -> body.byteStream().copyTo(out) }
                true
            }
        } catch (e: IOException) {
            Log_OC.w(TAG, "download failed: ${e.message}")
            into.delete()
            false
        }
    }

    /** Raw bytes of [file] (text, PDF), or null. */
    fun bytes(client: NextcloudClient, file: OCFile): ByteArray? = fetch(client, client.getFilesDavUri(file.remotePath))

    private fun decodeScaled(bytes: ByteArray, maxWidth: Int, maxHeight: Int): Bitmap? = try {
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(ByteBuffer.wrap(bytes))) { decoder, info, _ ->
            val w = info.size.width
            val h = info.size.height
            val scale = minOf(1f, maxWidth.toFloat() / w, maxHeight.toFloat() / h)
            if (scale < 1f) decoder.setTargetSize((w * scale).toInt().coerceAtLeast(1), (h * scale).toInt().coerceAtLeast(1))
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
    } catch (e: IOException) {
        Log_OC.w(TAG, "could not decode: ${e.message}")
        null
    } catch (e: IllegalArgumentException) {
        Log_OC.w(TAG, "could not decode: ${e.message}")
        null
    }

    private fun fetch(client: NextcloudClient, url: String): ByteArray? {
        val request = Request.Builder()
            .url(url)
            .header("Authorization", client.credentials)
            .header("OCS-APIRequest", "true")
            .build()
        return try {
            client.client.newCall(request).execute().use { response ->
                if (response.isSuccessful) response.body.bytes() else null
            }
        } catch (e: IOException) {
            Log_OC.w(TAG, "fetch failed: ${e.message}")
            null
        }
    }
}
