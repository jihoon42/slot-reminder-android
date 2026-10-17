package com.slotremind.app.features.feeds

import android.content.res.Configuration
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.tooling.preview.Preview
import com.slotremind.app.model.ApiFailure
import com.slotremind.app.model.Feed
import com.slotremind.app.model.FeedCreated
import com.slotremind.app.model.FeedInput
import com.slotremind.app.services.LoadState
import com.slotremind.app.services.SampleAgenda
import com.slotremind.app.ui.ProvideText
import com.slotremind.app.ui.theme.SlotRemindTheme
import java.time.Instant
import java.time.ZoneId

/**
 * The feed screens in the states of docs/design.md §6, each light and dark where more than the words differ: the
 * list with feeds, empty, loading and failed; the sheet before the feed is made and when the server has no feed
 * URLs (503); the URL screen; a feed's details. "Now" is the Week previews' fixed moment. Debug only.
 */
private object FeedSample {
    val zone: ZoneId get() = ZoneId.systemDefault()
    val now: Instant get() = SampleAgenda.previewNow(zone)

    val feeds: List<Feed>
        get() = listOf(
            Feed(
                id = 1, createdAt = now.minusSeconds(20 * 86_400), lastFetchedAt = now.minusSeconds(7 * 60),
                includesEvaluations = true, includesSlots = true, includesTimetable = false, includesPersonal = false,
            ),
            Feed(
                id = 2, createdAt = now.minusSeconds(86_400), lastFetchedAt = null,
                includesEvaluations = true, includesSlots = false, includesTimetable = true, includesPersonal = true,
            ),
        )

    /** Plainly made up — the test host and a word for a token. A feed URL is a credential, so nothing that looks like one of the real server's goes into the code. */
    val created: FeedCreated get() = FeedCreated(feed = feeds[1], url = "https://uitest.invalid/v1/feeds/preview-feed-token.ics")
}

@Composable
private fun ListPreview(feeds: List<Feed> = FeedSample.feeds, loadState: LoadState = LoadState.Loaded, revokeFailure: ApiFailure? = null) {
    SlotRemindTheme {
        ProvideText {
            FeedsContent(feeds = feeds, loadState = loadState, now = FeedSample.now, zone = FeedSample.zone, revokeFailure = revokeFailure)
        }
    }
}

@Preview(name = "Feeds · list")
@Preview(name = "Feeds · list · dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun FeedsListPreview() = ListPreview()

@Preview(name = "Feeds · empty")
@Preview(name = "Feeds · empty · dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun FeedsEmptyPreview() = ListPreview(feeds = emptyList())

@Preview(name = "Feeds · loading")
@Composable
private fun FeedsLoadingPreview() = ListPreview(feeds = emptyList(), loadState = LoadState.Loading)

@Preview(name = "Feeds · could not load")
@Composable
private fun FeedsCouldNotLoadPreview() = ListPreview(feeds = emptyList(), loadState = LoadState.Failed(ApiFailure.Network))

@Preview(name = "Feeds · a revoke failed")
@Composable
private fun FeedsRevokeFailedPreview() = ListPreview(revokeFailure = ApiFailure.Network)

@Composable
private fun CreatePreview(failure: ApiFailure? = null) {
    SlotRemindTheme {
        ProvideText {
            Surface {
                var input by remember { mutableStateOf(FeedInput()) }
                Column { FeedCreateForm(input = input, onChange = { input = it }, failure = failure) }
            }
        }
    }
}

@Preview(name = "Feed · create")
@Preview(name = "Feed · create · dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun FeedCreatePreview() = CreatePreview()

@Preview(name = "Feed · create · no feeds on this server")
@Composable
private fun FeedCreateUnavailablePreview() = CreatePreview(ApiFailure.ServiceUnavailable)

@Preview(name = "Feed · URL")
@Preview(name = "Feed · URL · dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun FeedUrlPreview() {
    SlotRemindTheme {
        ProvideText {
            Surface {
                Column { FeedUrlContent(created = FeedSample.created) }
            }
        }
    }
}

@Preview(name = "Feed · detail")
@Preview(name = "Feed · detail · dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun FeedDetailPreview() {
    SlotRemindTheme {
        ProvideText {
            FeedDetailContent(feed = FeedSample.feeds[0], loadState = LoadState.Loaded, now = FeedSample.now, zone = FeedSample.zone)
        }
    }
}

@Preview(name = "Feed · detail · revoke failed")
@Composable
private fun FeedDetailRevokeFailedPreview() {
    SlotRemindTheme {
        ProvideText {
            FeedDetailContent(
                feed = FeedSample.feeds[0], loadState = LoadState.Loaded, now = FeedSample.now, zone = FeedSample.zone,
                failure = ApiFailure.ServerError,
            )
        }
    }
}
