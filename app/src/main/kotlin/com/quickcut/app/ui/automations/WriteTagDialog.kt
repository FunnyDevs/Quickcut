package com.quickcut.app.ui.automations

import androidx.compose.ui.res.stringResource
import com.quickcut.app.R
import android.content.Context
import android.app.Activity
import android.nfc.NdefMessage
import android.nfc.NdefRecord
import android.nfc.NfcAdapter
import android.nfc.Tag
import android.nfc.tech.Ndef
import android.nfc.tech.NdefFormatable
import androidx.activity.compose.LocalActivity
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*

private fun write(context: Context, tag: Tag, automationId: String): String = try {
    val message = NdefMessage(NdefRecord.createUri("quickcut://nfc/$automationId"))
    val ndef = Ndef.get(tag)
    if (ndef != null) {
        ndef.use {
            it.connect()
            it.writeNdefMessage(message)
        }
    } else {
        val blank = checkNotNull(NdefFormatable.get(tag)) { context.getString(R.string.tag_incompatible) }
        blank.use {
            it.connect()
            it.format(message)
        }
    }
    context.getString(R.string.tag_written)
} catch (e: Exception) {
    context.getString(R.string.tag_failed)
}

@Composable
fun WriteTagDialog(automationId: String, onDismiss: () -> Unit) {
    val activity: Activity = LocalActivity.current ?: return
    val adapter = remember { NfcAdapter.getDefaultAdapter(activity) }
    var status by remember {
        mutableStateOf(
            activity.getString(if (adapter?.isEnabled == true) R.string.tag_hold else R.string.tag_enable_nfc),
        )
    }
    DisposableEffect(adapter) {
        val flags = NfcAdapter.FLAG_READER_NFC_A or NfcAdapter.FLAG_READER_NFC_B or
            NfcAdapter.FLAG_READER_NFC_F or NfcAdapter.FLAG_READER_NFC_V
        adapter?.enableReaderMode(activity, { tag ->
            val result = write(activity, tag, automationId)
            activity.runOnUiThread { status = result }
        }, flags, null)
        onDispose { adapter?.disableReaderMode(activity) }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.tag_title)) },
        text = { Text(status) },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) } },
    )
}
