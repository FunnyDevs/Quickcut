package com.quickcut.app.ui.editor

import androidx.compose.ui.res.stringResource
import com.quickcut.app.R
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.quickcut.app.ui.theme.Muted
import com.quickcut.data.ScreenService

/** Explains the recording and starts it; the user then leaves for the other app, and ends it from the notification. */
@Composable
fun RecordDialog(onDismiss: () -> Unit, start: () -> Boolean) {
    val context = LocalContext.current
    var enabled by remember { mutableStateOf(ScreenService.isEnabled(context)) }
    var failed by remember { mutableStateOf(false) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) enabled = ScreenService.isEnabled(context)
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.record_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.rec_dlg_how))
                Text(stringResource(R.string.rec_dlg_what), color = Muted)
                if (!enabled) {
                    Text(stringResource(R.string.rec_dlg_needs_access, stringResource(R.string.app_name)), color = Muted)
                    OutlinedButton(onClick = { context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }) {
                        Text(stringResource(R.string.open_settings))
                    }
                }
                if (failed) Text(stringResource(R.string.rec_dlg_failed), color = Muted)
            }
        },
        confirmButton = {
            TextButton(
                enabled = enabled,
                onClick = {
                    if (start()) {
                        context.startActivity(
                            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                        )
                        onDismiss()
                    } else {
                        failed = true
                    }
                },
            ) { Text(stringResource(R.string.rec_dlg_start)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
