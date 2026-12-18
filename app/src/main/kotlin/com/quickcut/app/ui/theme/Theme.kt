package com.quickcut.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.quickcut.domain.model.Tint

val Ink = Color(0xFF171A2B)
val Muted = Color(0xFF5A5F76)
val Accent = Color(0xFF3B46C4)
val Paper = Color(0xFFF5F6FB)
val Chip = Color(0xFFE6E8FB)
val ChipInk = Color(0xFF2B34A0)
val Line = Color(0xFFC5C9E0)
val Outline = Color(0xFF8B91B5)

val Tint.color: Color
    get() = when (this) {
        Tint.BLUE -> Accent
        Tint.ORANGE -> Color(0xFF9A4A10)
        Tint.PURPLE -> Color(0xFF5B35A8)
        Tint.GREEN -> Color(0xFF1F6F54)
        Tint.PINK -> Color(0xFFA8285A)
        Tint.SLATE -> Color(0xFF2D3452)
    }

@Composable
fun QuickcutTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = lightColorScheme(
            primary = Accent,
            onPrimary = Color.White,
            background = Paper,
            onBackground = Ink,
            surface = Color.White,
            onSurface = Ink,
            onSurfaceVariant = Muted,
            surfaceContainer = Color.White,
            surfaceContainerLow = Color.White,
            surfaceContainerHigh = Color.White,
            secondaryContainer = Color(0xFFDFE2FA),
            outline = Outline,
        ),
        typography = Typography().run {
            // Line height follows each text's own size, as in the mockups.
            copy(bodyLarge = bodyLarge.copy(lineHeight = TextUnit.Unspecified, letterSpacing = 0.sp))
        },
        content = content,
    )
}
