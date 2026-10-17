package com.slotremind.app.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.text.format.DateFormat
import com.slotremind.app.features.widget.WidgetText
import com.slotremind.app.features.widget.WidgetTimeline
import com.slotremind.app.services.AndroidFormatters
import com.slotremind.app.services.AndroidStrings
import com.slotremind.app.services.AppLog
import com.slotremind.app.services.WidgetSnapshotStore
import java.time.Instant
import java.time.ZoneId

/**
 * The small home-screen widget (docs/app-ios.md §4.1, app-android.md §4 "위젯"): the next evaluation, or the slots
 * left open, or that nobody is signed in — drawn from the snapshot the app leaves in `filesDir/widget`, never from
 * the network. The system calls [onUpdate] when a widget is placed, at boot and every `updatePeriodMillis`; the app
 * calls [refresh] after every snapshot write and at the foreground and the background. Each draws the state at that
 * moment — a `RemoteViews` widget has no timeline to hand over. A tap opens the Week tab at the day the widget shows
 * (`WidgetLink`, taken by `MainActivity`).
 */
class SlotRemindWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        update(context, appWidgetManager, appWidgetIds)
    }

    companion object {
        /** Draws every placed widget again from the file as it is; nothing when none is placed. */
        fun refresh(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, SlotRemindWidget::class.java))
            if (ids.isEmpty()) return
            update(context, manager, ids)
        }

        private fun update(context: Context, manager: AppWidgetManager, ids: IntArray) {
            // Reading only: the store's refresh is the app's, and this is the widget being drawn.
            val snapshot = WidgetSnapshotStore.inFilesDir(context.filesDir, refreshWidget = {}).read()
            val now = Instant.now()
            val zone = ZoneId.systemDefault()
            val state = WidgetTimeline.state(snapshot, now, zone)
            val locale = context.resources.configuration.locales[0]
            val content = WidgetText.content(
                state = state,
                now = now,
                zone = zone,
                strings = AndroidStrings(context.resources),
                formatters = AndroidFormatters(locale, DateFormat.is24HourFormat(context)),
            )
            manager.updateAppWidget(ids, WidgetViews.render(context, content))
            AppLog.info("widget", "drawn widgets=${ids.size} state=${state::class.simpleName} snapshot=${snapshot != null}")
        }
    }
}
