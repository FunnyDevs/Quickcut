package com.quickcut.data

import android.bluetooth.BluetoothDevice
import android.os.SystemClock
import com.quickcut.domain.model.DeviceEvent
import com.quickcut.domain.usecase.TriggerFromDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.location.LocationManager
import android.util.Log
import com.quickcut.domain.usecase.ManageAutomations
import com.quickcut.domain.usecase.TriggerAutomation
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import javax.inject.Inject

/** A receiver may only live about ten seconds after onReceive. */
private fun BroadcastReceiver.inBackground(block: suspend () -> Unit) {
    val result = goAsync()
    CoroutineScope(Dispatchers.Default).launch {
        try {
            withTimeout(9_000) { block() }
        } catch (e: Exception) {
            Log.w("Quickcut", "Automation failed", e)
        } finally {
            result.finish()
        }
    }
}

@AndroidEntryPoint
class TriggerReceiver : BroadcastReceiver() {
    @Inject lateinit var trigger: TriggerAutomation
    @Inject lateinit var automations: ManageAutomations

    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.data?.lastPathSegment ?: return
        if (intent.data?.host == "place") {
            val entering = intent.getBooleanExtra(LocationManager.KEY_PROXIMITY_ENTERING, false)
            val state = schedulerState(context)
            val wasInside = state.getBoolean(id, false)
            state.edit().putBoolean(id, entering).apply()
            if (!entering || wasInside) return
            inBackground { trigger(id) }
        } else {
            inBackground {
                try {
                    trigger(id)
                } finally {
                    automations.sync() // sets tomorrow's alarm
                }
            }
        }
    }
}

@AndroidEntryPoint
class RescheduleReceiver : BroadcastReceiver() {
    @Inject lateinit var automations: ManageAutomations

    override fun onReceive(context: Context, intent: Intent) = inBackground { automations.sync() }
}

/** Bluetooth connections are told to the app even when it is closed. */
@AndroidEntryPoint
class BluetoothReceiver : BroadcastReceiver() {
    @Inject lateinit var trigger: TriggerFromDevice

    override fun onReceive(context: Context, intent: Intent) {
        val connected = when (intent.action) {
            BluetoothDevice.ACTION_ACL_CONNECTED -> true
            BluetoothDevice.ACTION_ACL_DISCONNECTED -> false
            else -> return
        }
        @Suppress("DEPRECATION")
        val device = intent.getParcelableExtra<BluetoothDevice>(BluetoothDevice.EXTRA_DEVICE) ?: return
        // Reading the name needs a permission the user may not have given: then only "any device" matches.
        val name = runCatching { device.name }.getOrNull().orEmpty()
        // Some devices connect twice, once for each kind of Bluetooth.
        val key = "${device.address} $connected"
        val now = SystemClock.elapsedRealtime()
        if (now - (recent[key] ?: -10_000L) < 5_000) return
        recent[key] = now
        inBackground { trigger(DeviceEvent.Bluetooth(name, connected)) }
    }

    private companion object {
        val recent = mutableMapOf<String, Long>()
    }
}
