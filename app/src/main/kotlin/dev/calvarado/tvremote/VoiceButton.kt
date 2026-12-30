package dev.calvarado.tvremote

import android.Manifest
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp

/** Held to talk. An accessibility click cannot be held, so it starts and then stops. */
@Composable
fun VoiceButton(
    enabled: Boolean,
    listening: Boolean,
    onStart: () -> Unit,
    onStop: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val deniedText = stringResource(R.string.voice_denied)
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (!granted) Toast.makeText(context, deniedText, Toast.LENGTH_LONG).show()
    }
    // The press that asks for the permission records nothing.
    val start by rememberUpdatedState {
        if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            onStart()
        } else {
            permission.launch(Manifest.permission.RECORD_AUDIO)
        }
    }
    val stop by rememberUpdatedState(onStop)
    val label = stringResource(R.string.key_voice)
    val listeningText = stringResource(R.string.status_listening)
    // Consumes the whole touch, so that a finger drifting while talking does not scroll and end the recording.
    val gestures = if (!enabled) {
        Modifier
    } else {
        Modifier.pointerInput(Unit) {
            awaitEachGesture {
                awaitFirstDown().consume()
                start()
                try {
                    do {
                        val changes = awaitPointerEvent().changes
                        changes.forEach { it.consume() }
                    } while (changes.any { it.pressed })
                } finally {
                    stop()
                }
            }
        }
    }
    Box(
        modifier
            .semantics(mergeDescendants = true) {
                role = Role.Button
                contentDescription = label
                if (listening) stateDescription = listeningText
                if (enabled) {
                    onClick {
                        if (listening) stop() else start()
                        true
                    }
                } else {
                    disabled()
                }
            }
            .alpha(if (enabled) 1f else 0.38f)
            .clip(CircleShape)
            .background(
                if (listening) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.surfaceContainerHigh,
            )
            .then(gestures),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painterResource(R.drawable.ic_mic),
            contentDescription = null,
            Modifier.size(28.dp),
            tint = if (listening) MaterialTheme.colorScheme.onError else MaterialTheme.colorScheme.onSurface,
        )
    }
}
