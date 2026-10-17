package com.slotremind.app.features.home

import android.content.ActivityNotFoundException
import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.saveable.Saver
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import com.slotremind.app.R
import com.slotremind.app.api.ApiJson
import com.slotremind.app.features.detail.DetailConflictsSection
import com.slotremind.app.features.detail.DetailText
import com.slotremind.app.features.detail.DetailValueRow
import com.slotremind.app.features.detail.IntraLinkRow
import com.slotremind.app.model.Exam
import com.slotremind.app.model.IntraLinks
import com.slotremind.app.services.AppLog
import com.slotremind.app.ui.LocalFormatters
import com.slotremind.app.ui.LocalStrings
import com.slotremind.app.ui.SectionFootnote
import com.slotremind.app.ui.SectionHeader
import com.slotremind.app.ui.theme.AppIcons
import com.slotremind.app.ui.theme.SlotRemindTheme
import java.time.ZoneId

/**
 * What a row of the Home tab's exams, or an exam notification, opens (docs/app-ios.md §4 "Home", app-android.md
 * §3.2): the same shape as the agenda's detail sheet — a summary drawn here over a list — with where the exam is, the
 * slot windows the user has open during it (a slot booked then leaves an evaluation to cancel), what it overlaps, and
 * the intra's slots page. Exams are 42's and cannot be changed here. Closed by the scrim, a swipe or back; no button.
 *
 * @param zone the display zone of the list the exam was picked from.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExamDetailSheet(exam: Exam, zone: ZoneId, onDismiss: () -> Unit) {
    val context = LocalContext.current
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(),
        modifier = Modifier.testTag("exam.sheet"),
    ) {
        ExamDetailContent(
            exam = exam,
            zone = zone,
            onOpenUrl = { url ->
                try {
                    context.startActivity(Intent(Intent.ACTION_VIEW, url.toUri()))
                } catch (_: ActivityNotFoundException) {
                    AppLog.info("detail", "no browser for the intra link")
                }
            },
        )
    }
}

/** The exam whose sheet is up, as its JSON: what the Home tab keeps across a process death. */
val ExamSaver = Saver<Exam?, String>(
    save = { exam -> exam?.let { ApiJson.encodeToString(Exam.serializer(), it) } ?: "" },
    restore = { text ->
        if (text.isEmpty()) {
            null
        } else {
            try {
                ApiJson.decodeFromString(Exam.serializer(), text)
            } catch (_: IllegalArgumentException) {
                null
            }
        }
    },
)

/** The sheet's content as values (design.md §6): the summary, then the rows. */
@Composable
fun ExamDetailContent(exam: Exam, zone: ZoneId, onOpenUrl: (String) -> Unit, modifier: Modifier = Modifier) {
    val strings = LocalStrings.current
    val formatters = LocalFormatters.current
    val tokens = SlotRemindTheme.tokens
    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(bottom = 24.dp),
    ) {
        ExamDetailSummary(exam = exam, zone = zone, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
        exam.place?.let { DetailValueRow(stringResource(R.string.location), it) }
        if (exam.openSlotWindows.isNotEmpty()) {
            SectionHeader(stringResource(R.string.open_slots_during_the_exam))
            for (window in exam.openSlotWindows) {
                ListItem(
                    leadingContent = { Icon(AppIcons.examOpenSlot, contentDescription = null, tint = tokens.conflictBadge) },
                    headlineContent = { Text(DetailText.timeRange(window.beginAt, window.endAt, zone, formatters)) },
                    supportingContent = { Text(DetailText.chunks(window.chunkCount, strings, formatters)) },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    modifier = Modifier
                        .semantics(mergeDescendants = true) {}
                        .testTag("exam.openSlot.${window.beginAt.epochSecond}"),
                )
            }
            SectionFootnote(stringResource(R.string.a_slot_booked_during_your_exam_leaves_yo))
        }
        DetailConflictsSection(exam.conflicts, zone)
        IntraLinkRow(url = IntraLinks.SLOTS, title = stringResource(R.string.open_slots_page_on_intra), onOpenUrl = onOpenUrl)
    }
}

/** The top of the sheet, as the agenda's: the exam's icon in the accent colour and its name, when, how long, how many classes and events it overlaps. */
@Composable
private fun ExamDetailSummary(exam: Exam, zone: ZoneId, modifier: Modifier = Modifier) {
    val formatters = LocalFormatters.current
    val tokens = SlotRemindTheme.tokens
    Column(
        modifier = modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) {}
            .testTag("exam.summary"),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(AppIcons.exam, contentDescription = null, tint = tokens.accent, modifier = Modifier.size(28.dp))
            Text(text = exam.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
        }
        Text(text = DetailText.timeRange(exam.beginAt, exam.endAt, zone, formatters), style = MaterialTheme.typography.titleMedium)
        Text(
            text = HomeText.length(exam, formatters),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (exam.hasConflict) {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(AppIcons.conflict, contentDescription = null, tint = tokens.conflictBadge, modifier = Modifier.size(18.dp))
                Text(
                    text = pluralStringResource(R.plurals.conflicts, exam.conflicts.size, exam.conflicts.size),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
}
