package com.quickcut.data

import com.quickcut.domain.model.Action
import android.content.Context
import com.quickcut.domain.model.ActionType
import com.quickcut.domain.model.ActionType.ASK_INPUT
import com.quickcut.domain.model.ActionType.TAP
import com.quickcut.domain.model.ActionType.WAIT_FOR
import com.quickcut.domain.model.ActionType.DO_NOT_DISTURB
import com.quickcut.domain.model.ActionType.LOCATION
import com.quickcut.domain.model.ActionType.NOTIFICATION
import com.quickcut.domain.model.ActionType.OPEN_APP
import com.quickcut.domain.model.ActionType.SEND_MESSAGE
import com.quickcut.domain.model.ActionType.TEXT
import com.quickcut.domain.model.ActionType.TRAVEL_TIME
import com.quickcut.domain.model.ActionType.WEB_REQUEST
import com.quickcut.domain.model.Glyph
import com.quickcut.domain.model.Shortcut
import com.quickcut.domain.model.Template
import com.quickcut.domain.model.Tint
import com.quickcut.domain.repository.TemplateRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

/** What a new action of this type starts with; some seeds are words, so they come in the user's language. */
fun ActionType.seed(context: Context): String = when (this) {
    ASK_INPUT -> context.getString(R.string.seed_ask)
    TEXT -> context.getString(R.string.seed_text)
    TAP -> context.getString(R.string.seed_tap)
    WAIT_FOR -> context.getString(R.string.seed_wait)
    else -> defaultParam
}

private fun Context.text(value: String) = TEXT to value
private fun Context.step(type: ActionType) = type to type.seed(this)

private fun Context.onMyWay() = listOf(step(LOCATION), step(TRAVEL_TIME), step(TEXT), step(SEND_MESSAGE))

private fun shortcut(id: String, name: String, glyph: Glyph, tint: Tint, steps: List<Pair<ActionType, String>>) =
    Shortcut(id, name, glyph, tint, steps.mapIndexed { i, (type, param) -> Action("$id-$i", type, param) })

internal fun defaultShortcuts(c: Context) = listOf(
    shortcut("on-my-way", c.getString(R.string.shortcut_on_my_way), Glyph.SEND, Tint.BLUE, c.onMyWay()),
    shortcut("morning", c.getString(R.string.shortcut_morning), Glyph.SUN, Tint.ORANGE,
        listOf(c.text(c.getString(R.string.seed_good_morning)), c.step(NOTIFICATION))),
    shortcut("night", c.getString(R.string.shortcut_night), Glyph.MOON, Tint.PURPLE, listOf(c.step(DO_NOT_DISTURB))),
    shortcut("wifi", c.getString(R.string.shortcut_guest_wifi), Glyph.WIFI, Tint.GREEN,
        listOf(c.text(c.getString(R.string.seed_guest_password)), c.step(NOTIFICATION))),
    shortcut("focus", c.getString(R.string.shortcut_focus), Glyph.BOLT, Tint.PINK,
        listOf(c.step(DO_NOT_DISTURB), OPEN_APP to c.getString(R.string.seed_clock_app))),
    shortcut("parking", c.getString(R.string.shortcut_parking), Glyph.PIN, Tint.SLATE, listOf(c.step(LOCATION), c.step(NOTIFICATION))),
)

class StaticTemplateRepository @Inject constructor(
    @ApplicationContext private val context: Context,
) : TemplateRepository {
    override fun templates() = with(context) {
        listOf(
            Template("eta", getString(R.string.shortcut_on_my_way), getString(R.string.tpl_eta), Glyph.SEND, Tint.BLUE, onMyWay()),
            Template("routine", getString(R.string.tpl_routine), getString(R.string.tpl_routine_desc), Glyph.SUN, Tint.ORANGE,
                listOf(step(WEB_REQUEST), step(NOTIFICATION))),
            Template("meeting", getString(R.string.tpl_meeting), getString(R.string.tpl_meeting_desc), Glyph.MOON, Tint.PURPLE,
                listOf(step(DO_NOT_DISTURB))),
            Template("ask", getString(R.string.tpl_ask), getString(R.string.tpl_ask_desc), Glyph.BELL, Tint.PINK,
                listOf(step(ActionType.ASK_INPUT), step(NOTIFICATION))),
            Template("forward", getString(R.string.tpl_forward), getString(R.string.tpl_forward_desc), Glyph.SEND, Tint.SLATE,
                listOf(step(SEND_MESSAGE))),
            Template("note", getString(R.string.tpl_note), getString(R.string.tpl_note_desc), Glyph.STAR, Tint.GREEN,
                listOf(text(getString(R.string.seed_call_later)), step(SEND_MESSAGE))),
        )
    }
}
