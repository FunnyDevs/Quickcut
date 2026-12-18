package com.quickcut.app

import androidx.compose.ui.res.stringResource
import com.quickcut.app.R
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quickcut.app.ui.theme.Muted
import com.quickcut.app.ui.theme.QuickcutTheme
import com.quickcut.domain.usecase.ObserveShortcuts
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/** Pick a shortcut to run: from the share menu, with text, or from the quick settings tile, without. */
@AndroidEntryPoint
class ShareActivity : ComponentActivity() {
    @Inject lateinit var observeShortcuts: ObserveShortcuts
    @Inject lateinit var sharedRun: SharedRun

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val text = intent.getStringExtra(Intent.EXTRA_TEXT).orEmpty()

        setContent {
            QuickcutTheme {
                val shortcuts by observeShortcuts().collectAsState(emptyList())
                Surface(Modifier.fillMaxSize()) {
                    LazyColumn(Modifier.safeDrawingPadding(), contentPadding = PaddingValues(20.dp)) {
                        item {
                            Text(stringResource(if (text.isEmpty()) R.string.share_run else R.string.share_send), fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
                            Text(text, color = Muted, maxLines = 3, overflow = TextOverflow.Ellipsis)
                        }
                        items(shortcuts, key = { it.id }) { shortcut ->
                            Text(
                                shortcut.name,
                                Modifier.fillMaxWidth().clickable { run(shortcut.id, text) }.padding(vertical = 16.dp),
                            )
                        }
                    }
                }
            }
        }
    }

    private fun run(id: String, text: String) {
        sharedRun.request(id, text)
        startActivity(
            Intent(this, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
        )
        finish()
    }
}
