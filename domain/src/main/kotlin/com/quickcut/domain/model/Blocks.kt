package com.quickcut.domain.model

private val ActionType.opensBlock get() = this == ActionType.IF || this == ActionType.REPEAT
private val ActionType.closesBlock get() = this == ActionType.END_IF || this == ActionType.END_REPEAT

/** True if every block is closed by its own end, with no crossing, and each "else" sits directly in an "if". */
fun List<Action>.isWellFormed(): Boolean {
    val open = ArrayDeque<ActionType>()
    val hasElse = ArrayDeque<Boolean>()
    for (action in this) {
        when (action.type) {
            ActionType.IF, ActionType.REPEAT -> {
                open.addLast(action.type)
                hasElse.addLast(false)
            }
            ActionType.ELSE -> {
                if (open.lastOrNull() != ActionType.IF || hasElse.last()) return false
                hasElse[hasElse.lastIndex] = true
            }
            ActionType.END_IF, ActionType.END_REPEAT -> {
                val expected = if (action.type == ActionType.END_IF) ActionType.IF else ActionType.REPEAT
                if (open.removeLastOrNull() != expected) return false
                hasElse.removeLast()
            }
            else -> Unit
        }
    }
    return open.isEmpty()
}

/** How far each action is nested, for indentation. */
fun List<Action>.depths(): List<Int> {
    var depth = 0
    return map { action ->
        if (action.type.closesBlock) depth--
        val own = if (action.type == ActionType.ELSE) depth - 1 else depth
        if (action.type.opensBlock) depth++
        own.coerceAtLeast(0)
    }
}

/** Index of the marker closing the block opened at [start]; with [orElse], stops at its "else" if it has one. */
fun List<Action>.blockEnd(start: Int, orElse: Boolean = false): Int {
    var depth = 0
    for (index in start + 1 until size) {
        val type = this[index].type
        when {
            type.opensBlock -> depth++
            type.closesBlock -> if (depth == 0) return index else depth--
            orElse && type == ActionType.ELSE && depth == 0 -> return index
        }
    }
    return lastIndex
}

/** Removing a block's start also removes its "else" and end, keeping what was inside. */
fun List<Action>.without(actionId: String): List<Action> {
    val start = indexOfFirst { it.id == actionId }
    if (start < 0) return this
    if (!this[start].type.opensBlock) return filterNot { it.id == actionId }
    val end = blockEnd(start)
    val middle = blockEnd(start, orElse = true)
    val markers = setOf(start, end) + if (this[middle].type == ActionType.ELSE) setOf(middle) else emptySet()
    return filterIndexed { index, _ -> index !in markers }
}
