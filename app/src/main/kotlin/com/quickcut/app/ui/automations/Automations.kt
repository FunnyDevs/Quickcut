package com.quickcut.app.ui.automations

import androidx.compose.ui.res.stringResource
import com.quickcut.app.R
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.quickcut.app.ui.theme.Icons
import com.quickcut.app.ui.theme.Muted
import com.quickcut.app.ui.theme.color
import com.quickcut.app.ui.theme.icon
import com.quickcut.domain.model.Automation
import com.quickcut.domain.model.Glyph
import com.quickcut.domain.model.Shortcut
import com.quickcut.domain.model.Tint
import com.quickcut.domain.model.Trigger
import com.quickcut.domain.usecase.ManageAutomations
import com.quickcut.domain.usecase.ObserveAutomations
import com.quickcut.domain.usecase.ObserveShortcuts
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import com.quickcut.domain.model.InstalledApp
import com.quickcut.domain.usecase.GetLaunchableApps
import java.util.Locale
import javax.inject.Inject

@HiltViewModel
class AutomationsViewModel @Inject constructor(
    observeAutomations: ObserveAutomations,
    observeShortcuts: ObserveShortcuts,
    private val manage: ManageAutomations,
    private val getApps: GetLaunchableApps,
) : ViewModel() {
    private val _apps = MutableStateFlow<List<InstalledApp>>(emptyList())
    val apps = _apps.asStateFlow()

    init {
        viewModelScope.launch { _apps.value = getApps() }
    }

    val automations = observeAutomations()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val shortcuts = observeShortcuts()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun create(trigger: Trigger, shortcutId: String, onCreated: (Automation) -> Unit = {}) {
        viewModelScope.launch { onCreated(manage.create(trigger, shortcutId)) }
    }

    fun edit(id: String, trigger: Trigger, shortcutId: String) {
        viewModelScope.launch { manage.edit(id, trigger, shortcutId) }
    }

    fun setEnabled(id: String, enabled: Boolean) {
        viewModelScope.launch { manage.setEnabled(id, enabled) }
    }

    fun delete(id: String) {
        viewModelScope.launch { manage.delete(id) }
    }

    /** After a permission has just been granted. */
    fun sync() {
        viewModelScope.launch { manage.sync() }
    }
}

@Composable
internal fun Trigger.title(): String = when (this) {
    is Trigger.Time -> stringResource(R.string.trig_time, hour, minute)
    is Trigger.Arrive -> stringResource(
        R.string.trig_arrive,
        label.ifBlank { String.format(Locale.US, "%.4f, %.4f", latitude, longitude) },
    )
    Trigger.Nfc -> stringResource(R.string.trig_nfc)
    is Trigger.Notification -> stringResource(R.string.trig_notification, text)
    is Trigger.Charger -> stringResource(if (connected) R.string.trig_charger_on else R.string.trig_charger_off)
    is Trigger.Battery -> stringResource(R.string.trig_battery, level)
    is Trigger.Bluetooth -> stringResource(
        if (connected) R.string.trig_bluetooth_on else R.string.trig_bluetooth_off,
        device.ifBlank { stringResource(R.string.trig_any_bluetooth) },
    )
    is Trigger.Wifi -> when {
        network.isBlank() -> stringResource(if (connected) R.string.trig_wifi_on_any else R.string.trig_wifi_off_any)
        else -> stringResource(if (connected) R.string.trig_wifi_on else R.string.trig_wifi_off, network)
    }
}

@Composable
fun AutomationsScreen(viewModel: AutomationsViewModel = hiltViewModel()) {
    val automations by viewModel.automations.collectAsStateWithLifecycle()
    val shortcuts by viewModel.shortcuts.collectAsStateWithLifecycle()
    val apps by viewModel.apps.collectAsStateWithLifecycle()
    var creating by rememberSaveable { mutableStateOf(false) }
    var editingId by rememberSaveable { mutableStateOf<String?>(null) }
    var writingTag by rememberSaveable { mutableStateOf<String?>(null) }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Text(stringResource(R.string.tab_automations), fontSize = 30.sp, fontWeight = FontWeight.ExtraBold)
            Text(
                stringResource(if (automations.isEmpty()) R.string.autos_empty else R.string.autos_hint),
                fontSize = 14.sp,
                color = Muted,
            )
        }
        items(automations, key = { it.id }) { automation ->
            AutomationCard(
                automation = automation,
                shortcut = shortcuts.find { it.id == automation.shortcutId },
                onToggle = { viewModel.setEnabled(automation.id, it) },
                onDelete = { viewModel.delete(automation.id) },
                onWriteTag = { writingTag = automation.id },
                onEdit = { editingId = automation.id },
            )
        }
        item {
            Button(onClick = { creating = true }, modifier = Modifier.fillMaxWidth().height(52.dp)) {
                Text(stringResource(R.string.autos_new), fontSize = 16.sp, fontWeight = FontWeight.Bold)
            }
        }
        item { ExternalCommandCard() }
    }

    if (creating) {
        NewAutomationDialog(
            shortcuts = shortcuts,
            apps = apps,
            onDismiss = { creating = false },
            onCreate = { trigger, shortcutId ->
                creating = false
                viewModel.create(trigger, shortcutId) { if (it.trigger == Trigger.Nfc) writingTag = it.id }
            },
            onPermissionsChanged = viewModel::sync,
        )
    }
    automations.find { it.id == editingId }?.let { automation ->
        NewAutomationDialog(
            shortcuts = shortcuts,
            apps = apps,
            editing = automation,
            onDismiss = { editingId = null },
            onCreate = { trigger, shortcutId ->
                editingId = null
                viewModel.edit(automation.id, trigger, shortcutId)
            },
            onPermissionsChanged = viewModel::sync,
        )
    }
    writingTag?.let { id -> WriteTagDialog(automationId = id, onDismiss = { writingTag = null }) }
}

@Composable
private fun AutomationCard(
    automation: Automation,
    shortcut: Shortcut?,
    onToggle: (Boolean) -> Unit,
    onDelete: () -> Unit,
    onWriteTag: () -> Unit,
    onEdit: () -> Unit,
) {
    val (glyph, tint) = when (automation.trigger) {
        is Trigger.Time -> Glyph.CLOCK to Tint.ORANGE
        is Trigger.Arrive -> Glyph.PIN to Tint.GREEN
        Trigger.Nfc -> Glyph.NFC to Tint.PURPLE
        is Trigger.Notification -> Glyph.BELL to Tint.PINK
        is Trigger.Charger -> Glyph.BOLT to Tint.GREEN
        is Trigger.Battery -> Glyph.BOLT to Tint.ORANGE
        is Trigger.Bluetooth -> Glyph.LINK to Tint.BLUE
        is Trigger.Wifi -> Glyph.WIFI to Tint.BLUE
    }
    val triggerTitle = automation.trigger.title()
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Color.White).padding(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(
                Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(tint.color),
                contentAlignment = Alignment.Center,
            ) { Icon(glyph.icon, contentDescription = null, tint = Color.White) }
            Column(Modifier.weight(1f).clickable(onClickLabel = stringResource(R.string.edit), onClick = onEdit)) {
                Text(triggerTitle, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                Text(stringResource(R.string.autos_runs, shortcut?.name ?: "?"), fontSize = 13.sp, color = Muted)
            }
            Switch(
                checked = automation.enabled,
                onCheckedChange = onToggle,
                modifier = Modifier.semantics { contentDescription = triggerTitle },
            )
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            if (automation.trigger == Trigger.Nfc) TextButton(onClick = onWriteTag) { Text(stringResource(R.string.autos_write_tag)) }
            IconButton(onClick = onDelete) {
                Icon(Icons.Delete, contentDescription = stringResource(R.string.autos_delete), tint = Muted)
            }
        }
    }
}
