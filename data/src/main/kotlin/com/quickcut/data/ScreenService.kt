package com.quickcut.data

import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.widget.TextView
import android.widget.LinearLayout
import android.graphics.drawable.GradientDrawable
import android.graphics.Color
import android.content.ComponentName
import android.content.Context
import android.provider.Settings
import android.content.Intent
import android.graphics.PixelFormat
import android.graphics.Rect
import android.os.Build
import android.os.SystemClock
import android.text.InputType
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.util.Log
import android.view.inputmethod.InputMethodManager
import android.view.accessibility.AccessibilityEvent
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo

/**
 * Lets shortcuts press buttons, write and scroll in other apps. It does nothing by itself: it never reads or keeps
 * what is on screen, it only looks for the one element an action names, and it leaves password fields alone.
 */
@AndroidEntryPoint
class ScreenService : AccessibilityService() {
    @Inject lateinit var recorder: AndroidScreenRecorder

    override fun onServiceConnected() {
        instance = this
        // Many apps mark their own elements as "not important", which hides them from a service unless asked.
        serviceInfo = serviceInfo?.apply { flags = flags or AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS }
    }

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        if (instance === this) instance = null
        return super.onUnbind(intent)
    }

    /** Events are only asked for while recording; otherwise the service hears nothing but window changes. */
    fun listen(on: Boolean) {
        if (on) showBar() else { disarm(); hideBar() }
        serviceInfo = serviceInfo?.apply {
            notificationTimeout = if (on) 0 else 500
            eventTypes = if (on) AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED or AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED
            else AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
        }
    }

    // ---- One step at a time. While recording the app is used normally, with only a small floating bar on top.
    // Android hides where the touches in other windows happen, and many apps never report a tap as an event: so
    // for the one tap the user asks to record, a transparent window covers the screen, sees it, notes what was
    // under the finger, goes away and repeats the touch on the app with a gesture.
    private var bar: LinearLayout? = null
    private var barParams: WindowManager.LayoutParams? = null
    private var addButton: TextView? = null
    private var watcher: View? = null
    private val handler = android.os.Handler(android.os.Looper.getMainLooper())

    val canTapByPosition get() = (serviceInfo?.capabilities ?: 0) and AccessibilityServiceInfo.CAPABILITY_CAN_PERFORM_GESTURES != 0

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    private fun showBar() {
        if (bar != null) return
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT,
        ).apply { gravity = Gravity.TOP or Gravity.START; x = dp(8); y = dp(96) }
        val view = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply { setColor(0xF0202124.toInt()); cornerRadius = dp(18).toFloat() }
            setPadding(dp(6), dp(4), dp(6), dp(6))
        }
        view.addView(handle(view, params))
        addButton = barButton(getString(R.string.bar_tap)) { if (watcher == null) arm() else disarm() }.also { view.addView(it) }
        view.addView(barButton(getString(R.string.bar_back)) {
            disarm()
            if (performGlobalAction(GLOBAL_ACTION_BACK)) recorder.steps?.back()
        })
        view.addView(barButton(getString(R.string.bar_pause)) {
            recorder.steps?.pause()
            android.widget.Toast.makeText(this, getString(R.string.bar_pause_added), android.widget.Toast.LENGTH_SHORT).show()
        })
        view.addView(barButton(getString(R.string.bar_done)) { recorder.finish() })
        runCatching { getSystemService(WindowManager::class.java).addView(view, params) }
            .onSuccess { bar = view; barParams = params }
            .onFailure { Log.w("Quickcut", "Recording bar not added", it) }
    }

    private fun barButton(label: String, onClick: () -> Unit) = TextView(this).apply {
        text = label
        setTextColor(Color.WHITE)
        textSize = 14f
        gravity = Gravity.CENTER
        setPadding(dp(14), dp(10), dp(14), dp(10))
        setOnClickListener { onClick() }
    }

    /** Dragging it moves the bar out of the way of what is underneath. */
    private fun handle(view: View, params: WindowManager.LayoutParams) = TextView(this).apply {
        text = getString(R.string.bar_move)
        setTextColor(Color.LTGRAY)
        textSize = 11f
        gravity = Gravity.CENTER
        setPadding(dp(8), dp(6), dp(8), dp(6))
        var startX = 0
        var startY = 0
        var fromX = 0f
        var fromY = 0f
        setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> { startX = params.x; startY = params.y; fromX = event.rawX; fromY = event.rawY }
                MotionEvent.ACTION_MOVE -> {
                    params.x = startX + (event.rawX - fromX).toInt()
                    params.y = startY + (event.rawY - fromY).toInt()
                    runCatching { getSystemService(WindowManager::class.java).updateViewLayout(view, params) }
                }
            }
            true
        }
    }

    private fun hideBar() {
        bar?.let { runCatching { getSystemService(WindowManager::class.java).removeView(it) } }
        bar = null
        barParams = null
        addButton = null
    }

    /** Waits for the one touch to record, anywhere on the screen. */
    private fun arm() {
        if (watcher != null || !canTapByPosition) return
        val metrics = resources.displayMetrics
        val view = object : View(this) {
            private var downX = 0f
            private var downY = 0f
            private var downTime = 0L
            private var name: String? = null
            private var recorded = true // false for what must not end up in a recording: home screen, keyboard, our own screens
            private val path = Path()
            private var moved = false

            override fun onTouchEvent(event: MotionEvent): Boolean {
                if (event.pointerCount > 1) return true // a second finger is not repeated
                // Positions are on screen, the window starts below the status bar.
                val x = event.rawX
                val y = event.rawY
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        downX = x; downY = y; downTime = event.eventTime; moved = false
                        path.reset(); path.moveTo(x, y)
                        val hit = identify(x.toInt(), y.toInt())
                        name = hit.name
                        recorded = !hit.ignored
                    }
                    MotionEvent.ACTION_MOVE -> {
                        if (Math.hypot((x - downX).toDouble(), (y - downY).toDouble()) > 24 * metrics.density) moved = true
                        path.lineTo(x, y)
                    }
                    MotionEvent.ACTION_UP -> {
                        val duration = (event.eventTime - downTime).coerceIn(30, 3_000)
                        if (!moved && recorded) recordTap(name ?: "@${downX.toInt()},${downY.toInt()}")
                        val touched = Path(path)
                        disarm()
                        // The window must be gone before the touch is repeated, or it would catch it again.
                        handler.postDelayed({ repeatTouch(touched, duration) }, 120)
                    }
                }
                return true
            }
        }
        view.setBackgroundColor(0x1A2196F3) // a faint veil: the next touch is the one recorded
        // The whole screen, under the system bars too: their height differs from phone to phone, and guessing it
        // left strips that could not be recorded.
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            if (Build.VERSION.SDK_INT >= 28) {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
            if (Build.VERSION.SDK_INT >= 30) fitInsetsTypes = 0
        }
        val manager = getSystemService(WindowManager::class.java)
        runCatching { manager.addView(view, params) }
            .onSuccess {
                watcher = view
                addButton?.text = getString(R.string.bar_cancel)
                // The last window added is on top: the bar goes back above the veil.
                bar?.let { runCatching { manager.removeView(it); manager.addView(it, barParams) } }
            }
            .onFailure { Log.w("Quickcut", "Tap window not added", it) }
    }

    private fun disarm() {
        watcher?.let { runCatching { getSystemService(WindowManager::class.java).removeView(it) } }
        watcher = null
        addButton?.text = getString(R.string.bar_tap)
    }

    private fun repeatTouch(path: Path, duration: Long) {
        val stroke = GestureDescription.StrokeDescription(path, 0, duration)
        dispatchGesture(GestureDescription.Builder().addStroke(stroke).build(), null, null)
    }

    private class Hit(val name: String?, val ignored: Boolean)

    /**
     * What is under the finger. Touches on the keyboard, the home screen (where the app to record is opened from),
     * the status bar and this app's own screens are not part of what is recorded.
     */
    private fun identify(x: Int, y: Int): Hit {
        val bounds = Rect()
        val window = windows
            .filter { it.type != AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY && it.getBoundsInScreen(bounds).let { bounds.contains(x, y) } }
            .maxByOrNull { it.layer }
        if (window?.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD) return Hit(null, ignored = true)
        val root = window?.root ?: currentRoot() ?: return Hit(null, ignored = false)
        val pkg = root.packageName?.toString()
        if (pkg == packageName || pkg == "com.android.systemui" || pkg == homePackage || pkg in keyboards) return Hit(null, ignored = true)
        return Hit(nameAt(root, x, y), ignored = false)
    }

    private var lastRecorded = 0L

    private fun keyboardShowing() = windows.any { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD }

    /**
     * Hides the on-screen keyboard if it is up, so that it does not cover the next thing to touch. Back is only sent
     * when a keyboard window is really there: with none, it would leave the screen instead.
     */
    suspend fun closeKeyboard() {
        if (!keyboardShowing()) return
        performGlobalAction(GLOBAL_ACTION_BACK)
        withTimeoutOrNull(1_500) {
            while (keyboardShowing()) delay(100)
        }
        delay(300) // let the screen settle into the room the keyboard left
    }

    private fun recordTap(label: String) {
        lastRecorded = SystemClock.elapsedRealtime()
        recorder.steps?.tap(label, lastRecorded)
    }

    /** The smallest thing under the finger that has a name of its own, or contains one. */
    private fun nameAt(root: AccessibilityNodeInfo, x: Int, y: Int): String? {
        val bounds = Rect()
        var best: AccessibilityNodeInfo? = null
        var bestArea = Long.MAX_VALUE
        // A name that belongs to something filling much of the screen (a map, a page) is not the thing touched.
        val metrics = resources.displayMetrics
        val tooBig = metrics.widthPixels.toLong() * metrics.heightPixels * 4 / 10
        fun walk(node: AccessibilityNodeInfo?) {
            node ?: return
            node.getBoundsInScreen(bounds)
            if (!bounds.contains(x, y) || !node.isVisibleToUser) return
            val area = bounds.width().toLong() * bounds.height()
            if (area < bestArea && area <= tooBig && (node.isClickable || !node.text.isNullOrBlank() || !node.contentDescription.isNullOrBlank())) {
                best = node
                bestArea = area
            }
            for (index in 0 until node.childCount) walk(node.getChild(index))
        }
        walk(root)
        return best?.let { label(it) }
    }

    private val homePackage by lazy {
        packageManager.resolveActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0)
            ?.activityInfo?.packageName
    }

    private val keyboards by lazy {
        getSystemService(InputMethodManager::class.java).enabledInputMethodList.map { it.packageName }.toSet()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        event ?: return
        val steps = recorder.steps ?: return
        val pkg = event.packageName?.toString() ?: return
        if (pkg == packageName || pkg == "com.android.systemui" || pkg == homePackage || pkg in keyboards) return
        val source = event.source
        if (source?.isPassword == true || event.isPassword) return // never recorded
        when (event.eventType) {
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED ->
                if (packageManager.getLaunchIntentForPackage(pkg) != null) steps.app(pkg)
            AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED ->
                // Writing needs the keyboard. A field that changes without it, or right after a tap, was filled
                // by the app itself (choosing a suggestion does that) and is not something the user wrote.
                if (keyboardShowing() && SystemClock.elapsedRealtime() - lastRecorded > 500) steps.text(source?.text?.toString() ?: event.text.joinToString(""))
        }
    }

    /** What to call the touched thing: its text or description, or the first one found inside it. */
    private fun label(node: AccessibilityNodeInfo, depth: Int = 0): String? {
        if (node.isPassword) return null
        val own = if (node.isEditable) node.hintText else node.text
        listOf(own, node.contentDescription).firstOrNull { !it.isNullOrBlank() }?.let { return it.toString().trim().take(60) }
        if (node.isEditable || depth >= 3) return null
        for (index in 0 until node.childCount) node.getChild(index)?.let { child -> label(child, depth + 1)?.let { return it } }
        return null
    }

    override fun onInterrupt() = Unit

    /**
     * The screen in front. Some apps right after they start give no active window yet; then the top application
     * window is used, which has the same content.
     */
    private fun currentRoot(): AccessibilityNodeInfo? = rootInActiveWindow
        ?: windows.filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }.maxByOrNull { it.layer }?.root

    fun frontPackage(): String? = currentRoot()?.packageName?.toString()

    /** First element whose text or description is [wanted]; an exact match beats a partial one. Never a password field. */
    fun find(wanted: String): AccessibilityNodeInfo? {
        // Never this app's own screen: a shortcut started from the editor would otherwise "find" the very words of
        // its action shown there, and a wait would end at once.
        val root = currentRoot()?.takeIf { it.packageName != packageName }
        // Every kind of window but the keyboard: system dialogs (a Wi-Fi or Bluetooth request, a permission) are
        // not application windows.
        val others = windows.filter { it.type != AccessibilityWindowInfo.TYPE_INPUT_METHOD && it.type != AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY }
            .sortedByDescending { it.layer }
            .mapNotNull { it.root }.filter { it.packageName != packageName }
        var candidates = root?.findAccessibilityNodeInfosByText(wanted).orEmpty().filterNot { it.isPassword }
        if (candidates.isEmpty()) {
            // Pop-ups and lists can live in a window of their own, other than the one that has the focus.
            candidates = others.flatMap { it.findAccessibilityNodeInfosByText(wanted).orEmpty() }.filterNot { it.isPassword }
        }
        if (candidates.isEmpty()) {
            // The system's own search misses some elements that are on screen: walk the tree and compare by hand.
            val wantedLower = wanted.lowercase()
            val found = mutableListOf<AccessibilityNodeInfo>()
            fun walk(node: AccessibilityNodeInfo?) {
                node ?: return
                if (!node.isPassword && listOfNotNull(node.text, node.contentDescription).any { it.toString().lowercase().contains(wantedLower) }) found += node
                for (index in 0 until node.childCount) walk(node.getChild(index))
            }
            (listOfNotNull(root) + others).forEach { walk(it) }
            candidates = found
        }
        if (candidates.isEmpty()) {
            if (root == null && others.isEmpty()) {
                Log.d("Quickcut", "No readable window: windows ${windows.size}, types ${windows.map { it.type }}")
            }
            return null
        }
        fun label(node: AccessibilityNodeInfo) = listOfNotNull(node.text, node.contentDescription).map { it.toString() }
        return candidates.firstOrNull { node -> label(node).any { it.equals(wanted, ignoreCase = true) } }
            ?: candidates.firstOrNull()
    }

    fun click(node: AccessibilityNodeInfo): Boolean {
        var current: AccessibilityNodeInfo? = node
        while (current != null) {
            if (current.isClickable && current.isEnabled && current.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true
            current = current.parent
        }
        return false
    }

    /** Touches a point of the screen. Needs the permission to perform gestures. */
    suspend fun tapAt(x: Int, y: Int): Boolean = kotlinx.coroutines.withTimeoutOrNull(2_000) { tapAtUnbounded(x, y) } ?: true

    private suspend fun tapAtUnbounded(x: Int, y: Int): Boolean = kotlinx.coroutines.suspendCancellableCoroutine { continuation ->
        val stroke = GestureDescription.StrokeDescription(Path().apply { moveTo(x.toFloat(), y.toFloat()) }, 0, 50)
        val callback = object : GestureResultCallback() {
            override fun onCompleted(gestureDescription: GestureDescription?) { if (continuation.isActive) continuation.resume(true, null) }
            override fun onCancelled(gestureDescription: GestureDescription?) { if (continuation.isActive) continuation.resume(false, null) }
        }
        if (!dispatchGesture(GestureDescription.Builder().addStroke(stroke).build(), callback, null) && continuation.isActive) {
            continuation.resume(false, null)
        }
    }

    /**
     * Types [text] into the active field the way a keyboard does, in place of what it holds. False when there is no
     * active field or Android is older than 13. Password fields are left alone.
     */
    fun typeAsKeyboard(text: String): Boolean {
        if (Build.VERSION.SDK_INT < 33) return false
        val method = inputMethod ?: return false
        val connection = method.currentInputConnection ?: return false
        val type = method.currentInputEditorInfo?.inputType ?: return false
        if (type == InputType.TYPE_NULL) return false
        check(!isPasswordType(type)) { getString(R.string.err_no_password_fields) }
        connection.performContextMenuAction(android.R.id.selectAll)
        connection.commitText(text, 1, null)
        return true
    }

    private fun isPasswordType(type: Int): Boolean {
        val variation = type and (InputType.TYPE_MASK_CLASS or InputType.TYPE_MASK_VARIATION)
        return variation == InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD ||
            variation == InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
            variation == InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD ||
            variation == InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
    }

    /** The digit keys of the lock screen, by digit, if the PIN pad is showing. */
    fun pinPad(): Map<Char, AccessibilityNodeInfo>? {
        val keys = mutableMapOf<Char, AccessibilityNodeInfo>()
        fun walk(node: AccessibilityNodeInfo?) {
            node ?: return
            val name = (node.text ?: node.contentDescription)?.toString()?.trim()
            if (name != null && name.length == 1 && name[0].isDigit() && !keys.containsKey(name[0])) keys[name[0]] = node
            for (index in 0 until node.childCount) walk(node.getChild(index))
        }
        windows.forEach { walk(it.root) }
        return keys.takeIf { it.size >= 10 }
    }

    /** The area of the lock screen where a pattern is drawn, if it is showing. */
    fun patternArea(): Rect? {
        var found: Rect? = null
        fun walk(node: AccessibilityNodeInfo?) {
            node ?: return
            if (found == null && node.className?.toString()?.contains("PatternView", ignoreCase = true) == true) {
                found = Rect().also { node.getBoundsInScreen(it) }
            }
            for (index in 0 until node.childCount) walk(node.getChild(index))
        }
        windows.forEach { walk(it.root) }
        return found?.takeIf { !it.isEmpty }
    }

    /** The key that confirms the PIN, if the lock screen has one (many confirm by themselves). */
    fun pinEnter(): AccessibilityNodeInfo? {
        val names = setOf("invio", "enter", "ok", "conferma")
        var found: AccessibilityNodeInfo? = null
        fun walk(node: AccessibilityNodeInfo?) {
            node ?: return
            val id = node.viewIdResourceName?.lowercase().orEmpty()
            if (found == null && ((node.contentDescription ?: node.text)?.toString()?.trim()?.lowercase() in names ||
                    id.endsWith("key_enter") || id.endsWith("/enter") || id.endsWith("enter_key"))) found = node
            for (index in 0 until node.childCount) walk(node.getChild(index))
        }
        windows.forEach { walk(it.root) }
        return found
    }

    // Some screens (the lock screen) never report how a gesture ended: waiting for it forever would freeze the run.
    suspend fun swipe(fromX: Int, fromY: Int, toX: Int, toY: Int, millis: Long = 250): Boolean =
        drag(listOf(fromX to fromY, toX to toY), millis)

    /** One finger that never lifts, through [points] in order. */
    suspend fun drag(points: List<Pair<Int, Int>>, millis: Long): Boolean =
        kotlinx.coroutines.withTimeoutOrNull(millis + 1_500) { dragUnbounded(points, millis) } ?: true

    private suspend fun dragUnbounded(points: List<Pair<Int, Int>>, millis: Long): Boolean =
        kotlinx.coroutines.suspendCancellableCoroutine { continuation ->
            val path = Path().apply {
                moveTo(points.first().first.toFloat(), points.first().second.toFloat())
                points.drop(1).forEach { lineTo(it.first.toFloat(), it.second.toFloat()) }
            }
            val callback = object : GestureResultCallback() {
                override fun onCompleted(gestureDescription: GestureDescription?) { if (continuation.isActive) continuation.resume(true, null) }
                override fun onCancelled(gestureDescription: GestureDescription?) { if (continuation.isActive) continuation.resume(false, null) }
            }
            val gesture = GestureDescription.Builder().addStroke(GestureDescription.StrokeDescription(path, 0, millis)).build()
            if (!dispatchGesture(gesture, callback, null) && continuation.isActive) continuation.resume(false, null)
        }

    /** The field that has the keyboard, if any. */
    fun inputField(): AccessibilityNodeInfo? = currentRoot()?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)

    /** The first text field on screen that is not a password, for when none has the keyboard yet. */
    fun firstEditable(): AccessibilityNodeInfo? {
        fun search(node: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
            node ?: return null
            if (node.isEditable && !node.isPassword && node.isVisibleToUser) return node
            for (index in 0 until node.childCount) search(node.getChild(index))?.let { return it }
            return null
        }
        return search(currentRoot())
    }

    fun scrollable(): AccessibilityNodeInfo? {
        fun search(node: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
            node ?: return null
            if (node.isScrollable) return node
            for (index in 0 until node.childCount) search(node.getChild(index))?.let { return it }
            return null
        }
        return search(currentRoot())
    }

    companion object {
        @Volatile var instance: ScreenService? = null
            private set

        private val component = "com.quickcut.app/com.quickcut.data.ScreenService"

        /** On in the system settings, even if Android has not connected the service yet. */
        fun isEnabled(context: Context): Boolean {
            if (instance != null) return true
            val list = Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
            return list?.split(':')?.any { ComponentName.unflattenFromString(it) == ComponentName.unflattenFromString(component) } == true
        }
    }
}
