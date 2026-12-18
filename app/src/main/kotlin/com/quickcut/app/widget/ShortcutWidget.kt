package com.quickcut.app.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.net.Uri
import android.widget.RemoteViews
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.PathParser
import com.quickcut.app.MainActivity
import com.quickcut.app.R
import com.quickcut.app.ui.theme.color
import com.quickcut.app.ui.theme.path
import com.quickcut.domain.model.Glyph
import com.quickcut.domain.model.Shortcut
import com.quickcut.domain.usecase.ObserveShortcuts
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject

/** Which shortcut each widget on the home screen runs. */
class WidgetStore(context: Context) {
    private val preferences = context.getSharedPreferences("widgets", Context.MODE_PRIVATE)

    fun bind(widgetId: Int, shortcutId: String) = preferences.edit()
        .putString("shortcut_$widgetId", shortcutId)
        .putString("token_$widgetId", UUID.randomUUID().toString())
        .apply()

    fun remove(widgetId: Int) = preferences.edit().remove("shortcut_$widgetId").remove("token_$widgetId").apply()

    fun shortcutId(widgetId: Int): String? = preferences.getString("shortcut_$widgetId", null)

    /** Secret carried by the widget's tap, so other apps cannot start a run. */
    fun token(widgetId: Int): String? = preferences.getString("token_$widgetId", null)

    fun shortcutIdFor(token: String): String? = preferences.all.entries
        .firstOrNull { it.key.startsWith("token_") && it.value == token }
        ?.let { shortcutId(it.key.removePrefix("token_").toInt()) }
}

private fun glyphBitmap(context: Context, glyph: Glyph): Bitmap {
    val size = (28 * context.resources.displayMetrics.density).toInt()
    val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.WHITE
        style = Paint.Style.STROKE
        strokeWidth = 2f
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    Canvas(bitmap).apply {
        scale(size / 24f, size / 24f)
        drawPath(PathParser().parsePathString(glyph.path).toPath().asAndroidPath(), paint)
    }
    return bitmap
}

fun updateWidgets(context: Context, shortcuts: List<Shortcut>) {
    val manager = AppWidgetManager.getInstance(context)
    val store = WidgetStore(context)
    manager.getAppWidgetIds(ComponentName(context, ShortcutWidgetProvider::class.java)).forEach { widgetId ->
        val shortcutId = store.shortcutId(widgetId) ?: return@forEach
        val shortcut = shortcuts.find { it.id == shortcutId }
        val views = RemoteViews(context.packageName, R.layout.widget_shortcut)
        val tint = shortcut?.tint?.color?.toArgb() ?: android.graphics.Color.GRAY
        views.setInt(R.id.widget_background, "setColorFilter", tint)
        views.setTextViewText(R.id.widget_name, shortcut?.name ?: context.getString(R.string.widget_deleted))
        views.setImageViewBitmap(R.id.widget_icon, glyphBitmap(context, shortcut?.glyph ?: Glyph.BOLT))
        views.setOnClickPendingIntent(R.id.widget_root, tapAction(context, store, widgetId, shortcut))
        manager.updateAppWidget(widgetId, views)
    }
}

/** Runs in place when Android allows it; otherwise opens the app, which can show what the run needs. */
private fun tapAction(context: Context, store: WidgetStore, widgetId: Int, shortcut: Shortcut?): PendingIntent {
    val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    if (shortcut != null && shortcut.actions.none { it.type.needsForeground }) {
        val run = Intent(context, WidgetRunReceiver::class.java).setData(Uri.parse("quickcut://widgetrun/$widgetId"))
        return PendingIntent.getBroadcast(context, widgetId, run, flags)
    }
    val open = Intent(context, MainActivity::class.java)
        .setData(Uri.parse("quickcut://widget/${store.token(widgetId)}"))
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
    return PendingIntent.getActivity(context, widgetId, open, flags)
}

@AndroidEntryPoint
class ShortcutWidgetProvider : AppWidgetProvider() {
    @Inject lateinit var observeShortcuts: ObserveShortcuts

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val result = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try {
                updateWidgets(context, observeShortcuts().first())
            } finally {
                result.finish()
            }
        }
    }

    override fun onDeleted(context: Context, ids: IntArray) {
        val store = WidgetStore(context)
        ids.forEach(store::remove)
    }
}
