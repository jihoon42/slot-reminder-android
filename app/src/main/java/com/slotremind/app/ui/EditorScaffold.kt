package com.slotremind.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import com.slotremind.app.R
import com.slotremind.app.ui.theme.AppIcons
import com.slotremind.app.ui.theme.SlotRemindTheme

/**
 * How an editor's dialog fills the screen (docs/app-android.md §3.2): as wide as the window and drawn to its edges,
 * the insets left to the scaffold inside.
 */
val FullScreenDialogProperties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)

/**
 * The frame of an editor (docs/app-android.md §3.2): Material's full-screen dialog — a close button at the start
 * of the bar, "Save" at its end, the form scrolling under it and staying clear of the keyboard. What iOS does with
 * a sheet, "Cancel" and "Save".
 *
 * Closing asks first when there is something to lose: the close button and back both put up "Discard your
 * changes?". While the editor is busy with the server neither does anything, and a spinner stands where "Save" was.
 *
 * @param hasChanges whether closing would throw something away; an editor that never asks passes false.
 * @param onClose closes the editor: nothing is asked any more.
 * @param saveTag the test tag of "Save".
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditorScaffold(
    title: String,
    isBusy: Boolean,
    hasChanges: Boolean,
    onClose: () -> Unit,
    onSave: () -> Unit,
    saveTag: String,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    var isConfirmingDiscard by rememberSaveable { mutableStateOf(false) }

    fun cancel() {
        when {
            isBusy -> Unit
            hasChanges -> isConfirmingDiscard = true
            else -> onClose()
        }
    }

    DialogWindowAppearance()
    // Back closes an untouched editor by itself (and the gesture previews it); it is taken over only to ask or to wait.
    // A lambda, not `::cancel`: references to a local function are equal whatever they captured, and what keeps
    // "the latest callback" (`rememberUpdatedState`, inside `BackHandler`) would keep the first one.
    BackHandler(enabled = hasChanges || isBusy, onBack = { cancel() })
    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = {
                    Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.semantics { heading() })
                },
                navigationIcon = {
                    IconButton(onClick = { cancel() }, enabled = !isBusy, modifier = Modifier.testTag("editor.close")) {
                        Icon(AppIcons.close, contentDescription = stringResource(R.string.close))
                    }
                },
                actions = {
                    if (isBusy) {
                        CircularProgressIndicator(modifier = Modifier.padding(horizontal = 16.dp).size(24.dp))
                    } else {
                        TextButton(onClick = onSave, modifier = Modifier.testTag(saveTag)) {
                            Text(stringResource(R.string.save))
                        }
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .consumeWindowInsets(padding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(bottom = 24.dp),
            content = content,
        )
    }
    if (isConfirmingDiscard) {
        AlertDialog(
            onDismissRequest = { isConfirmingDiscard = false },
            title = { Text(stringResource(R.string.discard_your_changes)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        isConfirmingDiscard = false
                        onClose()
                    },
                    modifier = Modifier.testTag("editor.discard"),
                ) {
                    Text(stringResource(R.string.discard_changes), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { isConfirmingDiscard = false }) { Text(stringResource(R.string.keep_editing)) }
            },
        )
    }
}

/**
 * A full-screen dialog is a window of its own: it does not dim what it covers entirely, and its status and
 * navigation bar icons follow the theme as the activity's do — a dialog's default is light icons, which a light
 * surface drawn under the bars would hide. Nothing to do outside a dialog (a preview). Every full-screen dialog
 * destination calls it: the editors through [EditorScaffold], the feed sheet on its own.
 */
@Composable
fun DialogWindowAppearance() {
    val view = LocalView.current
    val window = (view.parent as? DialogWindowProvider)?.window ?: return
    val isDark = SlotRemindTheme.tokens.isDark
    SideEffect {
        window.setDimAmount(0f)
        WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = !isDark
            isAppearanceLightNavigationBars = !isDark
        }
    }
}

/** The padding of a form's rows: the screen's 16 dp gutter (design.md §4.3). */
val FormRowPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp)
