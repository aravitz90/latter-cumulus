/*
 * Latter Cumulus - Android TV app for Nextcloud servers, built on the Nextcloud Android client
 *
 * SPDX-FileCopyrightText: 2026 aravitz90
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package com.nextcloud.client.tv

import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.Settings
import com.owncloud.android.MainApp
import com.owncloud.android.lib.common.utils.Log_OC
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Nextcloud's own sign-in for apps (Login Flow v2), the same one the phone app uses.
 *
 * [start] asks the server for a sign-in link and a secret poll token. The person
 * opens the link anywhere (a phone, by scanning the TV's QR code) and grants
 * access; [poll] then hands the TV its own app password. The TV never sees the
 * person's real password.
 *
 * Everything here blocks: call it off the main thread. Only the platform's
 * certificate checks are used, never a custom trust store.
 */
object TvLoginFlow {

    private const val TAG = "TvLoginFlow"
    private const val START_PATH = "/index.php/login/v2"
    private const val STATUS_PATH = "/status.php"
    private const val TIMEOUT_SECONDS = 20L
    private const val HTTP_OK = 200

    data class Flow(val loginUrl: String, val pollUrl: String, val token: String)

    data class SignIn(val server: String, val user: String, val appPassword: String)

    sealed interface Check {
        data class Found(val server: String) : Check
        data object NotNextcloud : Check
        data object Unreachable : Check
    }

    private val http: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .readTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }

    /**
     * What the person typed, as a server address: https:// unless they wrote
     * http:// themselves, no trailing slash, no "/index.php" or "/login" left on.
     */
    fun normalize(typed: String): String {
        var url = typed.trim().trimEnd('/')
        if (url.isEmpty()) return ""
        if (!url.startsWith("http://", ignoreCase = true) && !url.startsWith("https://", ignoreCase = true)) {
            url = "https://$url"
        }
        for (tail in listOf("/index.php", "/login", "/apps/files")) {
            if (url.endsWith(tail, ignoreCase = true)) url = url.dropLast(tail.length)
        }
        return url.trimEnd('/')
    }

    /** Whether [server] answers as a Nextcloud server that is installed and not in maintenance. */
    fun check(server: String): Check {
        val request = Request.Builder().url(server + STATUS_PATH).header("User-Agent", MainApp.getUserAgent()).build()
        return try {
            http.newCall(request).execute().use { response ->
                if (response.code != HTTP_OK) return Check.NotNextcloud
                val status = JSONObject(response.body.string())
                val ok = status.optBoolean("installed") && !status.optBoolean("maintenance") &&
                    status.has("version")
                if (!ok) return Check.NotNextcloud
                // Followed redirects (http -> https, or a moved server): use where it ended up.
                val landed = response.request.url.toString().removeSuffix(STATUS_PATH)
                Check.Found(landed.trimEnd('/'))
            }
        } catch (e: IOException) {
            Log_OC.w(TAG, "server check: ${e.message}")
            Check.Unreachable
        } catch (e: org.json.JSONException) {
            Check.NotNextcloud
        } catch (e: IllegalArgumentException) {
            Check.Unreachable
        }
    }

    /** Starts a sign-in on [server]; null when the server can't be reached or answers oddly. */
    fun start(server: String, clientName: String): Flow? {
        val request = Request.Builder()
            .url(server + START_PATH)
            .header("User-Agent", clientName)
            .post(ByteArray(0).toRequestBody(null))
            .build()
        val json = execute(request) ?: return null
        val login = json.optString("login")
        val poll = json.optJSONObject("poll")
        val endpoint = poll?.optString("endpoint").orEmpty()
        val token = poll?.optString("token").orEmpty()
        // Both addresses must be on the server the person chose: the token is a key to the account.
        if (!sameHost(server, login) || !sameHost(server, endpoint) || token.isEmpty()) {
            Log_OC.w(TAG, "login flow answered with another host or no token")
            return null
        }
        return Flow(login, endpoint, token)
    }

    /** Null while the person hasn't granted access yet (or the server can't be reached). */
    fun poll(flow: Flow): SignIn? {
        val request = Request.Builder()
            .url(flow.pollUrl)
            .post(FormBody.Builder().add("token", flow.token).build())
            .build()
        val json = execute(request) ?: return null
        val server = json.optString("server")
        val user = json.optString("loginName")
        val password = json.optString("appPassword")
        return if (server.isEmpty() || user.isEmpty() || password.isEmpty()) null else SignIn(server, user, password)
    }

    /** How the app password is named in the account's Security settings, e.g. "Latter Cumulus (Living room TV)". */
    fun clientName(context: Context): String {
        val device = Settings.Global.getString(context.contentResolver, Settings.Global.DEVICE_NAME)
            ?.takeIf { it.isNotBlank() } ?: Build.MODEL
        return "${context.getString(com.owncloud.android.R.string.app_name)} ($device)"
    }

    fun sameHost(server: String, other: String): Boolean {
        val a = Uri.parse(server)
        val b = Uri.parse(other)
        return !a.host.isNullOrEmpty() && a.host.equals(b.host, ignoreCase = true) && a.port == b.port &&
            (b.scheme == "https" || a.scheme == b.scheme)
    }

    private fun execute(request: Request): JSONObject? = try {
        http.newCall(request).execute().use { response ->
            if (response.code != HTTP_OK) null else JSONObject(response.body.string())
        }
    } catch (e: IOException) {
        Log_OC.w(TAG, "login flow: ${e.message}")
        null
    } catch (e: org.json.JSONException) {
        null
    } catch (e: IllegalArgumentException) {
        null
    }
}
