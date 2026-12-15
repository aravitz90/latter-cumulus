/*
 * Latter Cumulus - Android TV app for Nextcloud servers, built on the Nextcloud Android client
 *
 * SPDX-FileCopyrightText: 2026 Ravitz Computers
 * SPDX-FileCopyrightText: 2026 aravitz90
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package com.nextcloud.client.tv

import android.app.Activity
import android.content.Intent
import com.owncloud.android.R
import com.owncloud.android.authentication.AuthenticatorActivity
import java.net.URLEncoder

/**
 * Hands a finished TV sign-in (server, login name, app password) to the app's
 * ordinary sign-in screen, which adds the account without showing a page.
 */
object TvSignIn {

    fun open(activity: Activity, signIn: TvLoginFlow.SignIn) {
        // In an extra, not as the intent's link: Android logs a started intent's
        // link, and this one carries the app password.
        val intent = Intent(activity, AuthenticatorActivity::class.java)
        intent.putExtra(AuthenticatorActivity.EXTRA_TV_SIGN_IN, link(activity, signIn))
        activity.startActivity(intent)
    }

    private fun link(activity: Activity, signIn: TvLoginFlow.SignIn): String {
        val scheme = activity.getString(R.string.login_data_own_scheme)
        fun enc(value: String) = URLEncoder.encode(value, "UTF-8")
        return "$scheme://login/server:${enc(signIn.server)}&user:${enc(signIn.user)}&password:${enc(signIn.appPassword)}"
    }
}
