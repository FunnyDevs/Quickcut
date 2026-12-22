package com.quickcut.domain.repository

import com.quickcut.domain.model.Action
import com.quickcut.domain.model.Automation
import com.quickcut.domain.model.Condition
import com.quickcut.domain.model.InstalledApp
import com.quickcut.domain.model.Message
import com.quickcut.domain.model.Place
import com.quickcut.domain.model.Shortcut
import com.quickcut.domain.model.Template
import kotlinx.coroutines.flow.Flow

interface ShortcutRepository {
    val shortcuts: Flow<List<Shortcut>>
    /** Applies [transform] atomically to the stored list. */
    suspend fun update(transform: (List<Shortcut>) -> List<Shortcut>)
}

interface AutomationRepository {
    val automations: Flow<List<Automation>>
    suspend fun update(transform: (List<Automation>) -> List<Automation>)
}

interface TemplateRepository {
    fun templates(): List<Template>
}

interface PlaceRepository {
    suspend fun search(query: String): List<Place>
    /** Where the phone is now; needs the location permission. */
    suspend fun current(): Place?
}

interface AppRepository {
    /** Apps that can be opened, sorted by name. */
    suspend fun launchableApps(): List<InstalledApp>
}

interface InputProvider {
    /** Asks the user a question; null if they dismiss it. */
    suspend fun ask(question: String): String?
}

interface ActionExecutor {
    /** Runs one action on the previous result and returns the value for the next one. */
    suspend fun execute(action: Action, input: String): String

    /** Whether the phone is in the state [condition] names, before any "not". Never asked about results or the clock. */
    suspend fun holds(condition: Condition): Boolean = error("This executor cannot read the phone")
}

interface AutomationScheduler {
    /** Makes the system alarms and location alerts match the enabled [automations]. */
    fun sync(automations: List<Automation>)
}

interface AutomationNotifier {
    fun askToRun(automation: Automation, shortcut: Shortcut)
    /** A run requested from outside that needs the screen: shows a notification that starts it when tapped. */
    fun askToRun(shortcut: Shortcut, input: String)
    fun reportFailure(shortcut: Shortcut, error: Throwable)
    /** Something went wrong before any shortcut could start. */
    fun report(title: Message, message: Message)
}

/** Records what the user does in other apps and adds it, as actions, to a shortcut. */
interface ScreenRecorder {
    val isRecording: Boolean
    /** False if it cannot start, for instance without the accessibility service. */
    fun start(shortcutId: String): Boolean
}
