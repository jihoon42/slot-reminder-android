package com.slotremind.app.features.detail

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.slotremind.app.R
import com.slotremind.app.model.IntraLinks
import com.slotremind.app.model.SlotWindow
import com.slotremind.app.ui.LocalFormatters
import com.slotremind.app.ui.LocalStrings
import com.slotremind.app.ui.SectionFootnote
import java.time.ZoneId

/**
 * The rest of an open slot window under the sheet's summary (docs/app-ios.md §4): the 15-minute slots it is made
 * of, what it overlaps, and the intra's slots page — the only place a slot can be opened or closed, which one line
 * says.
 */
@Composable
fun SlotWindowDetailView(window: SlotWindow, zone: ZoneId, onOpenUrl: (String) -> Unit) {
    val strings = LocalStrings.current
    val formatters = LocalFormatters.current
    DetailValueRow(stringResource(R.string.slots), DetailText.chunks(window.chunkCount, strings, formatters))
    DetailConflictsSection(window.conflicts, zone)
    IntraLinkRow(url = IntraLinks.SLOTS, title = stringResource(R.string.open_slots_page_on_intra), onOpenUrl = onOpenUrl)
    SectionFootnote(stringResource(R.string.slots_are_opened_and_closed_on_the_intra))
}
