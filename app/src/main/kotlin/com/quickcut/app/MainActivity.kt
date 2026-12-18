package com.quickcut.app

import android.content.Intent
import android.os.Bundle
import androidx.fragment.app.FragmentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.lifecycleScope
import com.quickcut.app.ui.AppRoot
import com.quickcut.app.ui.theme.QuickcutTheme
import com.quickcut.app.widget.WidgetStore
import com.quickcut.domain.usecase.ManageAutomations
import com.quickcut.domain.usecase.ObserveAutomations
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : FragmentActivity() {
    @Inject lateinit var manageAutomations: ManageAutomations
    @Inject lateinit var observeAutomations: ObserveAutomations
    @Inject lateinit var sharedRun: SharedRun
    @Inject lateinit var pendingRuns: com.quickcut.data.PendingRuns

    /** Shortcut that an NFC tag or an automation notification asked to run. */
    private var requestedRun by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val bars = SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
        enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
        setContent {
            QuickcutTheme { AppRoot(requestedRun, onRunHandled = { requestedRun = null }) }
        }
        lifecycleScope.launch { manageAutomations.sync() }
        if (savedInstanceState == null) handle(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    private fun handle(intent: Intent) {
        sharedRun.takeShortcutId()?.let {
            requestedRun = it
            return
        }
        // Only someone who knows the random automation id can start a run from outside.
        val id = intent.data?.takeIf { it.scheme == "quickcut" }?.lastPathSegment ?: return
        if (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return
        if (intent.data?.host == "pending") {
            // A run another app asked for, confirmed by tapping the notification: its code is single-use.
            pendingRuns.take(id)?.let {
                sharedRun.request(it.shortcutId, it.input)
                requestedRun = sharedRun.takeShortcutId()
            }
            return
        }
        if (intent.data?.host == "widget") {
            requestedRun = WidgetStore(this).shortcutIdFor(id)
            return
        }
        lifecycleScope.launch {
            requestedRun = observeAutomations().first().find { it.id == id && it.enabled }?.shortcutId
        }
    }
}
