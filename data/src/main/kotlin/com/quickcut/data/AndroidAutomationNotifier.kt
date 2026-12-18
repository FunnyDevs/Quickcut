package com.quickcut.data

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import com.quickcut.domain.model.Automation
import com.quickcut.domain.model.Message
import com.quickcut.domain.model.Shortcut
import com.quickcut.domain.repository.AutomationNotifier
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

class AndroidAutomationNotifier @Inject constructor(
    @ApplicationContext private val context: Context,
    private val pending: PendingRuns,
) : AutomationNotifier {

    override fun askToRun(shortcut: Shortcut, input: String) {
        val nonce = pending.add(shortcut.id, input)
        val open = context.packageManager.getLaunchIntentForPackage(context.packageName)!!
            .setData(Uri.parse("quickcut://pending/$nonce"))
        val tap = PendingIntent.getActivity(
            context, shortcut.id.hashCode(), open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        show(shortcut, context.getString(R.string.notif_tap_to_run), tap)
    }

    override fun report(title: Message, message: Message) {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel("automations", context.getString(R.string.channel_automations), NotificationManager.IMPORTANCE_HIGH),
        )
        manager.notify(title.key.hashCode(), Notification.Builder(context, "automations")
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(title.text(context))
            .setContentText(message.text(context))
            .setAutoCancel(true)
            .build())
    }

    override fun askToRun(automation: Automation, shortcut: Shortcut) {
        // The random automation id is what entitles this intent to start a run.
        val open = context.packageManager.getLaunchIntentForPackage(context.packageName)!!
            .setData(Uri.parse("quickcut://run/${automation.id}"))
        val tap = PendingIntent.getActivity(
            context, 0, open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        show(shortcut, context.getString(R.string.notif_tap_to_run), tap)
    }

    override fun reportFailure(shortcut: Shortcut, error: Throwable) = show(shortcut, error.userText(context), null)

    private fun show(shortcut: Shortcut, text: String, tap: PendingIntent?) {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel("automations", context.getString(R.string.channel_automations), NotificationManager.IMPORTANCE_HIGH),
        )
        val notification = Notification.Builder(context, "automations")
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(shortcut.name)
            .setContentText(text)
            .setContentIntent(tap)
            .setAutoCancel(true)
            .build()
        manager.notify(shortcut.id.hashCode(), notification)
    }
}
