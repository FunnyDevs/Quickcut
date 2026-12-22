package com.quickcut.data

import kotlinx.coroutines.delay
import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import com.quickcut.domain.model.Option
import com.quickcut.domain.model.storedValue
import android.view.KeyEvent
import android.media.AudioManager
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CameraCharacteristics
import android.content.ClipboardManager
import android.content.ClipData
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.net.Uri
import android.os.Build
import android.os.CancellationSignal
import android.provider.Settings
import com.quickcut.domain.model.Action
import com.quickcut.domain.model.ActionType
import com.quickcut.domain.model.Condition
import com.quickcut.domain.repository.ActionExecutor
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.net.HttpURLConnection
import java.net.URL
import javax.inject.Inject
import kotlin.coroutines.resume
import com.quickcut.domain.model.ExtraKind
import com.quickcut.domain.model.HttpRequestSpec
import com.quickcut.domain.model.IntentSpec
import kotlin.math.roundToInt

class AndroidActionExecutor @Inject constructor(
    @ApplicationContext private val context: Context,
) : ActionExecutor {

    private val screen = ScreenActions(context)
    private val phone = PhoneState(context, screen) { packageOf(it) }

    override suspend fun holds(condition: Condition): Boolean = phone.holds(condition)

    override suspend fun execute(action: Action, input: String): String {
        val param = action.param // references are already resolved by RunShortcut
        return when (action.type) {
            ActionType.TEXT -> param
            ActionType.ASK_INPUT -> error("Questions are handled by RunShortcut")
            ActionType.LOCATION -> currentLocation().let { "${it.latitude},${it.longitude}" }
            ActionType.TRAVEL_TIME -> travelTime(input, param.storedValue)
            ActionType.SEND_MESSAGE -> input.also { composeMessage(input, param.storedValue) }
            ActionType.NOTIFICATION -> input.also { notify(param) }
            ActionType.WEB_REQUEST -> request(param, action.option)
            ActionType.SEND_INTENT -> input.also { sendIntent(param, action.option) }
            ActionType.OPEN_APP -> input.also { openApp(param, fresh = action.option != Option.RESUME) }
            ActionType.CLOSE_APP -> input.also { screen.closeApp(packageOf(param)) }
            ActionType.DO_NOT_DISTURB -> input.also { doNotDisturb() }
            ActionType.CLIPBOARD_COPY -> input.also { copy(input) }
            ActionType.CLIPBOARD_READ -> paste()
            ActionType.OPEN_LINK -> input.also { openLink(param) }
            ActionType.TORCH -> input.also { torch(action.option != Option.OFF) }
            ActionType.VOLUME -> input.also { volume(param) }
            ActionType.MEDIA -> input.also { media(action.option) }
            ActionType.TAP -> input.also { screen.tap(param) }
            ActionType.TYPE_IN_FIELD -> input.also { screen.write(param) }
            ActionType.SCROLL -> input.also { screen.scroll(action.option) }
            ActionType.PRESS_KEY -> input.also { screen.press(action.option) }
            ActionType.WAIT_FOR -> input.also { screen.waitForText(param) }
            ActionType.LOCK_SCREEN -> input.also { screen.lockScreen() }
            ActionType.PAUSE -> input.also { pause(param) }
            ActionType.UNLOCK -> input.also { screen.unlock(param, action.option) }
            ActionType.IF, ActionType.ELSE, ActionType.END_IF, ActionType.REPEAT, ActionType.END_REPEAT ->
                error("Blocks are handled by RunShortcut")
        }
    }

    private fun granted(permission: String) =
        context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    private suspend fun currentLocation(): Location {
        check(granted(Manifest.permission.ACCESS_COARSE_LOCATION)) { str(R.string.err_location_permission) }
        val manager = context.getSystemService(LocationManager::class.java)
        val providers = manager.getProviders(true)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val provider = listOf("fused", LocationManager.NETWORK_PROVIDER, LocationManager.GPS_PROVIDER)
                .firstOrNull { it in providers }
            if (provider != null) {
                val fresh = withTimeoutOrNull(10_000) {
                    suspendCancellableCoroutine<Location?> { continuation ->
                        val signal = CancellationSignal()
                        continuation.invokeOnCancellation { signal.cancel() }
                        manager.getCurrentLocation(provider, signal, context.mainExecutor) { continuation.resume(it) }
                    }
                }
                if (fresh != null) return fresh
            }
        }
        return providers.firstNotNullOfOrNull { runCatching { manager.getLastKnownLocation(it) }.getOrNull() }
            ?: error(str(R.string.err_location_unavailable))
    }

    /** Rough estimate: straight-line distance at 40 km/h, no routing service involved. */
    private fun travelTime(from: String, to: String): String {
        fun parse(value: String): Pair<Double, Double> {
            val parts = value.split(",").mapNotNull { it.trim().toDoubleOrNull() }
            require(parts.size == 2) { str(R.string.err_bad_coordinates, value) }
            return parts[0] to parts[1]
        }
        val (fromLat, fromLon) = parse(from)
        val (toLat, toLon) = parse(to)
        val result = FloatArray(1)
        Location.distanceBetween(fromLat, fromLon, toLat, toLon, result)
        val minutes = (result[0] / 1000 / 40 * 60).roundToInt()
        return "$minutes min"
    }

    private fun str(@androidx.annotation.StringRes id: Int, vararg args: Any) = context.getString(id, *args)

    private fun start(intent: Intent) = context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))

    private fun composeMessage(body: String, number: String) {
        start(Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:${Uri.encode(number)}")).putExtra("sms_body", body))
    }

    private fun notify(text: String) {
        val manager = context.getSystemService(NotificationManager::class.java)
        check(manager.areNotificationsEnabled()) { str(R.string.err_notifications_off) }
        manager.createNotificationChannel(
            NotificationChannel("shortcuts", str(R.string.app_name), NotificationManager.IMPORTANCE_DEFAULT),
        )
        val notification = android.app.Notification.Builder(context, "shortcuts")
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(str(R.string.app_name))
            .setContentText(text)
            .build()
        manager.notify(text.hashCode(), notification)
    }

    private suspend fun request(text: String, method: Option?): String = withContext(Dispatchers.IO) {
        val spec = HttpRequestSpec.parse(text)
        require(HttpRequestSpec.isAllowed(spec.url)) {
            str(R.string.err_https_only)
        }
        val verb = when (method) {
            Option.POST -> "POST"; Option.PUT -> "PUT"; Option.PATCH -> "PATCH"; Option.DELETE -> "DELETE"; else -> "GET"
        }
        val connection = URL(spec.url).openConnection() as HttpURLConnection
        connection.connectTimeout = 10_000
        connection.readTimeout = 10_000
        try {
            try {
                connection.requestMethod = verb
            } catch (_: java.net.ProtocolException) {
                // An older HTTP stack that does not know PATCH: the usual way around it.
                connection.requestMethod = "POST"
                connection.setRequestProperty("X-HTTP-Method-Override", verb)
            }
            spec.headers.forEach { (name, value) -> connection.setRequestProperty(name, value) }
            if (spec.body.isNotEmpty() && verb != "GET") {
                if (spec.headers.none { it.first.equals("Content-Type", ignoreCase = true) }) {
                    val json = spec.body.trimStart().let { it.startsWith("{") || it.startsWith("[") }
                    connection.setRequestProperty("Content-Type", if (json) "application/json; charset=utf-8" else "text/plain; charset=utf-8")
                }
                connection.doOutput = true
                connection.outputStream.use { it.write(spec.body.toByteArray(Charsets.UTF_8)) }
            }
            check(connection.responseCode in 200..299) { str(R.string.err_server_status, connection.responseCode) }
            connection.inputStream.bufferedReader().use { reader ->
                val buffer = CharArray(4_000)
                var length = 0
                while (length < buffer.size) {
                    val read = reader.read(buffer, length, buffer.size - length)
                    if (read < 0) break
                    length += read
                }
                String(buffer, 0, length)
            }
        } finally {
            connection.disconnect()
        }
    }

    private fun sendIntent(text: String, target: Option?) {
        val spec = IntentSpec.parse(text)
        val intent = Intent()
        spec.action?.let { intent.action = it }
        spec.packageName?.let { intent.setPackage(it) }
        spec.className?.let { name ->
            intent.setClassName(spec.packageName.orEmpty(), if (name.startsWith(".")) spec.packageName.orEmpty() + name else name)
        }
        val data = spec.data?.let(Uri::parse)
        when {
            data != null && spec.mimeType != null -> intent.setDataAndType(data, spec.mimeType)
            data != null -> intent.data = data
            spec.mimeType != null -> intent.type = spec.mimeType
        }
        spec.categories.forEach(intent::addCategory)
        spec.extras.forEach { extra ->
            when (extra.kind) {
                ExtraKind.STRING -> intent.putExtra(extra.key, extra.value)
                ExtraKind.INT -> intent.putExtra(extra.key, extra.value.toInt())
                ExtraKind.LONG -> intent.putExtra(extra.key, extra.value.toLong())
                ExtraKind.DOUBLE -> intent.putExtra(extra.key, extra.value.toDouble())
                ExtraKind.FLOAT -> intent.putExtra(extra.key, extra.value.toFloat())
                ExtraKind.BOOLEAN -> intent.putExtra(extra.key, extra.value.toBoolean())
            }
        }
        try {
            when (target) {
                Option.TO_ACTIVITY -> start(intent)
                Option.TO_SERVICE -> checkNotNull(context.startService(intent)) { str(R.string.err_intent_no_service) }
                else -> context.sendBroadcast(intent)
            }
        } catch (error: android.content.ActivityNotFoundException) {
            throw IllegalStateException(str(R.string.err_intent_no_app))
        } catch (error: SecurityException) {
            throw IllegalStateException(str(R.string.err_intent_denied))
        } catch (error: IllegalStateException) {
            throw IllegalStateException(str(R.string.err_service_background))
        }
    }

    /** Picked from the list it is a package name; the built-in examples use the visible name. */
    private fun packageOf(name: String): String {
        val packages = context.packageManager
        val launchers = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return name.takeIf { packages.getLaunchIntentForPackage(it) != null }
            ?: packages.queryIntentActivities(launchers, 0)
                .firstOrNull { it.loadLabel(packages).toString().equals(name.trim(), ignoreCase = true) }
                ?.activityInfo?.packageName
            ?: error(str(R.string.err_app_not_found, name))
    }

    /**
     * With [fresh] the app starts over from its first screen, as if it had been closed, with nothing shown to do it.
     * It is not a force stop: an app working in the background (music, navigation) goes on doing so.
     */
    private fun openApp(name: String, fresh: Boolean) {
        val id = packageOf(name)
        val intent = context.packageManager.getLaunchIntentForPackage(id) ?: error(str(R.string.err_app_cannot_open))
        if (fresh && id != context.packageName) {
            context.getSystemService(android.app.ActivityManager::class.java).killBackgroundProcesses(id)
            intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK)
        }
        start(intent)
    }

    private suspend fun pause(param: String) {
        val seconds = param.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it in 0.0..60.0 }
            ?: error(str(R.string.err_pause_range))
        var left = (seconds * 1_000).toLong()
        while (left > 0) {
            check(!ScreenStop.requested) { str(R.string.err_stopped) }
            delay(minOf(left, 200))
            left -= 200
        }
    }

    private fun doNotDisturb() {
        val manager = context.getSystemService(NotificationManager::class.java)
        if (!manager.isNotificationPolicyAccessGranted) {
            start(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
            error(str(R.string.err_dnd_access))
        }
        manager.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY)
    }

    private val clipboard get() = context.getSystemService(ClipboardManager::class.java)

    private suspend fun copy(text: String) = withContext(Dispatchers.Main) {
        clipboard.setPrimaryClip(ClipData.newPlainText(str(R.string.app_name), text))
    }

    private suspend fun paste(): String = withContext(Dispatchers.Main) {
        clipboard.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString()
            ?: error(str(R.string.err_clipboard_empty))
    }

    /** Web addresses only, so a shortcut fed with outside text cannot start arbitrary screens. */
    private fun openLink(address: String) {
        val text = address.trim()
        require(text.isNotEmpty() && text.none { it.isWhitespace() }) { str(R.string.err_bad_address, address) }
        val uri = Uri.parse(if ("://" in text) text else "https://$text")
        require(uri.scheme?.lowercase() in setOf("http", "https")) { str(R.string.err_web_links_only) }
        start(Intent(Intent.ACTION_VIEW, uri))
    }

    private fun torch(on: Boolean) {
        val cameras = context.getSystemService(CameraManager::class.java)
        val camera = cameras.cameraIdList.firstOrNull {
            cameras.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
        } ?: error(str(R.string.err_no_torch))
        cameras.setTorchMode(camera, on)
    }

    private fun volume(value: String) {
        val percent = value.trim().removeSuffix("%").toIntOrNull()?.coerceIn(0, 100)
            ?: error(str(R.string.err_volume_range))
        val audio = context.getSystemService(AudioManager::class.java)
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, (max * percent / 100f).roundToInt(), AudioManager.FLAG_SHOW_UI)
    }

    private fun media(option: Option?) {
        val key = when (option) {
            Option.NEXT -> KeyEvent.KEYCODE_MEDIA_NEXT
            Option.PREVIOUS -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
            else -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
        }
        val audio = context.getSystemService(AudioManager::class.java)
        audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, key))
        audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, key))
    }
}
