package com.quickcut.data

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import com.quickcut.domain.model.IncomingNotification
import com.quickcut.domain.usecase.TriggerFromNotification
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Hears every notification while the user has given the app notification access, and hands it to the automations
 * waiting for one. Nothing is stored and the text is never logged: it only lives long enough to be compared.
 */
@AndroidEntryPoint
class NotificationWatcher : NotificationListenerService() {
    @Inject lateinit var fromNotification: TriggerFromNotification

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** A notification that is updated arrives again: only a change of content starts anything. */
    private val lastSeen = HashMap<String, Int>()

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        Log.i("Quickcut", "Notification received from ${sbn.packageName}")
        if (sbn.packageName == packageName) return // our own, or a shortcut would trigger itself
        val notification = sbn.notification
        if (notification.flags and (Notification.FLAG_GROUP_SUMMARY or Notification.FLAG_ONGOING_EVENT) != 0) return
        val extras = notification.extras
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = (extras.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: extras.getCharSequence(Notification.EXTRA_TEXT))
            ?.toString().orEmpty()
        if (title.isEmpty() && text.isEmpty()) return
        val hash = 31 * title.hashCode() + text.hashCode()
        synchronized(lastSeen) {
            if (lastSeen.put(sbn.key, hash) == hash) return
            if (lastSeen.size > 200) lastSeen.clear()
        }
        scope.launch {
            try {
                val started = fromNotification(IncomingNotification(sbn.packageName, title, text))
                Log.i("Quickcut", "Notification from ${sbn.packageName}: automations started $started")
            } catch (e: Exception) {
                Log.w("Quickcut", "Notification not handled", e)
            }
        }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        synchronized(lastSeen) { lastSeen.remove(sbn.key) }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
