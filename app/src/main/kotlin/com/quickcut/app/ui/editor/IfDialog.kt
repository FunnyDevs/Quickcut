package com.quickcut.app.ui.editor

import android.Manifest
import android.app.TimePickerDialog
import android.bluetooth.BluetoothManager
import android.content.pm.PackageManager
import android.os.Build
import android.text.format.DateFormat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.quickcut.app.R
import com.quickcut.app.ui.theme.*
import com.quickcut.domain.model.Action
import com.quickcut.domain.model.Condition
import com.quickcut.domain.model.ConditionKind
import com.quickcut.domain.model.Glyph
import com.quickcut.domain.model.InstalledApp
import com.quickcut.domain.model.Option
import com.quickcut.domain.model.Tint
import com.quickcut.domain.model.checks
import com.quickcut.domain.model.days
import java.time.DayOfWeek
import java.time.format.TextStyle
import java.util.Locale

/** A condition as it reads on screen: what is looked at, how, and against what (null if nothing). */
data class Words(val what: String, val verb: String, val value: String?)

@get:StringRes
val ConditionKind.title: Int
    get() = when (this) {
        ConditionKind.SCREEN_LOCKED, ConditionKind.SCREEN_ON -> R.string.cond_screen
        ConditionKind.CHARGING -> R.string.cond_charger
        ConditionKind.BATTERY -> R.string.cond_battery
        ConditionKind.DO_NOT_DISTURB -> R.string.act_do_not_disturb
        ConditionKind.WIFI -> R.string.cond_wifi
        ConditionKind.BLUETOOTH -> R.string.cond_bluetooth
        ConditionKind.TIME_RANGE -> R.string.cond_time
        ConditionKind.WEEKDAY -> R.string.cond_day
        ConditionKind.APP_OPEN -> R.string.cond_app
        ConditionKind.TEXT_VISIBLE -> R.string.cond_text
        ConditionKind.RESULT -> R.string.cond_result
    }

private val ConditionKind.glyph: Glyph
    get() = when (this) {
        ConditionKind.SCREEN_LOCKED, ConditionKind.SCREEN_ON -> Glyph.TOUCH
        ConditionKind.CHARGING, ConditionKind.BATTERY -> Glyph.BOLT
        ConditionKind.DO_NOT_DISTURB -> Glyph.MOON
        ConditionKind.WIFI -> Glyph.WIFI
        ConditionKind.BLUETOOTH -> Glyph.LINK
        ConditionKind.TIME_RANGE, ConditionKind.WEEKDAY -> Glyph.CLOCK
        ConditionKind.APP_OPEN -> Glyph.GRID
        ConditionKind.TEXT_VISIBLE, ConditionKind.RESULT -> Glyph.TEXT
    }

private val ConditionKind.tint: Tint
    get() = when (this) {
        ConditionKind.SCREEN_LOCKED, ConditionKind.SCREEN_ON -> Tint.SLATE
        ConditionKind.CHARGING, ConditionKind.BATTERY -> Tint.GREEN
        ConditionKind.DO_NOT_DISTURB -> Tint.PURPLE
        ConditionKind.WIFI, ConditionKind.BLUETOOTH -> Tint.BLUE
        ConditionKind.TIME_RANGE, ConditionKind.WEEKDAY -> Tint.ORANGE
        ConditionKind.APP_OPEN, ConditionKind.TEXT_VISIBLE -> Tint.PINK
        ConditionKind.RESULT -> Tint.SLATE
    }

private fun dayName(day: Int) = DayOfWeek.of(day).getDisplayName(TextStyle.SHORT, Locale.getDefault())

@Composable
fun Condition.words(names: Map<String, String>, apps: List<InstalledApp>): Words {
    val isOrNot = stringResource(if (negated) R.string.cond_is_not else R.string.cond_is)
    val connected = stringResource(if (negated) R.string.cond_not_connected else R.string.cond_connected)
    val choose = stringResource(R.string.cond_choose)
    val what = stringResource(kind.title)
    return when (kind) {
        ConditionKind.SCREEN_LOCKED -> Words(what, isOrNot, stringResource(R.string.cond_locked))
        ConditionKind.SCREEN_ON -> Words(what, isOrNot, stringResource(R.string.cond_on))
        ConditionKind.CHARGING -> Words(what, isOrNot, stringResource(R.string.cond_plugged))
        ConditionKind.DO_NOT_DISTURB -> Words(what, isOrNot, stringResource(R.string.cond_active))
        ConditionKind.BATTERY -> Words(what, stringResource(if (op == Option.GREATER) R.string.cond_above else R.string.cond_below), "$value%")
        ConditionKind.WIFI -> Words(what, connected, value.ifBlank { stringResource(R.string.cond_any_network) })
        ConditionKind.BLUETOOTH -> Words(what, connected, value.ifBlank { stringResource(R.string.cond_any_device) })
        ConditionKind.TIME_RANGE -> Words(what, stringResource(if (negated) R.string.cond_not_between else R.string.cond_between), value.replace("-", "–"))
        ConditionKind.WEEKDAY -> Words(what, isOrNot, days(value).sorted().joinToString(", ") { dayName(it) }.ifBlank { choose })
        ConditionKind.APP_OPEN -> Words(what, isOrNot, apps.find { it.id == value }?.label ?: value.ifBlank { choose })
        ConditionKind.TEXT_VISIBLE -> Words(what, stringResource(if (negated) R.string.cond_hidden else R.string.cond_shown), value.ifBlank { choose })
        ConditionKind.RESULT -> {
            val operator = stringResource((op ?: Option.CONTAINS).label)
            val verb = when {
                !negated -> operator
                op == Option.NOT_EMPTY -> stringResource(R.string.cond_is_empty)
                else -> stringResource(R.string.cond_not, operator)
            }
            Words(
                source?.let { names[it] } ?: what,
                verb,
                if (op == Option.NOT_EMPTY) null else value.showReferences(names).ifBlank { choose },
            )
        }
    }
}

private val conditionsSaver = listSaver<List<Condition>, String>(
    save = { list -> list.flatMap { listOf(it.kind.name, it.value, it.op?.name.orEmpty(), it.negated.toString(), it.source.orEmpty()) } },
    restore = { saved ->
        saved.chunked(5).map { (kind, value, op, negated, source) ->
            Condition(ConditionKind.valueOf(kind), value, op.takeIf { it.isNotEmpty() }?.let(Option::valueOf), negated.toBoolean(), source.ifEmpty { null })
        }
    },
)

private val groups = listOf(
    R.string.group_phone to listOf(ConditionKind.SCREEN_LOCKED, ConditionKind.SCREEN_ON, ConditionKind.BATTERY, ConditionKind.CHARGING, ConditionKind.DO_NOT_DISTURB),
    R.string.cond_group_connections to listOf(ConditionKind.WIFI, ConditionKind.BLUETOOTH),
    R.string.cond_group_when to listOf(ConditionKind.TIME_RANGE, ConditionKind.WEEKDAY),
    R.string.cond_group_screen to listOf(ConditionKind.APP_OPEN, ConditionKind.TEXT_VISIBLE),
    R.string.cond_group_shortcut to listOf(ConditionKind.RESULT),
)

@get:StringRes
private val ConditionKind.choice: Int
    get() = when (this) {
        ConditionKind.SCREEN_LOCKED -> R.string.pick_screen_locked
        ConditionKind.SCREEN_ON -> R.string.pick_screen_on
        ConditionKind.BATTERY -> R.string.pick_battery
        ConditionKind.CHARGING -> R.string.pick_charging
        ConditionKind.DO_NOT_DISTURB -> R.string.act_do_not_disturb
        ConditionKind.WIFI -> R.string.cond_wifi
        ConditionKind.BLUETOOTH -> R.string.cond_bluetooth
        ConditionKind.TIME_RANGE -> R.string.cond_time
        ConditionKind.WEEKDAY -> R.string.cond_day
        ConditionKind.APP_OPEN -> R.string.cond_app
        ConditionKind.TEXT_VISIBLE -> R.string.cond_text
        ConditionKind.RESULT -> R.string.pick_result
    }

/** Kinds that mean nothing until something is written or picked. */
private val Condition.complete
    get() = when (kind) {
        ConditionKind.APP_OPEN, ConditionKind.TEXT_VISIBLE -> value.isNotBlank()
        ConditionKind.WEEKDAY -> days(value).isNotEmpty()
        ConditionKind.BATTERY -> value.toIntOrNull() in 0..100
        else -> true
    }

/** The conditions of an "if" on a full screen. [keepsElse] is true when the "else" has actions and cannot go. */
@Composable
fun IfDialog(
    action: Action,
    earlier: Map<String, String>,
    names: Map<String, String>,
    apps: List<InstalledApp>,
    hasElse: Boolean,
    keepsElse: Boolean,
    onDismiss: () -> Unit,
    onSave: (Action, Boolean) -> Unit,
) {
    var conditions by rememberSaveable(stateSaver = conditionsSaver) {
        mutableStateOf(action.checks.map { if (it.kind == ConditionKind.RESULT) it.copy(value = it.value.showReferences(names)) else it })
    }
    var matchAny by rememberSaveable { mutableStateOf(action.matchAny) }
    var orElse by rememberSaveable { mutableStateOf(hasElse) }
    var picking by rememberSaveable { mutableStateOf(false) }
    var editing by rememberSaveable { mutableStateOf<Int?>(null) }

    fun replace(index: Int, condition: Condition) {
        conditions = conditions.mapIndexed { i, old -> if (i == index) condition else old }
    }

    Dialog(
        onDismissRequest = { if (picking) picking = false else onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(Modifier.fillMaxSize(), color = Paper) {
            Column(Modifier.systemBarsPadding().imePadding()) {
                Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { if (picking) picking = false else onDismiss() }) {
                        Icon(if (picking) Icons.Back else Icons.Close, contentDescription = stringResource(if (picking) R.string.back else R.string.cancel))
                    }
                    Text(
                        stringResource(if (picking) R.string.cond_pick_title else R.string.act_if),
                        fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.padding(8.dp),
                    )
                }
                if (picking) {
                    Column(
                        Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        groups.forEach { (label, kinds) ->
                            Text(stringResource(label), fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, color = Muted)
                            WhiteCard {
                                kinds.forEach { kind ->
                                    Row(
                                        Modifier.fillMaxWidth().clickable {
                                            conditions = conditions + Condition(kind)
                                            picking = false
                                            if (kind in listOf(ConditionKind.APP_OPEN, ConditionKind.TEXT_VISIBLE, ConditionKind.RESULT)) {
                                                editing = conditions.lastIndex
                                            }
                                        }.heightIn(min = 52.dp).padding(horizontal = 12.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    ) {
                                        KindBadge(kind)
                                        Text(stringResource(kind.choice), fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                                    }
                                }
                            }
                        }
                    }
                } else {
                    Column(
                        Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        if (conditions.size > 1) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(!matchAny, { matchAny = false }, { Text(stringResource(R.string.cond_all)) })
                            FilterChip(matchAny, { matchAny = true }, { Text(stringResource(R.string.cond_any)) })
                        }
                        conditions.forEachIndexed { index, condition ->
                            val words = condition.words(names, apps)
                            WhiteCard {
                                Row(
                                    Modifier.padding(start = 12.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    KindBadge(condition.kind)
                                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(words.what, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                                        // The first pill turns the condition round, the second changes what it compares with.
                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            TapPill(words.verb) {
                                                replace(
                                                    index,
                                                    if (condition.kind == ConditionKind.BATTERY) {
                                                        condition.copy(op = if (condition.op == Option.GREATER) Option.LESS else Option.GREATER)
                                                    } else condition.copy(negated = !condition.negated),
                                                )
                                            }
                                            words.value?.let { value ->
                                                val editable = condition.kind !in listOf(
                                                    ConditionKind.SCREEN_LOCKED, ConditionKind.SCREEN_ON,
                                                    ConditionKind.CHARGING, ConditionKind.DO_NOT_DISTURB,
                                                )
                                                TapPill(value, enabled = editable) { editing = index }
                                            }
                                            if (condition.kind == ConditionKind.RESULT && words.value == null) {
                                                TapPill(stringResource(R.string.edit)) { editing = index }
                                            }
                                        }
                                    }
                                    IconButton(onClick = { conditions = conditions.filterIndexed { i, _ -> i != index } }) {
                                        Icon(Icons.Close, contentDescription = stringResource(R.string.editor_remove, words.what), tint = Muted,
                                            modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }
                        OutlinedButton(
                            onClick = { picking = true },
                            shape = RoundedCornerShape(18.dp),
                            border = BorderStroke(2.dp, Outline),
                            modifier = Modifier.fillMaxWidth().height(52.dp),
                        ) { Text(stringResource(R.string.cond_add), fontWeight = FontWeight.Bold) }
                        WhiteCard {
                            Row(
                                Modifier.toggleable(orElse, enabled = !keepsElse, role = Role.Switch) { orElse = it }
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(stringResource(R.string.cond_else_switch), fontSize = 15.sp, fontWeight = FontWeight.Bold)
                                    Text(
                                        stringResource(if (keepsElse) R.string.cond_else_full else R.string.cond_else_hint),
                                        fontSize = 13.sp, color = Muted,
                                    )
                                }
                                Switch(orElse, onCheckedChange = null, enabled = !keepsElse)
                            }
                        }
                    }
                    Button(
                        onClick = {
                            val saved = conditions.map {
                                if (it.kind == ConditionKind.RESULT) it.copy(value = it.value.storeReferences(earlier)) else it
                            }
                            // The old single comparison is replaced by the list.
                            onSave(action.copy(param = "", source = null, conditions = saved, matchAny = matchAny), orElse)
                        },
                        enabled = conditions.isNotEmpty() && conditions.all { it.complete },
                        colors = ButtonDefaults.buttonColors(containerColor = Ink),
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp).height(52.dp),
                    ) { Text(stringResource(R.string.save), fontSize = 16.sp, fontWeight = FontWeight.Bold) }
                }
            }
        }
    }

    editing?.let { index ->
        conditions.getOrNull(index)?.let { condition ->
            ValueDialog(condition, earlier, apps, onDismiss = { editing = null }) {
                replace(index, it)
                editing = null
            }
        }
    }
}

@Composable
private fun WhiteCard(content: @Composable ColumnScope.() -> Unit) = Card(
    shape = RoundedCornerShape(20.dp),
    colors = CardDefaults.cardColors(containerColor = Color.White),
    elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    modifier = Modifier.fillMaxWidth(),
    content = content,
)

@Composable
private fun KindBadge(kind: ConditionKind) {
    Box(Modifier.size(34.dp).clip(RoundedCornerShape(10.dp)).background(kind.tint.color), contentAlignment = Alignment.Center) {
        Icon(kind.glyph.icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun TapPill(text: String, enabled: Boolean = true, onClick: () -> Unit) {
    Box(Modifier.heightIn(min = 40.dp).clickable(enabled = enabled, role = Role.Button, onClick = onClick), contentAlignment = Alignment.Center) {
        Text(
            text, fontSize = 14.sp, color = ChipInk, fontWeight = FontWeight.SemiBold, maxLines = 2,
            modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(Chip).padding(horizontal = 10.dp, vertical = 5.dp),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ValueDialog(
    condition: Condition,
    earlier: Map<String, String>,
    apps: List<InstalledApp>,
    onDismiss: () -> Unit,
    onSave: (Condition) -> Unit,
) {
    if (condition.kind == ConditionKind.APP_OPEN) {
        AppPickerDialog(apps, onDismiss = onDismiss) { onSave(condition.copy(value = it)) }
        return
    }
    val context = LocalContext.current
    var draft by remember { mutableStateOf(condition) }
    fun write(value: String) { draft = draft.copy(value = value) }
    // Reading a Wi-Fi name or the paired devices needs a permission, asked for where it is chosen.
    val needed = when {
        draft.kind == ConditionKind.WIFI -> Manifest.permission.ACCESS_FINE_LOCATION
        draft.kind == ConditionKind.BLUETOOTH && Build.VERSION.SDK_INT >= 31 -> Manifest.permission.BLUETOOTH_CONNECT
        else -> null
    }
    var allowed by remember {
        mutableStateOf(needed == null || context.checkSelfPermission(needed) == PackageManager.PERMISSION_GRANTED)
    }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed = it }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(draft.kind.title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                when (draft.kind) {
                    ConditionKind.BATTERY -> OutlinedTextField(
                        draft.value, { write(it.filter(Char::isDigit).take(3)) }, label = { Text(stringResource(R.string.cond_percent)) },
                        singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    )
                    ConditionKind.TEXT_VISIBLE -> OutlinedTextField(draft.value, ::write, label = { Text(stringResource(R.string.act_wait_for_param)) })
                    ConditionKind.WIFI -> OutlinedTextField(draft.value, ::write, label = { Text(stringResource(R.string.cond_network_name)) }, singleLine = true)
                    ConditionKind.BLUETOOTH -> {
                        OutlinedTextField(draft.value, ::write, label = { Text(stringResource(R.string.bt_name_label)) }, singleLine = true)
                        val paired = remember(allowed) {
                            runCatching {
                                context.getSystemService(BluetoothManager::class.java).adapter?.bondedDevices.orEmpty().mapNotNull { it.name }.sorted()
                            }.getOrDefault(emptyList())
                        }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            paired.forEach { FilterChip(draft.value == it, { write(it) }, { Text(it) }) }
                        }
                    }
                    ConditionKind.TIME_RANGE -> {
                        val from = draft.value.substringBefore('-')
                        val to = draft.value.substringAfter('-')
                        fun pick(current: String, done: (String) -> Unit) {
                            val (hour, minute) = current.split(":").map { it.toIntOrNull() ?: 0 }.let { it[0] to it.getOrElse(1) { 0 } }
                            TimePickerDialog(context, { _, h, m -> done("%02d:%02d".format(Locale.ROOT, h, m)) }, hour, minute, DateFormat.is24HourFormat(context)).show()
                        }
                        OutlinedButton({ pick(from) { write("$it-$to") } }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.cond_from, from)) }
                        OutlinedButton({ pick(to) { write("$from-$it") } }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.cond_to, to)) }
                    }
                    ConditionKind.WEEKDAY -> FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        val chosen = days(draft.value)
                        (1..7).forEach { day ->
                            FilterChip(day in chosen, { write((if (day in chosen) chosen - day else chosen + day).sorted().joinToString(",")) }, { Text(dayName(day)) })
                        }
                    }
                    ConditionKind.RESULT -> {
                        if (earlier.isNotEmpty()) {
                            Text(stringResource(R.string.dlg_check), fontWeight = FontWeight.Bold)
                            Radio(stringResource(R.string.dlg_previous), draft.source == null) { draft = draft.copy(source = null) }
                            earlier.forEach { (id, name) -> Radio(name, draft.source == id) { draft = draft.copy(source = id) } }
                        }
                        listOf(Option.CONTAINS, Option.EQUALS, Option.NOT_EMPTY, Option.GREATER, Option.LESS).forEach {
                            Radio(stringResource(it.label), draft.op == it) { draft = draft.copy(op = it) }
                        }
                        if (draft.op != Option.NOT_EMPTY) {
                            OutlinedTextField(draft.value, ::write, label = { Text(stringResource(R.string.cond_compare_value)) })
                            if (earlier.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                earlier.values.forEach { name -> AssistChip({ write(draft.value + "[$name]") }, { Text(name) }) }
                            }
                        }
                    }
                    else -> Unit
                }
                if (needed != null && !allowed) {
                    Text(stringResource(if (draft.kind == ConditionKind.WIFI) R.string.cond_wifi_needs_location else R.string.bt_needs_access), color = Muted)
                    OutlinedButton({ ask.launch(needed) }) { Text(stringResource(R.string.allow)) }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onSave(draft) }) { Text(stringResource(R.string.ok)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun Radio(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().selectable(selected = selected, onClick = onClick), verticalAlignment = Alignment.CenterVertically) {
        RadioButton(selected = selected, onClick = null, modifier = Modifier.padding(vertical = 10.dp, horizontal = 4.dp))
        Text(label)
    }
}
