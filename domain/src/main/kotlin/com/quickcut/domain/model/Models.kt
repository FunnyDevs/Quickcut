package com.quickcut.domain.model

/** What kind of value an action hands to the next one; the screens name it in the user's language. */
enum class Output { ANSWER, TEXT, DURATION, LOCATION, CLIPBOARD }

/** [output] is the value the action hands to the next one, null if it just passes its input on. */
enum class ActionType(
    val output: Output?,
    val defaultParam: String = "",
    /** True if Android only allows it while the app is on screen. */
    val needsForeground: Boolean = false,
) {
    ASK_INPUT(Output.ANSWER, needsForeground = true),
    LOCATION(Output.LOCATION, needsForeground = true),
    TRAVEL_TIME(Output.DURATION, "45.4642,9.1900"),
    TEXT(Output.TEXT),
    SEND_MESSAGE(null, needsForeground = true),
    NOTIFICATION(null, "{input}"),
    WEB_REQUEST(Output.ANSWER, "https://example.com"),
    SEND_INTENT(null, "action=com.example.ACTION\npackage=com.example.app\nextra.name=value"),
    OPEN_APP(null, "Chrome", needsForeground = true),
    CLOSE_APP(null, "Chrome", needsForeground = true),
    DO_NOT_DISTURB(null),
    CLIPBOARD_COPY(null),
    CLIPBOARD_READ(Output.CLIPBOARD, needsForeground = true),
    OPEN_LINK(null, "{input}", needsForeground = true),
    TORCH(null),
    VOLUME(null, "50"),
    MEDIA(null),

    // Act on other apps through the accessibility service. They need the screen as the user left it, so
    // a shortcut using them asks first when it starts by itself.
    TAP(null, needsForeground = true),
    TYPE_IN_FIELD(null, "{input}", needsForeground = true),
    SCROLL(null, needsForeground = true),
    PRESS_KEY(null, needsForeground = true),
    WAIT_FOR(null, needsForeground = true),

    /**
     * Wakes the phone and opens it the way the user's lock asks (Android does not tell which one it is, so the user
     * chooses): a plain swipe, a PIN or a pattern. The PIN, or the pattern as the numbers of its dots (1 to 9, left
     * to right and top to bottom), is kept in the action in the clear: whoever can read this app's data can read it.
     * One attempt only, so a wrong one cannot lock the phone out.
     */
    UNLOCK(null, "", needsForeground = true),

    /** Turns the screen off and locks the phone (through the accessibility service). */
    LOCK_SCREEN(null),

    /** Lets time pass, in seconds: for apps still loading whose elements cannot be waited for. */
    PAUSE(null, "2"),

    // Blocks: a flat list where these markers delimit what is conditional or repeated.
    IF(null),
    ELSE(null),
    END_IF(null),
    REPEAT(null, "3"),
    END_REPEAT(null),
}

/** The choices some actions offer besides their text. The first of each group is the default. */
enum class Option {
    CONTAINS, EQUALS, NOT_EMPTY, GREATER, LESS,
    ON, OFF,
    PLAY_PAUSE, NEXT, PREVIOUS,
    DOWN, UP,
    BACK, HOME, RECENTS,
    GET, POST, PUT, PATCH, DELETE,
    TO_BROADCAST, TO_ACTIVITY, TO_SERVICE, RESUME,
    LOCK_PIN, LOCK_PATTERN, LOCK_SWIPE,
}

val ActionType.options: List<Option>
    get() = when (this) {
        ActionType.IF -> listOf(Option.CONTAINS, Option.EQUALS, Option.NOT_EMPTY, Option.GREATER, Option.LESS)
        ActionType.TORCH -> listOf(Option.ON, Option.OFF)
        ActionType.MEDIA -> listOf(Option.PLAY_PAUSE, Option.NEXT, Option.PREVIOUS)
        ActionType.SCROLL -> listOf(Option.DOWN, Option.UP)
        ActionType.PRESS_KEY -> listOf(Option.BACK, Option.HOME, Option.RECENTS)
        ActionType.WEB_REQUEST -> listOf(Option.GET, Option.POST, Option.PUT, Option.PATCH, Option.DELETE)
        ActionType.SEND_INTENT -> listOf(Option.TO_BROADCAST, Option.TO_ACTIVITY, Option.TO_SERVICE)
        ActionType.UNLOCK -> listOf(Option.LOCK_PIN, Option.LOCK_PATTERN) // LOCK_SWIPE only for shortcuts saved earlier
        else -> emptyList()
    }

/**
 * [source] is the id of an earlier action whose result this one takes as input; null means the previous
 * result. Inside [param], `{input}` stands for that input and `{@id}` for the result of action `id`.
 */
data class Action(
    val id: String,
    val type: ActionType,
    val param: String = type.defaultParam,
    val option: Option? = type.options.firstOrNull(),
    val source: String? = null,
    /** For "if" only; read them through [checks]. */
    val conditions: List<Condition> = emptyList(),
    /** For "if" only: one true condition is enough, instead of all of them. */
    val matchAny: Boolean = false,
)

enum class Glyph {
    PIN, CLOCK, TEXT, SEND, MOON, SUN, BOLT, WIFI, BELL, WEB, NFC, GRID, STAR,
    CLIPBOARD, TORCH, VOLUME, PLAY, LINK, BRANCH, REPEAT, TOUCH, ARROW, RECORD,
}

enum class Tint { BLUE, ORANGE, PURPLE, GREEN, PINK, SLATE }

data class Shortcut(
    val id: String,
    val name: String,
    val glyph: Glyph,
    val tint: Tint,
    val actions: List<Action>,
)

sealed interface Trigger {
    data class Time(val hour: Int, val minute: Int) : Trigger
    data class Arrive(val latitude: Double, val longitude: Double, val label: String = "") : Trigger
    /** The charger is plugged in ([connected]) or unplugged. */
    data class Charger(val connected: Boolean = true) : Trigger
    /** The battery drops to [level] percent: once, not again until it has gone above it. */
    data class Battery(val level: Int) : Trigger
    /** A Bluetooth device connects or disconnects; with no [device] name, any of them. */
    data class Bluetooth(val device: String = "", val connected: Boolean = true) : Trigger
    /** A Wi-Fi network is joined or left; with no [network] name, any of them. */
    data class Wifi(val network: String = "", val connected: Boolean = true) : Trigger
    /** Fired by a tag on which the app wrote the automation id. */
    data object Nfc : Trigger
    /**
     * A notification whose title or text contains [text] (case and accents ignored). With [app] set, only that
     * app's notifications count: anyone can post a notification, so a filter by app is what keeps others out.
     */
    data class Notification(val text: String, val app: String = "") : Trigger
}

/** A notification as the phone shows it. */
data class IncomingNotification(val app: String, val title: String, val text: String)

private fun String.plain() = java.text.Normalizer.normalize(lowercase(), java.text.Normalizer.Form.NFD)
    .replace(Regex("\\p{Mn}+"), "")

/** The text in lower case and without accents, to compare names the way a person would. */
fun String.plainText() = plain().trim().replace(Regex("\\s+"), " ")

fun Trigger.Notification.matches(incoming: IncomingNotification): Boolean {
    val wanted = text.trim().plain()
    if (wanted.isEmpty()) return false
    if (app.isNotBlank() && app != incoming.app) return false
    return wanted in incoming.title.plain() || wanted in incoming.text.plain()
}

data class Automation(
    val id: String,
    val trigger: Trigger,
    val shortcutId: String,
    val enabled: Boolean = true,
)

data class Template(
    val id: String,
    val name: String,
    val description: String,
    val glyph: Glyph,
    val tint: Tint,
    val actions: List<Pair<ActionType, String>>,
)

data class InstalledApp(val id: String, val label: String)

/** Some values are stored as "value|label": coordinates with an address, a number with a contact name. */
val String.storedValue: String get() = substringBefore('|')
val String.storedLabel: String get() = substringAfter('|', substringBefore('|'))

data class Place(val latitude: Double, val longitude: Double, val label: String) {
    val coordinates: String get() = "$latitude,$longitude"
    val stored: String get() = "$coordinates|${label.replace('|', ' ')}"
}

/** Something the phone itself did. */
sealed interface DeviceEvent {
    data class Power(val connected: Boolean) : DeviceEvent
    data class BatteryLevel(val previous: Int, val current: Int) : DeviceEvent
    data class Bluetooth(val device: String, val connected: Boolean) : DeviceEvent
    data class Wifi(val network: String, val connected: Boolean) : DeviceEvent
}

fun Trigger.matches(event: DeviceEvent): Boolean = when (this) {
    is Trigger.Charger -> event is DeviceEvent.Power && event.connected == connected
    is Trigger.Battery -> event is DeviceEvent.BatteryLevel && event.previous > level && event.current <= level
    is Trigger.Bluetooth -> event is DeviceEvent.Bluetooth && event.connected == connected && sameName(device, event.device)
    is Trigger.Wifi -> event is DeviceEvent.Wifi && event.connected == connected && sameName(network, event.network)
    else -> false
}

private fun sameName(wanted: String, actual: String) = wanted.isBlank() || wanted.plainText() == actual.plainText()
