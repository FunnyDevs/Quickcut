package com.quickcut.app.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp
import com.quickcut.domain.model.Glyph

private fun stroked(path: String, width: Float = 2f) = ImageVector.Builder(
    defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f,
).addPath(
    pathData = addPathNodes(path),
    stroke = SolidColor(Color.Black),
    strokeLineWidth = width,
    strokeLineCap = StrokeCap.Round,
    strokeLineJoin = StrokeJoin.Round,
).build()

private val paths = mapOf(
    Glyph.PIN to "M12 21s-7-6.2-7-11.5a7 7 0 0 1 14 0C19 14.8 12 21 12 21zM12 12a2.5 2.5 0 1 0 0 -5 2.5 2.5 0 0 0 0 5z",
    Glyph.CLOCK to "M12 21a9 9 0 1 0 0 -18 9 9 0 0 0 0 18zM12 7v5l3 2",
    Glyph.TEXT to "M5 6h14M5 12h14M5 18h9",
    Glyph.SEND to "M21 3L10 14M21 3l-7 18-4-7-7-4z",
    Glyph.MOON to "M20 14.5A8.5 8.5 0 0 1 9.5 4a8.5 8.5 0 1 0 10.5 10.5z",
    Glyph.SUN to "M12 16a4 4 0 1 0 0 -8 4 4 0 0 0 0 8zM12 2v2M12 20v2M2 12h2M20 12h2M5 5l1.5 1.5M17.5 17.5L19 19M19 5l-1.5 1.5M6.5 17.5L5 19",
    Glyph.BOLT to "M13 3L5 14h6l-1 7 8-11h-6z",
    Glyph.WIFI to "M3 9a13 13 0 0 1 18 0M6.5 12.5a8 8 0 0 1 11 0M10 16a3 3 0 0 1 4 0M12 19.5v0.01",
    Glyph.BELL to "M6 16v-5a6 6 0 0 1 12 0v5l2 2H4zM10 21h4",
    Glyph.WEB to "M12 21a9 9 0 1 0 0 -18 9 9 0 0 0 0 18zM3 12h18M12 3c3 3 3 15 0 18M12 3c-3 3-3 15 0 18",
    Glyph.NFC to "M7 4h10a3 3 0 0 1 3 3v10a3 3 0 0 1 -3 3H7a3 3 0 0 1 -3 -3V7a3 3 0 0 1 3 -3zM9 16V8l6 8V8",
    Glyph.GRID to "M4 4h6v6H4zM14 4h6v6h-6zM4 14h6v6H4zM14 14h6v6h-6z",
    Glyph.CLIPBOARD to "M9 4h6v3H9zM9 5H6v15h12V5h-3",
    Glyph.TORCH to "M8 3h8v4l-2 3v11h-4V10L8 7zM12 13v2",
    Glyph.VOLUME to "M4 9h4l5-4v14l-5-4H4zM16 9a4 4 0 0 1 0 6",
    Glyph.PLAY to "M7 5l11 7-11 7z",
    Glyph.LINK to "M10 14l4-4M8 11l-3 3a3.5 3.5 0 0 0 5 5l3-3M16 13l3-3a3.5 3.5 0 0 0-5-5l-3 3",
    Glyph.BRANCH to "M5 12h5l4-6h5M10 12l4 6h5",
    Glyph.REPEAT to "M5 11V9a3 3 0 0 1 3-3h11l-3-3M19 13v2a3 3 0 0 1-3 3H5l3 3",
    Glyph.TOUCH to "M12 15a3 3 0 1 0 0 -6 3 3 0 0 0 0 6zM12 3v3M12 18v3M3 12h3M18 12h3",
    Glyph.ARROW to "M12 5v14M6 13l6 6 6-6",
    Glyph.RECORD to "M12 21a9 9 0 1 0 0 -18 9 9 0 0 0 0 18zM12 15a3 3 0 1 0 0 -6 3 3 0 0 0 0 6z",
    Glyph.STAR to "M12 3l2.7 5.6 6.1 0.8-4.5 4.3 1.1 6.1L12 16.9l-5.4 2.9 1.1-6.1-4.5-4.3 6.1-0.8z",
)

private val glyphs = paths.mapValues { stroked(it.value) }

val Glyph.icon: ImageVector get() = glyphs.getValue(this)

/** SVG path in a 24x24 box, for drawing outside Compose. */
val Glyph.path: String get() = paths.getValue(this)

object Icons {
    val Back = stroked("M15 5l-7 7 7 7", 2.2f)
    val Close = stroked("M6 6l12 12M18 6L6 18", 2.2f)
    val More = stroked("M5 12h0.01M12 12h0.01M19 12h0.01", 4f)
    val Drag = stroked("M5 9h14M5 15h14")
    val Delete = stroked("M5 7h14M10 7V4h4v3M7 7l1 13h8l1-13")
}
