package com.quickcut.app.widget

import androidx.compose.ui.res.stringResource
import com.quickcut.app.R
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
import com.quickcut.app.ui.theme.QuickcutTheme
import com.quickcut.domain.usecase.ObserveShortcuts
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Shown by the launcher when a widget is dropped on the home screen. */
@AndroidEntryPoint
class WidgetConfigActivity : ComponentActivity() {
    @Inject lateinit var observeShortcuts: ObserveShortcuts

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val widgetId = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        val result = Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
        // Leaving without a choice must remove the widget.
        setResult(RESULT_CANCELED, result)
        if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID) return finish()

        setContent {
            QuickcutTheme {
                val shortcuts by observeShortcuts().collectAsState(emptyList())
                Surface(Modifier.fillMaxSize()) {
                    LazyColumn(Modifier.safeDrawingPadding(), contentPadding = PaddingValues(20.dp)) {
                        item { Text(stringResource(R.string.widget_pick), fontSize = 22.sp, fontWeight = FontWeight.ExtraBold) }
                        items(shortcuts, key = { it.id }) { shortcut ->
                            Text(
                                shortcut.name,
                                Modifier.fillMaxWidth().clickable {
                                    WidgetStore(this@WidgetConfigActivity).bind(widgetId, shortcut.id)
                                    lifecycleScope.launch {
                                        updateWidgets(applicationContext, observeShortcuts().first())
                                        setResult(RESULT_OK, result)
                                        finish()
                                    }
                                }.padding(vertical = 16.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}
