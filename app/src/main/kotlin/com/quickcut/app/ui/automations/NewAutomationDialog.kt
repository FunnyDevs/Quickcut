package com.quickcut.app.ui.automations

import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.pluralStringResource
import com.quickcut.app.R
import androidx.annotation.StringRes
import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.nfc.NfcAdapter
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.quickcut.app.ui.theme.Accent
import com.quickcut.app.ui.theme.Icons
import com.quickcut.app.ui.theme.Line
import com.quickcut.app.ui.theme.Paper
import com.quickcut.app.ui.theme.color
import com.quickcut.app.ui.theme.icon
import com.quickcut.domain.model.Glyph
import com.quickcut.domain.model.plainText
import com.quickcut.domain.model.Tint
import com.quickcut.app.ui.theme.Muted
import com.quickcut.app.ui.editor.AppPickerDialog
import com.quickcut.app.ui.editor.PlacePicker
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.quickcut.domain.model.InstalledApp
import com.quickcut.domain.model.Automation
import com.quickcut.domain.model.Place
import com.quickcut.domain.model.Shortcut
import com.quickcut.domain.model.storedLabel
import com.quickcut.domain.model.storedValue
import com.quickcut.domain.model.Trigger
import java.util.Locale

private enum class Kind(@StringRes val label: Int, @StringRes val hint: Int, val glyph: Glyph, val tint: Tint) {
    TIME(R.string.kind_time, R.string.kind_time_hint, Glyph.CLOCK, Tint.ORANGE),
    ARRIVE(R.string.kind_arrive, R.string.kind_arrive_hint, Glyph.PIN, Tint.GREEN),
    CHARGER(R.string.kind_charger, R.string.kind_charger_hint, Glyph.BOLT, Tint.GREEN),
    BATTERY(R.string.kind_battery, R.string.kind_battery_hint, Glyph.BOLT, Tint.ORANGE),
    BLUETOOTH(R.string.kind_bluetooth, R.string.kind_bluetooth_hint, Glyph.LINK, Tint.BLUE),
    WIFI(R.string.kind_wifi, R.string.kind_wifi_hint, Glyph.WIFI, Tint.BLUE),
    NOTIFICATION(R.string.kind_notification, R.string.kind_notification_hint, Glyph.BELL, Tint.PINK),
    NFC(R.string.kind_nfc, R.string.kind_nfc_hint, Glyph.NFC, Tint.PURPLE),
}

private fun Context.hasNotificationAccess() =
    packageName in NotificationManagerCompat.getEnabledListenerPackages(this)

private fun Context.granted(permission: String) = checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

private fun Context.openAppSettings() =
    startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun NewAutomationDialog(
    shortcuts: List<Shortcut>,
    apps: List<InstalledApp>,
    onDismiss: () -> Unit,
    onCreate: (Trigger, String) -> Unit,
    onPermissionsChanged: () -> Unit,
    editing: Automation? = null,
) {
    val context = LocalContext.current
    val initial = editing?.trigger
    val initialTime = initial as? Trigger.Time
    var kind by rememberSaveable {
        mutableStateOf(
            when (initial) {
                is Trigger.Arrive -> Kind.ARRIVE
                Trigger.Nfc -> Kind.NFC
                is Trigger.Notification -> Kind.NOTIFICATION
                is Trigger.Charger -> Kind.CHARGER
                is Trigger.Battery -> Kind.BATTERY
                is Trigger.Bluetooth -> Kind.BLUETOOTH
                is Trigger.Wifi -> Kind.WIFI
                else -> Kind.TIME
            },
        )
    }
    var shortcutId by rememberSaveable { mutableStateOf(editing?.shortcutId ?: shortcuts.firstOrNull()?.id) }
    var place by rememberSaveable {
        mutableStateOf((initial as? Trigger.Arrive)?.let { Place(it.latitude, it.longitude, it.label).stored }.orEmpty())
    }
    var text by rememberSaveable { mutableStateOf((initial as? Trigger.Notification)?.text.orEmpty()) }
    var app by rememberSaveable { mutableStateOf((initial as? Trigger.Notification)?.app.orEmpty()) }
    var pickingApp by rememberSaveable { mutableStateOf(false) }
    var connected by rememberSaveable {
        mutableStateOf(
            (initial as? Trigger.Charger)?.connected ?: (initial as? Trigger.Bluetooth)?.connected
                ?: (initial as? Trigger.Wifi)?.connected ?: true,
        )
    }
    var level by rememberSaveable { mutableStateOf((initial as? Trigger.Battery)?.level ?: 20) }
    var device by rememberSaveable { mutableStateOf((initial as? Trigger.Bluetooth)?.device.orEmpty()) }
    var network by rememberSaveable { mutableStateOf((initial as? Trigger.Wifi)?.network.orEmpty()) }
    var access by remember { mutableStateOf(context.hasNotificationAccess()) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) access = context.hasNotificationAccess()
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    var message by rememberSaveable { mutableStateOf("") }
    var pickingTime by rememberSaveable { mutableStateOf(false) }
    val time = rememberTimePickerState(
        initialHour = initialTime?.hour ?: 7,
        initialMinute = initialTime?.minute ?: 0,
        is24Hour = true,
    )

    val coordinates = place.storedValue.split(",").mapNotNull { it.trim().toDoubleOrNull() }
    val trigger: Trigger? = when (kind) {
        Kind.TIME -> Trigger.Time(time.hour, time.minute)
        Kind.ARRIVE -> if (coordinates.size == 2) Trigger.Arrive(coordinates[0], coordinates[1], place.storedLabel) else null
        Kind.NFC -> Trigger.Nfc.takeIf { NfcAdapter.getDefaultAdapter(context) != null }
        Kind.NOTIFICATION -> Trigger.Notification(text.trim(), app).takeIf { text.isNotBlank() }
        Kind.CHARGER -> Trigger.Charger(connected)
        Kind.BATTERY -> Trigger.Battery(level)
        Kind.BLUETOOTH -> Trigger.Bluetooth(device.trim(), connected)
        Kind.WIFI -> Trigger.Wifi(network.trim(), connected)
    }

    val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        onPermissionsChanged()
    }
    val background = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
        if (!allowed) message = context.getString(R.string.new_auto_bg_location_settings)
        onPermissionsChanged()
    }

    fun locate() = permissions.launch(
        buildList {
            add(Manifest.permission.ACCESS_FINE_LOCATION)
            add(Manifest.permission.ACCESS_COARSE_LOCATION)
            // Android 10 offers "always" in the same dialog; later versions only separately.
            if (Build.VERSION.SDK_INT == 29) add(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
        }.toTypedArray(),
    )

    fun confirm() {
        val ready = trigger ?: return
        val id = shortcutId ?: return
        // Without it Android hides the network name from an app that is not on screen.
        val namesNetwork = ready is Trigger.Wifi && ready.network.isNotEmpty()
        if (ready is Trigger.Arrive || namesNetwork) {
            if (!context.granted(Manifest.permission.ACCESS_FINE_LOCATION)) return locate()
            if (Build.VERSION.SDK_INT >= 29 && !context.granted(Manifest.permission.ACCESS_BACKGROUND_LOCATION)) {
                if (message.isEmpty()) {
                    message = context.getString(R.string.new_auto_bg_location_needed)
                    if (Build.VERSION.SDK_INT == 29) background.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
                    else context.openAppSettings()
                    return
                }
            }
        }
        if (ready is Trigger.Bluetooth && Build.VERSION.SDK_INT >= 31 && !context.granted(Manifest.permission.BLUETOOTH_CONNECT)) {
            permissions.launch(arrayOf(Manifest.permission.BLUETOOTH_CONNECT))
        }
        if (ready is Trigger.Notification && !access) {
            context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        }
        if (Build.VERSION.SDK_INT >= 33 && !context.granted(Manifest.permission.POST_NOTIFICATIONS)) {
            permissions.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS))
        }
        onCreate(ready, id)
    }

    if (pickingTime) {
        AlertDialog(
            onDismissRequest = { pickingTime = false },
            text = { TimePicker(time) },
            confirmButton = { TextButton(onClick = { pickingTime = false }) { Text(stringResource(R.string.ok)) } },
        )
    }

    if (pickingApp) {
        AppPickerDialog(apps, onDismiss = { pickingApp = false }) { app = it; pickingApp = false }
    }

    var search by rememberSaveable { mutableStateOf("") }
    var configuring by rememberSaveable { mutableStateOf(editing != null) }
    val back = { if (editing == null && configuring) configuring = false else onDismiss() }

    Dialog(onDismissRequest = back, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = Paper) {
            Column(Modifier.fillMaxSize().safeDrawingPadding()) {
                Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = back) { Icon(Icons.Back, contentDescription = stringResource(R.string.back)) }
                    Text(
                        if (!configuring) stringResource(R.string.new_auto_title) else stringResource(kind.label),
                        fontSize = 20.sp, fontWeight = FontWeight.SemiBold,
                    )
                }
                if (!configuring) {
                    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
                        Text(stringResource(R.string.new_auto_when), fontSize = 28.sp, fontWeight = FontWeight.Bold)
                        Text(stringResource(R.string.new_auto_when_hint), fontSize = 15.sp, color = Muted,
                            modifier = Modifier.padding(top = 6.dp, bottom = 16.dp))
                        Kind.entries.chunked(2).forEach { pair ->
                            Row(Modifier.fillMaxWidth().padding(bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                pair.forEach { k ->
                                    Column(
                                        Modifier.weight(1f).clip(RoundedCornerShape(20.dp)).background(Color.White)
                                            .clickable { kind = k; message = ""; configuring = true }.padding(16.dp),
                                        verticalArrangement = Arrangement.spacedBy(12.dp),
                                    ) {
                                        TintBadge(k.glyph, k.tint, 44.dp)
                                        Column {
                                            Text(stringResource(k.label), fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                                            Text(stringResource(k.hint), fontSize = 13.sp, color = Muted)
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else {
                    Column(
                        Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Color.White).padding(16.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                TintBadge(kind.glyph, kind.tint, 48.dp)
                                Column {
                                    SectionLabel(stringResource(R.string.new_auto_label_when))
                                    Text(trigger?.title() ?: stringResource(R.string.new_auto_complete), fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                            HorizontalDivider(Modifier.padding(vertical = 12.dp), color = Line)
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                TintBadge(Glyph.ARROW, Tint.PURPLE, 48.dp)
                                Column {
                                    SectionLabel(stringResource(R.string.new_auto_label_then))
                                    Text(
                                        shortcuts.find { it.id == shortcutId }?.name ?: stringResource(R.string.new_auto_pick),
                                        fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                        SectionLabel(stringResource(R.string.new_auto_label_details))
                        when (kind) {
                            Kind.TIME -> Column(
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Color.White)
                                    .clickable { pickingTime = true }.padding(16.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Text(String.format(Locale.getDefault(), "%02d:%02d", time.hour, time.minute),
                                    fontSize = 56.sp, fontWeight = FontWeight.Bold, color = Accent)
                                Text(stringResource(R.string.new_auto_change_time), fontSize = 13.sp, color = Muted)
                            }
                            Kind.ARRIVE -> PlacePicker(place.storedLabel, onPick = { place = it.stored; message = "" })
                            Kind.NFC -> Text(
                                stringResource(if (trigger == null) R.string.new_auto_no_nfc else R.string.new_auto_nfc_hint),
                                color = Muted,
                            )
                            Kind.NOTIFICATION -> {
                                OutlinedTextField(
                                    text, { text = it }, label = { Text(stringResource(R.string.new_auto_notif_contains)) }, singleLine = true,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton(onClick = { pickingApp = true }) {
                                        Text(apps.find { it.id == app }?.label ?: app.ifEmpty { stringResource(R.string.new_auto_any_app) })
                                    }
                                    if (app.isNotEmpty()) TextButton(onClick = { app = "" }) { Text(stringResource(R.string.remove)) }
                                }
                                Text(
                                    stringResource(if (app.isEmpty()) R.string.new_auto_any_app_warning else R.string.new_auto_app_only),
                                    color = Muted,
                                )
                                if (!access) {
                                    Text(stringResource(R.string.new_auto_needs_access), color = Muted)
                                    OutlinedButton(onClick = { context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }) {
                                        Text(stringResource(R.string.new_auto_grant))
                                    }
                                }
                            }
                            Kind.CHARGER -> ChargerFields(connected) { connected = it }
                            Kind.BATTERY -> BatteryFields(level) { level = it }
                            Kind.BLUETOOTH -> BluetoothFields(device, connected, { device = it }) { connected = it }
                            Kind.WIFI -> WifiFields(network, connected, { network = it; message = "" }) { connected = it }
                        }
                        if (message.isNotEmpty()) Text(message, color = Muted)
                        Spacer(Modifier.height(4.dp))
                        SectionLabel(stringResource(R.string.new_auto_label_shortcut))
                        if (shortcuts.isEmpty()) Text(stringResource(R.string.new_auto_no_shortcuts), color = Muted)
                        if (shortcuts.isNotEmpty()) OutlinedTextField(
                            search, { search = it }, singleLine = true, placeholder = { Text(stringResource(R.string.new_auto_search)) },
                            modifier = Modifier.fillMaxWidth(),
                            trailingIcon = if (search.isEmpty()) null else ({
                                IconButton(onClick = { search = "" }) { Icon(Icons.Close, contentDescription = stringResource(R.string.new_auto_clear_search)) }
                            }),
                        )
                        val wanted = search.plainText()
                        val shown = shortcuts.filter { wanted.isEmpty() || wanted in it.name.plainText() || it.id == shortcutId }
                        if (shortcuts.isNotEmpty() && shown.isEmpty()) Text(stringResource(R.string.new_auto_no_match), color = Muted)
                        shown.forEach {
                            val selected = shortcutId == it.id
                            Row(
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color.White)
                                    .border(2.dp, if (selected) Accent else Color.Transparent, RoundedCornerShape(16.dp))
                                    .clickable { shortcutId = it.id }.padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                TintBadge(it.glyph, it.tint, 40.dp)
                                Column(Modifier.weight(1f)) {
                                    Text(it.name, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                                    Text(pluralStringResource(R.plurals.actions_count, it.actions.size, it.actions.size), fontSize = 13.sp, color = Muted)
                                }
                                RadioButton(selected = selected, onClick = { shortcutId = it.id })
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                    }
                    Button(
                        onClick = ::confirm,
                        enabled = trigger != null && shortcutId != null,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp).height(56.dp),
                    ) { Text(stringResource(if (editing == null) R.string.new_auto_create else R.string.save), fontSize = 16.sp, fontWeight = FontWeight.SemiBold) }
                }
            }
        }
    }
}

@Composable
private fun TintBadge(glyph: Glyph, tint: Tint, size: Dp) {
    Box(
        Modifier.size(size).clip(RoundedCornerShape(size / 3)).background(tint.color),
        contentAlignment = Alignment.Center,
    ) { Icon(glyph.icon, contentDescription = null, tint = Color.White) }
}

@Composable
private fun SectionLabel(text: String) {
    Text(text.uppercase(), fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Muted, letterSpacing = 0.8.sp)
}
