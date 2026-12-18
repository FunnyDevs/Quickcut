package com.quickcut.app.ui.editor

import androidx.compose.ui.res.stringResource
import com.quickcut.app.R
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import com.quickcut.domain.model.InstalledApp

@Composable
fun AppPickerDialog(apps: List<InstalledApp>, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    val packages = LocalContext.current.packageManager
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.pick_app)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(query, { query = it }, label = { Text(stringResource(R.string.search)) }, singleLine = true)
                LazyColumn(Modifier.heightIn(max = 380.dp)) {
                    items(apps.filter { it.label.contains(query.trim(), ignoreCase = true) }, key = { it.id }) { app ->
                        val icon = remember(app.id) {
                            runCatching { packages.getApplicationIcon(app.id).toBitmap(96, 96).asImageBitmap() }.getOrNull()
                        }
                        Row(
                            Modifier.fillMaxWidth().clickable { onPick(app.id) }.padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            if (icon != null) Image(icon, contentDescription = null, modifier = Modifier.size(36.dp))
                            Text(app.label)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
