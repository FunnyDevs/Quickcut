package com.quickcut.app.widget

import com.quickcut.app.R
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import android.widget.Toast
import com.quickcut.domain.usecase.RunInBackground
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import javax.inject.Inject

/** Runs a widget's shortcut without opening the app, for shortcuts Android lets run unseen. */
@AndroidEntryPoint
class WidgetRunReceiver : BroadcastReceiver() {
    @Inject lateinit var runInBackground: RunInBackground

    override fun onReceive(context: Context, intent: Intent) {
        val widgetId = intent.data?.lastPathSegment?.toIntOrNull() ?: return
        val shortcutId = WidgetStore(context).shortcutId(widgetId) ?: return
        val result = goAsync()
        CoroutineScope(Dispatchers.Main).launch {
            try {
                // A receiver may only live about ten seconds.
                val done = withTimeout(9_000) { runInBackground(shortcutId) }
                if (done != null) Toast.makeText(context, context.getString(R.string.run_done, done), Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                Log.w("Quickcut", "Widget failed", e)
            } finally {
                result.finish()
            }
        }
    }
}
