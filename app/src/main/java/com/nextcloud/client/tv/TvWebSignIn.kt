/*
 * Latter Cumulus - Android TV app for Nextcloud servers, built on the Nextcloud Android client
 *
 * SPDX-FileCopyrightText: 2026 Ravitz Computers
 * SPDX-FileCopyrightText: 2026 aravitz90
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package com.nextcloud.client.tv

import android.annotation.SuppressLint
import android.content.Context
import android.net.Uri
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import com.owncloud.android.lib.common.utils.Log_OC
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * Signing in on the TV itself, with the remote, without showing a web page.
 *
 * It is Nextcloud's own sign-in all the same (Login Flow v2, the one the phone
 * app uses), run in a WebView nobody sees: the TV screen collects the username,
 * password and, when the account has one, the two-step code, and this sends
 * them to the same pages a browser would, on the server's own address. When
 * Nextcloud says yes, the TV gets its own app password from the flow.
 *
 * Every call runs on the main thread and suspends while the page works.
 */
@SuppressLint("SetJavaScriptEnabled")
class TvWebSignIn(private val context: Context, private val web: WebView, private val server: String) {

    /** A second step the account can use: a code from an app, an email, a backup code. */
    data class SecondStep(val name: String, val path: String)

    sealed interface Outcome {
        data object SignedIn : Outcome
        data class NeedsSecondStep(val steps: List<SecondStep>) : Outcome
        data object WrongDetails : Outcome
        data object Failed : Outcome
    }

    private val waiting = ConcurrentHashMap<Int, CompletableDeferred<String>>()
    private val ids = AtomicInteger()
    private var pageDone: CompletableDeferred<String>? = null
    private var flow: TvLoginFlow.Flow? = null
    // Where the server's pages live: "https://host", "https://host/nextcloud" or with "/index.php".
    private var base = ""
    private var grantPath = ""
    private var stateToken = ""

    init {
        web.settings.javaScriptEnabled = true
        web.settings.domStorageEnabled = true
        web.addJavascriptInterface(Bridge(), BRIDGE)
        web.webViewClient = object : WebViewClient() {
            // Only the server's own pages, never anywhere else.
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
                !TvLoginFlow.sameHost(server, request.url.toString())

            override fun onPageFinished(view: WebView, url: String) {
                pageDone?.complete(url)
            }
        }
    }

    private inner class Bridge {
        @JavascriptInterface
        fun done(id: Int, result: String) {
            waiting.remove(id)?.complete(result)
        }
    }

    /** Starts a sign-in and opens Nextcloud's page for it. False when the server can't be reached. */
    suspend fun begin(): Boolean {
        val name = TvLoginFlow.clientName(context)
        val started = withContext(Dispatchers.IO) { TvLoginFlow.start(server, name) } ?: return false
        flow = started
        val landed = CompletableDeferred<String>()
        pageDone = landed
        web.loadUrl(started.loginUrl)
        // The flow's address forwards to its picker page; wait for that one.
        val ok = withTimeoutOrNull(PAGE_MILLIS) {
            var url = landed.await()
            while (!url.contains(PICKER_PATH)) {
                val again = CompletableDeferred<String>()
                pageDone = again
                url = again.await()
            }
            true
        } ?: false
        pageDone = null
        if (!ok) return false
        base = web.url.orEmpty().substringBefore(PICKER_PATH)
        if (!TvLoginFlow.sameHost(server, base)) return false
        val auth = js(
            """
            const el = document.getElementById('initial-state-core-loginFlowAuth');
            return el ? atob(el.value) : '';
            """
        )
        val redirect = runCatching { JSONObject(auth).optString("loginRedirectUrl") }.getOrDefault("")
        if (redirect.isEmpty()) return false
        val uri = Uri.parse(redirect)
        grantPath = uri.encodedPath + (uri.encodedQuery?.let { "?$it" } ?: "")
        stateToken = uri.getQueryParameter("stateToken").orEmpty()
        return grantPath.isNotEmpty() && stateToken.isNotEmpty()
    }

    suspend fun signIn(user: String, password: String): Outcome {
        val answer = js(
            """
            const t = await token();
            const r = await fetch(${JSONObject.quote(base + LOGIN_PATH)}, { method: 'POST', credentials: 'same-origin', body: new URLSearchParams({
                user: ${JSONObject.quote(user)}, password: ${JSONObject.quote(password)}, rememberme: '0',
                redirect_url: ${JSONObject.quote(grantPath)},
                timezone: Intl.DateTimeFormat().resolvedOptions().timeZone,
                timezone_offset: String(-new Date().getTimezoneOffset() / 60),
                requesttoken: t }) });
            return await where(r);
            """
        )
        return outcome(answer, wrongWhenStill = LOGIN_PATH)
    }

    /** Opens a second step; for an email code this is what sends the email. */
    suspend fun open(step: SecondStep): Boolean =
        js("const r = await fetch(${JSONObject.quote(step.path)}, { credentials: 'same-origin' }); return String(r.ok);") == "true"

    suspend fun answer(step: SecondStep, code: String): Outcome {
        val answer = js(
            """
            const t = await token();
            const u = new URL(${JSONObject.quote(step.path)}, location.origin);
            const r = await fetch(u.pathname, { method: 'POST', credentials: 'same-origin', body: new URLSearchParams({
                challenge: ${JSONObject.quote(code)}, redirect_url: ${JSONObject.quote(grantPath)}, requesttoken: t }) });
            return await where(r);
            """
        )
        return outcome(answer, wrongWhenStill = CHALLENGE_PATH)
    }

    /** Signed in: grants the TV its app password and collects it. */
    suspend fun finish(): TvLoginFlow.SignIn? {
        val started = flow ?: return null
        val grantAt = grantPath.substringBefore('?')
        val granted = js(
            """
            const t = await token();
            const r = await fetch(${JSONObject.quote(grantAt)}, { method: 'POST', credentials: 'same-origin',
                body: new URLSearchParams({ stateToken: ${JSONObject.quote(stateToken)}, requesttoken: t }) });
            return String(r.ok);
            """
        )
        if (granted != "true") return null
        repeat(POLL_TRIES) {
            withContext(Dispatchers.IO) { TvLoginFlow.poll(started) }?.let { signIn ->
                forgetWebSession()
                return signIn
            }
            delay(POLL_MILLIS)
        }
        return null
    }

    /* The web session was only for this; the TV keeps its own app password. */
    private fun forgetWebSession() {
        CookieManager.getInstance().removeAllCookies(null)
        web.loadUrl("about:blank")
    }

    private fun outcome(answer: String, wrongWhenStill: String): Outcome {
        if (answer.startsWith(ERROR)) return Outcome.Failed
        val parsed = runCatching { JSONObject(answer) }.getOrNull() ?: return Outcome.Failed
        val url = parsed.optString("url")
        val steps = parsed.optJSONArray("steps") ?: JSONArray()
        return when {
            url.contains(GRANT_PATH) -> Outcome.SignedIn
            url.contains(SELECT_PATH) || (url.contains(CHALLENGE_PATH) && wrongWhenStill != CHALLENGE_PATH) -> {
                val list = (0 until steps.length()).mapNotNull { i ->
                    val s = steps.optJSONObject(i) ?: return@mapNotNull null
                    SecondStep(s.optString("name"), s.optString("path")).takeIf { it.path.contains(CHALLENGE_PATH) && it.id() in USABLE }
                }
                if (list.isEmpty()) Outcome.Failed else Outcome.NeedsSecondStep(list)
            }
            url.contains(wrongWhenStill) -> Outcome.WrongDetails
            else -> Outcome.Failed
        }
    }

    /* Runs [body] (an async function body) in the page and returns what it returns. */
    private suspend fun js(body: String): String {
        val id = ids.incrementAndGet()
        val result = CompletableDeferred<String>()
        waiting[id] = result
        val script = """
            (async () => {
              const token = async () => (await (await fetch(${JSONObject.quote(base + CSRF_PATH)}, { credentials: 'same-origin' })).json()).token;
              const where = async (r) => {
                const url = r.url;
                let steps = [];
                if (url.includes('$SELECT_PATH') || url.includes('$CHALLENGE_PATH')) {
                  if (url.includes('$SELECT_PATH')) {
                    const d = new DOMParser().parseFromString(await r.text(), 'text/html');
                    steps = [...d.querySelectorAll('a[href*="$CHALLENGE_PATH"]')].map(a => ({
                      path: a.getAttribute('href'), name: ((a.querySelector('h3') || a).textContent || '').trim() }));
                  } else {
                    const u = new URL(url);
                    steps = [{ path: u.pathname + u.search, name: '' }];
                  }
                }
                return JSON.stringify({ url, steps });
              };
              try {
                const out = await (async () => { $body })();
                $BRIDGE.done($id, String(out ?? ''));
              } catch (e) {
                $BRIDGE.done($id, '$ERROR' + e);
              }
            })();
        """.trimIndent()
        web.evaluateJavascript(script, null)
        val answer = withTimeoutOrNull(SCRIPT_MILLIS) { result.await() }
        waiting.remove(id)
        if (answer == null || answer.startsWith(ERROR)) Log_OC.w(TAG, "sign-in step did not finish: ${answer?.take(LOG_CHARS)}")
        return answer ?: ERROR
    }

    companion object {
        private const val TAG = "TvWebSignIn"
        private const val BRIDGE = "TvSignInBridge"
        private const val ERROR = "ERR:"
        private const val PICKER_PATH = "/login/v2/flow"
        private const val GRANT_PATH = "/login/v2/grant"
        private const val LOGIN_PATH = "/login"
        private const val CSRF_PATH = "/csrftoken"
        private const val SELECT_PATH = "/login/selectchallenge"
        private const val CHALLENGE_PATH = "/login/challenge/"
        private const val PAGE_MILLIS = 30_000L
        private const val SCRIPT_MILLIS = 45_000L
        private const val POLL_TRIES = 10
        private const val POLL_MILLIS = 1000L
        private const val LOG_CHARS = 120

        /* Second steps that take a typed code. "Approve on another device" can't be done from a TV screen. */
        private val USABLE = setOf("totp", "email", "backup_codes")

        fun SecondStep.id(): String = path.substringAfter(CHALLENGE_PATH).substringBefore('?').substringBefore('/')
    }
}
