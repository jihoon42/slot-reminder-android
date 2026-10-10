package com.slotremind.app.features.detail

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.slotremind.app.R
import com.slotremind.app.model.Evaluation
import com.slotremind.app.model.IntraLinks
import com.slotremind.app.model.localizedName
import com.slotremind.app.ui.LocalFormatters
import com.slotremind.app.ui.LocalStrings
import java.time.ZoneId

/**
 * The rest of an evaluation under the sheet's summary (docs/app-ios.md §4): the team, the other side — the team's
 * members when the user evaluates, the evaluator when the user is evaluated, "Hidden" while 42 does not name one —
 * the status, what it overlaps, and the project's page on the intra.
 *
 * The logins are what 42 told this user about their own evaluation. They are shown on this screen and used for
 * nothing else: not logged, not part of any error message, not collected anywhere.
 */
@Composable
fun EvaluationDetailView(evaluation: Evaluation, zone: ZoneId, onOpenUrl: (String) -> Unit) {
    val strings = LocalStrings.current
    val formatters = LocalFormatters.current
    val team = evaluation.team.name?.ifEmpty { null }
    if (team != null) DetailValueRow(stringResource(R.string.team), team)
    when (evaluation.role) {
        Evaluation.Role.CORRECTOR -> if (evaluation.correctedLogins.isNotEmpty()) {
            DetailValueRow(stringResource(R.string.members), formatters.list(evaluation.correctedLogins))
        }
        Evaluation.Role.CORRECTED -> DetailValueRow(
            Evaluation.Role.CORRECTOR.localizedName(strings),
            evaluation.correctorLogin ?: stringResource(R.string.hidden),
        )
    }
    DetailValueRow(stringResource(R.string.status), DetailText.statusName(evaluation.status, strings))
    DetailConflictsSection(evaluation.conflicts, zone)
    val url = evaluation.project?.let { IntraLinks.project(it.slug) }
    if (url != null) {
        IntraLinkRow(url = url, title = stringResource(R.string.open_project_on_intra), onOpenUrl = onOpenUrl)
    }
}
