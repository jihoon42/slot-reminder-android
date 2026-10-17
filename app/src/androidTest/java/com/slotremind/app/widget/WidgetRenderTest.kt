package com.slotremind.app.widget

import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.util.Log
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.slotremind.app.R
import com.slotremind.app.features.widget.WidgetText
import com.slotremind.app.services.AndroidFormatters
import com.slotremind.app.services.AndroidStrings
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.util.Locale
import kotlin.math.roundToInt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The widget's `RemoteViews` inflate and say what `WidgetText` decided, for every state of design.md §6 in light and
 * dark and in the three languages — the `@Preview` a `RemoteViews` layout cannot have. Each state is drawn into a
 * 160 dp square and kept as `files/widget/<state>-<language>-<light|dark>.png` in the app's files, to be pulled and
 * looked at (README "위젯"): `adb shell run-as com.slotremind.app ls files/widget`.
 */
@RunWith(AndroidJUnit4::class)
class WidgetRenderTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val seoul: ZoneId = ZoneId.of("Asia/Seoul")

    /** Wednesday 2026-10-07 12:00 KST. */
    private val now: Instant = Instant.ofEpochSecond(1_791_342_000)

    private fun context(locale: Locale, dark: Boolean): Context {
        val base: Context = instrumentation.targetContext
        val configuration = Configuration(base.resources.configuration).apply {
            setLocale(locale)
            uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or
                if (dark) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO
        }
        return base.createConfigurationContext(configuration)
    }

    @Test
    fun everyStateInflatesSaysItsWordsAndIsDrawnInLightAndDark() {
        val folder = File(instrumentation.targetContext.filesDir, "widget-pictures").apply { mkdirs() }
        for ((locale, tag) in listOf(Locale.US to "en", Locale.KOREA to "ko", Locale.FRANCE to "fr")) {
            for (dark in listOf(false, true)) {
                if (dark && locale != Locale.US) continue
                val context = context(locale, dark)
                val strings = AndroidStrings(context.resources)
                val formatters = AndroidFormatters(locale, is24Hour = locale == Locale.FRANCE)
                for ((name, state) in WidgetSamples.all(now, seoul)) {
                    val content = WidgetText.content(state, now, seoul, strings, formatters)
                    val views = WidgetViews.render(context, content)
                    val side = (160 * context.resources.displayMetrics.density).roundToInt()
                    var view: View? = null
                    instrumentation.runOnMainSync {
                        // In a host the widget hangs under a window, which settles its layout direction; here a parent
                        // with a direction of its own does, or start and end drawables would never be resolved.
                        val host = FrameLayout(context).apply { layoutDirection = View.LAYOUT_DIRECTION_LOCALE }
                        val inflated = views.apply(context, host)
                        host.addView(inflated)
                        host.measure(
                            View.MeasureSpec.makeMeasureSpec(side, View.MeasureSpec.EXACTLY),
                            View.MeasureSpec.makeMeasureSpec(side, View.MeasureSpec.EXACTLY),
                        )
                        host.layout(0, 0, side, side)
                        view = host
                    }
                    val root = checkNotNull(view)
                    val label = root.findViewById<TextView>(R.id.widget_label)
                    val title = root.findViewById<TextView>(R.id.widget_title)
                    val day = root.findViewById<TextView>(R.id.widget_day)
                    val detail = root.findViewById<TextView>(R.id.widget_detail)
                    val case = "$name $tag ${if (dark) "dark" else "light"}"
                    assertEquals(case, content.label, label.text.toString())
                    assertNotNull("$case: the head's symbol", label.compoundDrawablesRelative[0])
                    assertEquals(case, content.title, title.text.toString())
                    assertEquals(case, content.day, day.text.toString().takeIf { day.visibility == View.VISIBLE })
                    assertEquals(case, content.detail, detail.text.toString())
                    assertEquals(case, if (content.day != null) 1 else 2, detail.maxLines)
                    if (content.hasConflict) {
                        assertNotNull("$case: the conflict badge", detail.compoundDrawablesRelative[2])
                        assertEquals(case, content.detailDescription, detail.contentDescription?.toString())
                    } else {
                        assertNull("$case: no badge", detail.compoundDrawablesRelative[2])
                        assertNull(case, detail.contentDescription)
                    }

                    val bitmap = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
                    instrumentation.runOnMainSync { root.draw(Canvas(bitmap)) }
                    val file = File(folder, "$name-$tag-${if (dark) "dark" else "light"}.png")
                    file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
                    Log.i("SlotRemind/widget", "$case: ${content.title} / ${content.day ?: ""} / ${content.detail} -> ${file.name}")
                }
            }
        }
    }
}
