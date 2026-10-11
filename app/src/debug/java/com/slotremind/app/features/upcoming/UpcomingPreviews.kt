package com.slotremind.app.features.upcoming

import android.content.res.Configuration
import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.slotremind.app.model.TimeRules
import com.slotremind.app.services.SampleAgenda
import com.slotremind.app.ui.ProvideText
import com.slotremind.app.ui.theme.SlotRemindTheme
import java.time.ZoneId

/**
 * The Upcoming tab in the states of docs/design.md §6 — the list and the empty line — and the first load, each
 * with a light and a dark preview. The list is the sample week's and the one after it, at the same fixed "now" as
 * the Week previews (Wednesday 2026-10-07, 10:20). Debug only, like `SampleAgenda`.
 */
private enum class UpcomingExample { LIST, EMPTY, FIRST_LOAD }

@Composable
private fun UpcomingStatePreview(example: UpcomingExample) {
    SlotRemindTheme {
        ProvideText {
            val zone = ZoneId.systemDefault()
            val now = SampleAgenda.previewNow(zone)
            val weekStart = TimeRules.weekStart(now, zone)
            val items = if (example == UpcomingExample.LIST) {
                listOf(weekStart, TimeRules.weekStart(weekStart, 1, zone)).flatMap { SampleAgenda.items(weekStart = it, zone = zone) }
            } else {
                emptyList()
            }
            UpcomingContent(
                sections = UpcomingSections.make(items, now, zone),
                now = now,
                zone = zone,
                isFirstLoad = example == UpcomingExample.FIRST_LOAD,
            )
        }
    }
}

@Preview(name = "list")
@Preview(name = "list · dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun UpcomingListPreview() = UpcomingStatePreview(UpcomingExample.LIST)

@Preview(name = "nothing in two weeks")
@Preview(name = "nothing in two weeks · dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun UpcomingEmptyPreview() = UpcomingStatePreview(UpcomingExample.EMPTY)

@Preview(name = "first load")
@Preview(name = "first load · dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun UpcomingFirstLoadPreview() = UpcomingStatePreview(UpcomingExample.FIRST_LOAD)
