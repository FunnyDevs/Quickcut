package com.quickcut.app.ui.editor

import androidx.compose.ui.res.stringResource
import com.quickcut.app.R
import com.quickcut.data.userText
import android.widget.Toast
import androidx.compose.ui.platform.LocalContext
import com.quickcut.app.pinToHome
import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.zIndex
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import com.quickcut.domain.model.ConditionKind
import com.quickcut.domain.model.InstalledApp
import com.quickcut.domain.model.blockEnd
import com.quickcut.domain.model.checks
import com.quickcut.app.ui.theme.*
import com.quickcut.domain.model.Action
import com.quickcut.domain.model.Glyph
import com.quickcut.domain.model.Tint
import com.quickcut.domain.model.ActionType
import com.quickcut.domain.model.Option
import com.quickcut.domain.model.depths
import com.quickcut.domain.model.options
import com.quickcut.domain.model.storedLabel
import com.quickcut.domain.model.Shortcut
import com.quickcut.domain.usecase.RunState

private fun permissionsFor(shortcut: Shortcut): Array<String> = buildList {
    val conditions = shortcut.actions.filter { it.type == ActionType.IF }.flatMap { it.checks }
    if (Build.VERSION.SDK_INT >= 31 && conditions.any { it.kind == ConditionKind.BLUETOOTH }) add(Manifest.permission.BLUETOOTH_CONNECT)
    if (shortcut.actions.any { it.type == ActionType.LOCATION } || conditions.any { it.kind == ConditionKind.WIFI && it.value.isNotBlank() }) {
        add(Manifest.permission.ACCESS_COARSE_LOCATION)
        add(Manifest.permission.ACCESS_FINE_LOCATION)
    }
    if (Build.VERSION.SDK_INT >= 33 && shortcut.actions.any { it.type == ActionType.NOTIFICATION }) {
        add(Manifest.permission.POST_NOTIFICATIONS)
    }
}.toTypedArray()

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditorScreen(onBack: () -> Unit, viewModel: EditorViewModel = hiltViewModel()) {
    val shortcut by viewModel.shortcut.collectAsStateWithLifecycle()
    val run by viewModel.run.collectAsStateWithLifecycle()
    val apps by viewModel.apps.collectAsStateWithLifecycle()
    var showCatalog by rememberSaveable { mutableStateOf(false) }
    var styling by rememberSaveable { mutableStateOf(false) }
    var recording by rememberSaveable { mutableStateOf(false) }
    val question by viewModel.question.collectAsStateWithLifecycle()
    var renaming by rememberSaveable { mutableStateOf(false) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    var editingId by rememberSaveable { mutableStateOf<String?>(null) }
    // Where the next action goes: before this marker of a block, or at the end.
    var insertBefore by rememberSaveable { mutableStateOf<String?>(null) }
    val current = shortcut ?: return

    // A denied permission surfaces as an error from the action that needs it.
    val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        viewModel.shortcut.value?.let(viewModel::play)
    }
    fun play() {
        val needed = permissionsFor(current)
        if (needed.isEmpty()) viewModel.play(current) else permissions.launch(needed)
    }
    LaunchedEffect(current.id) { if (viewModel.consumeAutoRun()) play() }
    val appContext = LocalContext.current
    val moveUpLabel = stringResource(R.string.move_up)
    val moveDownLabel = stringResource(R.string.move_down)

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.Back, contentDescription = stringResource(R.string.back)) }
            Box(
                Modifier.size(48.dp).clickable { styling = true },
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)).background(current.tint.color),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(current.glyph.icon, contentDescription = stringResource(R.string.editor_change_style), tint = Color.White,
                        modifier = Modifier.size(22.dp))
                }
            }
            Text(
                current.name,
                fontSize = 22.sp,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).clickable(onClickLabel = stringResource(R.string.rename)) { renaming = true }.padding(8.dp),
            )
            IconButton(onClick = { confirmDelete = true }) {
                Icon(Icons.Delete, contentDescription = stringResource(R.string.editor_delete), tint = Muted)
            }
        }
        // While dragging, the list is reordered locally; the new position is saved on release.
        val listState = rememberLazyListState()
        var actions by remember(current.actions) { mutableStateOf(current.actions) }
        var draggedId by remember { mutableStateOf<String?>(null) }
        var dragOffset by remember { mutableFloatStateOf(0f) }

        fun drag(delta: Float) {
            dragOffset += delta
            val items = listState.layoutInfo.visibleItemsInfo
            val dragged = items.find { it.key == draggedId } ?: return
            val center = dragged.offset + dragOffset + dragged.size / 2
            val target = items.find {
                it.key != draggedId && actions.any { a -> a.id == it.key } &&
                    center > it.offset && center < it.offset + it.size
            } ?: return
            // Swap only past the neighbour's middle, so cards of different height don't flicker.
            val middle = target.offset + target.size / 2
            if (if (target.index > dragged.index) center < middle else center > middle) return
            actions = actions.toMutableList().apply { add(target.index, removeAt(dragged.index)) }
            dragOffset += if (target.index > dragged.index) -target.size.toFloat()
            else (dragged.offset - target.offset).toFloat()
        }

        fun drop() {
            val id = draggedId ?: return
            val index = actions.indexOfFirst { it.id == id }
            draggedId = null
            dragOffset = 0f
            if (index != current.actions.indexOfFirst { it.id == id }) viewModel.move(id, index)
        }

        val depths = actions.depths()
        val names = actions.resultNames()
        // The blocks each row is inside of, to draw a line down their side.
        val open = actions.runningFold(emptyList<ActionType>()) { inside, action ->
            when (action.type) {
                ActionType.IF, ActionType.REPEAT -> inside + action.type
                ActionType.END_IF, ActionType.END_REPEAT -> inside.dropLast(1)
                else -> inside
            }
        }

        LazyColumn(
            Modifier.weight(1f),
            state = listState,
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
        ) {
            itemsIndexed(actions, key = { _, it -> it.id }) { index, action ->
                val state = run
                val active = (state is RunState.Running && state.index == index) ||
                    (state is RunState.Failed && state.index == index)
                val previous = actions.take(index).lastOrNull { it.type.output != null }?.id
                val inputName = names[action.source.takeIf { it in names } ?: previous]
                val dragged = action.id == draggedId
                val depth = depths.getOrElse(index) { 0 }
                val inside = open[index].take(depth)
                Column(
                    (if (dragged) Modifier.zIndex(1f).graphicsLayer { translationY = dragOffset }
                    else Modifier.animateItem()).blockRails(inside).padding(start = (depth * 20).dp),
                ) {
                    val marker = action.type == ActionType.ELSE || action.type == ActionType.END_IF || action.type == ActionType.END_REPEAT
                    if (marker) {
                        val block = if (action.type == ActionType.END_REPEAT) ActionType.REPEAT else ActionType.IF
                        Box(Modifier.blockRails(listOf(block)).padding(start = 20.dp, bottom = 8.dp)) {
                            AddHere { insertBefore = action.id; showCatalog = true }
                        }
                    }
                    val handle = Modifier
                        .pointerInput(action.id, current.actions) {
                            detectDragGestures(
                                onDragStart = { draggedId = action.id; dragOffset = 0f },
                                onDrag = { change, amount -> change.consume(); drag(amount.y) },
                                onDragEnd = ::drop,
                                onDragCancel = ::drop,
                            )
                        }
                        .semantics {
                            customActions = listOf(
                                CustomAccessibilityAction(moveUpLabel) { viewModel.move(action.id, index - 1); true },
                                CustomAccessibilityAction(moveDownLabel) { viewModel.move(action.id, index + 1); true },
                            )
                        }
                    when (action.type) {
                        ActionType.ELSE -> ElseDivider()
                        ActionType.END_IF, ActionType.END_REPEAT -> BlockEnd(action.type)
                        ActionType.IF -> IfCard(
                            action = action,
                            names = names,
                            apps = apps,
                            active = active || dragged,
                            dragHandle = handle,
                            onEdit = { editingId = action.id },
                            onRemove = { viewModel.remove(action.id) },
                        )
                        else -> ActionCard(
                            action = action,
                            inputName = inputName,
                            names = names,
                            appName = apps.find { it.id == action.param }?.label,
                            active = active || dragged,
                            dragHandle = handle,
                            onEdit = { editingId = action.id },
                            onRemove = { viewModel.remove(action.id) },
                        )
                    }
                    // Outside any block the steps are joined by a short line; inside, the side line already does.
                    if (open[index + 1].isEmpty()) Box(Modifier.padding(start = 29.dp).size(width = 3.dp, height = 14.dp).background(Line))
                    else Spacer(Modifier.height(8.dp))
                }
            }
            if (actions.isEmpty()) item { EmptyState(current.glyph, current.tint) }
            item {
                if (actions.isEmpty()) {
                    Button(
                        onClick = { insertBefore = null; showCatalog = true },
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier.fillMaxWidth().height(52.dp),
                    ) { Text(stringResource(R.string.editor_add_action), fontSize = 16.sp, fontWeight = FontWeight.Bold) }
                } else {
                    OutlinedButton(
                        onClick = { insertBefore = null; showCatalog = true },
                        shape = RoundedCornerShape(18.dp),
                        border = BorderStroke(2.dp, Outline),
                        modifier = Modifier.fillMaxWidth().height(52.dp),
                    ) { Text(stringResource(R.string.editor_add_action), fontSize = 16.sp, fontWeight = FontWeight.Bold) }
                }
                if (actions.isNotEmpty()) {
                    val context = LocalContext.current
                    TextButton(
                        onClick = {
                            if (!pinToHome(context, current)) {
                                Toast.makeText(context, context.getString(R.string.editor_home_not_allowed), Toast.LENGTH_SHORT).show()
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text(stringResource(R.string.editor_add_home)) }
                }
            }
        }
        if (actions.isNotEmpty()) Column(
            Modifier.background(Color.White).padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val status = when (val state = run) {
                null -> stringResource(R.string.editor_status_idle)
                is RunState.Running -> stringResource(R.string.editor_status_running, state.index + 1, state.total)
                is RunState.Done -> if (state.output.isBlank()) stringResource(R.string.editor_status_done) else stringResource(R.string.editor_status_done_with, state.output)
                is RunState.Failed -> state.error.userText(appContext)
            }
            Text(
                status,
                fontSize = 13.sp,
                color = Muted,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
            )
            Button(
                onClick = { play() },
                enabled = current.actions.isNotEmpty() && run !is RunState.Running,
                colors = ButtonDefaults.buttonColors(containerColor = Ink),
                modifier = Modifier.fillMaxWidth().height(52.dp),
            ) { Text(stringResource(R.string.run), fontSize = 16.sp, fontWeight = FontWeight.Bold) }
        }
    }

    if (showCatalog) {
        ModalBottomSheet(onDismissRequest = { showCatalog = false }) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, bottom = 24.dp)) {
                Text(stringResource(R.string.editor_add_action_title), fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
                Spacer(Modifier.height(8.dp))
                // A recording adds its steps at the end, so it is not offered inside a block.
                if (insertBefore == null) CatalogRow(RecordStyle, showDescription = true) { showCatalog = false; recording = true }
                CatalogGroup.entries.forEach { group ->
                    Text(
                        stringResource(group.label).uppercase(), fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Muted,
                        modifier = Modifier.padding(top = 16.dp, bottom = 2.dp),
                    )
                    ActionType.entries
                        .filter { it.group == group && it != ActionType.ELSE && it != ActionType.END_IF && it != ActionType.END_REPEAT }
                        .forEach { type -> CatalogRow(type.style) { showCatalog = false; viewModel.add(type, insertBefore) } }
                }
            }
        }
    }

    if (recording) {
        RecordDialog(onDismiss = { recording = false }, start = viewModel::startRecording)
    }
    if (styling) {
        StyleDialog(current.glyph, current.tint, onDismiss = { styling = false }) { glyph, tint ->
            viewModel.setStyle(glyph, tint)
        }
    }
    question?.let { asked ->
        key(asked) {
            TextDialog(asked.text, "", confirm = stringResource(R.string.ok), onDismiss = { asked.answer.complete(null) }) {
                asked.answer.complete(it)
            }
        }
    }
    if (renaming) {
        TextDialog(stringResource(R.string.name), current.name, onDismiss = { renaming = false }) { viewModel.rename(it) }
    }
    current.actions.find { it.id == editingId }?.let { action ->
        if (action.type == ActionType.OPEN_APP || action.type == ActionType.CLOSE_APP) {
            AppPickerDialog(apps, onDismiss = { editingId = null }) {
                viewModel.configure(action.copy(param = it))
                editingId = null
            }
        } else if (action.type == ActionType.IF) {
            val names = current.actions.resultNames()
            val earlier = current.actions.takeWhile { it.id != action.id }.mapNotNull { a -> names[a.id]?.let { a.id to it } }.toMap()
            val start = current.actions.indexOf(action)
            val middle = current.actions.blockEnd(start, orElse = true)
            val hasElse = current.actions[middle].type == ActionType.ELSE
            IfDialog(
                action, earlier, names, apps,
                hasElse = hasElse,
                keepsElse = hasElse && current.actions[middle + 1].type != ActionType.END_IF,
                onDismiss = { editingId = null },
            ) { saved, orElse ->
                viewModel.configureIf(saved, orElse)
                editingId = null
            }
        } else {
            val names = current.actions.resultNames()
            val earlier = current.actions.takeWhile { it.id != action.id }.mapNotNull { a ->
                names[a.id]?.let { a.id to it }
            }.toMap()
            ActionDialog(action, earlier, names, onDismiss = { editingId = null }) {
                viewModel.configure(it)
                editingId = null
            }
        }
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(stringResource(R.string.home_delete_one, current.name)) },
            confirmButton = {
                TextButton(onClick = { confirmDelete = false; viewModel.delete(onBack) }) { Text(stringResource(R.string.delete)) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
private fun CatalogRow(style: ActionStyle, showDescription: Boolean = false, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Badge(style, 40)
        Column {
            Text(stringResource(style.title), fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            if (showDescription && style.description != 0) Text(stringResource(style.description), fontSize = 13.sp, color = Muted)
        }
    }
}

/** What a new, empty shortcut shows. */
@Composable
private fun EmptyState(glyph: Glyph, tint: Tint) {
    Column(
        Modifier.fillMaxWidth().padding(vertical = 28.dp, horizontal = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            Modifier.size(72.dp).clip(RoundedCornerShape(22.dp)).background(tint.color),
            contentAlignment = Alignment.Center,
        ) { Icon(glyph.icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(38.dp)) }
        Text(stringResource(R.string.editor_empty_title), fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
        Text(
            stringResource(R.string.editor_empty_text, stringResource(R.string.record_title)),
            fontSize = 14.sp, color = Muted, textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun Badge(style: ActionStyle, size: Int) {
    Box(
        Modifier.size(size.dp).clip(RoundedCornerShape(10.dp)).background(style.tint.color),
        contentAlignment = Alignment.Center,
    ) { Icon(style.glyph.icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(22.dp)) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ActionCard(
    action: Action,
    inputName: String?,
    names: Map<String, String>,
    appName: String?,
    active: Boolean,
    dragHandle: Modifier,
    onEdit: () -> Unit,
    onRemove: () -> Unit,
) {
    val style = action.type.style
    val editable = style.paramLabel != null || action.type.options.isNotEmpty() || style.usesInput
    // An "end" marker goes away with the start of its block.
    val removable = action.type != ActionType.END_IF && action.type != ActionType.END_REPEAT
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        border = if (active) BorderStroke(3.dp, style.tint.color) else null,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            Modifier
                .clickable(enabled = editable, onClickLabel = stringResource(R.string.edit), onClick = onEdit)
                .padding(start = 14.dp, end = 8.dp, top = 8.dp, bottom = 14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Badge(style, 34)
                Text(stringResource(style.title), fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                Box(dragHandle.size(48.dp), contentAlignment = Alignment.Center) {
                    Icon(Icons.Drag, contentDescription = stringResource(R.string.editor_drag, stringResource(style.title)), tint = Muted)
                }
                if (removable) {
                    IconButton(onClick = onRemove) {
                        Icon(Icons.Close, contentDescription = stringResource(R.string.editor_remove, stringResource(style.title)), tint = Muted,
                            modifier = Modifier.size(18.dp))
                    }
                } else {
                    Spacer(Modifier.size(48.dp))
                }
            }
            if (style.description != 0) FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                Text(stringResource(style.description), fontSize = 14.sp, color = Muted)
                if (style.usesInput && inputName != null) Pill(inputName)
                if (action.type == ActionType.TRAVEL_TIME) {
                    Text(stringResource(if (inputName != null) R.string.editor_to else R.string.editor_location_missing_to), fontSize = 14.sp, color = Muted)
                }
                action.option?.let { Pill(stringResource(it.label)) }
                if (action.type == ActionType.SEND_MESSAGE) {
                    Text(stringResource(R.string.editor_for), fontSize = 14.sp, color = Muted)
                    Pill(if (action.param.isBlank()) stringResource(R.string.editor_recipient_ask) else action.param.storedLabel)
                }
                if (style.paramLabel != null) {
                    val value = if (action.type == ActionType.UNLOCK) "•".repeat(action.param.length) else appName ?: action.param
                        .let { if (action.type == ActionType.TRAVEL_TIME) it.storedLabel else it }
                        .showReferences(names)
                        .replace("{input}", "[${inputName ?: stringResource(R.string.editor_shared_text)}]")
                        .let { shown ->
                            // Several lines (a request, an intent) are shown by their first one.
                            val lines = shown.lines().filter { it.isNotBlank() }
                            if (lines.size > 1) "${lines.first()} (+${lines.size - 1})" else shown
                        }
                    Pill(value.ifBlank { stringResource(R.string.editor_tap_to_write) })
                }
            }
        }
    }
}

@Composable
private fun Pill(text: String) {
    Text(
        text,
        fontSize = 14.sp,
        color = ChipInk,
        fontWeight = FontWeight.SemiBold,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(Chip).padding(horizontal = 10.dp, vertical = 5.dp),
    )
}

@Composable
private fun TextDialog(
    label: String,
    initial: String,
    confirm: String = stringResource(R.string.save),
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var value by rememberSaveable { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        text = { OutlinedTextField(value, { value = it }, label = { Text(label) }) },
        confirmButton = { TextButton(onClick = { onConfirm(value); onDismiss() }) { Text(confirm) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

private val IfColor = Tint.PURPLE.color
private val IfRail = Color(0xFFC9B8E6)
private val RepeatRail = Color(0xFFB9DCCD)

/** A line down the side of each block the row is inside of. */
private fun Modifier.blockRails(blocks: List<ActionType>) = drawBehind {
    blocks.forEachIndexed { level, type ->
        drawRect(
            if (type == ActionType.IF) IfRail else RepeatRail,
            topLeft = Offset((level * 20 + 14).dp.toPx(), 0f),
            size = Size(4.dp.toPx(), size.height),
        )
    }
}

@Composable
private fun AddHere(onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(2.dp, Outline),
        modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp),
    ) { Text(stringResource(R.string.editor_add_here), fontSize = 14.sp, fontWeight = FontWeight.Bold) }
}

@Composable
private fun ElseDivider() {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            stringResource(R.string.act_else), color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold,
            modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(IfColor).padding(horizontal = 12.dp, vertical = 5.dp),
        )
        Box(Modifier.weight(1f).height(2.dp).background(IfRail))
    }
}

@Composable
private fun BlockEnd(type: ActionType) {
    val style = type.style
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(style.tint.color.copy(alpha = .1f))
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(style.glyph.icon, contentDescription = null, tint = style.tint.color, modifier = Modifier.size(18.dp))
        Text(stringResource(style.title), color = style.tint.color, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold)
    }
}

/** The "if" reads as a sentence, one condition per line. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun IfCard(
    action: Action,
    names: Map<String, String>,
    apps: List<InstalledApp>,
    active: Boolean,
    dragHandle: Modifier,
    onEdit: () -> Unit,
    onRemove: () -> Unit,
) {
    val style = action.type.style
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        border = BorderStroke(if (active) 3.dp else 2.dp, IfColor),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            Modifier.clickable(onClickLabel = stringResource(R.string.edit), onClick = onEdit)
                .padding(start = 14.dp, end = 8.dp, top = 8.dp, bottom = 14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Badge(style, 34)
                Text(stringResource(style.title), fontSize = 17.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(1f))
                Box(dragHandle.size(48.dp), contentAlignment = Alignment.Center) {
                    Icon(Icons.Drag, contentDescription = stringResource(R.string.editor_drag, stringResource(style.title)), tint = Muted)
                }
                IconButton(onClick = onRemove) {
                    Icon(Icons.Close, contentDescription = stringResource(R.string.editor_remove, stringResource(style.title)), tint = Muted,
                        modifier = Modifier.size(18.dp))
                }
            }
            action.checks.forEachIndexed { index, condition ->
                val words = condition.words(names, apps)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    if (index > 0) {
                        Text(stringResource(if (action.matchAny) R.string.cond_or else R.string.cond_and), fontSize = 12.sp,
                            fontWeight = FontWeight.ExtraBold, color = IfColor)
                    }
                    Pill(words.what)
                    Text(words.verb, fontSize = 14.sp, color = Muted)
                    words.value?.let { Pill(it) }
                }
            }
        }
    }
}
