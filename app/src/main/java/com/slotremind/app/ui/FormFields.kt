package com.slotremind.app.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp

/*
 * The pieces of an editor's form (docs/app-android.md §3.2): what iOS's `Form` rows are. The class editor, the
 * timetable editor and the event editor share them. What is wrong comes in as the words to show; which words is
 * the form's own business (`FormIssue`).
 */

/** One line that says what is wrong, under the field or the cell it is about, or over the form. */
@Composable
fun FormIssueLine(message: String, modifier: Modifier = Modifier) {
    Text(
        text = message,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.error,
        modifier = modifier.padding(horizontal = 16.dp, vertical = 2.dp).testTag("form.issue"),
    )
}

/** The lines over a form: what went wrong that belongs to no field. Nothing when there is none. */
@Composable
fun FormGeneralIssues(messages: List<String>, modifier: Modifier = Modifier) {
    if (messages.isEmpty()) return
    Column(modifier = modifier.padding(top = 8.dp)) {
        for (message in messages) {
            FormIssueLine(message)
        }
    }
}

/**
 * A text field of a form with what is wrong under it: outlined, across the row. A title is one line and moves on
 * with the keyboard's action; notes take several lines.
 */
@Composable
fun FormTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    issue: String? = null,
    enabled: Boolean = true,
    isMultiline: Boolean = false,
    tag: String? = null,
) {
    Column(modifier = modifier.padding(FormRowPadding)) {
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            label = { Text(label) },
            enabled = enabled,
            isError = issue != null,
            singleLine = !isMultiline,
            minLines = if (isMultiline) NOTES_MIN_LINES else 1,
            maxLines = if (isMultiline) NOTES_MAX_LINES else 1,
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Sentences,
                imeAction = if (isMultiline) ImeAction.Default else ImeAction.Done,
            ),
            modifier = Modifier.fillMaxWidth().then(if (tag != null) Modifier.testTag(tag) else Modifier),
        )
    }
    if (issue != null) FormIssueLine(issue)
}

private const val NOTES_MIN_LINES = 2
private const val NOTES_MAX_LINES = 8

/**
 * A value of a form that a dialog picks — a day, a time — as the button that opens it: outlined, as wide as what
 * it says. `description` is what TalkBack reads instead of the bare value ("Start, 9:00 AM").
 */
@Composable
fun PickerButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    description: String? = null,
) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        contentPadding = PickerButtonPadding,
        modifier = if (description != null) modifier.semantics { contentDescription = description } else modifier,
    ) {
        Text(text, maxLines = 1)
    }
}

/** Narrower than a button's own: a cell's row holds three of these at 360 dp. */
val PickerButtonPadding = PaddingValues(horizontal = 12.dp, vertical = ButtonDefaults.ContentPadding.calculateTopPadding())

/** The button at the foot of an editor that deletes what it is open on, in the error colour; the editor asks before it does. */
@Composable
fun FormDeleteButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, tag: String? = null) {
    TextButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.padding(horizontal = 4.dp, vertical = 8.dp).then(if (tag != null) Modifier.testTag(tag) else Modifier),
    ) {
        Text(label, color = if (enabled) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/**
 * The parts of a form something can be said at, so that the form can scroll to the first of them when a save has
 * failed — the line may be off the screen (docs/app-ios.md §4). A part marks itself with [formPlace]; the keys are
 * the pure `Place` values of the form's errors.
 */
class FormPlaces {
    private val requesters = mutableMapOf<Any, BringIntoViewRequester>()

    fun requester(place: Any): BringIntoViewRequester = requesters.getOrPut(place) { BringIntoViewRequester() }

    /** Scrolls the form until `place` shows, a frame later: the row that says what is wrong has to be laid out first. */
    suspend fun show(place: Any) {
        val requester = requesters[place] ?: return
        withFrameNanos {}
        requester.bringIntoView()
    }
}

/** Marks this part of a form as `place` (see [FormPlaces]). */
fun Modifier.formPlace(places: FormPlaces, place: Any): Modifier = bringIntoViewRequester(places.requester(place))

/** A section of a form: its title, then its rows. */
@Composable
fun FormSection(title: String, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier = modifier) {
        SectionHeader(title)
        content()
    }
}
