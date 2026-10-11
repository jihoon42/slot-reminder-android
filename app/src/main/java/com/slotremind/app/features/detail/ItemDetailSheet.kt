package com.slotremind.app.features.detail

import android.content.ActivityNotFoundException
import android.content.Intent
import androidx.compose.foundation.clickable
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
import androidx.compose.material3.ListItemColors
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
import com.slotremind.app.model.AgendaItem
import com.slotremind.app.model.ClassOccurrence
import com.slotremind.app.model.ConflictRef
import com.slotremind.app.model.Evaluation
import com.slotremind.app.model.PersonalEvent
import com.slotremind.app.model.SlotWindow
import com.slotremind.app.model.displayTitle
import com.slotremind.app.model.localizedName
import com.slotremind.app.services.AppLog
import com.slotremind.app.ui.LocalFormatters
import com.slotremind.app.ui.LocalStrings
import com.slotremind.app.ui.SectionHeader
import com.slotremind.app.ui.theme.AppIcons
import com.slotremind.app.ui.theme.SlotRemindTheme
import java.time.ZoneId

/**
 * What a block or an all-day chip of the grid, or a row of the Upcoming list, opens (docs/app-ios.md
 * §4, app-android.md §3.2): a summary drawn here — the kind, the title, when and how long, the user's role, how
 * many classes or events it overlaps — over a list with the rest. Closed by the scrim, a swipe or back; no button.
 * Evaluations and slots are 42's and cannot be changed; "Edit" for a class or event comes with the editors (4c).
 *
 * @param zone the display zone of the grid the item was picked from.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ItemDetailSheet(item: AgendaItem, zone: ZoneId, onDismiss: () -> Unit) {
    val context = LocalContext.current
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(),
        modifier = Modifier.testTag("detail.sheet"),
    ) {
        ItemDetailContent(
            item = item,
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

/** The item whose sheet is up, as its JSON: what the screen that opened it keeps across a process death. */
val AgendaItemSaver = Saver<AgendaItem?, String>(
    save = { it?.let(AgendaItem::toJson) ?: "" },
    restore = { if (it.isEmpty()) null else AgendaItem.fromJson(it) },
)

/** The sheet's content as values (design.md §6): the summary, then the rows of the item's kind. */
@Composable
fun ItemDetailContent(item: AgendaItem, zone: ZoneId, onOpenUrl: (String) -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(bottom = 24.dp),
    ) {
        ItemDetailSummary(item = item, zone = zone, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
        when (item) {
            is Evaluation -> EvaluationDetailView(item, zone, onOpenUrl)
            is SlotWindow -> SlotWindowDetailView(item, zone, onOpenUrl)
            is ClassOccurrence -> PlaceAndNotes(location = item.location, memo = null)
            is PersonalEvent -> PlaceAndNotes(location = item.location, memo = item.memo)
        }
    }
}

/**
 * The top of the sheet (design.md §3, app-android.md §3.5): the kind's icon and the title in `titleLarge`, the time
 * in `titleMedium`, then how long it lasts — with the user's role, as a whole word, for an evaluation — and the
 * number of classes and events it overlaps.
 */
@Composable
fun ItemDetailSummary(item: AgendaItem, zone: ZoneId, modifier: Modifier = Modifier) {
    val strings = LocalStrings.current
    val formatters = LocalFormatters.current
    val tokens = SlotRemindTheme.tokens
    val length = DetailText.length(item, formatters)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) {}
            .testTag("detail.summary"),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(
                AppIcons.kind(item.kind),
                contentDescription = null,
                tint = if (item.isIntraItem) tokens.accent else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(28.dp),
            )
            Text(text = item.displayTitle(strings), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
        }
        Text(text = DetailText.timeRange(item, zone, formatters), style = MaterialTheme.typography.titleMedium)
        Text(
            text = if (item is Evaluation) stringResource(R.string.two_apart, length, item.role.localizedName(strings)) else length,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (item.hasConflict) {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(AppIcons.conflict, contentDescription = null, tint = tokens.conflictBadge, modifier = Modifier.size(18.dp))
                Text(
                    text = pluralStringResource(R.plurals.conflicts, item.conflicts.size, item.conflicts.size),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
}

/** The rows sit on the sheet's own surface, not on a surface of their own: the summary above them is not a band. */
@Composable
private fun sheetRowColors(): ListItemColors = ListItemDefaults.colors(containerColor = Color.Transparent)

/** A row with a label and its value, as iOS's `LabeledContent`. */
@Composable
fun DetailValueRow(label: String, value: String, modifier: Modifier = Modifier) {
    ListItem(
        headlineContent = { Text(label) },
        trailingContent = { Text(value, style = MaterialTheme.typography.bodyLarge) },
        colors = sheetRowColors(),
        modifier = modifier,
    )
}

/**
 * The classes and events the server found overlapping a 42 item (`conflicts`), one row each with its own day —
 * it may not be the item's; nothing when there are none.
 */
@Composable
fun DetailConflictsSection(conflicts: List<ConflictRef>, zone: ZoneId) {
    if (conflicts.isEmpty()) return
    val formatters = LocalFormatters.current
    SectionHeader(stringResource(R.string.conflicts))
    for (conflict in conflicts) {
        ListItem(
            leadingContent = { Icon(AppIcons.conflictKind(conflict.kind), contentDescription = null) },
            headlineContent = { Text(conflict.title) },
            supportingContent = { Text(DetailText.timeRange(conflict.startsAt, conflict.endsAt, zone, formatters)) },
            colors = sheetRowColors(),
        )
    }
}

/** A row that leaves the app for a page of the 42 intra (design.md §4.4). */
@Composable
fun IntraLinkRow(url: String, title: String, onOpenUrl: (String) -> Unit, modifier: Modifier = Modifier) {
    ListItem(
        leadingContent = { Icon(AppIcons.openIntra, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
        headlineContent = { Text(title, color = MaterialTheme.colorScheme.primary) },
        colors = sheetRowColors(),
        modifier = modifier.clickable { onOpenUrl(url) },
    )
}

/** What a class or a personal event has beyond its title and time: where it is, and the user's own note. */
@Composable
private fun PlaceAndNotes(location: String?, memo: String?) {
    val place = location?.ifEmpty { null }
    val note = memo?.ifEmpty { null }
    if (place != null) DetailValueRow(stringResource(R.string.location), place)
    if (note != null) {
        ListItem(
            overlineContent = { Text(stringResource(R.string.notes)) },
            headlineContent = { Text(note) },
            colors = sheetRowColors(),
        )
    }
}
