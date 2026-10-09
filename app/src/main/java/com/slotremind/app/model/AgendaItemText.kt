package com.slotremind.app.model

import com.slotremind.app.R
import com.slotremind.app.text.Strings

/*
 * How agenda items are named wherever they are shown — the grid, the Upcoming list, the detail sheet — so the three
 * never drift apart. The icon of a kind lives in `ui/theme/Icons.kt` (`AppIcons.kind`), the one place that names
 * icons (docs/app-android.md §3.4).
 */

/**
 * What the item is called: the project of an evaluation ("Evaluation" until the server knows it), "Open slot" for
 * a slot window, the user's own title for a class or event.
 */
fun AgendaItem.displayTitle(strings: Strings): String = when (this) {
    is Evaluation -> project?.name ?: strings.get(R.string.evaluation)
    is SlotWindow -> strings.get(R.string.open_slot)
    is PersonalEvent -> title
    is ClassOccurrence -> title
}

/** The whole word, for lists, the detail sheet and TalkBack. */
fun Evaluation.Role.localizedName(strings: Strings): String = when (this) {
    Evaluation.Role.CORRECTOR -> strings.get(R.string.evaluator)
    Evaluation.Role.CORRECTED -> strings.get(R.string.being_evaluated)
}

/** What fits on the second line of a grid block, about 42 dp wide (docs/design.md §5.2). */
fun Evaluation.Role.abbreviation(strings: Strings): String = when (this) {
    Evaluation.Role.CORRECTOR -> strings.get(R.string.eval)
    Evaluation.Role.CORRECTED -> strings.get(R.string.def)
}
