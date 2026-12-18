package com.quickcut.domain.usecase

import com.quickcut.domain.model.Action
import com.quickcut.domain.model.ActionType
import com.quickcut.domain.model.Option
import com.quickcut.domain.repository.ShortcutRepository
import java.util.UUID
import javax.inject.Inject

/**
 * Turns what the user does in another app into actions. Taps are kept by the name of what was touched, never by
 * position; text typed in one field becomes one action holding the final text; scrolling the same way in a row
 * counts once. What cannot be named is counted in [skipped], so the user knows something was missed.
 */
class StepRecorder {
    private data class Step(val type: ActionType, val param: String = "", val option: Option? = null)

    private val steps = mutableListOf<Step>()
    private var pendingText: String? = null
    private var currentApp: String? = null
    private var lastTapAt = 0L

    var skipped = 0
        private set

    /** The Back key, asked for by the user while recording. */
    fun back() {
        flush()
        steps += Step(ActionType.PRESS_KEY, option = Option.BACK)
    }

    /** A wait, asked for by the user while recording; pressing again makes it longer. */
    fun pause() {
        flush()
        val last = steps.lastOrNull()
        if (last?.type == ActionType.PAUSE) {
            steps[steps.lastIndex] = last.copy(param = ((last.param.toIntOrNull() ?: 0) + 2).toString())
        } else {
            steps += Step(ActionType.PAUSE, "2")
        }
    }

    /** The app in front changed. */
    fun app(id: String) {
        if (id == currentApp) return
        flush()
        currentApp = id
        // An app opened and left at once, with nothing done in it, is not part of the flow.
        if (steps.lastOrNull()?.type == ActionType.OPEN_APP) steps.removeAt(steps.lastIndex)
        steps += Step(ActionType.OPEN_APP, id)
    }

    /** [at] is the time of the touch: the same thing reported twice within a moment (by two sources) counts once. */
    fun tap(label: String, at: Long = 0L) {
        val name = label.trim()
        if (name.isEmpty()) return skip()
        if (steps.lastOrNull()?.let { it.type == ActionType.TAP && it.param == name } == true && at - lastTapAt < 800) return
        flush()
        lastTapAt = at
        steps += Step(ActionType.TAP, name)
    }

    /** The text of the field as it is now; only the last one before something else happens is kept. */
    fun text(value: String) {
        pendingText = value.takeIf { it.isNotEmpty() }
    }

    fun scroll(down: Boolean) {
        flush()
        val option = if (down) Option.DOWN else Option.UP
        if (steps.lastOrNull()?.let { it.type == ActionType.SCROLL && it.option == option } == true) return
        steps += Step(ActionType.SCROLL, option = option)
    }

    fun skip() {
        skipped++
    }

    val isEmpty get() = steps.isEmpty() && pendingText == null

    fun build(): List<Action> {
        flush()
        return steps.map { Action(UUID.randomUUID().toString(), it.type, it.param, it.option) }
    }

    private fun flush() {
        pendingText?.let { steps += Step(ActionType.TYPE_IN_FIELD, it) }
        pendingText = null
    }
}

/** Adds actions at the end of a shortcut. */
class AppendActions @Inject constructor(private val repository: ShortcutRepository) {
    suspend operator fun invoke(shortcutId: String, actions: List<Action>) {
        if (actions.isEmpty()) return
        repository.update { list -> list.map { if (it.id == shortcutId) it.copy(actions = it.actions + actions) else it } }
    }
}
