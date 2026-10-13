package com.slotremind.app.features.detail

import android.content.res.Configuration
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.slotremind.app.model.AgendaItem
import com.slotremind.app.model.ClassOccurrence
import com.slotremind.app.model.Evaluation
import com.slotremind.app.model.PersonalEvent
import com.slotremind.app.model.SlotWindow
import com.slotremind.app.model.TimeRules
import com.slotremind.app.services.SampleAgenda
import com.slotremind.app.ui.ProvideText
import com.slotremind.app.ui.theme.SlotRemindTheme
import java.time.ZoneId

/**
 * The detail sheet's content in the states of docs/design.md §6, each with a light and a dark preview: the items
 * are the sample week's, at the same fixed "now" as the Week previews. A class and an event carry "Edit".
 * Debug only, like `SampleAgenda`.
 */
private enum class DetailExample {
    /** The user evaluates Philosophers in the middle of a class: an evaluation with a conflict. */
    EVALUATING,

    /** The user's own project is evaluated by someone 42 does not name yet. */
    EVALUATED,
    SLOT_WINDOW,

    /** A slot window left open over a dentist appointment. */
    SLOT_WINDOW_IN_CONFLICT,

    /** A personal event with a note. */
    EVENT,
    LESSON,
    ;

    fun matches(item: AgendaItem): Boolean = when (this) {
        EVALUATING -> item is Evaluation && item.role == Evaluation.Role.CORRECTOR
        EVALUATED -> item is Evaluation && item.role == Evaluation.Role.CORRECTED
        SLOT_WINDOW -> item is SlotWindow && item.conflicts.isEmpty()
        SLOT_WINDOW_IN_CONFLICT -> item is SlotWindow && item.conflicts.isNotEmpty()
        EVENT -> item is PersonalEvent && item.memo != null
        LESSON -> item is ClassOccurrence
    }
}

@Composable
private fun DetailPreview(example: DetailExample) {
    SlotRemindTheme {
        ProvideText {
            val zone = ZoneId.systemDefault()
            val weekStart = TimeRules.weekStart(SampleAgenda.previewNow(zone), zone)
            val item = SampleAgenda.items(weekStart = weekStart, zone = zone).firstOrNull(example::matches)
            Surface {
                if (item != null) {
                    val canEdit = item is ClassOccurrence || item is PersonalEvent
                    ItemDetailContent(item = item, zone = zone, onOpenUrl = {}, onEdit = if (canEdit) ({}) else null)
                } else {
                    Text("The sample week has no such item.")
                }
            }
        }
    }
}

@Preview(name = "evaluating, with a conflict")
@Preview(name = "evaluating, with a conflict · dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun DetailEvaluatingPreview() = DetailPreview(DetailExample.EVALUATING)

@Preview(name = "being evaluated, evaluator hidden")
@Preview(name = "being evaluated, evaluator hidden · dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun DetailEvaluatedPreview() = DetailPreview(DetailExample.EVALUATED)

@Preview(name = "slot window")
@Preview(name = "slot window · dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun DetailSlotWindowPreview() = DetailPreview(DetailExample.SLOT_WINDOW)

@Preview(name = "slot window with a conflict")
@Preview(name = "slot window with a conflict · dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun DetailSlotWindowConflictPreview() = DetailPreview(DetailExample.SLOT_WINDOW_IN_CONFLICT)

@Preview(name = "event")
@Preview(name = "event · dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun DetailEventPreview() = DetailPreview(DetailExample.EVENT)

@Preview(name = "class")
@Preview(name = "class · dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun DetailClassPreview() = DetailPreview(DetailExample.LESSON)
