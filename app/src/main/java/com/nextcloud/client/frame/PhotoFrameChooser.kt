/*
 * Latter Cumulus - Android TV app for Nextcloud servers, built on the Nextcloud Android client
 *
 * SPDX-FileCopyrightText: 2026 Ravitz Computers
 * SPDX-FileCopyrightText: 2026 aravitz90
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package com.nextcloud.client.frame

import android.app.Activity
import android.app.WallpaperManager
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Intent
import android.provider.Settings
import android.widget.Toast
import com.nextcloud.client.account.User
import com.owncloud.android.R
import com.owncloud.android.datamodel.OCFile

/**
 * Choosing a photo or folder for the screensaver or the background, from the
 * phone's file list or the TV's Files. When the app isn't the device's
 * screensaver or background yet, the device's own picker opens on it: only
 * the person can switch it there.
 */
object PhotoFrameChooser {

    fun choose(activity: Activity, use: PhotoFrame.Use, user: User, file: OCFile) {
        PhotoFrame.choose(activity, use, user, file)
        val name = file.fileName.ifEmpty { activity.getString(R.string.frame_all_files) }
        when (use) {
            PhotoFrame.Use.SCREENSAVER -> if (PhotoFrame.isScreensaver(activity)) {
                toast(activity, activity.getString(R.string.frame_screensaver_set, name))
            } else {
                toast(activity, activity.getString(R.string.frame_screensaver_pick, name))
                openScreensaverSettings(activity)
            }
            PhotoFrame.Use.BACKGROUND -> if (PhotoFrame.isBackground(activity)) {
                toast(activity, activity.getString(R.string.frame_background_set, name))
            } else {
                openBackgroundPicker(activity)
            }
        }
    }

    /** The device's screensaver settings; false when it has none to open. */
    fun openScreensaverSettings(activity: Activity): Boolean = try {
        activity.startActivity(Intent(Settings.ACTION_DREAM_SETTINGS))
        true
    } catch (e: ActivityNotFoundException) {
        toast(activity, activity.getString(R.string.frame_no_screensaver_settings))
        false
    }

    private fun openBackgroundPicker(activity: Activity) {
        val intent = Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER)
            .putExtra(WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT, ComponentName(activity, PhotoFrameWallpaper::class.java))
        try {
            activity.startActivity(intent)
        } catch (e: ActivityNotFoundException) {
            toast(activity, activity.getString(R.string.frame_no_background_picker))
        }
    }

    private fun toast(activity: Activity, text: String) = Toast.makeText(activity, text, Toast.LENGTH_LONG).show()
}
