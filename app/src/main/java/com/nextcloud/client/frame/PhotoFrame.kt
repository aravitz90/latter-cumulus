/*
 * Latter Cumulus - Android TV app for Nextcloud servers, built on the Nextcloud Android client
 *
 * SPDX-FileCopyrightText: 2026 Ravitz Computers
 * SPDX-FileCopyrightText: 2026 aravitz90
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package com.nextcloud.client.frame

import android.app.WallpaperManager
import android.content.ComponentName
import android.content.Context
import android.provider.Settings
import com.nextcloud.client.account.User
import com.owncloud.android.datamodel.OCFile
import com.owncloud.android.utils.MimeTypeUtil
import java.io.File

/**
 * What the app shows as a screensaver (TV and phone) and as the phone's
 * background: one photo, or the photos in one folder. Each use has its own
 * choice, kept on this device only, with the photos it has already shown
 * saved in the app's private storage so it works offline and does not ask
 * the server for the same photo twice.
 */
object PhotoFrame {

    enum class Use(val key: String) {
        SCREENSAVER("screensaver"),
        BACKGROUND("background")
    }

    data class Choice(
        val accountName: String,
        val path: String,
        val isFolder: Boolean,
        val name: String,
        /** Changes every time something new is chosen, so a running screensaver or background reloads. */
        val version: Long
    )

    private const val PREFS = "photo_frame"

    /** A photo, or a folder that may hold photos. SVGs and encrypted files can't be shown. */
    fun canUse(file: OCFile): Boolean = if (file.isFolder) {
        !file.isEncrypted
    } else {
        MimeTypeUtil.isImage(file) && !MimeTypeUtil.isSVG(file) && !file.isEncrypted
    }

    fun choose(context: Context, use: Use, user: User, file: OCFile) {
        val name = if (file.isFolder && file.remotePath == OCFile.ROOT_PATH) "" else file.fileName
        prefs(context).edit()
            .putString("${use.key}.account", user.accountName)
            .putString("${use.key}.path", file.remotePath)
            .putBoolean("${use.key}.folder", file.isFolder)
            .putString("${use.key}.name", name)
            .putLong("${use.key}.version", System.currentTimeMillis())
            .apply()
        cacheDir(context, use).deleteRecursively()
    }

    fun choice(context: Context, use: Use): Choice? {
        val p = prefs(context)
        val account = p.getString("${use.key}.account", null) ?: return null
        val path = p.getString("${use.key}.path", null) ?: return null
        return Choice(
            account,
            path,
            p.getBoolean("${use.key}.folder", false),
            p.getString("${use.key}.name", "").orEmpty(),
            p.getLong("${use.key}.version", 0L)
        )
    }

    fun clear(context: Context, use: Use) {
        prefs(context).edit()
            .remove("${use.key}.account").remove("${use.key}.path").remove("${use.key}.folder")
            .remove("${use.key}.name").putLong("${use.key}.version", System.currentTimeMillis())
            .apply()
        cacheDir(context, use).deleteRecursively()
    }

    /** An account left this device: its photos stop showing and their saved copies go. */
    fun forgetAccount(context: Context, accountName: String) {
        Use.entries.filter { choice(context, it)?.accountName == accountName }.forEach { clear(context, it) }
    }

    fun cacheDir(context: Context, use: Use): File = File(context.filesDir, "photo-frame/${use.key}")

    /** True when the device's screensaver is this app's (false when it can't tell). */
    fun isScreensaver(context: Context): Boolean {
        val set = Settings.Secure.getString(context.contentResolver, "screensaver_components").orEmpty()
        return set.split(',').any { ComponentName.unflattenFromString(it)?.className == PhotoFrameDream::class.java.name }
    }

    /** True when the phone's background is this app's. */
    fun isBackground(context: Context): Boolean =
        WallpaperManager.getInstance(context).wallpaperInfo?.serviceName == PhotoFrameWallpaper::class.java.name

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
