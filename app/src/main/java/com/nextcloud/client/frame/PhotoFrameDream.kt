/*
 * Latter Cumulus - Android TV app for Nextcloud servers, built on the Nextcloud Android client
 *
 * SPDX-FileCopyrightText: 2026 Ravitz Computers
 * SPDX-FileCopyrightText: 2026 aravitz90
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package com.nextcloud.client.frame

import android.graphics.Bitmap
import android.graphics.Color
import android.service.dreams.DreamService
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import com.nextcloud.client.account.UserAccountManager
import com.nextcloud.client.network.ClientFactory
import com.owncloud.android.R
import dagger.android.AndroidInjection
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

/**
 * the app as the screensaver, on a TV or a phone: the chosen photo, or the
 * chosen folder's photos one after another, fading from one to the next.
 * Any press of the remote, or a touch, ends it as usual.
 */
class PhotoFrameDream : DreamService() {

    @Inject
    lateinit var accounts: UserAccountManager

    @Inject
    lateinit var clients: ClientFactory

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var slides: Job? = null
    private lateinit var front: ImageView
    private lateinit var back: ImageView
    private lateinit var note: TextView

    override fun onCreate() {
        super.onCreate()
        AndroidInjection.inject(this)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        isInteractive = false
        isFullscreen = true
        isScreenBright = true
        val frame = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        back = photoView()
        front = photoView()
        note = TextView(this).apply {
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, NOTE_SP)
            gravity = Gravity.CENTER
            val pad = (resources.displayMetrics.density * NOTE_PAD_DP).toInt()
            setPadding(pad, pad, pad, pad)
            visibility = View.GONE
        }
        frame.addView(back)
        frame.addView(front)
        frame.addView(note, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        setContentView(frame)
    }

    private fun photoView() = ImageView(this).apply {
        layoutParams = FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
        alpha = 0f
    }

    override fun onDreamingStarted() {
        super.onDreamingStarted()
        val metrics = resources.displayMetrics
        val source = PhotoFrameSource(
            this,
            PhotoFrame.Use.SCREENSAVER,
            accounts,
            clients,
            maxOf(metrics.widthPixels, 1),
            maxOf(metrics.heightPixels, 1)
        )
        slides = scope.launch {
            while (isActive) {
                val photo = withContext(Dispatchers.IO) { source.next() }
                if (photo == null) {
                    note.setText(
                        when {
                            !source.chosen -> R.string.frame_nothing_chosen
                            source.empty -> R.string.frame_folder_empty
                            else -> R.string.frame_no_photos
                        }
                    )
                    // Somewhere a little different each time, so the words never burn into the screen.
                    val drift = resources.displayMetrics.heightPixels * NOTE_DRIFT
                    note.translationX = (Math.random().toFloat() * 2 - 1) * drift
                    note.translationY = (Math.random().toFloat() * 2 - 1) * drift
                    note.visibility = View.VISIBLE
                    front.animate().alpha(0f).setDuration(FADE_MS)
                    delay(RETRY_MS)
                } else {
                    note.visibility = View.GONE
                    showNext(photo)
                    delay(SLIDE_MS)
                }
            }
        }
    }

    /* The new photo fades in over the old one, then they swap places. */
    private fun showNext(photo: Bitmap) {
        back.scaleType = scaleFor(photo)
        back.setImageBitmap(photo)
        back.alpha = 0f
        // A slightly different spot each time, so one photo left up for hours never burns into the screen.
        val drift = resources.displayMetrics.widthPixels * DRIFT
        back.scaleX = 1f + DRIFT * 2
        back.scaleY = 1f + DRIFT * 2
        back.translationX = (Math.random().toFloat() * 2 - 1) * drift
        back.translationY = (Math.random().toFloat() * 2 - 1) * drift
        back.bringToFront()
        note.bringToFront()
        back.animate().alpha(1f).setDuration(FADE_MS).withEndAction {
            front.setImageDrawable(null)
            front.alpha = 0f
            val shown = back
            back = front
            front = shown
        }
    }

    /* Fill the screen when the photo is about its shape; otherwise show all of it. */
    private fun scaleFor(photo: Bitmap): ImageView.ScaleType {
        val screen = resources.displayMetrics.widthPixels.toFloat() / maxOf(resources.displayMetrics.heightPixels, 1)
        val picture = photo.width.toFloat() / maxOf(photo.height, 1)
        val close = picture / screen in (1 - CROP_SLACK)..(1 + CROP_SLACK)
        return if (close) ImageView.ScaleType.CENTER_CROP else ImageView.ScaleType.FIT_CENTER
    }

    override fun onDreamingStopped() {
        slides?.cancel()
        slides = null
        super.onDreamingStopped()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val SLIDE_MS = 30_000L
        private const val RETRY_MS = 60_000L
        private const val FADE_MS = 1_500L
        private const val CROP_SLACK = 0.2f
        private const val DRIFT = 0.012f
        private const val NOTE_DRIFT = 0.25f
        private const val NOTE_SP = 22f
        private const val NOTE_PAD_DP = 48
    }
}
