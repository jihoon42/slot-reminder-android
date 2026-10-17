package com.slotremind.app.features.settings

import android.content.res.Configuration
import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.slotremind.app.model.ApiFailure
import com.slotremind.app.model.NotificationSettings
import com.slotremind.app.model.QuietHours
import com.slotremind.app.model.User
import com.slotremind.app.services.LoadState
import com.slotremind.app.services.SampleAgenda
import com.slotremind.app.services.SettingsStore
import com.slotremind.app.ui.ProvideText
import com.slotremind.app.ui.theme.SlotRemindTheme
import java.time.ZoneId

/**
 * The Settings tab in the states of docs/design.md §6, each light and dark where more than the words differ:
 * loaded, loading, failed to load, a save refused, a save lost offline, another time zone on the server, that switch
 * failed, the deletion failed, the demo account, and the reminder picker. The user is the sample student. The
 * device's permission rows come with the push step. Debug only, like `SampleAgenda`.
 */
private object SettingsSample {
    val deviceZoneId: String get() = ZoneId.systemDefault().id
    val user: User get() = SampleAgenda.student(deviceZoneId)

    /** The server schedules in Paris (or Seoul, for a device in Paris): the time zone section offers the switch, the digest and quiet hours carry the note. */
    val awayUser: User get() = SampleAgenda.student(if (deviceZoneId == "Europe/Paris") "Asia/Seoul" else "Europe/Paris")

    /** The reviewer's account: the footer says what a deletion does, and the button is there (§12-10). */
    val demoUser: User get() = SampleAgenda.user(ZoneId.systemDefault())

    val settings: NotificationSettings = NotificationSettings.defaults.copy(
        evaluationLeads = listOf(1440, 90, 60, 15),
        dailyDigestMinute = STANDARD_DIGEST_MINUTE,
        quietHours = QuietHours.STANDARD,
    )
}

@Composable
private fun SettingsPreview(
    settings: NotificationSettings? = SettingsSample.settings,
    loadState: LoadState = LoadState.Loaded,
    saveFailure: SettingsStore.SaveFailure? = null,
    user: User = SettingsSample.user,
    zoneSwitch: SettingsProgress = SettingsProgress(),
    deletion: SettingsProgress = SettingsProgress(),
) {
    SlotRemindTheme {
        ProvideText {
            SettingsContent(
                user = user,
                settings = settings,
                loadState = loadState,
                saveFailure = saveFailure,
                deviceZoneId = SettingsSample.deviceZoneId,
                version = "1.1 (2)",
                server = "https://api.slotremind.com/v1",
                zoneSwitch = zoneSwitch,
                deletion = deletion,
            )
        }
    }
}

@Preview(name = "Settings · loaded", heightDp = 1400)
@Preview(name = "Settings · loaded · dark", heightDp = 1400, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun SettingsLoadedPreview() = SettingsPreview()

@Preview(name = "Settings · loading")
@Preview(name = "Settings · loading · dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun SettingsLoadingPreview() = SettingsPreview(settings = null, loadState = LoadState.Loading)

@Preview(name = "Settings · could not load")
@Composable
private fun SettingsCouldNotLoadPreview() = SettingsPreview(settings = null, loadState = LoadState.Failed(ApiFailure.Network))

@Preview(name = "Settings · save refused", heightDp = 1400)
@Preview(name = "Settings · save refused · dark", heightDp = 1400, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun SettingsSaveRefusedPreview() = SettingsPreview(
    saveFailure = SettingsStore.SaveFailure(ApiFailure.Validation(mapOf("quiet_hours" to "x")), setOf(SettingsStore.Section.QUIET_HOURS)),
)

@Preview(name = "Settings · offline", heightDp = 1400)
@Preview(name = "Settings · offline · dark", heightDp = 1400, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun SettingsOfflinePreview() = SettingsPreview(
    saveFailure = SettingsStore.SaveFailure(ApiFailure.Network, setOf(SettingsStore.Section.KINDS)),
)

@Preview(name = "Settings · server in another zone", heightDp = 1500)
@Composable
private fun SettingsOtherZonePreview() = SettingsPreview(user = SettingsSample.awayUser)

@Preview(name = "Settings · zone switch failed", heightDp = 1500)
@Composable
private fun SettingsZoneSwitchFailedPreview() = SettingsPreview(
    user = SettingsSample.awayUser,
    zoneSwitch = SettingsProgress(message = "Could not reach the server. Check your connection and try again."),
)

@Preview(name = "Settings · deletion failed", heightDp = 1400)
@Composable
private fun SettingsDeletionFailedPreview() = SettingsPreview(
    deletion = SettingsProgress(message = "Could not reach the server. Check your connection and try again."),
)

@Preview(name = "Settings · demo account", heightDp = 1400)
@Preview(name = "Settings · demo account · dark", heightDp = 1400, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun SettingsDemoPreview() = SettingsPreview(user = SettingsSample.demoUser)

@Preview(name = "Reminders · picker")
@Preview(name = "Reminders · picker · dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun LeadsPickerPreview() {
    SlotRemindTheme {
        ProvideText {
            LeadsPickerContent(kind = LeadsKind.EVALUATION, leads = SettingsSample.settings.evaluationLeads, loadState = LoadState.Loaded)
        }
    }
}

@Preview(name = "Reminders · picker · nothing chosen")
@Composable
private fun LeadsPickerEmptyPreview() {
    SlotRemindTheme {
        ProvideText {
            LeadsPickerContent(kind = LeadsKind.SLOT, leads = emptyList(), loadState = LoadState.Loaded)
        }
    }
}
