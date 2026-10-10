package com.slotremind.app.features.week

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.slotremind.app.R
import com.slotremind.app.model.TimeZoneMismatch
import com.slotremind.app.ui.LocalFormatters
import com.slotremind.app.ui.LocalStrings
import com.slotremind.app.ui.theme.AppIcons
import com.slotremind.app.ui.theme.SlotRemindTheme
import java.time.Instant

/** What the banner's button is doing, and how the last try ended. */
data class WeekBannerProgress(
    /** Signing in or changing the zone is under way: the buttons wait. */
    val isBusy: Boolean = false,
    /** One line in the banner: why signing in or changing the zone did not work. */
    val message: String? = null,
)

/**
 * The Week tab between its toolbar and the grid (docs/app-ios.md §4, app-android.md §4), drawn from a
 * [WeekStatus]: the status line, which keeps its height whatever it says, and under it at most one banner. Material
 * pieces only (design.md §1, §2). Unlike the grid, these follow the font scale.
 *
 * @param now the current minute, for "2 minutes ago"; a `State` so that only the line is redrawn when it turns.
 */
@Composable
fun WeekStatusBar(
    status: WeekStatus,
    now: State<Instant>,
    progress: WeekBannerProgress = WeekBannerProgress(),
    onSignIn: () -> Unit = {},
    /** Called once the user has confirmed the change in the dialog. */
    onSwitchTimeZone: (TimeZoneMismatch) -> Unit = {},
    onKeepTimeZone: (TimeZoneMismatch) -> Unit = {},
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        StatusLine(status.line, now)
        when (val banner = status.banner) {
            WeekStatus.Banner.Paused -> PausedBanner(progress, onSignIn)
            is WeekStatus.Banner.TimeZone -> TimeZoneBanner(
                mismatch = banner.mismatch,
                progress = progress,
                onSwitch = { onSwitchTimeZone(banner.mismatch) },
                onKeep = { onKeepTimeZone(banner.mismatch) },
            )
            null -> Unit
        }
    }
}

@Composable
private fun StatusLine(line: WeekStatus.Line, now: State<Instant>) {
    val strings = LocalStrings.current
    val formatters = LocalFormatters.current
    val text = WeekStatusText.text(line, now.value, strings, formatters)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, bottom = 4.dp)
            .testTag("week.status")
            // One element for TalkBack; a blank line says nothing.
            .semantics { contentDescription = text ?: "" },
        horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (line is WeekStatus.Line.Offline) {
            Icon(
                AppIcons.offline,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp),
            )
        }
        // A blank line still holds a space: the line is as tall as its text at any text size.
        Text(
            text = text ?: " ",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** "Your 42 login expired": the server paused the sync until the user signs in to 42 again. */
@Composable
private fun PausedBanner(progress: WeekBannerProgress, onSignIn: () -> Unit) {
    WeekBannerLayout(
        icon = AppIcons.paused,
        message = stringResource(R.string.your_42_login_expired_sign_in_again_to_k),
        failure = progress.message,
        modifier = Modifier.testTag("week.banner.paused"),
    ) {
        TextButton(onClick = onSignIn, enabled = !progress.isBusy, modifier = Modifier.testTag("week.banner.signIn")) {
            Text(stringResource(R.string.sign_in))
        }
        if (progress.isBusy) BannerProgress()
    }
}

/**
 * "This device is in …, but your timetable and notifications use …": switch the server's zone, after a
 * confirmation, or keep both as they are.
 */
@Composable
private fun TimeZoneBanner(
    mismatch: TimeZoneMismatch,
    progress: WeekBannerProgress,
    onSwitch: () -> Unit,
    onKeep: () -> Unit,
) {
    var isConfirming by rememberSaveable { mutableStateOf(false) }
    val device = mismatch.device.id
    WeekBannerLayout(
        icon = AppIcons.timeZone,
        message = stringResource(R.string.this_device_is_in_but_your_timetable_and, device, mismatch.server.id),
        failure = progress.message,
        modifier = Modifier.testTag("week.banner.timeZone"),
    ) {
        TextButton(
            onClick = { isConfirming = true },
            enabled = !progress.isBusy,
            modifier = Modifier.testTag("week.banner.switchTimeZone"),
        ) {
            Text(stringResource(R.string.switch_time_zone))
        }
        TextButton(onClick = onKeep, enabled = !progress.isBusy, modifier = Modifier.testTag("week.banner.keep")) {
            Text(stringResource(R.string.keep))
        }
        if (progress.isBusy) BannerProgress()
    }
    if (isConfirming) {
        TimeZoneSwitchDialog(device = device, onSwitch = onSwitch, onDismiss = { isConfirming = false })
    }
}

@Composable
private fun BannerProgress() {
    CircularProgressIndicator(modifier = Modifier.size(20.dp).clearAndSetSemantics {})
}

/**
 * A banner's shape: an icon, the message, a line for what went wrong, the buttons — on Material's secondary
 * container, edge to edge.
 */
@Composable
private fun WeekBannerLayout(
    icon: ImageVector,
    message: String,
    failure: String?,
    modifier: Modifier = Modifier,
    actions: @Composable () -> Unit,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 2.dp).size(20.dp),
        )
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(text = message, style = MaterialTheme.typography.bodyMedium)
            if (failure != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        AppIcons.conflict,
                        contentDescription = null,
                        tint = SlotRemindTheme.tokens.conflictBadge,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = failure,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.testTag("week.banner.failure"),
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                actions()
            }
        }
    }
}
