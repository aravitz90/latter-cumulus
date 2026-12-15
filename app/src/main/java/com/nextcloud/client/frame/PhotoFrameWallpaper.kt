/*
 * Latter Cumulus - Android TV app for Nextcloud servers, built on the Nextcloud Android client
 *
 * SPDX-FileCopyrightText: 2026 Ravitz Computers
 * SPDX-FileCopyrightText: 2026 aravitz90
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package com.nextcloud.client.frame

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.service.wallpaper.WallpaperService
import android.view.SurfaceHolder
import com.nextcloud.client.account.UserAccountManager
import com.nextcloud.client.network.ClientFactory
import com.owncloud.android.lib.common.utils.Log_OC
import dagger.android.AndroidInjection
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject

/**
 * the app as the phone's background: the chosen photo, or a photo from the
 * chosen folder that changes when the screen is turned on, at most every
 * [CHANGE_MS]. Nothing runs while the background is out of sight, so it
 * costs no battery in between.
 */
class PhotoFrameWallpaper : WallpaperService() {

    @Inject
    lateinit var accounts: UserAccountManager

    @Inject
    lateinit var clients: ClientFactory

    override fun onCreate() {
        super.onCreate()
        AndroidInjection.inject(this)
    }

    override fun onCreateEngine(): Engine = FrameEngine()

    private inner class FrameEngine : Engine() {

        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
        private var source: PhotoFrameSource? = null
        private var photo: Bitmap? = null
        private var shownAt = 0L
        private var shownVersion = Long.MIN_VALUE
        private var loading: Job? = null
        private var width = 0
        private var height = 0
        private val paint = Paint(Paint.FILTER_BITMAP_FLAG)

        private val current: File
            get() = File(PhotoFrame.cacheDir(this@PhotoFrameWallpaper, PhotoFrame.Use.BACKGROUND), CURRENT_FILE)

        override fun onCreate(surfaceHolder: SurfaceHolder) {
            super.onCreate(surfaceHolder)
            setTouchEventsEnabled(false)
            // The last photo shown, straight away, while a new one may be on its way.
            if (current.exists()) photo = BitmapFactory.decodeFile(current.path)
        }

        override fun onSurfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
            super.onSurfaceChanged(holder, format, width, height)
            this.width = width
            this.height = height
            draw()
        }

        override fun onVisibilityChanged(visible: Boolean) {
            if (!visible) return
            val version = PhotoFrame.choice(this@PhotoFrameWallpaper, PhotoFrame.Use.BACKGROUND)?.version ?: 0L
            val due = photo == null || version != shownVersion || System.currentTimeMillis() - shownAt > CHANGE_MS
            if (due) change(version) else draw()
        }

        private fun change(version: Long) {
            if (loading?.isActive == true || width <= 0 || height <= 0) return draw()
            val from = source ?: PhotoFrameSource(
                this@PhotoFrameWallpaper,
                PhotoFrame.Use.BACKGROUND,
                accounts,
                clients,
                maxOf(width, height),
                maxOf(width, height)
            ).also { source = it }
            draw()
            loading = scope.launch {
                val next = withContext(Dispatchers.IO) {
                    from.next()?.also { keep(it) }
                }
                if (next != null || !from.chosen) {
                    photo = next
                    shownAt = System.currentTimeMillis()
                    shownVersion = version
                }
                draw()
            }
        }

        @Suppress("TooGenericExceptionCaught")
        private fun keep(bitmap: Bitmap) {
            try {
                current.parentFile?.mkdirs()
                current.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, it) }
            } catch (e: Exception) {
                Log_OC.w(TAG, "could not keep the background: ${e.message}")
            }
        }

        /* The photo covers the whole screen, centred; black until there is one. */
        @Suppress("TooGenericExceptionCaught")
        private fun draw() {
            val holder = surfaceHolder ?: return
            val canvas = try {
                holder.lockCanvas()
            } catch (e: Exception) {
                null
            } ?: return
            try {
                canvas.drawColor(Color.BLACK)
                photo?.let { p ->
                    val scale = maxOf(canvas.width.toFloat() / p.width, canvas.height.toFloat() / p.height)
                    val w = (canvas.width / scale).toInt()
                    val h = (canvas.height / scale).toInt()
                    val left = (p.width - w) / 2
                    val top = (p.height - h) / 2
                    canvas.drawBitmap(p, Rect(left, top, left + w, top + h), Rect(0, 0, canvas.width, canvas.height), paint)
                }
            } finally {
                holder.unlockCanvasAndPost(canvas)
            }
        }

        override fun onDestroy() {
            scope.cancel()
            super.onDestroy()
        }
    }

    companion object {
        private const val TAG = "PhotoFrameWallpaper"
        private const val CURRENT_FILE = "current.jpg"
        private const val CHANGE_MS = 15L * 60 * 1000
        private const val JPEG_QUALITY = 90
    }
}
