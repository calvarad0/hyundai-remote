package dev.calvarado.tvremote

import android.widget.Toast
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.calvarado.tvremote.protocol.KeyAction
import dev.calvarado.tvremote.protocol.TvKey
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.launch

@Composable
fun RemoteScreen(state: UiState, viewModel: RemoteViewModel) {
    var typing by rememberSaveable { mutableStateOf(false) }
    var editingApps by rememberSaveable { mutableStateOf(false) }

    val context = LocalContext.current
    val appFailedText = stringResource(R.string.app_failed)
    LaunchedEffect(state.appFailed) {
        if (state.appFailed) {
            Toast.makeText(context, appFailedText, Toast.LENGTH_LONG).show()
            viewModel.appFailureShown()
        }
    }

    val voiceFailedText = stringResource(R.string.voice_failed)
    LaunchedEffect(state.voiceFailed) {
        if (state.voiceFailed) {
            Toast.makeText(context, voiceFailedText, Toast.LENGTH_LONG).show()
            viewModel.voiceFailureShown()
        }
    }

    @Composable
    fun Key(key: TvKey, @StringRes label: Int, @DrawableRes icon: Int, modifier: Modifier = Modifier, size: Dp = 64.dp) =
        RemoteButton(
            label = stringResource(label),
            enabled = state.canPress,
            onAction = { viewModel.press(key, it) },
            modifier = modifier.size(size),
        ) { Icon(painterResource(icon), contentDescription = null, Modifier.size(28.dp)) }

    // Infrared cannot open apps, so there is nothing beside the remote.
    val pager = rememberPagerState { if (state.infrared) 1 else 2 }
    val scope = rememberCoroutineScope()

    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        Row(
            Modifier.fillMaxWidth().padding(start = 24.dp, top = 16.dp, end = 24.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    state.paired?.name ?: stringResource(R.string.mode_infrared),
                    style = MaterialTheme.typography.titleLarge,
                )
                Text(stringResource(statusText(state)), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Key(TvKey.POWER, R.string.key_power, R.drawable.ic_power)
        }

        FlowRow(
            Modifier.fillMaxWidth().padding(horizontal = 24.dp),
            Arrangement.spacedBy(8.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            if (state.hasInfrared) {
                FilterChip(
                    selected = state.infrared,
                    onClick = { viewModel.setInfrared(!state.infrared) },
                    label = { Text(stringResource(R.string.mode_infrared)) },
                )
            }
            // A TV that forgot this phone and one that dropped the connection can look the same: offer both ways out.
            if (!state.infrared && (state.connection == Connection.LOST || state.connection == Connection.UNPAIRED)) {
                TextButton(onClick = viewModel::connect) { Text(stringResource(R.string.reconnect)) }
                TextButton(onClick = viewModel::forgetTv) { Text(stringResource(R.string.pair_again)) }
            }
            if (state.paired != null) {
                TextButton(onClick = viewModel::changeTv) { Text(stringResource(R.string.change_tv)) }
            }
        }

        if (!state.infrared) {
            PrimaryTabRow(selectedTabIndex = pager.currentPage) {
                listOf(R.string.tab_remote, R.string.apps).forEachIndexed { page, title ->
                    Tab(
                        selected = pager.currentPage == page,
                        onClick = { scope.launch { pager.animateScrollToPage(page) } },
                        // Leaving the remote would take the voice button away while it is in use.
                        enabled = !state.listening,
                        text = { Text(stringResource(title)) },
                    )
                }
            }
        }

        HorizontalPager(
            state = pager,
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.Top,
            userScrollEnabled = !state.listening && !state.infrared,
        ) { page ->
            if (page == 0) {
                Column(
                    Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 24.dp, vertical = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Box(
                        Modifier
                            .size(272.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surfaceContainer)
                            .padding(8.dp),
                    ) {
                        Key(TvKey.UP, R.string.key_up, R.drawable.ic_up, Modifier.align(Alignment.TopCenter), 76.dp)
                        Key(TvKey.LEFT, R.string.key_left, R.drawable.ic_left, Modifier.align(Alignment.CenterStart), 76.dp)
                        Key(TvKey.RIGHT, R.string.key_right, R.drawable.ic_right, Modifier.align(Alignment.CenterEnd), 76.dp)
                        Key(TvKey.DOWN, R.string.key_down, R.drawable.ic_down, Modifier.align(Alignment.BottomCenter), 76.dp)
                        RemoteButton(
                            label = stringResource(R.string.key_ok),
                            enabled = state.canPress,
                            onAction = { viewModel.press(TvKey.OK, it) },
                            modifier = Modifier
                                .align(Alignment.Center)
                                .size(88.dp),
                            color = MaterialTheme.colorScheme.primary,
                        ) {
                            Text(
                                stringResource(R.string.key_ok),
                                color = MaterialTheme.colorScheme.onPrimary,
                                style = MaterialTheme.typography.titleLarge,
                            )
                        }
                    }

                    Row(Modifier.widthIn(max = 320.dp).fillMaxWidth(), Arrangement.SpaceBetween) {
                        Key(TvKey.BACK, R.string.key_back, R.drawable.ic_back)
                        Key(TvKey.HOME, R.string.key_home, R.drawable.ic_home)
                        // Infrared cannot carry audio.
                        if (!state.infrared) {
                            VoiceButton(
                                enabled = state.online && state.tv.voice,
                                listening = state.listening,
                                onStart = viewModel::startTalking,
                                onStop = viewModel::stopTalking,
                                modifier = Modifier.size(64.dp),
                            )
                        }
                        Key(TvKey.MUTE, R.string.key_mute, R.drawable.ic_mute)
                    }

                    Row(Modifier.widthIn(max = 320.dp).fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                        Key(TvKey.VOLUME_DOWN, R.string.key_volume_down, R.drawable.ic_minus)
                        Text(
                            when {
                                !state.online || state.tv.maxVolume == 0 -> stringResource(R.string.volume)
                                state.tv.muted -> stringResource(R.string.volume_muted)
                                else -> stringResource(R.string.volume_level, state.tv.volume)
                            },
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Key(TvKey.VOLUME_UP, R.string.key_volume_up, R.drawable.ic_plus)
                    }

                    // Infrared only carries button presses.
                    if (!state.infrared) {
                        FilledTonalButton(onClick = { typing = true }, Modifier.fillMaxWidth(), enabled = state.online) {
                            Text(stringResource(R.string.keyboard))
                        }
                    }
                }
            } else {
                AppsPage(
                    apps = state.apps,
                    enabled = state.online,
                    onOpen = { viewModel.openApp(it.link) },
                    onEdit = { editingApps = true },
                )
            }
        }
    }

    if (editingApps) {
        AppsDialog(
            apps = state.apps,
            onShow = viewModel::showApp,
            onAdd = viewModel::addApp,
            onDismiss = { editingApps = false },
        )
    }

    if (typing) {
        TypingDialog(
            fieldText = state.tv.textField?.text,
            onSend = {
                viewModel.sendText(it)
                typing = false
            },
            onDismiss = { typing = false },
        )
    }
}

@StringRes
private fun statusText(state: UiState): Int = when {
    state.infrared -> R.string.status_infrared
    state.listening -> R.string.status_listening
    state.connection == Connection.LOST -> R.string.status_lost
    state.connection == Connection.UNPAIRED -> R.string.status_unpaired
    !state.online -> R.string.status_connecting
    state.tv.on -> R.string.status_on
    else -> R.string.status_off
}

/** Long enough to tell a swipe from a press, too short to notice. */
private const val SWIPE_MS = 80L

/** Sends the press and the release apart, so that holding a button does on the TV what holding it on its remote does. */
@Composable
private fun RemoteButton(
    label: String,
    enabled: Boolean,
    onAction: (KeyAction) -> Unit,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    content: @Composable () -> Unit,
) {
    var pressed by remember { mutableStateOf(false) }
    val action by rememberUpdatedState(onAction)
    val gestures = if (!enabled) {
        Modifier
    } else {
        Modifier.pointerInput(Unit) {
            detectTapGestures(
                onPress = {
                    pressed = true
                    try {
                        // A swipe to the other page that starts on a button must not press it.
                        val released = withTimeoutOrNull(SWIPE_MS) { tryAwaitRelease() }
                        if (released == true) {
                            action(KeyAction.PRESS)
                        } else if (released == null) {
                            action(KeyAction.DOWN)
                            try {
                                awaitRelease()
                            } finally {
                                action(KeyAction.UP)
                            }
                        }
                    } finally {
                        pressed = false
                    }
                },
            )
        }
    }
    Box(
        modifier
            .semantics(mergeDescendants = true) {
                role = Role.Button
                contentDescription = label
                if (enabled) {
                    onClick {
                        action(KeyAction.PRESS)
                        true
                    }
                } else {
                    disabled()
                }
            }
            .alpha(if (enabled) 1f else 0.38f)
            .clip(CircleShape)
            .background(color)
            .background(if (pressed) Color.White.copy(alpha = 0.25f) else Color.Transparent)
            .then(gestures),
        contentAlignment = Alignment.Center,
    ) { content() }
}

@Composable
private fun TypingDialog(fieldText: String?, onSend: (String) -> Unit, onDismiss: () -> Unit) {
    var text by rememberSaveable { mutableStateOf(fieldText.orEmpty()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.keyboard)) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                label = { Text(stringResource(R.string.keyboard_text)) },
                supportingText = if (fieldText == null) {
                    { Text(stringResource(R.string.keyboard_no_field)) }
                } else {
                    null
                },
                singleLine = true,
            )
        },
        confirmButton = {
            TextButton(onClick = { onSend(text) }, enabled = text.isNotEmpty() || fieldText != null) {
                Text(stringResource(R.string.keyboard_send))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
