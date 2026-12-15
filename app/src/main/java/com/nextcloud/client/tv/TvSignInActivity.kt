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
import android.os.Bundle
import android.view.View
import android.webkit.WebView
import androidx.activity.compose.setContent
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.owncloud.android.R
import com.owncloud.android.lib.common.utils.Log_OC
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Signing in on the TV with the remote: big boxes, one thing per screen,
 * the on-screen keyboard's Next and Done move along. Like a streaming app's
 * TV sign-in, but it is the ordinary Nextcloud account and its own two-step code.
 * Servers that sign in only through another site (single sign-on) need the
 * QR code on the setup screen instead.
 */
class TvSignInActivity : AppCompatActivity() {

    private sealed interface Phase {
        data object Preparing : Phase
        data object Details : Phase
        data class PickStep(val steps: List<TvWebSignIn.SecondStep>) : Phase
        data class Code(val step: TvWebSignIn.SecondStep) : Phase
        data object Working : Phase
        data class Stopped(val message: Int) : Phase
    }

    private var phase by mutableStateOf<Phase>(Phase.Preparing)
    private var problem by mutableStateOf<String?>(null)
    private var user by mutableStateOf("")
    private var password by mutableStateOf("")
    private var code by mutableStateOf("")
    private var typePassword by mutableIntStateOf(0)
    private lateinit var web: WebView
    private lateinit var driver: TvWebSignIn
    private val server by lazy { intent.getStringExtra(TvSetupActivity.EXTRA_SERVER).orEmpty() }
    private val adding by lazy { intent.getBooleanExtra(TvSetupActivity.EXTRA_ADD_ACCOUNT, false) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // The sign-in pages run here, out of sight; the screen is all Compose.
        web = WebView(this).apply { visibility = View.GONE }
        if (server.isEmpty()) {
            usePhone()
            return
        }
        driver = TvWebSignIn(this, web, server)
        setContent { TvTheme { SignInScreen() } }
        addContentView(web, android.view.ViewGroup.LayoutParams(1, 1))
        prepare()
    }

    override fun onDestroy() {
        if (::web.isInitialized) web.destroy()
        super.onDestroy()
    }

    private fun prepare() {
        phase = Phase.Preparing
        problem = null
        lifecycleScope.launch {
            phase = if (driver.begin()) Phase.Details else Phase.Stopped(R.string.tv_setup_failed)
        }
    }

    private fun submitDetails() {
        if (user.isBlank() || password.isEmpty()) return
        phase = Phase.Working
        problem = null
        lifecycleScope.launch { settle(driver.signIn(user.trim(), password), back = Phase.Details) }
    }

    private fun choose(step: TvWebSignIn.SecondStep) {
        phase = Phase.Working
        problem = null
        code = ""
        lifecycleScope.launch {
            phase = if (driver.open(step)) Phase.Code(step) else Phase.Stopped(R.string.tv_signin_failed)
        }
    }

    private fun submitCode(step: TvWebSignIn.SecondStep) {
        if (code.isBlank()) return
        phase = Phase.Working
        problem = null
        lifecycleScope.launch { settle(driver.answer(step, code.trim()), back = Phase.Code(step)) }
    }

    private suspend fun settle(outcome: TvWebSignIn.Outcome, back: Phase) {
        when (outcome) {
            TvWebSignIn.Outcome.SignedIn -> {
                password = ""
                val signIn = driver.finish()
                if (signIn == null) {
                    phase = Phase.Stopped(R.string.tv_signin_failed)
                } else {
                    TvSignIn.open(this, signIn)
                    finish()
                }
            }
            is TvWebSignIn.Outcome.NeedsSecondStep -> {
                password = ""
                if (outcome.steps.size == 1) choose(outcome.steps.first()) else phase = Phase.PickStep(outcome.steps)
            }
            TvWebSignIn.Outcome.WrongDetails -> {
                problem = getString(if (back is Phase.Code) R.string.tv_signin_wrong_code else R.string.tv_signin_wrong)
                if (back is Phase.Code) code = "" else password = ""
                phase = back
            }
            TvWebSignIn.Outcome.Failed -> phase = Phase.Stopped(R.string.tv_signin_failed)
        }
    }

    @Composable
    private fun SignInScreen() {
        val first = remember { FocusRequester() }
        val second = remember { FocusRequester() }
        Row(
            Modifier.fillMaxSize().tvBackdrop().padding(TvSpacing.screen),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(64.dp)
        ) {
            Column(Modifier.weight(0.8f), verticalArrangement = Arrangement.spacedBy(20.dp)) {
                Image(painterResource(R.drawable.tv_banner), contentDescription = null, modifier = Modifier.width(240.dp))
                Text(stringResource(titleFor(phase)), style = MaterialTheme.typography.displaySmall)
                Text(stringResource(hintFor(phase)), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(24.dp)) {
                when (val now = phase) {
                    Phase.Details -> {
                        TvTextField(
                            value = user,
                            onValueChange = { user = it },
                            label = stringResource(R.string.tv_signin_user),
                            modifier = Modifier.focusRequester(first),
                            keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Email, imeAction = ImeAction.Next),
                            keyboardActions = KeyboardActions(onNext = { typePassword++ })
                        )
                        TvTextField(
                            value = password,
                            onValueChange = { password = it },
                            label = stringResource(R.string.tv_signin_password),
                            modifier = Modifier.focusRequester(second),
                            keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(onDone = { submitDetails() }),
                            visualTransformation = PasswordVisualTransformation(),
                            editRequest = typePassword
                        )
                        TvButton(onClick = ::submitDetails, enabled = user.isNotBlank() && password.isNotEmpty()) { Text(stringResource(R.string.tv_signin_button)) }
                    }
                    is Phase.PickStep -> now.steps.forEachIndexed { i, step ->
                        TvButton(onClick = { choose(step) }, modifier = if (i == 0) Modifier.focusRequester(first) else Modifier) {
                            Text(step.name.ifBlank { stringResource(R.string.tv_signin_code_label) })
                        }
                    }
                    is Phase.Code -> {
                        TvTextField(
                            value = code,
                            onValueChange = { typed -> code = typed.filter { !it.isWhitespace() }.take(CODE_MAX) },
                            label = stringResource(R.string.tv_signin_code_label),
                            modifier = Modifier.focusRequester(first),
                            keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = if (now.step.isBackupCode()) KeyboardType.Ascii else KeyboardType.Number, imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(onDone = { submitCode(now.step) }),
                            textStyle = MaterialTheme.typography.headlineMedium.copy(fontFamily = FontFamily.Monospace)
                        )
                        TvButton(onClick = { submitCode(now.step) }, enabled = code.isNotBlank()) { Text(stringResource(R.string.tv_signin_continue)) }
                    }
                    Phase.Preparing, Phase.Working -> Text(stringResource(R.string.tv_loading), style = MaterialTheme.typography.titleLarge)
                    is Phase.Stopped -> {
                        Text(stringResource(now.message), style = MaterialTheme.typography.titleLarge)
                        TvButton(onClick = ::prepare, modifier = Modifier.focusRequester(first)) {
                            Text(stringResource(R.string.tv_signin_again))
                        }
                    }
                }
                problem?.let { Text(it, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.error) }
                if (phase is Phase.Details || phase is Phase.Stopped) {
                    TvOutlinedButton(onClick = ::usePhone) { Text(stringResource(R.string.tv_signin_use_phone)) }
                }
            }
        }
        LaunchedEffect(phase) { runCatching { first.requestFocus() } }
    }

    private fun usePhone() {
        val back = Intent(this, TvSetupActivity::class.java).putExtra(TvSetupActivity.EXTRA_ADD_ACCOUNT, adding)
        if (server.isNotEmpty()) back.putExtra(TvSetupActivity.EXTRA_SERVER, server)
        startActivity(back)
        finish()
    }

    private fun titleFor(phase: Phase): Int = when (phase) {
        is Phase.PickStep, is Phase.Code -> R.string.tv_signin_two_step_title
        else -> R.string.tv_signin_title
    }

    private fun hintFor(phase: Phase): Int = when (phase) {
        is Phase.PickStep -> R.string.tv_signin_pick_hint
        is Phase.Code -> if (phase.step.isEmailCode()) R.string.tv_signin_email_hint else R.string.tv_signin_code_hint
        else -> R.string.tv_signin_hint
    }

    private fun TvWebSignIn.SecondStep.isBackupCode() = path.contains("backup_codes")
    private fun TvWebSignIn.SecondStep.isEmailCode() = path.contains("/email")

    companion object {
        private const val TAG = "TvSignInActivity"
        private const val CODE_MAX = 20

        fun intent(context: Context, server: String): Intent =
            Intent(context, TvSignInActivity::class.java).putExtra(TvSetupActivity.EXTRA_SERVER, server)
    }
}
