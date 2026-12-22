package com.quickcut.domain.usecase

import com.quickcut.domain.model.DeviceEvent
import com.quickcut.domain.model.matches
import com.quickcut.domain.model.ActionType
import com.quickcut.domain.model.Automation
import com.quickcut.domain.model.IncomingNotification
import com.quickcut.domain.model.Trigger
import com.quickcut.domain.model.matches
import com.quickcut.domain.repository.AutomationNotifier
import com.quickcut.domain.repository.AutomationRepository
import com.quickcut.domain.repository.AutomationScheduler
import com.quickcut.domain.repository.ShortcutRepository
import kotlinx.coroutines.flow.first
import java.time.ZonedDateTime
import java.util.UUID
import javax.inject.Inject

class ManageAutomations @Inject constructor(
    private val repository: AutomationRepository,
    private val scheduler: AutomationScheduler,
) {
    suspend fun create(trigger: Trigger, shortcutId: String): Automation {
        val automation = Automation(UUID.randomUUID().toString(), trigger, shortcutId)
        change { it + automation }
        return automation
    }

    suspend fun edit(id: String, trigger: Trigger, shortcutId: String) =
        change { list -> list.map { if (it.id == id) it.copy(trigger = trigger, shortcutId = shortcutId) else it } }

    suspend fun setEnabled(id: String, enabled: Boolean) =
        change { list -> list.map { if (it.id == id) it.copy(enabled = enabled) else it } }

    suspend fun delete(id: String) = change { list -> list.filterNot { it.id == id } }

    suspend fun deleteFor(shortcutId: String) = change { list -> list.filterNot { it.shortcutId == shortcutId } }

    /** Needed after a reboot or a clock change, which drop or shift what was scheduled. */
    suspend fun sync() = scheduler.sync(repository.automations.first())

    private suspend fun change(transform: (List<Automation>) -> List<Automation>) {
        repository.update(transform)
        sync()
    }
}

private val blockMarkers = setOf(ActionType.IF, ActionType.ELSE, ActionType.END_IF, ActionType.REPEAT, ActionType.END_REPEAT)

/** An event happened while the app may not be on screen. */
class TriggerAutomation @Inject constructor(
    private val automations: AutomationRepository,
    private val shortcuts: ShortcutRepository,
    private val notifier: AutomationNotifier,
    private val runShortcut: RunShortcut,
) {
    suspend operator fun invoke(automationId: String) {
        val automation = automations.automations.first().find { it.id == automationId && it.enabled } ?: return
        val shortcut = shortcuts.shortcuts.first().find { it.id == automation.shortcutId } ?: return
        // Asking would need the phone unlocked: a shortcut that begins by unlocking it is the user's way around that.
        // An "if" or "repeat" around the unlock ("if locked, unlock") does not change that.
        val unlocksFirst = shortcut.actions.firstOrNull { it.type !in blockMarkers }?.type == ActionType.UNLOCK
        if (!unlocksFirst && shortcut.actions.any { it.type.needsForeground }) {
            notifier.askToRun(automation, shortcut)
            return
        }
        runShortcut(shortcut).collect {
            if (it is RunState.Failed) notifier.reportFailure(shortcut, it.error)
        }
    }
}

/** A notification arrived: starts every enabled automation waiting for it. Returns how many started. */
class TriggerFromNotification @Inject constructor(
    private val automations: AutomationRepository,
    private val trigger: TriggerAutomation,
) {
    suspend operator fun invoke(incoming: IncomingNotification): Int {
        val matching = automations.automations.first().filter {
            it.enabled && (it.trigger as? Trigger.Notification)?.matches(incoming) == true
        }
        matching.forEach { trigger(it.id) }
        return matching.size
    }
}

/** The charger, the battery, a Bluetooth device or a Wi-Fi network changed. Returns how many automations started. */
class TriggerFromDevice @Inject constructor(
    private val automations: AutomationRepository,
    private val trigger: TriggerAutomation,
) {
    suspend operator fun invoke(event: DeviceEvent): Int {
        val matching = automations.automations.first().filter { it.enabled && it.trigger.matches(event) }
        matching.forEach { trigger(it.id) }
        return matching.size
    }
}

/** A run started by the user from outside the app. Returns the shortcut's name if it went through. */
class RunInBackground @Inject constructor(
    private val shortcuts: ShortcutRepository,
    private val notifier: AutomationNotifier,
    private val runShortcut: RunShortcut,
) {
    suspend operator fun invoke(shortcutId: String): String? {
        val shortcut = shortcuts.shortcuts.first().find { it.id == shortcutId } ?: return null
        var succeeded = false
        runShortcut(shortcut).collect {
            if (it is RunState.Failed) notifier.reportFailure(shortcut, it.error)
            succeeded = it is RunState.Done
        }
        return shortcut.name.takeIf { succeeded }
    }
}

fun nextOccurrence(hour: Int, minute: Int, now: ZonedDateTime): ZonedDateTime {
    val today = now.toLocalDate().atTime(hour, minute).atZone(now.zone)
    return if (today.isAfter(now)) today else now.toLocalDate().plusDays(1).atTime(hour, minute).atZone(now.zone)
}
