package com.quickcut.app.ui.editor

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.quickcut.app.R
import com.quickcut.domain.model.Action
import com.quickcut.domain.model.ActionType
import com.quickcut.domain.model.Glyph
import com.quickcut.domain.model.Option
import com.quickcut.domain.model.Output
import com.quickcut.domain.model.Tint

/**
 * How each action is presented; the texts are string resources. [description] is 0 when there is none and
 * [paramLabel] is null when there is nothing to configure.
 */
data class ActionStyle(
    @StringRes val title: Int,
    val glyph: Glyph,
    val tint: Tint,
    @StringRes val description: Int,
    @StringRes val paramLabel: Int? = null,
    val usesInput: Boolean = false,
)

val ActionType.style: ActionStyle
    get() = when (this) {
        ActionType.ASK_INPUT -> ActionStyle(R.string.act_ask_input, Glyph.TEXT, Tint.SLATE, R.string.act_ask_input_desc, paramLabel = R.string.act_ask_input_param)
        ActionType.LOCATION -> ActionStyle(R.string.act_location, Glyph.PIN, Tint.GREEN, R.string.act_location_desc)
        ActionType.TRAVEL_TIME -> ActionStyle(R.string.act_travel_time, Glyph.CLOCK, Tint.ORANGE, R.string.act_travel_time_desc, paramLabel = R.string.act_travel_time_param, usesInput = true)
        ActionType.TEXT -> ActionStyle(R.string.act_text, Glyph.TEXT, Tint.BLUE, R.string.act_text_desc, paramLabel = R.string.act_text_param)
        ActionType.SEND_MESSAGE -> ActionStyle(R.string.act_send_message, Glyph.SEND, Tint.PINK, R.string.act_send_message_desc, usesInput = true)
        ActionType.NOTIFICATION -> ActionStyle(R.string.act_notification, Glyph.BELL, Tint.ORANGE, R.string.act_notification_desc, paramLabel = R.string.act_notification_param)
        ActionType.WEB_REQUEST -> ActionStyle(R.string.act_web_request, Glyph.WEB, Tint.GREEN, R.string.act_web_request_desc, paramLabel = R.string.act_web_request_param)
        ActionType.SEND_INTENT -> ActionStyle(R.string.act_send_intent, Glyph.LINK, Tint.SLATE, R.string.act_send_intent_desc, paramLabel = R.string.act_send_intent_param)
        ActionType.OPEN_APP -> ActionStyle(R.string.act_open_app, Glyph.GRID, Tint.BLUE, R.string.act_open_app_desc, paramLabel = R.string.act_open_app_param)
        ActionType.CLOSE_APP -> ActionStyle(R.string.act_close_app, Glyph.GRID, Tint.PINK, R.string.act_close_app_desc, paramLabel = R.string.act_close_app_param)
        ActionType.DO_NOT_DISTURB -> ActionStyle(R.string.act_do_not_disturb, Glyph.MOON, Tint.PURPLE, R.string.act_do_not_disturb_desc)
        ActionType.CLIPBOARD_COPY -> ActionStyle(R.string.act_clipboard_copy, Glyph.CLIPBOARD, Tint.SLATE, R.string.act_clipboard_copy_desc, usesInput = true)
        ActionType.CLIPBOARD_READ -> ActionStyle(R.string.act_clipboard_read, Glyph.CLIPBOARD, Tint.SLATE, R.string.act_clipboard_read_desc)
        ActionType.OPEN_LINK -> ActionStyle(R.string.act_open_link, Glyph.LINK, Tint.BLUE, R.string.act_open_link_desc, paramLabel = R.string.act_open_link_param)
        ActionType.TORCH -> ActionStyle(R.string.act_torch, Glyph.TORCH, Tint.ORANGE, R.string.act_torch_desc)
        ActionType.VOLUME -> ActionStyle(R.string.act_volume, Glyph.VOLUME, Tint.PINK, R.string.act_volume_desc, paramLabel = R.string.act_volume_param)
        ActionType.MEDIA -> ActionStyle(R.string.act_media, Glyph.PLAY, Tint.PINK, R.string.act_media_desc)
        ActionType.TAP -> ActionStyle(R.string.act_tap, Glyph.TOUCH, Tint.GREEN, R.string.act_tap_desc, paramLabel = R.string.act_tap_param)
        ActionType.TYPE_IN_FIELD -> ActionStyle(R.string.act_type_in_field, Glyph.TEXT, Tint.GREEN, R.string.act_type_in_field_desc, paramLabel = R.string.act_type_in_field_param, usesInput = true)
        ActionType.SCROLL -> ActionStyle(R.string.act_scroll, Glyph.ARROW, Tint.GREEN, R.string.act_scroll_desc)
        ActionType.PRESS_KEY -> ActionStyle(R.string.act_press_key, Glyph.GRID, Tint.GREEN, R.string.act_press_key_desc)
        ActionType.WAIT_FOR -> ActionStyle(R.string.act_wait_for, Glyph.CLOCK, Tint.GREEN, R.string.act_wait_for_desc, paramLabel = R.string.act_wait_for_param)
        ActionType.UNLOCK -> ActionStyle(R.string.act_unlock, Glyph.TOUCH, Tint.PINK, R.string.act_unlock_desc, paramLabel = R.string.act_unlock_param)
        ActionType.LOCK_SCREEN -> ActionStyle(R.string.act_lock_screen, Glyph.TOUCH, Tint.PINK, R.string.act_lock_screen_desc)
        ActionType.PAUSE -> ActionStyle(R.string.act_pause, Glyph.CLOCK, Tint.GREEN, R.string.act_pause_desc, paramLabel = R.string.act_pause_param)
        ActionType.IF -> ActionStyle(R.string.act_if, Glyph.BRANCH, Tint.PURPLE, R.string.act_if_desc, paramLabel = R.string.act_if_param, usesInput = true)
        ActionType.ELSE -> ActionStyle(R.string.act_else, Glyph.BRANCH, Tint.PURPLE, 0)
        ActionType.END_IF -> ActionStyle(R.string.act_end_if, Glyph.BRANCH, Tint.PURPLE, 0)
        ActionType.REPEAT -> ActionStyle(R.string.act_repeat, Glyph.REPEAT, Tint.GREEN, R.string.act_repeat_desc, paramLabel = R.string.act_repeat_param)
        ActionType.END_REPEAT -> ActionStyle(R.string.act_end_repeat, Glyph.REPEAT, Tint.GREEN, 0)
    }

@get:StringRes
val Option.label: Int
    get() = when (this) {
        Option.CONTAINS -> R.string.opt_contains
        Option.EQUALS -> R.string.opt_equals
        Option.NOT_EMPTY -> R.string.opt_not_empty
        Option.GREATER -> R.string.opt_greater
        Option.LESS -> R.string.opt_less
        Option.ON -> R.string.opt_on
        Option.OFF -> R.string.opt_off
        Option.PLAY_PAUSE -> R.string.opt_play_pause
        Option.NEXT -> R.string.opt_next
        Option.PREVIOUS -> R.string.opt_previous
        Option.DOWN -> R.string.opt_down
        Option.UP -> R.string.opt_up
        Option.BACK -> R.string.opt_back
        Option.HOME -> R.string.opt_home
        Option.RECENTS -> R.string.opt_recents
        Option.TO_BROADCAST -> R.string.opt_to_broadcast
        Option.TO_ACTIVITY -> R.string.opt_to_activity
        Option.TO_SERVICE -> R.string.opt_to_service
        Option.RESUME -> R.string.opt_resume
        Option.LOCK_PIN -> R.string.opt_lock_pin
        Option.LOCK_PATTERN -> R.string.opt_lock_pattern
        Option.LOCK_SWIPE -> R.string.opt_lock_swipe
        Option.GET -> R.string.opt_http_get
        Option.POST -> R.string.opt_http_post
        Option.PUT -> R.string.opt_http_put
        Option.PATCH -> R.string.opt_http_patch
        Option.DELETE -> R.string.opt_http_delete
    }

@get:StringRes
private val Output.label: Int
    get() = when (this) {
        Output.ANSWER -> R.string.out_answer
        Output.TEXT -> R.string.out_text
        Output.DURATION -> R.string.out_duration
        Output.LOCATION -> R.string.out_location
        Output.CLIPBOARD -> R.string.out_clipboard
    }

/** Human name of each action's result: "Text", or "Text 2" when several give the same kind. */
@Composable
fun List<Action>.resultNames(): Map<String, String> {
    val labels = Output.entries.associateWith { stringResource(it.label) }
    val producers = filter { it.type.output != null }
    val total = producers.groupingBy { it.type.output }.eachCount()
    val seen = mutableMapOf<Output, Int>()
    return producers.associate { action ->
        val output = action.type.output!!
        val number = (seen[output] ?: 0) + 1
        seen[output] = number
        action.id to if (total.getValue(output) > 1) "${labels.getValue(output)} $number" else labels.getValue(output)
    }
}

/** Stored references carry ids; on screen they carry result names. */
fun String.showReferences(names: Map<String, String>): String =
    Regex("""\{@([^}]+)\}""").replace(this) { "[${names[it.groupValues[1]] ?: "?"}]" }

fun String.storeReferences(names: Map<String, String>): String =
    names.entries.fold(this) { text, (id, name) -> text.replace("[$name]", "{@$id}") }

/** The entry of the catalog that records a sequence in another app instead of adding one action. */
val RecordStyle = ActionStyle(R.string.record_title, Glyph.RECORD, Tint.PINK, R.string.record_desc)

/** How the catalog groups the actions. */
enum class CatalogGroup(@StringRes val label: Int) {
    DATA(R.string.group_data),
    COMMUNICATION(R.string.group_communication),
    OTHER_APPS(R.string.group_other_apps),
    PHONE(R.string.group_phone),
    LOGIC(R.string.group_logic),
}

val ActionType.group: CatalogGroup
    get() = when (this) {
        ActionType.ASK_INPUT, ActionType.TEXT, ActionType.LOCATION, ActionType.TRAVEL_TIME,
        ActionType.CLIPBOARD_COPY, ActionType.CLIPBOARD_READ -> CatalogGroup.DATA
        ActionType.SEND_MESSAGE, ActionType.NOTIFICATION, ActionType.WEB_REQUEST, ActionType.SEND_INTENT, ActionType.OPEN_LINK -> CatalogGroup.COMMUNICATION
        ActionType.OPEN_APP, ActionType.CLOSE_APP, ActionType.TAP, ActionType.TYPE_IN_FIELD, ActionType.SCROLL, ActionType.PRESS_KEY,
        ActionType.WAIT_FOR, ActionType.PAUSE, ActionType.UNLOCK, ActionType.LOCK_SCREEN -> CatalogGroup.OTHER_APPS
        ActionType.DO_NOT_DISTURB, ActionType.TORCH, ActionType.VOLUME, ActionType.MEDIA -> CatalogGroup.PHONE
        ActionType.IF, ActionType.ELSE, ActionType.END_IF, ActionType.REPEAT, ActionType.END_REPEAT -> CatalogGroup.LOGIC
    }
