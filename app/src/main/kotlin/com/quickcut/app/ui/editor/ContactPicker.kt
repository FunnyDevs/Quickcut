package com.quickcut.app.ui.editor

import androidx.compose.ui.res.stringResource
import com.quickcut.app.R
import android.app.Activity
import android.content.Intent
import android.provider.ContactsContract.CommonDataKinds.Phone
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import com.quickcut.domain.model.storedLabel

/**
 * The system contact list hands back just the number the user taps, so no contacts permission is needed.
 * [value] is "number|name", or empty to choose the recipient each time.
 */
@Composable
fun ContactPicker(value: String, onPick: (String) -> Unit) {
    val resolver = LocalContext.current.contentResolver
    val contacts = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val uri = result.data?.data.takeIf { result.resultCode == Activity.RESULT_OK }
            ?: return@rememberLauncherForActivityResult
        resolver.query(uri, arrayOf(Phone.NUMBER, Phone.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) onPick("${it.getString(0)}|${it.getString(1).orEmpty().replace('|', ' ')}")
        }
    }
    Column {
        Text(stringResource(R.string.contact_recipient), fontWeight = FontWeight.Bold)
        Text(if (value.isBlank()) stringResource(R.string.contact_ask_later) else value.storedLabel)
        Row {
            TextButton(onClick = { runCatching { contacts.launch(Intent(Intent.ACTION_PICK, Phone.CONTENT_URI)) } }) {
                Text(stringResource(R.string.contact_choose))
            }
            if (value.isNotBlank()) TextButton(onClick = { onPick("") }) { Text(stringResource(R.string.remove)) }
        }
    }
}
