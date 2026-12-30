package dev.calvarado.tvremote

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties

@Composable
fun AppsDialog(
    apps: List<TvApp>,
    onShow: (TvApp, Boolean) -> Unit,
    onAdd: (name: String, link: String) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by rememberSaveable { mutableStateOf("") }
    var link by rememberSaveable { mutableStateOf("") }
    val complete = name.isNotBlank() && link.isNotBlank()
    fun add() {
        onAdd(name, link)
        name = ""
        link = ""
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        // Keeps the Add button above the keyboard.
        modifier = Modifier.safeDrawingPadding(),
        properties = DialogProperties(decorFitsSystemWindows = false),
        title = { Text(stringResource(R.string.apps)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                for (app in appCatalogue) {
                    val shown = app in apps
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .toggleable(shown, role = Role.Checkbox) { onShow(app, it) },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(checked = shown, onCheckedChange = null)
                        Box(Modifier.padding(horizontal = 12.dp)) { AppIcon(app, 32.dp) }
                        Text(app.name)
                    }
                }
                for (app in apps - appCatalogue.toSet()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        AppIcon(app, 32.dp)
                        Column(Modifier.weight(1f).padding(start = 12.dp)) {
                            Text(app.name)
                            Text(app.link)
                        }
                        TextButton(onClick = { onShow(app, false) }) { Text(stringResource(R.string.app_remove)) }
                    }
                }
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
                    label = { Text(stringResource(R.string.app_name_field)) },
                    singleLine = true,
                )
                OutlinedTextField(
                    value = link,
                    onValueChange = { link = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(stringResource(R.string.app_link_field)) },
                    supportingText = { Text(stringResource(R.string.app_link_help)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions { if (complete) add() },
                    singleLine = true,
                )
                TextButton(
                    onClick = ::add,
                    modifier = Modifier.align(Alignment.End),
                    enabled = complete,
                ) { Text(stringResource(R.string.app_add)) }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.done)) } },
    )
}
