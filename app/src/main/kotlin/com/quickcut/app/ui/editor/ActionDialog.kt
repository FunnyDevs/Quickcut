package com.quickcut.app.ui.editor

import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.pluralStringResource
import com.quickcut.app.R
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.*
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.quickcut.app.ui.theme.Muted
import com.quickcut.data.ScreenService
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.quickcut.domain.model.Action
import com.quickcut.domain.model.ActionType
import com.quickcut.domain.model.Option
import com.quickcut.domain.model.options
import com.quickcut.domain.model.storedLabel

/** Everything that can be set on one action. [earlier] are the results available to it, id to name. */
@Composable
fun ActionDialog(
    action: Action,
    earlier: Map<String, String>,
    names: Map<String, String>,
    onDismiss: () -> Unit,
    onSave: (Action) -> Unit,
) {
    // The unlock code is only shown or changed by its owner: fingerprint, or the phone's own PIN.
    val authenticate = rememberAuthGate()
    var allowed by rememberSaveable { mutableStateOf(action.type != ActionType.UNLOCK) }
    if (!allowed) {
        LaunchedEffect(Unit) { authenticate({ allowed = true }, onDismiss) }
        return
    }
    ActionDialogContent(action, earlier, names, onDismiss, onSave)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ActionDialogContent(
    action: Action,
    earlier: Map<String, String>,
    names: Map<String, String>,
    onDismiss: () -> Unit,
    onSave: (Action) -> Unit,
) {
    val style = action.type.style
    var text by rememberSaveable(stateSaver = TextFieldValue.Saver) {
        val shown = action.param.showReferences(names)
        mutableStateOf(TextFieldValue(shown, TextRange(shown.length)))
    }
    var option by rememberSaveable { mutableStateOf(action.option) }
    var source by rememberSaveable { mutableStateOf(action.source) }
    // Places and contacts are picked, not typed: they are kept as they are stored.
    var picked by rememberSaveable { mutableStateOf(action.param) }
    val picks = action.type == ActionType.TRAVEL_TIME || action.type == ActionType.SEND_MESSAGE
    val hasText = !picks && style.paramLabel != null && !(action.type == ActionType.IF && option == Option.NOT_EMPTY)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(style.title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (action.type.actsOnScreen) ScreenAccessHint()
                if (style.usesInput && earlier.isNotEmpty()) {
                    Text(stringResource(if (action.type == ActionType.IF) R.string.dlg_check else R.string.dlg_use_result), fontWeight = FontWeight.Bold)
                    Choice(stringResource(R.string.dlg_previous), source == null) { source = null }
                    earlier.forEach { (id, name) -> Choice(name, source == id) { source = id } }
                }
                if (action.type == ActionType.TRAVEL_TIME) {
                    PlacePicker(picked.storedLabel, onPick = { picked = it.stored })
                }
                if (action.type == ActionType.SEND_MESSAGE) ContactPicker(picked, onPick = { picked = it })
                if (action.type.options.isNotEmpty()) {
                    action.type.options.forEach { Choice(stringResource(it.label), option == it) { option = it } }
                }
                if (hasText) {
                    val multiline = action.type == ActionType.WEB_REQUEST || action.type == ActionType.SEND_INTENT
                    val lock = action.type == ActionType.UNLOCK
                    if (lock && option == Option.LOCK_PATTERN) {
                        Text(stringResource(R.string.dlg_draw_pattern), color = Muted)
                        PatternGrid(text.text) { text = TextFieldValue(it, TextRange(it.length)) }
                    } else if (!(lock && option == Option.LOCK_SWIPE)) OutlinedTextField(
                        text, { text = it }, label = { Text(style.paramLabel?.let { stringResource(it) }.orEmpty()) },
                        minLines = if (multiline) 5 else 1,
                        visualTransformation = if (action.type == ActionType.UNLOCK) PasswordVisualTransformation() else VisualTransformation.None,
                        keyboardOptions = if (action.type == ActionType.UNLOCK) {
                            KeyboardOptions(keyboardType = KeyboardType.NumberPassword)
                        } else if (multiline) {
                            KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false, keyboardType = KeyboardType.Uri)
                        } else KeyboardOptions.Default,
                    )
                    if (action.type == ActionType.WEB_REQUEST) {
                        Text(
                            stringResource(R.string.dlg_web_help),
                            color = Muted,
                        )
                    }
                    if (action.type == ActionType.SEND_INTENT) {
                        Text(
                            stringResource(R.string.dlg_intent_help),
                            color = Muted,
                        )
                    }
                    if (earlier.isNotEmpty() && action.type != ActionType.REPEAT) {
                        Text(stringResource(R.string.dlg_insert_result))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            earlier.values.forEach { name ->
                                AssistChip(
                                    onClick = {
                                        val token = "[$name]"
                                        val updated = text.text.replaceRange(text.selection.min, text.selection.max, token)
                                        text = TextFieldValue(updated, TextRange(text.selection.min + token.length))
                                    },
                                    label = { Text(name) },
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val param = if (picks) picked else text.text.storeReferences(earlier)
                    onSave(action.copy(param = param, option = option, source = source))
                },
            ) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun Choice(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().selectable(selected = selected, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null, modifier = Modifier.padding(vertical = 10.dp, horizontal = 4.dp))
        Text(label)
    }
}

private val ActionType.actsOnScreen
    get() = this in setOf(
        ActionType.TAP, ActionType.TYPE_IN_FIELD, ActionType.SCROLL, ActionType.PRESS_KEY, ActionType.WAIT_FOR,
        ActionType.UNLOCK, ActionType.LOCK_SCREEN,
    )

/** These actions work through the accessibility service, which only the user can switch on. */
@Composable
private fun ScreenAccessHint() {
    val context = LocalContext.current
    var enabled by remember { mutableStateOf(ScreenService.isEnabled(context)) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) enabled = ScreenService.isEnabled(context)
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    if (enabled) {
        Text(stringResource(R.string.dlg_access_on, stringResource(R.string.notif_stop)), color = Muted)
    } else {
        Text(stringResource(R.string.rec_dlg_needs_access, stringResource(R.string.app_name)), color = Muted)
        OutlinedButton(onClick = {
            context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }) { Text(stringResource(R.string.open_settings)) }
    }
}


/**
 * A 3x3 grid of dots to draw the pattern on. It is kept as the numbers of the dots, 1 to 9, left to right and top to
 * bottom, in the order the finger went through them; drawing again starts over.
 */
@Composable
private fun PatternGrid(value: String, onChange: (String) -> Unit) {
    val current by rememberUpdatedState(value)
    val dots = value.filter { it.isDigit() }.map { it - '0' }
    var finger by remember { mutableStateOf<androidx.compose.ui.geometry.Offset?>(null) }
    var side by remember { mutableStateOf(0f) }
    fun center(dot: Int) = androidx.compose.ui.geometry.Offset(
        side * (2 * ((dot - 1) % 3) + 1) / 6, side * (2 * ((dot - 1) / 3) + 1) / 6,
    )
    fun dotAt(point: androidx.compose.ui.geometry.Offset): Int? =
        (1..9).firstOrNull { (center(it) - point).getDistance() < side / 6 }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
    Box(
        Modifier
            .size(240.dp)
            .onSizeChanged { side = it.width.toFloat() }
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = { start ->
                        finger = start
                        onChange(dotAt(start)?.toString().orEmpty())
                    },
                    onDrag = { change, _ ->
                        finger = change.position
                        val dot = dotAt(change.position)
                        val sofar = current.filter { it.isDigit() }
                        if (dot != null && dot.toString() !in sofar.map { it.toString() }) onChange(sofar + dot)
                    },
                    onDragEnd = { finger = null },
                    onDragCancel = { finger = null },
                )
            },
    ) {
        androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
            val ink = androidx.compose.ui.graphics.Color(0xFF2196F3)
            for (index in 0 until dots.size - 1) {
                drawLine(ink, center(dots[index]), center(dots[index + 1]), strokeWidth = 8.dp.toPx())
            }
            val end = finger
            if (dots.isNotEmpty() && end != null) drawLine(ink, center(dots.last()), end, strokeWidth = 8.dp.toPx())
            for (dot in 1..9) {
                val on = dot in dots
                drawCircle(if (on) ink else androidx.compose.ui.graphics.Color.Gray, if (on) 14.dp.toPx() else 9.dp.toPx(), center(dot))
            }
        }
    }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(if (dots.isEmpty()) stringResource(R.string.dlg_no_pattern) else pluralStringResource(R.plurals.dlg_dots, dots.size, dots.size), color = Muted, modifier = Modifier.weight(1f))
        TextButton(onClick = { onChange("") }, enabled = dots.isNotEmpty()) { Text(stringResource(R.string.dlg_clear)) }
    }
}
