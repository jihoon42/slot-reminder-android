package com.slotremind.app.features.week

import android.content.res.Configuration
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.foundation.layout.padding
import com.slotremind.app.model.ApiFailure
import com.slotremind.app.model.SyncState
import com.slotremind.app.model.TimeRules
import com.slotremind.app.model.TimeZoneMismatch
import com.slotremind.app.services.FakeServerInterceptor
import com.slotremind.app.services.SampleAgenda
import com.slotremind.app.services.SampleTimetables
import com.slotremind.app.ui.LocalFormatters
import com.slotremind.app.ui.LocalStrings
import com.slotremind.app.ui.ProvideText
import com.slotremind.app.ui.theme.SlotRemindTheme
import java.time.ZoneId

/**
 * The Week tab in the states of docs/design.md §6, drawn from the sample week: the design canvas (§8.3). Every
 * state has a light and a dark preview. "Now" is fixed — Wednesday 2026-10-07, 10:20 — so the canvas does not
 * change with the time of day. Debug only, like `SampleAgenda`.
 */
private enum class PreviewSync {
    /** Synced two minutes ago: the everyday state. */
    SYNCED,

    /** The server cannot be reached; the grid is the cached one. */
    OFFLINE,

    /** The 42 login expired two days ago. */
    PAUSED,

    /** The server schedules in another zone than the device's. */
    TIME_ZONE,

    /** The same, after "Switch" could not reach the server. */
    TIME_ZONE_CHANGE_FAILED,
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WeekStatePreview(
    variant: SampleAgenda.Variant = SampleAgenda.Variant.FULL,
    isLoaded: Boolean = true,
    sync: PreviewSync = PreviewSync.SYNCED,
    pressedSlot: GridSlot? = null,
) {
    SlotRemindTheme {
        ProvideText {
            val zone = ZoneId.systemDefault()
            val now = remember { mutableStateOf(SampleAgenda.previewNow(zone)) }
            val weekStart = TimeRules.weekStart(now.value, zone)
            val items = SampleAgenda.items(variant, weekStart, zone = zone)
            val layout = WeekLayout(items, weekStart, zone)
            val formatters = LocalFormatters.current
            val lastSyncAt = now.value.minusSeconds(130)
            val syncState = when (sync) {
                PreviewSync.SYNCED, PreviewSync.TIME_ZONE, PreviewSync.TIME_ZONE_CHANGE_FAILED -> SyncState.Synced(lastSyncAt)
                PreviewSync.OFFLINE -> SyncState.Offline(lastSyncAt)
                PreviewSync.PAUSED -> SyncState.Paused(now.value.minusSeconds(2 * 86_400))
            }
            val mismatch = if (sync == PreviewSync.TIME_ZONE || sync == PreviewSync.TIME_ZONE_CHANGE_FAILED) {
                TimeZoneMismatch(device = zone, server = ZoneId.of(FakeServerInterceptor.zoneAwayFrom(zone, now.value)))
            } else {
                null
            }
            val status = WeekStatus.make(syncState, isLoading = !isLoaded, mismatch = mismatch, isDemo = false, isKept = { false })
            Scaffold(
                topBar = { TopAppBar(title = { Text(WeekText.title(weekStart, zone, now.value, formatters)) }) },
            ) { padding ->
                WeekContent(
                    layout = layout,
                    now = now,
                    isLoaded = isLoaded,
                    placeholder = WeekPlaceholder.make(isLoaded = isLoaded, isLoading = !isLoaded, layout = layout),
                    status = status,
                    bannerProgress = if (sync == PreviewSync.TIME_ZONE_CHANGE_FAILED) {
                        WeekBannerProgress(message = WeekStatusText.timeZoneFailure(ApiFailure.Network, LocalStrings.current))
                    } else {
                        WeekBannerProgress()
                    },
                    pressedSlot = pressedSlot,
                    modifier = Modifier.padding(padding),
                )
            }
        }
    }
}

@Preview(name = "everything")
@Preview(name = "everything · dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun WeekEverythingPreview() = WeekStatePreview()

@Preview(name = "nothing this week")
@Preview(name = "nothing this week · dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun WeekEmptyPreview() = WeekStatePreview(variant = SampleAgenda.Variant.EMPTY)

@Preview(name = "slot windows only")
@Preview(name = "slot windows only · dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun WeekSlotWindowsPreview() = WeekStatePreview(variant = SampleAgenda.Variant.SLOT_WINDOWS_ONLY)

@Preview(name = "evaluations")
@Preview(name = "evaluations · dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun WeekEvaluationsPreview() = WeekStatePreview(variant = SampleAgenda.Variant.EVALUATIONS)

@Preview(name = "conflicts")
@Preview(name = "conflicts · dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun WeekConflictsPreview() = WeekStatePreview(variant = SampleAgenda.Variant.CONFLICTS)

@Preview(name = "first load")
@Preview(name = "first load · dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun WeekFirstLoadPreview() = WeekStatePreview(variant = SampleAgenda.Variant.EMPTY, isLoaded = false)

@Preview(name = "offline")
@Preview(name = "offline · dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun WeekOfflinePreview() = WeekStatePreview(sync = PreviewSync.OFFLINE)

@Preview(name = "sync paused")
@Preview(name = "sync paused · dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun WeekPausedPreview() = WeekStatePreview(sync = PreviewSync.PAUSED)

@Preview(name = "time zone differs")
@Preview(name = "time zone differs · dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun WeekTimeZonePreview() = WeekStatePreview(sync = PreviewSync.TIME_ZONE)

@Preview(name = "time zone change failed")
@Preview(name = "time zone change failed · dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun WeekTimeZoneFailedPreview() = WeekStatePreview(sync = PreviewSync.TIME_ZONE_CHANGE_FAILED)

@Preview(name = "all-day strip")
@Preview(name = "all-day strip · dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun WeekAllDayPreview() = WeekStatePreview(variant = SampleAgenda.Variant.ALL_DAY)

@Preview(name = "early and late")
@Preview(name = "early and late · dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun WeekDayEdgesPreview() = WeekStatePreview(variant = SampleAgenda.Variant.DAY_EDGES)

@Preview(name = "past midnight")
@Preview(name = "past midnight · dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun WeekPastMidnightPreview() = WeekStatePreview(variant = SampleAgenda.Variant.PAST_MIDNIGHT)

/** Saturday 13:00, free in the sample week: the placeholder of a long press (design.md §5.10). */
@Preview(name = "long-pressed spot")
@Preview(name = "long-pressed spot · dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun WeekLongPressPreview() = WeekStatePreview(pressedSlot = GridSlot(dayIndex = 5, minute = 13 * 60))

/** What the pressed spot offers: an event, and a class in the timetable of that day. */
@Preview(name = "long-press menu")
@Preview(name = "long-press menu · dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun WeekLongPressMenuPreview() {
    SlotRemindTheme {
        ProvideText {
            val zone = ZoneId.systemDefault()
            val now = SampleAgenda.previewNow(zone)
            val layout = WeekLayout(emptyList(), TimeRules.weekStart(now, zone), zone)
            val slot = GridSlot(dayIndex = 5, minute = 13 * 60)
            val start = slot.start(layout)
            val sets = SampleTimetables.sets(now, originHour = 9, zone = zone)
            val menu = LongPressMenu(slot, start, LongPressMenu.timetables(start.atZone(zone).toLocalDate(), sets))
            Surface {
                LongPressMenuContent(menu, zone, onChoice = {})
            }
        }
    }
}
