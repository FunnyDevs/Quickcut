package com.quickcut.domain.usecase

import com.quickcut.domain.model.ActionType
import com.quickcut.domain.model.Condition
import com.quickcut.domain.model.ConditionKind
import com.quickcut.domain.model.checks
import com.quickcut.domain.model.inTimeRange
import com.quickcut.domain.model.onDay
import java.time.LocalDateTime
import java.time.LocalTime
import com.quickcut.domain.model.Option
import com.quickcut.domain.model.Shortcut
import com.quickcut.domain.model.blockEnd
import com.quickcut.domain.repository.ActionExecutor
import com.quickcut.domain.repository.InputProvider
import kotlinx.coroutines.CancellationException
import com.quickcut.domain.model.Message
import com.quickcut.domain.model.fail
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import javax.inject.Inject

sealed interface RunState {
    data class Running(val index: Int, val total: Int) : RunState
    data class Done(val output: String) : RunState
    data class Failed(val index: Int, val error: Throwable) : RunState
}

private const val MAX_REPEATS = 100
private const val MAX_STEPS = 1_000
private val reference = Regex("""\{@([^}]+)\}""")
private val number = Regex("""-?\d+([.,]\d+)?""")

class RunShortcut @Inject constructor(
    private val executor: ActionExecutor,
    private val inputProvider: InputProvider,
) {
    /** [input] is what the first action receives, for example the text shared from another app. */
    operator fun invoke(shortcut: Shortcut, input: String = ""): Flow<RunState> = flow {
        val actions = shortcut.actions
        val results = mutableMapOf<String, String>()
        val repeats = mutableMapOf<Int, Int>() // start index -> passes left
        var value = input
        var index = 0
        var steps = 0
        val opened = mutableSetOf<String>() // apps already started by this run
        while (index < actions.size) {
            val action = actions[index]
            emit(RunState.Running(index, actions.size))
            try {
                if (++steps > MAX_STEPS) fail(Message.Key.TOO_MANY_STEPS)
                val given = action.source?.let { results[it] } ?: value
                val param = action.param
                    .replace(reference) { results[it.groupValues[1]].orEmpty() }
                    .replace("{input}", given)
                when (action.type) {
                    ActionType.IF -> {
                        suspend fun isTrue(condition: Condition): Boolean {
                            val tested = condition.source?.let { results[it] } ?: value
                            val expected = condition.value
                                .replace(reference) { results[it.groupValues[1]].orEmpty() }
                                .replace("{input}", tested)
                            val result = when (condition.kind) {
                                ConditionKind.RESULT -> matches(condition.op, tested, expected)
                                ConditionKind.TIME_RANGE -> inTimeRange(expected, LocalTime.now())
                                    ?: fail(Message.Key.BAD_TIME_RANGE)
                                ConditionKind.WEEKDAY -> onDay(expected, LocalDateTime.now())
                                else -> executor.holds(condition.copy(value = expected))
                            }
                            return result != condition.negated
                        }
                        // Stops at the first condition that decides, so the others are not read for nothing.
                        var holds = !action.matchAny
                        for (condition in action.checks) {
                            holds = isTrue(condition)
                            if (holds == action.matchAny) break
                        }
                        if (!holds) index = actions.blockEnd(index, orElse = true)
                    }
                    // Reached only after running the "then" branch: skip the other one.
                    ActionType.ELSE -> index = actions.blockEnd(index)
                    ActionType.END_IF -> Unit
                    ActionType.REPEAT -> {
                        val times = param.trim().toIntOrNull()?.coerceIn(0, MAX_REPEATS)
                            ?: fail(Message.Key.BAD_REPEAT_COUNT)
                        if (times == 0) index = actions.blockEnd(index) else repeats[index] = times
                    }
                    ActionType.END_REPEAT -> {
                        val start = repeats.keys.filter { actions.blockEnd(it) == index }.maxOrNull()
                        if (start != null) {
                            val left = repeats.getValue(start) - 1
                            if (left > 0) {
                                repeats[start] = left
                                index = start
                            } else {
                                repeats.remove(start)
                            }
                        }
                    }
                    else -> {
                        value = if (action.type == ActionType.ASK_INPUT) {
                            inputProvider.ask(param) ?: fail(Message.Key.CANCELLED)
                        } else {
                            // An app is started over only the first time: going back to it later in the run keeps its place.
                            val resume = action.type == ActionType.OPEN_APP && !opened.add(param)
                            executor.execute(action.copy(param = param, option = if (resume) Option.RESUME else action.option), given)
                        }
                        results[action.id] = value
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                emit(RunState.Failed(index, e))
                return@flow
            }
            index++
        }
        emit(RunState.Done(value))
    }

    private fun matches(option: Option?, value: String, expected: String): Boolean {
        fun String.asNumber() = number.find(this)?.value?.replace(',', '.')?.toDouble()
        return when (option) {
            Option.EQUALS -> value.trim().equals(expected.trim(), ignoreCase = true)
            Option.NOT_EMPTY -> value.isNotBlank()
            Option.GREATER, Option.LESS -> {
                val left = value.asNumber() ?: fail(Message.Key.NOT_A_NUMBER, value)
                val right = expected.asNumber() ?: fail(Message.Key.NOT_A_NUMBER, expected)
                if (option == Option.GREATER) left > right else left < right
            }
            else -> value.contains(expected.trim(), ignoreCase = true)
        }
    }
}
