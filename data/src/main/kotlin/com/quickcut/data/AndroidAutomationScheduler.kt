package com.quickcut.data

import android.Manifest
import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.net.Uri
import android.os.Build
import com.quickcut.domain.model.Automation
import com.quickcut.domain.model.Trigger
import com.quickcut.domain.repository.AutomationScheduler
import com.quickcut.domain.usecase.nextOccurrence
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.ZonedDateTime
import javax.inject.Inject

private const val RADIUS_METERS = 150f

/** Remembers what was registered, and whether the user is already inside each watched place. */
internal fun schedulerState(context: Context) = context.getSharedPreferences("scheduler", Context.MODE_PRIVATE)

class AndroidAutomationScheduler @Inject constructor(
    @ApplicationContext private val context: Context,
) : AutomationScheduler {
    private val alarms = context.getSystemService(AlarmManager::class.java)
    private val locations = context.getSystemService(LocationManager::class.java)

    override fun sync(automations: List<Automation>) {
        val state = schedulerState(context)
        val enabled = automations.filter { it.enabled }
        val old = state.getStringSet("ids", emptySet()).orEmpty()
        val ids = enabled.map { it.id }.toSet()
        old.forEach { id ->
            alarms.cancel(pending(id, mutable = false))
            locations.removeProximityAlert(pending(id, mutable = true))
            if (id !in ids) state.edit().remove(id).remove("at_$id").apply()
        }
        state.edit().putStringSet("ids", ids).apply()
        watchDevice(enabled.any { it.trigger is Trigger.Charger || it.trigger is Trigger.Battery || it.trigger is Trigger.Wifi })
        enabled.forEach { automation ->
            when (val trigger = automation.trigger) {
                is Trigger.Time -> setAlarm(automation.id, trigger)
                is Trigger.Arrive -> watch(automation.id, trigger)
                Trigger.Nfc -> Unit // the tag itself starts the app
                is Trigger.Notification -> Unit // the notification listener starts it
                is Trigger.Bluetooth -> Unit // the system tells the app even when it is closed
                is Trigger.Charger, is Trigger.Battery, is Trigger.Wifi -> Unit // the watcher below
            }
        }
    }

    /** Charger, battery and Wi-Fi changes are only told to a running app: a service stays up while one is wanted. */
    private fun watchDevice(needed: Boolean) {
        val service = Intent(context, DeviceWatcher::class.java)
        if (!needed) {
            context.stopService(service)
            return
        }
        // Not allowed from the background on recent Android: the next opening of the app starts it.
        runCatching { context.startForegroundService(service) }
            .onFailure { android.util.Log.w("Quickcut", "Phone listening did not start", it) }
    }

    private fun setAlarm(id: String, trigger: Trigger.Time) {
        val at = nextOccurrence(trigger.hour, trigger.minute, ZonedDateTime.now()).toInstant().toEpochMilli()
        val intent = pending(id, mutable = false)
        if (Build.VERSION.SDK_INT < 31 || alarms.canScheduleExactAlarms()) {
            alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, intent)
        } else {
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, intent)
        }
    }

    @SuppressLint("MissingPermission")
    private fun watch(id: String, trigger: Trigger.Arrive) {
        if (context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) return
        val state = schedulerState(context)
        val watched = "${trigger.latitude},${trigger.longitude}"
        if (!state.contains(id) || state.getString("at_$id", null) != watched) {
            // Creating the automation while already there must not count as arriving.
            val last = locations.getProviders(true)
                .mapNotNull { runCatching { locations.getLastKnownLocation(it) }.getOrNull() }
                .maxByOrNull { it.time }
            val inside = last != null && FloatArray(1).also {
                Location.distanceBetween(last.latitude, last.longitude, trigger.latitude, trigger.longitude, it)
            }[0] <= RADIUS_METERS
            state.edit().putBoolean(id, inside).putString("at_$id", watched).apply()
        }
        locations.addProximityAlert(
            trigger.latitude, trigger.longitude, RADIUS_METERS, -1, pending(id, mutable = true),
        )
    }

    /** The location service adds an extra to the intent, so its PendingIntent has to be mutable. */
    private fun pending(id: String, mutable: Boolean): PendingIntent {
        val intent = Intent(context, TriggerReceiver::class.java)
            .setData(Uri.parse("quickcut://${if (mutable) "place" else "time"}/$id"))
        val flag = when {
            !mutable -> PendingIntent.FLAG_IMMUTABLE
            Build.VERSION.SDK_INT >= 31 -> PendingIntent.FLAG_MUTABLE
            else -> 0
        }
        return PendingIntent.getBroadcast(context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or flag)
    }
}
