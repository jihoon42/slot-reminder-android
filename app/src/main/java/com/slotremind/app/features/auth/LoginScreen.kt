package com.slotremind.app.features.auth

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.slotremind.app.R
import com.slotremind.app.model.LoginError
import com.slotremind.app.model.SessionState
import com.slotremind.app.model.SignedOutReason
import com.slotremind.app.services.CustomTabsBrowser
import com.slotremind.app.ui.LocalDependencies
import com.slotremind.app.ui.LocalStrings
import com.slotremind.app.ui.theme.SlotRemindTheme
import kotlinx.coroutines.launch

/**
 * docs/app-ios.md §4, app-android.md §4: the app name, one line about the app, "Log in with 42" (a Custom Tab) and
 * a small reviewer login (a dialog with the access code). The extra footnote explains the 42 consent page, as the
 * server design (§5.1) asks for. The state is the session store's; this only draws it.
 */
@Composable
fun LoginScreen() {
    val dependencies = LocalDependencies.current
    val strings = LocalStrings.current
    val context = LocalContext.current
    val state by dependencies.session.state.collectAsStateWithLifecycle()
    var isAskingReviewerCode by rememberSaveable { mutableStateOf(false) }

    val reason = (state as? SessionState.SignedOut)?.reason
    LoginContent(
        isBusy = state is SessionState.Authenticating,
        // While the reviewer dialog is up it shows the reason itself.
        message = if (isAskingReviewerCode) null else reason?.message(strings),
        onLogInWith42 = { dependencies.session.logInWith42(CustomTabsBrowser(context)) },
        onReviewerLogin = { isAskingReviewerCode = true },
    )
    if (isAskingReviewerCode) {
        ReviewerLoginDialog(
            isBusy = state is SessionState.Authenticating,
            message = reason?.message(strings),
            onLogIn = { code -> dependencies.scope.launch { dependencies.session.logInDemo(code) } },
            onDismiss = { isAskingReviewerCode = false },
        )
    }
}

/** The login screen as values (design.md §6): `LoginScreen` fills it from the store, previews pass each state. */
@Composable
fun LoginContent(
    isBusy: Boolean,
    message: String?,
    onLogInWith42: () -> Unit,
    onReviewerLogin: () -> Unit,
) {
    Scaffold { padding ->
        Box(modifier = Modifier.fillMaxSize().padding(padding)) {
            Column(
                modifier = Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Spacer(modifier = Modifier.weight(1f))
                Text(
                    text = stringResource(R.string.app_name),
                    style = MaterialTheme.typography.displaySmall,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = stringResource(R.string.your_42_evaluations_and_slots_next_to_yo),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                Spacer(modifier = Modifier.weight(1f))
                if (message != null) {
                    Text(
                        text = message,
                        style = MaterialTheme.typography.bodyMedium,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.testTag("login.message"),
                    )
                }
                Button(
                    onClick = onLogInWith42,
                    enabled = !isBusy,
                    modifier = Modifier.fillMaxWidth().testTag("login.with42"),
                ) {
                    Text(stringResource(R.string.log_in_with_42))
                }
                Text(
                    text = stringResource(R.string._42_asks_for_permission_to_read_your_slot),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                TextButton(onClick = onReviewerLogin, enabled = !isBusy, modifier = Modifier.testTag("login.reviewer")) {
                    Text(stringResource(R.string.reviewer_login))
                }
            }
            if (isBusy) {
                CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
            }
        }
    }
}

/** The reviewer (demo) login: one access code from the review notes (docs/app-ios.md §4). */
@Composable
fun ReviewerLoginDialog(
    isBusy: Boolean,
    message: String?,
    onLogIn: (code: String) -> Unit,
    onDismiss: () -> Unit,
) {
    var code by rememberSaveable { mutableStateOf("") }
    val trimmed = code.trim()
    AlertDialog(
        onDismissRequest = { if (!isBusy) onDismiss() },
        title = { Text(stringResource(R.string.reviewer_login)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = code,
                    onValueChange = { code = it },
                    label = { Text(stringResource(R.string.access_code)) },
                    singleLine = true,
                    enabled = !isBusy,
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                        capitalization = KeyboardCapitalization.None,
                        autoCorrectEnabled = false,
                        imeAction = ImeAction.Go,
                    ),
                    keyboardActions = androidx.compose.foundation.text.KeyboardActions(onGo = { if (trimmed.isNotEmpty() && !isBusy) onLogIn(trimmed) }),
                    modifier = Modifier.fillMaxWidth().testTag("reviewerAccessCode"),
                )
                Text(
                    text = stringResource(R.string.for_app_store_review_only_the_access_cod),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (message != null) {
                    Text(text = message, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.testTag("reviewer.message"))
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onLogIn(trimmed) },
                enabled = trimmed.isNotEmpty() && !isBusy,
                modifier = Modifier.testTag("reviewer.logIn"),
            ) {
                Text(stringResource(R.string.log_in))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isBusy) {
                Text(stringResource(R.string.cancel))
            }
        },
    )
}

@Preview(name = "Light")
@Preview(name = "Dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun LoginContentPreview() {
    SlotRemindTheme {
        LoginContent(isBusy = false, message = null, onLogInWith42 = {}, onReviewerLogin = {})
    }
}

@Preview(name = "Failed")
@Composable
private fun LoginContentFailedPreview() {
    SlotRemindTheme {
        LoginContent(
            isBusy = false,
            message = SignedOutReason.LoginFailed(LoginError.AccessDenied).let { "Login was cancelled on the 42 consent page." },
            onLogInWith42 = {},
            onReviewerLogin = {},
        )
    }
}

@Preview(name = "Busy")
@Composable
private fun LoginContentBusyPreview() {
    SlotRemindTheme {
        LoginContent(isBusy = true, message = null, onLogInWith42 = {}, onReviewerLogin = {})
    }
}
