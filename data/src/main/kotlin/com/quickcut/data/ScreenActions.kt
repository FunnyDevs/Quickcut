package com.quickcut.data

import android.accessibilityservice.AccessibilityService
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.view.accessibility.AccessibilityNodeInfo
import com.quickcut.domain.model.Option
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

/** After «Interrompi», screen actions refuse to go on for a few seconds: that ends the shortcut that was running. */
object ScreenStop {
    @Volatile private var until = 0L
    fun request() { until = System.currentTimeMillis() + 15_000 }
    val requested get() = System.currentTimeMillis() < until
}

class StopScreenReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = ScreenStop.request()
}

/** The actions that work on other apps' screens, through [ScreenService]. */
class ScreenActions(private val context: Context) {
    private val waitMillis = 10_000L

    private fun str(@androidx.annotation.StringRes id: Int, vararg args: Any) = context.getString(id, *args)

    private fun service(): ScreenService {
        ScreenService.instance?.let { return it }
        context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        error(str(R.string.err_enable_accessibility))
    }

    /** Shows «Interrompi» while the action runs, since it may wait for a screen that never comes. */
    private suspend fun <T> running(block: suspend () -> T): T {
        check(!ScreenStop.requested) { str(R.string.err_stopped) }
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel("screen", str(R.string.channel_screen), NotificationManager.IMPORTANCE_LOW),
        )
        val stop = PendingIntent.getBroadcast(
            context, 0, Intent(context, StopScreenReceiver::class.java).setPackage(context.packageName),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        manager.notify(NOTIFICATION_ID, Notification.Builder(context, "screen")
            .setSmallIcon(android.R.drawable.ic_media_pause)
            .setContentTitle(str(R.string.notif_running))
            .setOngoing(true)
            .addAction(Notification.Action.Builder(null, str(R.string.notif_stop), stop).build())
            .build())
        try {
            return block()
        } finally {
            manager.cancel(NOTIFICATION_ID)
        }
    }

    /** Polls until [find] gives something, the time is up, or the user stops it. */
    private suspend fun <T : Any> waitFor(what: String, find: () -> T?): T {
        val found = withTimeoutOrNull(waitMillis) {
            var result = find()
            while (result == null) {
                check(!ScreenStop.requested) { str(R.string.err_stopped) }
                delay(300)
                result = find()
            }
            result
        }
        return found ?: error(str(R.string.err_not_on_screen, what))
    }

    /**
     * Like [waitFor], but if the element is not in view after a moment the list is scrolled to look for it,
     * first down to the end and then back up: a recording does not need to remember how far the user scrolled.
     */
    private suspend fun <T : Any> locate(what: String, service: ScreenService, find: () -> T?): T {
        val started = System.currentTimeMillis()
        val found = withTimeoutOrNull(waitMillis) {
            var forward = true
            var turns = 0
            var lastScroll = started
            var result = find()
            while (result == null) {
                check(!ScreenStop.requested) { str(R.string.err_stopped) }
                delay(300)
                result = find()
                val now = System.currentTimeMillis()
                if (result == null && turns < 2 && now - started > 1_500 && now - lastScroll > 900) {
                    lastScroll = now
                    val list = service.scrollable()
                    val moved = list?.performAction(
                        if (forward) AccessibilityNodeInfo.ACTION_SCROLL_FORWARD else AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD,
                    ) == true
                    if (!moved) { forward = !forward; turns++ } // reached an end: try the other way
                }
            }
            result
        }
        return found ?: error(str(R.string.err_not_on_screen, what))
    }

    suspend fun tap(text: String) = running {
        require(text.isNotBlank()) { str(R.string.err_write_tap_text) }
        val service = service()
        // "@x,y" is a position, recorded where the touched thing had no name.
        val position = text.trim().takeIf { it.startsWith("@") }?.drop(1)?.split(",")?.mapNotNull { it.trim().toIntOrNull() }
        if (position != null && position.size == 2) {
            check(service.tapAt(position[0], position[1])) { str(R.string.err_cannot_tap_position) }
            delay(400)
            return@running
        }
        val node = locate(text.trim(), service) { service.find(text.trim()) }
        // A real touch on the element is what the app expects; some custom ones ignore the "click" request.
        val bounds = android.graphics.Rect().also { node.getBoundsInScreen(it) }
        val touched = node.isVisibleToUser && !bounds.isEmpty && service.tapAt(bounds.centerX(), bounds.centerY())
        check(touched || service.click(node)) { str(R.string.err_cannot_tap, text) }
        delay(400) // let the other app react before the next action
    }

    /**
     * Wakes the phone and opens it the way the user chose: a swipe, a PIN or a pattern. One attempt, never repeated:
     * a wrong one tried again and again would lock the phone out. The secret is never logged or put in a message.
     */
    suspend fun unlock(secret: String, mode: Option?) = running {
        val keyguard = context.getSystemService(android.app.KeyguardManager::class.java)
        if (!keyguard.isKeyguardLocked) return@running // already open
        val service = service()
        val power = context.getSystemService(android.os.PowerManager::class.java)
        if (!power.isInteractive) {
            @Suppress("DEPRECATION")
            power.newWakeLock(
                android.os.PowerManager.SCREEN_BRIGHT_WAKE_LOCK or android.os.PowerManager.ACQUIRE_CAUSES_WAKEUP,
                "quickcut:unlock",
            ).acquire(10_000)
            delay(800)
        }
        val screen = context.resources.displayMetrics
        service.swipe(screen.widthPixels / 2, screen.heightPixels * 85 / 100, screen.widthPixels / 2, screen.heightPixels * 30 / 100)
        when (mode) {
            Option.LOCK_SWIPE -> delay(500)
            Option.LOCK_PATTERN -> drawPattern(service, secret.trim())
            else -> typePin(service, secret.trim())
        }
        val opened = withTimeoutOrNull(4_000) {
            while (keyguard.isKeyguardLocked) delay(200)
            true
        }
        check(opened == true) {
            if (mode == Option.LOCK_SWIPE) str(R.string.err_lock_choose)
            else str(if (mode == Option.LOCK_PATTERN) R.string.err_still_locked_pattern else R.string.err_still_locked_pin)
        }
        delay(800)
    }

    suspend fun lockScreen() = running {
        check(android.os.Build.VERSION.SDK_INT >= 28) { str(R.string.err_lock_needs_android9) }
        check(service().performGlobalAction(AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN)) { str(R.string.err_cannot_lock) }
    }

    private suspend fun typePin(service: ScreenService, digits: String) {
        val pad = waitFor(str(R.string.what_pin_pad)) { service.pinPad() }
        check(digits.length in 4..16 && digits.all { it.isDigit() }) { str(R.string.err_write_pin) }
        for (digit in digits) {
            check(!ScreenStop.requested) { str(R.string.err_stopped) }
            val key = pad.getValue(digit)
            val bounds = android.graphics.Rect().also { key.getBoundsInScreen(it) }
            if (bounds.isEmpty || !service.tapAt(bounds.centerX(), bounds.centerY())) service.click(key)
            delay(150)
        }
        service.pinEnter()?.let { enter ->
            val bounds = android.graphics.Rect().also { enter.getBoundsInScreen(it) }
            if (bounds.isEmpty || !service.tapAt(bounds.centerX(), bounds.centerY())) service.click(enter)
        }
    }

    /** The dots are numbered 1 to 9 as they read: left to right, top to bottom. One continuous stroke through them. */
    private suspend fun drawPattern(service: ScreenService, dots: String) {
        val area = waitFor(str(R.string.what_pattern)) { service.patternArea() }
        val numbers = dots.filter { it.isDigit() }.map { it - '0' }
        check(dots.all { it.isDigit() || it in " -,>" } && numbers.size in 4..9 && numbers.all { it in 1..9 } &&
            numbers.toSet().size == numbers.size) { str(R.string.err_write_pattern) }
        val points = numbers.map { dot ->
            val row = (dot - 1) / 3
            val column = (dot - 1) % 3
            (area.left + area.width() * (2 * column + 1) / 6) to (area.top + area.height() * (2 * row + 1) / 6)
        }
        service.drag(points, 150L * points.size + 200)
    }

    suspend fun waitForText(text: String) = running {
        require(text.isNotBlank()) { str(R.string.err_write_wait_text) }
        val service = service()
        locate(text.trim(), service) { service.find(text.trim()) }
        Unit
    }

    suspend fun write(text: String) = running {
        val service = service()
        // Some screens (a Signal chat) show a field without telling accessibility about it: then, on Android 13 and
        // later, the text is typed like a keyboard would, into whatever field is active.
        var typed = false
        val field = waitFor(str(R.string.what_text_field)) {
            val found = service.inputField()?.takeIf { it.isEditable } ?: service.firstEditable() ?: service.inputField()
            if (found != null) return@waitFor found
            typed = service.typeAsKeyboard(text)
            service.rootInActiveWindow.takeIf { typed } // stands for "done", nothing is done with it
        }
        if (typed) {
            delay(300)
            return@running
        }
        check(!field.isPassword) { str(R.string.err_no_password_fields) }
        field.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        val arguments = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        if (!field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, arguments)) {
            // Some fields (custom ones, like a map's search box) refuse to be set: paste instead, then drop the
            // copied text so that it does not stay in the clipboard.
            val clipboard = context.getSystemService(android.content.ClipboardManager::class.java)
            field.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            field.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
            clipboard.setPrimaryClip(android.content.ClipData.newPlainText("", text))
            val pasted = field.performAction(AccessibilityNodeInfo.ACTION_PASTE)
            delay(300)
            runCatching { clipboard.clearPrimaryClip() }
            check(pasted) { str(R.string.err_field_rejects_text) }
        }
        delay(300)
    }

    suspend fun scroll(option: Option?) = running {
        val service = service()
        val node = waitFor(str(R.string.what_scrollable)) { service.scrollable() }
        val action = if (option == Option.UP) AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
        else AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
        check(node.performAction(action)) { str(R.string.err_nothing_to_scroll) }
        delay(400)
    }

    suspend fun press(option: Option?) = running {
        val action = when (option) {
            Option.HOME -> AccessibilityService.GLOBAL_ACTION_HOME
            Option.RECENTS -> AccessibilityService.GLOBAL_ACTION_RECENTS
            else -> AccessibilityService.GLOBAL_ACTION_BACK
        }
        check(service().performGlobalAction(action)) { str(R.string.err_key_no_response) }
        delay(400)
    }

    /**
     * Stops an app completely, so that opening it afterwards starts it from scratch. Android lets an app stop only
     * the background processes of others: for the rest the "Force stop" button of the app's own settings page is
     * pressed, like a person would.
     */
    suspend fun closeApp(id: String) = running {
        check(id != context.packageName) { str(R.string.err_not_closing_self) }
        val service = service()
        service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
        delay(500)
        context.getSystemService(android.app.ActivityManager::class.java).killBackgroundProcesses(id)
        context.startActivity(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.fromParts("package", id, null))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
        delay(1_000)
        val stopLabels = listOf("Forza arresto", "Arresta", "Termina", "Force stop", "Forza chiusura")
        val button = withTimeoutOrNull(5_000) {
            var found: android.view.accessibility.AccessibilityNodeInfo? = null
            while (found == null) {
                check(!ScreenStop.requested) { str(R.string.err_stopped) }
                found = stopLabels.firstNotNullOfOrNull { label -> service.find(label)?.takeIf { it.isClickable || it.parent?.isClickable == true } }
                if (found == null) delay(300)
            }
            found
        }
        // A disabled button means that the app is not running: nothing to close.
        if (button != null && button.isEnabled && service.click(button)) {
            delay(700)
            val confirm = listOf("OK", "Forza arresto", "Arresta", "Termina", "Force stop", "Sì")
            val dialogButton = withTimeoutOrNull(3_000) {
                var found: android.view.accessibility.AccessibilityNodeInfo? = null
                while (found == null) {
                    found = confirm.firstNotNullOfOrNull { label -> service.find(label)?.takeIf { it.isClickable || it.parent?.isClickable == true } }
                    if (found == null) delay(250)
                }
                found
            }
            dialogButton?.let { service.click(it) }
            delay(600)
        }
        service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
        delay(400)
    }

    private companion object {
        const val NOTIFICATION_ID = 4242
    }
}
