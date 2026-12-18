package com.quickcut.app

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.os.Bundle
import android.util.Log
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.PathParser
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import com.quickcut.app.ui.theme.color
import com.quickcut.app.ui.theme.path
import com.quickcut.domain.model.Shortcut
import com.quickcut.domain.usecase.ObserveShortcuts
import com.quickcut.domain.usecase.RunInBackground
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

private const val EXTRA_SHORTCUT = "shortcut"
private const val PREFIX = "run:"

/** An icon of the shortcut's own on the home screen, as iOS does with "Add to Home Screen". */
private fun homeIcon(context: Context, shortcut: Shortcut): ShortcutInfoCompat {
    // An adaptive icon: the colour fills the whole square, the launcher cuts the shape it likes.
    val size = (108 * context.resources.displayMetrics.density).toInt()
    val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.WHITE
        style = Paint.Style.STROKE
        strokeWidth = 2f
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    Canvas(bitmap).apply {
        drawColor(shortcut.tint.color.toArgb())
        val glyph = size * 0.42f
        translate((size - glyph) / 2, (size - glyph) / 2)
        scale(glyph / 24f, glyph / 24f)
        drawPath(PathParser().parsePathString(shortcut.glyph.path).toPath().asAndroidPath(), paint)
    }
    val label = shortcut.name.ifBlank { context.getString(R.string.shortcut_default_name) }
    return ShortcutInfoCompat.Builder(context, PREFIX + shortcut.id)
        .setShortLabel(label)
        .setLongLabel(label)
        .setIcon(IconCompat.createWithAdaptiveBitmap(bitmap))
        .setIntent(
            Intent(context, PinnedRunActivity::class.java).setAction(Intent.ACTION_VIEW)
                .putExtra(EXTRA_SHORTCUT, shortcut.id),
        )
        .build()
}

/** Asks the home screen to add the icon. False if the launcher does not support it. */
fun pinToHome(context: Context, shortcut: Shortcut): Boolean =
    ShortcutManagerCompat.isRequestPinShortcutSupported(context) &&
        ShortcutManagerCompat.requestPinShortcut(context, homeIcon(context, shortcut), null)

/** Keeps the icons already on the home screen in step with the shortcuts: name, icon, deletion. */
fun updateHomeIcons(context: Context, shortcuts: List<Shortcut>) {
    runCatching {
        val pinned = ShortcutManagerCompat.getShortcuts(context, ShortcutManagerCompat.FLAG_MATCH_PINNED)
            .map { it.id }.filter { it.startsWith(PREFIX) }
        val (kept, gone) = pinned.partition { id -> shortcuts.any { PREFIX + it.id == id } }
        if (kept.isNotEmpty()) {
            ShortcutManagerCompat.updateShortcuts(
                context, shortcuts.filter { PREFIX + it.id in kept }.map { homeIcon(context, it) },
            )
        }
        if (gone.isNotEmpty()) ShortcutManagerCompat.disableShortcuts(context, gone, context.getString(R.string.shortcut_deleted))
    }.onFailure { Log.w("Quickcut", "Home icons not updated", it) }
}

/**
 * What a home screen icon opens. It shows nothing: shortcuts that can run unseen do, the others open the app. It is
 * not exported, so only the icons this app has created can reach it.
 */
@AndroidEntryPoint
class PinnedRunActivity : ComponentActivity() {
    @Inject lateinit var observeShortcuts: ObserveShortcuts
    @Inject lateinit var runInBackground: RunInBackground
    @Inject lateinit var sharedRun: SharedRun

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val id = intent.getStringExtra(EXTRA_SHORTCUT)
        val app = applicationContext
        if (id != null) {
            CoroutineScope(SupervisorJob() + Dispatchers.Main).launch {
                val shortcut = observeShortcuts().first().find { it.id == id }
                when {
                    shortcut == null -> Toast.makeText(app, app.getString(R.string.shortcut_deleted), Toast.LENGTH_SHORT).show()
                    shortcut.actions.any { it.type.needsForeground } -> {
                        sharedRun.request(id, "")
                        app.startActivity(
                            Intent(app, MainActivity::class.java)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
                        )
                    }
                    else -> runInBackground(id)?.let { Toast.makeText(app, app.getString(R.string.run_done, it), Toast.LENGTH_SHORT).show() }
                }
            }
        }
        finish()
    }
}
