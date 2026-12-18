package com.quickcut.app.ui.editor

import androidx.compose.ui.res.stringResource
import com.quickcut.app.R
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.quickcut.app.ui.theme.Ink
import com.quickcut.app.ui.theme.color
import com.quickcut.app.ui.theme.icon
import com.quickcut.domain.model.Glyph
import com.quickcut.domain.model.Tint

@get:StringRes
private val Tint.label: Int
    get() = when (this) {
        Tint.BLUE -> R.string.tint_blue
        Tint.ORANGE -> R.string.tint_orange
        Tint.PURPLE -> R.string.tint_purple
        Tint.GREEN -> R.string.tint_green
        Tint.PINK -> R.string.tint_pink
        Tint.SLATE -> R.string.tint_slate
    }

@get:StringRes
private val Glyph.label: Int
    get() = when (this) {
        Glyph.PIN -> R.string.glyph_pin
        Glyph.CLOCK -> R.string.glyph_clock
        Glyph.TEXT -> R.string.glyph_text
        Glyph.SEND -> R.string.glyph_send
        Glyph.MOON -> R.string.glyph_moon
        Glyph.SUN -> R.string.glyph_sun
        Glyph.BOLT -> R.string.glyph_bolt
        Glyph.WIFI -> R.string.glyph_wifi
        Glyph.BELL -> R.string.glyph_bell
        Glyph.WEB -> R.string.glyph_web
        Glyph.NFC -> R.string.glyph_nfc
        Glyph.GRID -> R.string.glyph_grid
        Glyph.STAR -> R.string.glyph_star
        Glyph.CLIPBOARD -> R.string.glyph_clipboard
        Glyph.TORCH -> R.string.glyph_torch
        Glyph.VOLUME -> R.string.glyph_volume
        Glyph.PLAY -> R.string.glyph_play
        Glyph.LINK -> R.string.glyph_link
        Glyph.BRANCH -> R.string.glyph_branch
        Glyph.REPEAT -> R.string.glyph_repeat
        Glyph.TOUCH -> R.string.glyph_touch
        Glyph.ARROW -> R.string.glyph_arrow
        Glyph.RECORD -> R.string.glyph_record
    }

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StyleDialog(glyph: Glyph, tint: Tint, onDismiss: () -> Unit, onChange: (Glyph, Tint) -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.style_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Tint.entries.forEach { option ->
                        val tintName = stringResource(option.label)
                        Box(
                            Modifier
                                .size(48.dp)
                                .clip(RoundedCornerShape(24.dp))
                                .background(option.color)
                                .border(if (option == tint) 4.dp else 0.dp, if (option == tint) Ink else option.color,
                                    RoundedCornerShape(24.dp))
                                .selectable(selected = option == tint) { onChange(glyph, option) }
                                .semantics { contentDescription = tintName },
                        )
                    }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Glyph.entries.forEach { option ->
                        val selected = option == glyph
                        Box(
                            Modifier
                                .size(48.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(if (selected) tint.color else Color(0xFFE6E8FB))
                                .selectable(selected = selected) { onChange(option, tint) },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(option.icon, contentDescription = stringResource(option.label), tint = if (selected) Color.White else Ink)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.done)) } },
    )
}
