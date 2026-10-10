package com.slotremind.app.features.settings

import android.content.res.Configuration
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.slotremind.app.R
import com.slotremind.app.model.ServerLocale
import com.slotremind.app.model.User
import com.slotremind.app.model.signedInUser
import com.slotremind.app.services.AppConfiguration
import com.slotremind.app.ui.LocalDependencies
import com.slotremind.app.ui.theme.SlotRemindTheme
import java.time.Instant
import kotlinx.coroutines.launch

/**
 * The Settings tab (docs/app-ios.md §4, app-android.md §4). Step 3 has its account section — who is logged in,
 * log out — and the About section; the notification settings, the language, the time zone, the feeds and the
 * account's deletion come with step 4d.
 */
@Composable
fun SettingsScreen() {
    val dependencies = LocalDependencies.current
    val state by dependencies.session.state.collectAsStateWithLifecycle()
    val user = state.signedInUser ?: return
    SettingsContent(
        user = user,
        version = stringResource(R.string.version_and_build, AppConfiguration.version, AppConfiguration.build),
        server = dependencies.apiBaseUrl,
        onLogOut = { dependencies.scope.launch { dependencies.session.logOut() } },
    )
}

/** The Settings tab as values (design.md §6): `SettingsScreen` fills it from the stores, previews pass each state. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsContent(
    user: User,
    version: String,
    server: String,
    onLogOut: () -> Unit,
) {
    Scaffold(
        topBar = { TopAppBar(title = { Text(stringResource(R.string.settings)) }) },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(bottom = 16.dp),
        ) {
            item { SectionHeader(stringResource(R.string.account)) }
            item {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.login)) },
                    trailingContent = { Text(user.login, style = MaterialTheme.typography.bodyLarge) },
                    modifier = Modifier.testTag("settings.login"),
                )
            }
            user.displayName?.let { name ->
                item {
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.name)) },
                        trailingContent = { Text(name, style = MaterialTheme.typography.bodyLarge) },
                    )
                }
            }
            user.campusId?.let { campus ->
                item {
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.campus)) },
                        trailingContent = { Text(campus.toString(), style = MaterialTheme.typography.bodyLarge) },
                    )
                }
            }
            item {
                TextButton(onClick = onLogOut, modifier = Modifier.padding(horizontal = 8.dp).testTag("settings.logOut")) {
                    Text(stringResource(R.string.log_out))
                }
            }
            if (user.isDemo) {
                item { SectionFootnote(stringResource(R.string.demo_account_for_app_store_review_nothin)) }
            }
            item { SectionHeader(stringResource(R.string.about)) }
            item {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.version)) },
                    trailingContent = { Text(version, style = MaterialTheme.typography.bodyLarge) },
                )
            }
            item {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.server)) },
                    supportingContent = { Text(server) },
                )
            }
        }
    }
}

/** A section's title, as the inset-grouped list of iOS has it (app-android.md §3.2). */
@Composable
fun SectionHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 24.dp, bottom = 8.dp),
    )
}

/** One line under a section. */
@Composable
fun SectionFootnote(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
    )
}

@Preview(name = "Light")
@Preview(name = "Dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun SettingsContentPreview() {
    SlotRemindTheme {
        SettingsContent(
            user = User(
                id = 4242, login = "student1", displayName = "Sample Student", imageUrl = null, campusId = 78,
                timeZoneId = "Asia/Seoul", locale = ServerLocale.EN, isDemo = false, createdAt = Instant.EPOCH,
            ),
            version = "1.0 (1)",
            server = "https://api.slotremind.com/v1",
            onLogOut = {},
        )
    }
}

@Preview(name = "Demo")
@Composable
private fun SettingsContentDemoPreview() {
    SlotRemindTheme {
        SettingsContent(
            user = User(
                id = -1, login = "demo", displayName = "Demo Student", imageUrl = null, campusId = null,
                timeZoneId = "Asia/Seoul", locale = ServerLocale.EN, isDemo = true, createdAt = Instant.EPOCH,
            ),
            version = "1.0 (1)",
            server = "https://api.slotremind.com/v1",
            onLogOut = {},
        )
    }
}
