package com.quickcut.app.ui.automations

import androidx.compose.ui.res.stringResource
import com.quickcut.app.R
import android.Manifest
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager
import android.net.wifi.WifiManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.quickcut.app.ui.theme.Muted
import kotlin.math.roundToInt

@Composable
private fun WatchingHint() =
    Text(stringResource(R.string.watching_hint, stringResource(R.string.app_name)), color = Muted)

@Composable
fun ConnectionChips(connected: Boolean, onChange: (Boolean) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(selected = connected, onClick = { onChange(true) }, label = { Text(stringResource(R.string.conn_connects)) })
        FilterChip(selected = !connected, onClick = { onChange(false) }, label = { Text(stringResource(R.string.conn_disconnects)) })
    }
}

@Composable
fun ChargerFields(connected: Boolean, onChange: (Boolean) -> Unit) {
    Text(stringResource(R.string.charger_label))
    ConnectionChips(connected, onChange)
    WatchingHint()
}

@Composable
fun BatteryFields(level: Int, onChange: (Int) -> Unit) {
    Text(stringResource(R.string.trig_battery, level))
    Slider(
        value = level.toFloat(), onValueChange = { onChange((it / 5).roundToInt() * 5) },
        valueRange = 5f..95f, steps = 17,
    )
    WatchingHint()
}

private fun Context.bluetoothNames(): List<String> = runCatching {
    getSystemService(BluetoothManager::class.java).adapter?.bondedDevices.orEmpty()
        .mapNotNull { it.name }.sorted()
}.getOrDefault(emptyList())

/** The paired devices are offered; their names can only be read once the user allows it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BluetoothFields(device: String, connected: Boolean, onDevice: (String) -> Unit, onConnected: (Boolean) -> Unit) {
    val context = LocalContext.current
    var allowed by remember {
        mutableStateOf(
            Build.VERSION.SDK_INT < 31 ||
                context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED,
        )
    }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed = it }
    ConnectionChips(connected, onConnected)
    OutlinedTextField(
        device, onDevice, label = { Text(stringResource(R.string.bt_name_label)) }, singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
    if (allowed) {
        val names = remember { context.bluetoothNames() }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            names.forEach { name -> FilterChip(selected = device == name, onClick = { onDevice(name) }, label = { Text(name) }) }
        }
    } else {
        Text(stringResource(R.string.bt_needs_access), color = Muted)
        OutlinedButton(onClick = { ask.launch(Manifest.permission.BLUETOOTH_CONNECT) }) { Text(stringResource(R.string.allow)) }
    }
}

@Suppress("DEPRECATION")
private fun Context.currentWifiName(): String =
    applicationContext.getSystemService(WifiManager::class.java).connectionInfo?.ssid.orEmpty()
        .removeSurrounding("\"").takeUnless { it == "<unknown ssid>" }.orEmpty()

@Composable
fun WifiFields(network: String, connected: Boolean, onNetwork: (String) -> Unit, onConnected: (Boolean) -> Unit) {
    val context = LocalContext.current
    var note by remember { mutableStateOf("") }
    fun readCurrent() {
        val name = context.currentWifiName()
        if (name.isEmpty()) note = context.getString(R.string.wifi_cannot_read)
        else {
            onNetwork(name)
            note = ""
        }
    }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { if (it) readCurrent() }
    ConnectionChips(connected, onConnected)
    OutlinedTextField(
        network, onNetwork, label = { Text(stringResource(R.string.wifi_name_label)) }, singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
    OutlinedButton(onClick = {
        if (context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) readCurrent()
        else ask.launch(Manifest.permission.ACCESS_FINE_LOCATION)
    }) { Text(stringResource(R.string.wifi_use_current)) }
    if (note.isNotEmpty()) Text(note, color = Muted)
    if (network.isNotEmpty()) {
        Text(stringResource(R.string.wifi_needs_location), color = Muted)
    }
    WatchingHint()
}
