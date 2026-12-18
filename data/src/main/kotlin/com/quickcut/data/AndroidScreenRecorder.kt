package com.quickcut.data

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import com.quickcut.domain.repository.ScreenRecorder
import com.quickcut.domain.usecase.AppendActions
import com.quickcut.domain.usecase.StepRecorder
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * While recording, [ScreenService] listens to what the user does and feeds [steps]. It stops by itself after a few
 * minutes, or when the user presses «Fine» (in the floating bar or the notification), and then the steps are added to the shortcut.
 */
@Singleton
class AndroidScreenRecorder @Inject constructor(
    @ApplicationContext private val context: Context,
    private val append: AppendActions,
) : ScreenRecorder {
    @Volatile var steps: StepRecorder? = null
        private set
    private var shortcutId: String? = null
    private val handler = Handler(Looper.getMainLooper())
    private val timeout = Runnable { finish() }

    override val isRecording get() = steps != null

    override fun start(shortcutId: String): Boolean {
        val service = ScreenService.instance ?: return false
        finish()
        this.shortcutId = shortcutId
        steps = StepRecorder()
        service.listen(true)
        notify(
            context.getString(R.string.rec_title),
            context.getString(R.string.rec_text),
            ongoing = true,
        )
        handler.postDelayed(timeout, MAX_MILLIS)
        return true
    }

    /** Ends the recording and adds what was seen to the shortcut. Safe to call when nothing is being recorded. */
    fun finish() {
        // Even with nothing to save, a notification left over from an interrupted recording must go.
        context.getSystemService(NotificationManager::class.java).cancel(NOTIFICATION_ID)
        val recorder = steps ?: return
        val id = shortcutId
        steps = null
        shortcutId = null
        handler.removeCallbacks(timeout)
        ScreenService.instance?.listen(false)
        val actions = recorder.build()
        val skipped = recorder.skipped
        context.getSystemService(NotificationManager::class.java).cancel(NOTIFICATION_ID)
        if (id == null) return
        CoroutineScope(Dispatchers.Default).launch { append(id, actions) }
        val text = when {
            actions.isEmpty() -> context.getString(R.string.rec_none)
            else -> context.resources.getQuantityString(R.plurals.rec_added, actions.size, actions.size) +
                if (skipped > 0) " " + context.resources.getQuantityString(R.plurals.rec_skipped, skipped, skipped) else ""
        }
        notify(context.getString(R.string.rec_done), text, ongoing = false)
    }

    private fun notify(title: String, text: String, ongoing: Boolean) {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel("screen", context.getString(R.string.channel_screen), NotificationManager.IMPORTANCE_LOW))
        val builder = Notification.Builder(context, "screen")
            .setSmallIcon(android.R.drawable.ic_media_pause)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setOngoing(ongoing)
        if (ongoing) {
            val stop = PendingIntent.getBroadcast(
                context, 1, Intent(context, RecordingReceiver::class.java).setPackage(context.packageName),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            builder.addAction(Notification.Action.Builder(null, context.getString(R.string.rec_finish), stop).build())
        } else {
            context.packageManager.getLaunchIntentForPackage(context.packageName)?.let {
                builder.setContentIntent(PendingIntent.getActivity(context, 2, it, PendingIntent.FLAG_IMMUTABLE))
                builder.setAutoCancel(true)
            }
        }
        manager.notify(NOTIFICATION_ID, builder.build())
    }

    private companion object {
        const val NOTIFICATION_ID = 4243
        const val MAX_MILLIS = 10 * 60 * 1000L
    }
}

@AndroidEntryPoint
class RecordingReceiver : BroadcastReceiver() {
    @Inject lateinit var recorder: AndroidScreenRecorder

    override fun onReceive(context: Context, intent: Intent) = recorder.finish()
}
