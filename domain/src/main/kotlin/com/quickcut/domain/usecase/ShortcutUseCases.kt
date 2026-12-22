package com.quickcut.domain.usecase

import com.quickcut.domain.model.Action
import com.quickcut.domain.model.ActionType
import com.quickcut.domain.model.Condition
import com.quickcut.domain.model.ConditionKind
import com.quickcut.domain.model.blockEnd
import com.quickcut.domain.model.Glyph
import com.quickcut.domain.model.Shortcut
import com.quickcut.domain.model.Template
import com.quickcut.domain.model.Tint
import com.quickcut.domain.model.isWellFormed
import com.quickcut.domain.model.without
import com.quickcut.domain.repository.ShortcutRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.UUID
import javax.inject.Inject

private fun newId() = UUID.randomUUID().toString()

class ObserveShortcuts @Inject constructor(private val repository: ShortcutRepository) {
    operator fun invoke(): Flow<List<Shortcut>> = repository.shortcuts
    fun byId(id: String): Flow<Shortcut?> = repository.shortcuts.map { list -> list.find { it.id == id } }
}

class CreateShortcut @Inject constructor(private val repository: ShortcutRepository) {
    /** [name] is what a shortcut made from scratch is called; a template brings its own. */
    suspend operator fun invoke(template: Template? = null, name: String = "Shortcut"): String {
        val shortcut = Shortcut(
            id = newId(),
            name = template?.name ?: name,
            glyph = template?.glyph ?: Glyph.BOLT,
            tint = template?.tint ?: Tint.BLUE,
            actions = template?.actions.orEmpty().map { (type, param) -> Action(newId(), type, param) },
        )
        repository.update { it + shortcut }
        return shortcut.id
    }
}

class EditShortcut @Inject constructor(
    private val repository: ShortcutRepository,
    private val automations: ManageAutomations,
) {
    suspend fun rename(id: String, name: String) {
        if (name.isBlank()) return
        change(id) { it.copy(name = name.trim()) }
    }

    suspend fun setStyle(id: String, glyph: Glyph, tint: Tint) =
        change(id) { it.copy(glyph = glyph, tint = tint) }

    /** Adding a block also adds the markers that close it. */
    /**
     * [seed] gives the text a new action starts with, which may depend on the user's language. The new actions go
     * before the action [before] (the "else" or the end of a block, to add inside it), or at the end.
     */
    suspend fun addAction(
        id: String,
        type: ActionType,
        before: String? = null,
        seed: (ActionType) -> String = { it.defaultParam },
    ) = change(id) { s ->
        val types = when (type) {
            ActionType.IF -> listOf(ActionType.IF, ActionType.ELSE, ActionType.END_IF)
            ActionType.REPEAT -> listOf(ActionType.REPEAT, ActionType.END_REPEAT)
            else -> listOf(type)
        }
        val added = types.map {
            val action = Action(newId(), it, seed(it))
            if (it == ActionType.IF) action.copy(conditions = listOf(Condition(ConditionKind.SCREEN_LOCKED))) else action
        }
        val index = s.actions.indexOfFirst { it.id == before }.takeIf { it >= 0 } ?: s.actions.size
        s.copy(actions = s.actions.take(index) + added + s.actions.drop(index))
    }

    /**
     * Saves an "if" and adds or removes its "else". An "else" with actions in it stays: removing it would make them
     * part of the other branch.
     */
    suspend fun configureIf(id: String, action: Action, orElse: Boolean) = change(id) { s ->
        val actions = s.actions.map { if (it.id == action.id) action else it }.toMutableList()
        val start = actions.indexOfFirst { it.id == action.id }
        if (start < 0) return@change s
        val middle = actions.blockEnd(start, orElse = true)
        val hasElse = actions[middle].type == ActionType.ELSE
        if (orElse && !hasElse) actions.add(middle, Action(newId(), ActionType.ELSE))
        else if (!orElse && hasElse && actions[middle + 1].type == ActionType.END_IF) actions.removeAt(middle)
        s.copy(actions = actions)
    }

    suspend fun removeAction(id: String, actionId: String) =
        change(id) { s -> s.copy(actions = s.actions.without(actionId)) }

    suspend fun moveAction(id: String, actionId: String, toIndex: Int) = change(id) { s ->
        val action = s.actions.find { it.id == actionId } ?: return@change s
        val others = s.actions - action
        val moved = others.toMutableList().apply { add(toIndex.coerceIn(0, others.size), action) }
        // A move that would break a block is ignored.
        if (moved.isWellFormed()) s.copy(actions = moved) else s    }

    suspend fun configure(id: String, action: Action) =
        change(id) { s -> s.copy(actions = s.actions.map { if (it.id == action.id) action else it }) }

    suspend fun delete(id: String) {
        repository.update { list -> list.filterNot { it.id == id } }
        automations.deleteFor(id)
    }

    private suspend fun change(id: String, transform: (Shortcut) -> Shortcut) =
        repository.update { list -> list.map { if (it.id == id) transform(it) else it } }
}
