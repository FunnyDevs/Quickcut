package com.quickcut.data

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Base64
import android.util.Log
import com.quickcut.domain.usecase.RunByName
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.security.SecureRandom
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Runs waiting for a tap on a notification. The code in the address is random and lives only in memory, so another
 * app cannot start a run just by knowing a shortcut's name.
 */
@Singleton
class PendingRuns @Inject constructor() {
    class Run(val shortcutId: String, val input: String, val expires: Long)

    private val runs = mutableMapOf<String, Run>()

    @Synchronized
    fun add(shortcutId: String, input: String): String {
        val now = System.currentTimeMillis()
        runs.values.removeAll { it.expires < now }
        val bytes = ByteArray(18).also { SecureRandom().nextBytes(it) }
        val nonce = Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
        runs[nonce] = Run(shortcutId, input, now + 10 * 60_000)
        return nonce
    }

    @Synchronized
    fun take(nonce: String): Run? = runs.remove(nonce)?.takeIf { it.expires >= System.currentTimeMillis() }
}

/**
 * Entry for other apps: a broadcast with the action [ACTION], the extra "name" (the shortcut) and, if wanted,
 * "input" (the text the shortcut starts with).
 */
@AndroidEntryPoint
class RunByNameReceiver : BroadcastReceiver() {
    @Inject lateinit var runByName: RunByName

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION) return
        val name = intent.getStringExtra("name")
        val input = intent.getStringExtra("input").orEmpty()
        val result = goAsync()
        // The run goes on after the receiver must give up (about ten seconds).
        val job = scope.launch {
            try {
                val outcome = runByName(name, input)
                Log.i("Quickcut", "External command: ${outcome::class.simpleName}") // never the name or text
            } catch (e: Exception) {
                Log.w("Quickcut", "External command failed", e)
            }
        }
        scope.launch {
            withTimeoutOrNull(9_000) { job.join() }
            result.finish()
        }
    }

    companion object {
        const val ACTION = "com.quickcut.app.action.RUN_SHORTCUT"
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    }
}
