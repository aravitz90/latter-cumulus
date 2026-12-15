/*
 * Latter Cumulus - Android TV app for Nextcloud servers, built on the Nextcloud Android client
 *
 * SPDX-FileCopyrightText: 2026 Ravitz Computers
 * SPDX-FileCopyrightText: 2026 aravitz90
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package com.nextcloud.client.tv

import android.accounts.AccountManager
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import com.owncloud.android.MainApp

/**
 * Where the app starts on a TV. A plain activity on purpose: the app's usual
 * base screen opens the phone's sign-in by itself when there is no account,
 * and on a TV the TV's own setup (server address, then a QR code or the
 * remote) comes first.
 */
class TvStartActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        startActivity(next(this))
        finish()
    }

    companion object {
        fun next(context: Context): Intent {
            val signedIn = AccountManager.get(context).getAccountsByType(MainApp.getAccountType(context)).isNotEmpty()
            val target = when {
                signedIn -> TvActivity::class.java
                else -> TvSetupActivity::class.java
            }
            return Intent(context, target)
        }
    }
}
