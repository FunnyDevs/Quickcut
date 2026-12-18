package com.quickcut.domain.usecase

import com.quickcut.domain.model.Message
import com.quickcut.domain.model.plainText
import com.quickcut.domain.repository.AutomationNotifier
import com.quickcut.domain.repository.ShortcutRepository
import kotlinx.coroutines.flow.first
import javax.inject.Inject

sealed interface ExternalRun {
    data class Done(val name: String) : ExternalRun
    /** The shortcut works on the screen, so it waits for a tap on a notification. */
    data class Asked(val name: String) : ExternalRun
    data class Failed(val name: String, val error: Throwable) : ExternalRun
    data object NotFound : ExternalRun
    data object Ambiguous : ExternalRun
}

/**
 * A run requested by another app, by the name of the shortcut, as a voice command would. Always on and without a
 * code, by choice: any app on the phone can ask.
 */
class RunByName @Inject constructor(
    private val shortcuts: ShortcutRepository,
    private val notifier: AutomationNotifier,
    private val runShortcut: RunShortcut,
) {
    suspend operator fun invoke(name: String?, input: String = ""): ExternalRun {
        val wanted = name.orEmpty().plainText()
        if (wanted.isEmpty()) return ExternalRun.NotFound
        val all = shortcuts.shortcuts.first()
        // The exact name wins; otherwise a name that contains what was said, if only one does.
        val matches = all.filter { it.name.plainText() == wanted }
            .ifEmpty { all.filter { wanted in it.name.plainText() } }
        if (matches.isEmpty()) {
            notifier.report(Message(Message.Key.NOT_FOUND_TITLE), Message(Message.Key.NOT_FOUND_TEXT, listOf(name.orEmpty().trim())))
            return ExternalRun.NotFound
        }
        if (matches.size > 1) {
            notifier.report(
                Message(Message.Key.AMBIGUOUS_TITLE),
                Message(Message.Key.AMBIGUOUS_TEXT, listOf(name.orEmpty().trim(), matches.size.toString())),
            )
            return ExternalRun.Ambiguous
        }
        val shortcut = matches.single()
        if (shortcut.actions.any { it.type.needsForeground }) {
            notifier.askToRun(shortcut, input)
            return ExternalRun.Asked(shortcut.name)
        }
        var failure: Throwable? = null
        runShortcut(shortcut, input).collect {
            if (it is RunState.Failed) {
                failure = it.error
                notifier.reportFailure(shortcut, it.error)
            }
        }
        return failure?.let { ExternalRun.Failed(shortcut.name, it) } ?: ExternalRun.Done(shortcut.name)
    }
}
