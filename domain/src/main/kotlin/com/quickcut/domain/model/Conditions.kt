package com.quickcut.domain.model

import java.time.LocalDateTime
import java.time.LocalTime

/** What a condition of an "if" looks at. [needsScreen] ones work through the accessibility service. */
enum class ConditionKind(val defaultValue: String = "", val needsScreen: Boolean = false) {
    SCREEN_LOCKED,
    SCREEN_ON,
    CHARGING,
    /** [Condition.op] is GREATER or LESS, [Condition.value] a percentage. */
    BATTERY("50"),
    DO_NOT_DISTURB,
    /** With an empty value, any network. */
    WIFI,
    /** With an empty value, any device. */
    BLUETOOTH,
    /** "HH:MM-HH:MM", which may go past midnight. */
    TIME_RANGE("08:00-18:00"),
    /** Days as numbers, 1 for Monday to 7 for Sunday, separated by commas. */
    WEEKDAY("1,2,3,4,5"),
    APP_OPEN(needsScreen = true),
    TEXT_VISIBLE(needsScreen = true),
    /** The value handed on by an earlier action, compared with [Condition.value] as [Condition.op] says. */
    RESULT,
}

/** [negated] turns "is" into "is not". [source] is for RESULT only, as in [Action.source]. */
data class Condition(
    val kind: ConditionKind,
    val value: String = kind.defaultValue,
    val op: Option? = when (kind) {
        ConditionKind.BATTERY -> Option.LESS
        ConditionKind.RESULT -> Option.CONTAINS
        else -> null
    },
    val negated: Boolean = false,
    val source: String? = null,
)

/** The conditions of an "if". Those saved by earlier versions only had a comparison with a result. */
val Action.checks: List<Condition>
    get() = conditions.ifEmpty { listOf(Condition(ConditionKind.RESULT, param, option ?: Option.CONTAINS, source = source)) }

private fun time(text: String): LocalTime? = runCatching {
    val (hour, minute) = text.trim().split(":").map { it.toInt() }
    LocalTime.of(hour, minute)
}.getOrNull()

/** Null if [range] is not "HH:MM-HH:MM". The start is inside the range, the end is not. */
fun inTimeRange(range: String, now: LocalTime): Boolean? {
    val from = time(range.substringBefore('-')) ?: return null
    val to = time(range.substringAfter('-', "")) ?: return null
    return if (from <= to) now >= from && now < to else now >= from || now < to
}

fun days(value: String): Set<Int> = value.split(",").mapNotNull { it.trim().toIntOrNull() }.filter { it in 1..7 }.toSet()

fun onDay(value: String, now: LocalDateTime) = now.dayOfWeek.value in days(value)
