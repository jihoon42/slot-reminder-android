package com.slotremind.app.widget

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews
import androidx.core.net.toUri
import com.slotremind.app.MainActivity
import com.slotremind.app.R
import com.slotremind.app.features.widget.WidgetContent
import com.slotremind.app.features.widget.WidgetSymbol

/**
 * The widget's face as `RemoteViews` (design.md §4.2, §4.4; app-android.md §4 "위젯"): `res/layout/widget_small.xml`
 * with the words of one `WidgetContent` put in — the head's symbol (the label's start drawable) and label, the title,
 * the day line when there is one, the detail line and the conflict badge after it (its end drawable, and its word in
 * the line's description) — and the tap wired to the app at the content's link. Colours and text styles are the
 * layout's (the token colours of `res/values/tokens.xml`, the app theme's text colours), resolved by the launcher for
 * its light or dark configuration; nothing here names one.
 */
object WidgetViews {
    fun render(context: Context, content: WidgetContent): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_small)
        views.setTextViewCompoundDrawablesRelative(R.id.widget_label, symbol(content.symbol), 0, 0, 0)
        views.setTextViewText(R.id.widget_label, content.label)
        views.setTextViewText(R.id.widget_title, content.title)
        val day = content.day
        if (day != null) {
            views.setTextViewText(R.id.widget_day, day)
            views.setViewVisibility(R.id.widget_day, View.VISIBLE)
        } else {
            views.setViewVisibility(R.id.widget_day, View.GONE)
        }
        views.setTextViewText(R.id.widget_detail, content.detail)
        // The detail has the two lines of iOS's caption to itself, one when the day line takes the other.
        views.setInt(R.id.widget_detail, "setMaxLines", if (day != null) 1 else 2)
        val badge = if (content.hasConflict) R.drawable.ic_widget_conflict else 0
        views.setTextViewCompoundDrawablesRelative(R.id.widget_detail, 0, 0, badge, 0)
        views.setContentDescription(R.id.widget_detail, content.detailDescription)
        views.setOnClickPendingIntent(R.id.widget_root, openApp(context, content.link))
        return views
    }

    private fun symbol(symbol: WidgetSymbol): Int = when (symbol) {
        WidgetSymbol.EVALUATION -> R.drawable.ic_widget_evaluation
        WidgetSymbol.SLOT_WINDOW -> R.drawable.ic_widget_slot_window
        WidgetSymbol.SIGNED_OUT -> R.drawable.ic_widget_signed_out
    }

    /**
     * The app at `link` (`slotreminder://week?day=…`): the one activity, which is `singleTask`, so a running app
     * gets it as a new intent and a cold one as its launch intent (`MainActivity.takeLink`). Explicit, so no
     * intent filter is needed for the `week` host.
     */
    private fun openApp(context: Context, link: String): PendingIntent {
        val intent = Intent(Intent.ACTION_VIEW, link.toUri())
            .setClass(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }
}
