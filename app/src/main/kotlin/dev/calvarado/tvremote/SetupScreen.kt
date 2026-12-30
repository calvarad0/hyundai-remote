package dev.calvarado.tvremote

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp

@Composable
fun SetupScreen(state: UiState, viewModel: RemoteViewModel) {
    Column(
        Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(stringResource(R.string.setup_title), style = MaterialTheme.typography.headlineMedium)
        Text(stringResource(R.string.setup_searching), color = MaterialTheme.colorScheme.onSurfaceVariant)
        LinearProgressIndicator(Modifier.fillMaxWidth())

        state.pairingFailed?.let {
            Text(stringResource(R.string.setup_failed, it.name), color = MaterialTheme.colorScheme.error)
        }
        for (tv in state.found) {
            Button(onClick = { viewModel.choose(tv) }, Modifier.fillMaxWidth()) {
                Column(Modifier.padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(tv.name, style = MaterialTheme.typography.titleMedium)
                    Text(tv.host, style = MaterialTheme.typography.bodySmall)
                }
            }
        }

        var address by rememberSaveable { mutableStateOf("") }
        Row(
            Modifier.padding(top = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedTextField(
                value = address,
                onValueChange = { address = it.trim() },
                modifier = Modifier.weight(1f),
                label = { Text(stringResource(R.string.setup_address)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                singleLine = true,
            )
            TextButton(onClick = { viewModel.choose(FoundTv(address, address)) }, enabled = address.isNotEmpty()) {
                Text(stringResource(R.string.setup_connect))
            }
        }
        if (state.hasInfrared) {
            TextButton(onClick = { viewModel.setInfrared(true) }) {
                Text(stringResource(R.string.setup_infrared))
            }
        }
    }
    state.pairing?.let { PairingDialog(it, viewModel) }
}

@Composable
private fun PairingDialog(pairing: Pairing, viewModel: RemoteViewModel) {
    var code by rememberSaveable { mutableStateOf("") }
    val waiting = pairing.step == PairingStep.WAITING
    AlertDialog(
        // A tap outside must not throw away the code the TV is showing.
        onDismissRequest = {},
        title = { Text(stringResource(R.string.pairing_title, pairing.tv.name)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (waiting) {
                    Text(stringResource(R.string.pairing_connecting))
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                } else {
                    val wrong = pairing.step == PairingStep.WRONG_CODE
                    OutlinedTextField(
                        value = code,
                        onValueChange = { code = it.trim().uppercase().take(6) },
                        label = { Text(stringResource(R.string.pairing_code)) },
                        isError = wrong,
                        supportingText = if (wrong) {
                            { Text(stringResource(R.string.pairing_wrong)) }
                        } else {
                            null
                        },
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.Characters,
                            autoCorrectEnabled = false,
                            keyboardType = KeyboardType.Ascii,
                        ),
                        singleLine = true,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { viewModel.confirmCode(code) }, enabled = !waiting && code.length == 6) {
                Text(stringResource(R.string.pairing_confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = viewModel::cancelPairing) { Text(stringResource(R.string.cancel)) }
        },
    )
}
