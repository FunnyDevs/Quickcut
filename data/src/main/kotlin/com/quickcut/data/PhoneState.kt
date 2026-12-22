package com.quickcut.data

import android.Manifest
import android.annotation.SuppressLint
import android.app.KeyguardManager
import android.app.NotificationManager
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import com.quickcut.domain.model.Condition
import com.quickcut.domain.model.ConditionKind
import com.quickcut.domain.model.Option
import com.quickcut.domain.model.plainText

/** Reads how the phone is right now, for the conditions of an "if". Nothing of it is kept or logged. */
internal class PhoneState(private val context: Context, private val screen: ScreenActions, private val packageOf: (String) -> String) {

    private fun str(id: Int) = context.getString(id)

    fun holds(condition: Condition): Boolean = when (condition.kind) {
        ConditionKind.SCREEN_LOCKED -> context.getSystemService(KeyguardManager::class.java).isKeyguardLocked
        ConditionKind.SCREEN_ON -> context.getSystemService(PowerManager::class.java).isInteractive
        // Plugged in, also when the battery is already full and no longer charging.
        ConditionKind.CHARGING -> context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            ?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0).let { it != null && it != 0 }
        ConditionKind.BATTERY -> {
            val level = context.getSystemService(BatteryManager::class.java).getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
            val wanted = condition.value.trim().removeSuffix("%").trim().toIntOrNull() ?: error(str(R.string.err_bad_battery))
            if (condition.op == Option.GREATER) level > wanted else level < wanted
        }
        ConditionKind.DO_NOT_DISTURB -> context.getSystemService(NotificationManager::class.java).currentInterruptionFilter.let {
            it != NotificationManager.INTERRUPTION_FILTER_ALL && it != NotificationManager.INTERRUPTION_FILTER_UNKNOWN
        }
        ConditionKind.WIFI -> wifi(condition.value)
        ConditionKind.BLUETOOTH -> bluetooth(condition.value)
        ConditionKind.APP_OPEN -> {
            require(condition.value.isNotBlank()) { str(R.string.err_condition_empty) }
            screen.frontApp() == packageOf(condition.value)
        }
        ConditionKind.TEXT_VISIBLE -> {
            require(condition.value.isNotBlank()) { str(R.string.err_condition_empty) }
            screen.shows(condition.value)
        }
        ConditionKind.TIME_RANGE, ConditionKind.WEEKDAY, ConditionKind.RESULT -> error("Handled by RunShortcut")
    }

    @Suppress("DEPRECATION")
    private fun wifi(wanted: String): Boolean {
        val connectivity = context.getSystemService(ConnectivityManager::class.java)
        val connected = connectivity.allNetworks.any {
            connectivity.getNetworkCapabilities(it)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        }
        if (!connected || wanted.isBlank()) return connected
        val name = context.applicationContext.getSystemService(WifiManager::class.java).connectionInfo?.ssid.orEmpty()
            .removeSurrounding("\"")
        // Android hides the name without the location permission: saying "not that network" would be wrong.
        check(name.isNotEmpty() && name != "<unknown ssid>") { str(R.string.err_wifi_name_hidden) }
        return name.plainText() == wanted.plainText()
    }

    @SuppressLint("MissingPermission")
    private fun bluetooth(wanted: String): Boolean {
        check(Build.VERSION.SDK_INT < 31 || context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED) {
            str(R.string.err_bluetooth_permission)
        }
        val adapter = context.getSystemService(BluetoothManager::class.java).adapter ?: return false
        if (!adapter.isEnabled) return false
        // Android has no public way to ask which paired devices are connected, of any kind: this method does.
        val connected = adapter.bondedDevices.orEmpty().filter { device ->
            runCatching { BluetoothDevice::class.java.getMethod("isConnected").invoke(device) as Boolean }
                .getOrElse { error(str(R.string.err_bluetooth_unreadable)) }
        }
        return connected.any { wanted.isBlank() || it.name.orEmpty().plainText() == wanted.plainText() }
    }
}
