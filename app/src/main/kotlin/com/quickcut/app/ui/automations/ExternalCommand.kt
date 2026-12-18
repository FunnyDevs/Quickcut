package com.quickcut.app.ui.automations

import androidx.compose.ui.res.stringResource
import com.quickcut.app.R
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quickcut.app.ui.theme.Muted

/** How another app asks for a shortcut by name. */
@Composable
fun ExternalCommandCard() {
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.ext_title), fontWeight = FontWeight.Bold, fontSize = 16.sp)
            Text(
                stringResource(R.string.ext_text),
                fontSize = 13.sp, color = Muted,
            )
            Text(
                stringResource(R.string.ext_howto, com.quickcut.data.RunByNameReceiver.ACTION, LocalContext.current.packageName),
                fontSize = 13.sp, color = Muted,
            )
        }
    }
}
