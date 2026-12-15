/*
 * Latter Cumulus - Android TV app for Nextcloud servers, built on the Nextcloud Android client
 *
 * SPDX-FileCopyrightText: 2026 Ravitz Computers
 * SPDX-FileCopyrightText: 2026 aravitz90
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package com.nextcloud.client.tv

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.WriterException
import com.google.zxing.qrcode.QRCodeWriter
import com.owncloud.android.BuildConfig
import com.owncloud.android.R
import com.owncloud.android.lib.common.utils.Log_OC
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Setting the app up on a TV, for any Nextcloud server. First the server's
 * address, typed once with the remote (the last one is remembered). Then the
 * easy way: the TV shows a QR code of Nextcloud's own sign-in link; the person
 * scans it with a phone, signs in there (passwords, two-step codes and single
 * sign-on all happen on the phone) and grants access, and the TV is signed in.
 * "Sign in with the remote" is the other way, for people without a phone at hand.
 *
 * Opened with [EXTRA_ADD_ACCOUNT] from Settings on a TV that is already signed
 * in, the same steps add another account.
 */
/* A plain AppCompatActivity: the app's base screen opens the sign-in by
   itself when there is no account, and this screen runs before there is one. */
class TvSetupActivity : AppCompatActivity() {

    private sealed interface Step {
        data object Server : Step
        data object Checking : Step
        data class Showing(val link: String, val qr: Bitmap?) : Step
        data object Done : Step
        data class Stopped(val message: Int) : Step
    }

    private var step by mutableStateOf<Step>(Step.Server)
    private var typed by mutableStateOf("")
    private var problem by mutableStateOf<Int?>(null)
    private var server = ""
    private var work: Job? = null
    private val adding by lazy { intent.getBooleanExtra(EXTRA_ADD_ACCOUNT, false) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val given = intent.getStringExtra(EXTRA_SERVER)
        val preset = BuildConfig.NCTV_SERVER.takeIf { given == null && !adding && lastServer(this).isEmpty() }
        typed = given ?: lastServer(this).ifEmpty { BuildConfig.NCTV_SERVER }
        setContent { TvTheme { SetupScreen() } }
        // Back from "Sign in with the remote", or an address built into this APK: straight to the code.
        if (given != null || !preset.isNullOrEmpty()) checkServer()
    }

    override fun onDestroy() {
        work?.cancel()
        super.onDestroy()
    }

    private fun checkServer() {
        val address = TvLoginFlow.normalize(typed)
        if (address.isEmpty()) return
        work?.cancel()
        problem = null
        step = Step.Checking
        work = lifecycleScope.launch {
            when (val found = withContext(Dispatchers.IO) { TvLoginFlow.check(address) }) {
                is TvLoginFlow.Check.Found -> {
                    server = found.server
                    typed = found.server
                    rememberServer(this@TvSetupActivity, found.server)
                    showCode()
                }
                TvLoginFlow.Check.NotNextcloud -> {
                    problem = R.string.tv_setup_not_nextcloud
                    step = Step.Server
                }
                TvLoginFlow.Check.Unreachable -> {
                    problem = R.string.tv_setup_unreachable
                    step = Step.Server
                }
            }
        }
    }

    private fun showCode() {
        work?.cancel()
        step = Step.Checking
        work = lifecycleScope.launch {
            val flow = withContext(Dispatchers.IO) { TvLoginFlow.start(server, TvLoginFlow.clientName(applicationContext)) }
            if (flow == null) {
                step = Step.Stopped(R.string.tv_setup_failed)
                return@launch
            }
            step = Step.Showing(flow.loginUrl, withContext(Dispatchers.Default) { qr(flow.loginUrl) })
            waitForGrant(flow)
        }
    }

    private suspend fun waitForGrant(flow: TvLoginFlow.Flow) {
        // Nextcloud keeps a sign-in link for 20 minutes.
        val deadline = System.currentTimeMillis() + LOGIN_WAIT_MILLIS
        while (lifecycleScope.isActive) {
            delay(POLL_MILLIS)
            if (System.currentTimeMillis() > deadline) {
                step = Step.Stopped(R.string.tv_setup_expired)
                return
            }
            val signIn = withContext(Dispatchers.IO) { TvLoginFlow.poll(flow) } ?: continue
            Log_OC.d(TAG, "TV signed in through a phone")
            step = Step.Done
            TvSignIn.open(this, signIn)
            finish()
            return
        }
    }

    private fun useRemote() {
        work?.cancel()
        startActivity(TvSignInActivity.intent(this, server).putExtra(EXTRA_ADD_ACCOUNT, adding))
        finish()
    }

    private fun changeServer() {
        work?.cancel()
        problem = null
        step = Step.Server
    }

    @Composable
    private fun SetupScreen() {
        val primary = remember { FocusRequester() }
        Row(
            Modifier.fillMaxSize().tvBackdrop().padding(TvSpacing.screen),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(64.dp)
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(20.dp)) {
                Image(painterResource(R.drawable.tv_banner), contentDescription = null, modifier = Modifier.width(240.dp))
                Text(
                    stringResource(if (adding) R.string.tv_add_account_title else R.string.tv_setup_title),
                    style = MaterialTheme.typography.displaySmall
                )
                when (val now = step) {
                    Step.Server -> {
                        Text(stringResource(R.string.tv_setup_server_hint), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        TvTextField(
                            value = typed,
                            onValueChange = { typed = it.trim() },
                            label = stringResource(R.string.tv_setup_server_label),
                            placeholder = "cloud.example.com",
                            modifier = Modifier.fillMaxWidth().focusRequester(primary),
                            keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
                            keyboardActions = KeyboardActions(onGo = { checkServer() })
                        )
                        problem?.let { Text(stringResource(it), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.error) }
                        TvButton(onClick = ::checkServer, enabled = typed.isNotBlank()) { Text(stringResource(R.string.tv_signin_continue)) }
                    }
                    is Step.Showing -> {
                        Text(stringResource(R.string.tv_setup_phone), style = MaterialTheme.typography.titleLarge)
                        Text(stringResource(R.string.tv_setup_or_link), style = MaterialTheme.typography.bodyLarge)
                        Text(now.link, style = MaterialTheme.typography.titleMedium.copy(fontFamily = FontFamily.Monospace))
                        Text(stringResource(R.string.tv_setup_waiting), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            TvButton(onClick = ::useRemote, modifier = Modifier.focusRequester(primary)) { Text(stringResource(R.string.tv_setup_use_remote)) }
                            TvOutlinedButton(onClick = ::changeServer) { Text(stringResource(R.string.tv_setup_change_server)) }
                        }
                    }
                    Step.Checking -> Text(stringResource(R.string.tv_loading), style = MaterialTheme.typography.titleLarge)
                    Step.Done -> Text(stringResource(R.string.tv_setup_done), style = MaterialTheme.typography.titleLarge)
                    is Step.Stopped -> {
                        Text(stringResource(now.message), style = MaterialTheme.typography.titleLarge)
                        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            TvButton(onClick = ::showCode, modifier = Modifier.focusRequester(primary)) { Text(stringResource(R.string.tv_setup_new_code)) }
                            TvOutlinedButton(onClick = ::changeServer) { Text(stringResource(R.string.tv_setup_change_server)) }
                        }
                    }
                }
            }
            val qr = (step as? Step.Showing)?.qr
            if (qr != null) {
                Box(Modifier.size(360.dp).background(Color.White, RoundedCornerShape(16.dp)).padding(20.dp)) {
                    Image(BitmapPainter(qr.asImageBitmap()), contentDescription = null, modifier = Modifier.fillMaxSize())
                }
            }
        }
        LaunchedEffect(step) { runCatching { primary.requestFocus() } }
    }

    private fun qr(text: String): Bitmap? = try {
        val matrix = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, QR_PIXELS, QR_PIXELS, mapOf(EncodeHintType.MARGIN to 0))
        Bitmap.createBitmap(matrix.width, matrix.height, Bitmap.Config.RGB_565).apply {
            for (x in 0 until matrix.width) {
                for (y in 0 until matrix.height) setPixel(x, y, if (matrix[x, y]) android.graphics.Color.BLACK else android.graphics.Color.WHITE)
            }
        }
    } catch (e: WriterException) {
        null
    }

    companion object {
        private const val TAG = "TvSetupActivity"
        private const val PREFS = "tv_setup"
        private const val PREF_SERVER = "last_server"

        /** Boolean: the TV is already signed in and is adding another account. */
        const val EXTRA_ADD_ACCOUNT = "com.nextcloud.client.tv.ADD_ACCOUNT"

        /** String: a server already checked; go straight to its code. */
        const val EXTRA_SERVER = "com.nextcloud.client.tv.SERVER"
        private const val POLL_MILLIS = 3000L
        private const val LOGIN_WAIT_MILLIS = 20 * 60_000L
        private const val QR_PIXELS = 480

        fun lastServer(context: Context): String =
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(PREF_SERVER, "").orEmpty()

        private fun rememberServer(context: Context, server: String) {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(PREF_SERVER, server).apply()
        }
    }
}
