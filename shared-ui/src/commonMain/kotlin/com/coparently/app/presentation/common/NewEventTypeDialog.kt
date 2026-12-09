package com.coparently.app.presentation.common

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.coparently.app.resources.Res
import com.coparently.app.resources.common_add
import com.coparently.app.resources.event_cancel
import com.coparently.app.resources.event_type_new_name
import com.coparently.app.resources.event_type_new_title
import org.jetbrains.compose.resources.stringResource

/**
 * Asks for the name of a new event type of the parent's own (tester notes, 2 December 2026: a type
 * such as "Work" could not be added from the event form). A Compose dialog on both platforms, since
 * it carries content (design refresh item 1). It offered an icon too until 9 December 2026, when
 * the owner removed the event-type icons.
 *
 * @param onAdd Called with the typed name.
 */
@Composable
fun NewEventTypeDialog(onDismiss: () -> Unit, onAdd: (name: String) -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.event_type_new_title)) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text(stringResource(Res.string.event_type_new_name)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            TextButton(
                onClick = { onAdd(name) },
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
