package com.coparently.app.presentation.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.coparently.app.presentation.theme.Spacing
import com.coparently.app.resources.Res
import com.coparently.app.resources.common_add
import com.coparently.app.resources.event_cancel
import com.coparently.app.resources.event_type_icon_none
import com.coparently.app.resources.event_type_new_icon
import com.coparently.app.resources.event_type_new_name
import com.coparently.app.resources.event_type_new_title
import org.jetbrains.compose.resources.stringResource

/**
 * Asks for a new event type of the parent's own: its name and, from [EventTypeIcons.CHOICES], its
 * icon (tester notes, 2 December 2026: a type such as "Work" could not be added from the event
 * form). A Compose dialog on both platforms, since it carries content (design refresh item 1).
 *
 * @param onAdd Called with the typed name and the chosen icon, or null for none.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NewEventTypeDialog(onDismiss: () -> Unit, onAdd: (name: String, icon: String?) -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    var icon by rememberSaveable { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.event_type_new_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.M)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(Res.string.event_type_new_name)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    text = stringResource(Res.string.event_type_new_icon),
                    style = MaterialTheme.typography.titleSmall
                )
                val noIcon = stringResource(Res.string.event_type_icon_none)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(Spacing.XS),
                    verticalArrangement = Arrangement.spacedBy(Spacing.XS)
                ) {
                    FilterChip(
                        selected = icon == null,
                        onClick = { icon = null },
                        label = { Text(noIcon) }
                    )
                    EventTypeIcons.CHOICES.forEach { choice ->
                        FilterChip(
                            selected = icon == choice,
                            onClick = { icon = choice },
                            label = { Text(choice) },
                            modifier = Modifier.semantics { contentDescription = choice }
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onAdd(name, icon) },
                enabled = CustomEventTypes.normalize(name).isNotBlank()
            ) {
                Text(stringResource(Res.string.common_add))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(Res.string.event_cancel))
            }
        }
    )
}
