package com.quickcut.data

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.WifiManager
import android.os.BatteryManager
import android.os.Build
import android.os.IBinder
import android.util.Log
import com.quickcut.domain.model.DeviceEvent
import com.quickcut.domain.usecase.TriggerFromDevice
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Watches the charger, the battery and Wi-Fi while an automation waits for one of them. Android tells these changes
 * only to a running app, so it runs in the foreground, with its permanent notification.
 */
@AndroidEntryPoint
class DeviceWatcher : Service() {
    @Inject lateinit var trigger: TriggerFromDevice

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val connectivity by lazy { getSystemService(ConnectivityManager::class.java) }

    private var level: Int? = null
    private val wifiNetworks = mutableSetOf<Network>()
    private var wifiName = ""

    private val power = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_POWER_CONNECTED -> fire(DeviceEvent.Power(true))
                Intent.ACTION_POWER_DISCONNECTED -> fire(DeviceEvent.Power(false))
                Intent.ACTION_BATTERY_CHANGED -> {
                    val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 0)
                    if (scale <= 0) return
                    val current = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, 0) * 100 / scale
                    val previous = level
                    level = current
                    // The first reading only says where the battery is now.
                    if (previous != null && current != previous) fire(DeviceEvent.BatteryLevel(previous, current))
                }
            }
        }
    }

    private val wifi = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            val wasConnected = synchronized(wifiNetworks) { wifiNetworks.isNotEmpty().also { wifiNetworks += network } }
            if (wasConnected) return
            scope.launch {
                delay(1_500) // the name is known a moment after the connection
                wifiName = currentWifiName()
                fire(DeviceEvent.Wifi(wifiName, true))
            }
        }

        override fun onLost(network: Network) {
            val left = synchronized(wifiNetworks) { wifiNetworks.remove(network) && wifiNetworks.isEmpty() }
            if (left) fire(DeviceEvent.Wifi(wifiName, false))
        }
    }

    override fun onCreate() {
        super.onCreate()
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel("device", getString(R.string.channel_device), NotificationManager.IMPORTANCE_MIN),
        )
        val notification = Notification.Builder(this, "device")
            .setSmallIcon(android.R.drawable.ic_popup_sync)
            .setContentTitle(getString(R.string.notif_listening))
            .setContentText(getString(R.string.notif_listening_text))
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
        // Where things stand now must not count as a change.
        @Suppress("DEPRECATION")
        connectivity.allNetworks.filter {
            connectivity.getNetworkCapabilities(it)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        }.forEach { wifiNetworks += it }
        if (wifiNetworks.isNotEmpty()) wifiName = currentWifiName()
        registerReceiver(power, IntentFilter().apply {
            addAction(Intent.ACTION_POWER_CONNECTED)
            addAction(Intent.ACTION_POWER_DISCONNECTED)
            addAction(Intent.ACTION_BATTERY_CHANGED)
        })
        connectivity.registerNetworkCallback(
            NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI).build(), wifi,
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int) = START_STICKY

    override fun onDestroy() {
        runCatching { unregisterReceiver(power) }
        runCatching { connectivity.unregisterNetworkCallback(wifi) }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    /** Empty when Android will not say, which happens without the location permission. */
    @Suppress("DEPRECATION")
    private fun currentWifiName(): String =
        applicationContext.getSystemService(WifiManager::class.java).connectionInfo?.ssid.orEmpty()
            .removeSurrounding("\"").takeUnless { it == "<unknown ssid>" }.orEmpty()

    private fun fire(event: DeviceEvent) {
        scope.launch {
            try {
                val started = trigger(event)
                // Never the name of a network or device.
                Log.i("Quickcut", "Event ${event::class.simpleName}: automations started $started")
            } catch (e: Exception) {
                Log.w("Quickcut", "Automation failed", e)
            }
        }
    }

    private companion object {
        const val NOTIFICATION_ID = 4343
    }
}
