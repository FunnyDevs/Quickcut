package com.quickcut.domain

import com.quickcut.domain.model.inTimeRange
import com.quickcut.domain.model.ConditionKind
import com.quickcut.domain.model.Condition
import com.quickcut.domain.model.Action
import com.quickcut.domain.model.DeviceEvent
import com.quickcut.domain.model.ExtraKind
import com.quickcut.domain.model.HttpRequestSpec
import com.quickcut.domain.model.IntentExtra
import com.quickcut.domain.model.IntentSpec
import com.quickcut.domain.model.ActionType
import com.quickcut.domain.model.Shortcut
import com.quickcut.domain.model.Tint
import com.quickcut.domain.model.Option
import com.quickcut.domain.model.Glyph
import com.quickcut.domain.repository.ActionExecutor
import com.quickcut.domain.repository.InputProvider
import com.quickcut.domain.repository.ShortcutRepository
import com.quickcut.domain.model.Message
import com.quickcut.domain.model.MessageException
import com.quickcut.domain.usecase.CreateShortcut
import com.quickcut.domain.usecase.EditShortcut
import com.quickcut.domain.usecase.RunShortcut
import com.quickcut.domain.usecase.RunState
import com.quickcut.domain.model.Automation
import com.quickcut.domain.model.Trigger
import com.quickcut.domain.repository.AutomationNotifier
import com.quickcut.domain.repository.AutomationRepository
import com.quickcut.domain.repository.AutomationScheduler
import com.quickcut.domain.usecase.ManageAutomations
import com.quickcut.domain.usecase.TriggerAutomation
import com.quickcut.domain.usecase.nextOccurrence
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import com.quickcut.domain.usecase.StepRecorder
import com.quickcut.domain.usecase.AppendActions
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import com.quickcut.domain.model.IncomingNotification
import com.quickcut.domain.model.matches
import com.quickcut.domain.usecase.TriggerFromNotification
import com.quickcut.domain.usecase.RunByName
import com.quickcut.domain.usecase.ExternalRun
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

private class FakeRepository : ShortcutRepository {
    override val shortcuts = MutableStateFlow<List<Shortcut>>(emptyList())
    override suspend fun update(transform: (List<Shortcut>) -> List<Shortcut>) {
        shortcuts.value = transform(shortcuts.value)
    }
}

private class FakeAutomations : AutomationRepository {
    override val automations = MutableStateFlow<List<Automation>>(emptyList())
    override suspend fun update(transform: (List<Automation>) -> List<Automation>) {
        automations.value = transform(automations.value)
    }
}

private fun answers(reply: String?) = object : InputProvider {
    override suspend fun ask(question: String) = reply
}

class UseCasesTest {
    private val repository = FakeRepository()
    private val automations = FakeAutomations()
    private var scheduled = emptyList<Automation>()
    private val manage = ManageAutomations(automations, object : AutomationScheduler {
        override fun sync(automations: List<Automation>) { scheduled = automations }
    })

    private suspend fun shortcutWith(vararg types: ActionType): Shortcut {
        val id = CreateShortcut(repository)()
        types.forEach { EditShortcut(repository, manage).addAction(id, it) }
        return repository.shortcuts.first().single()
    }

    @Test
    fun `each action receives the previous result`() = runTest {
        val executor = object : ActionExecutor {
            override suspend fun execute(action: Action, input: String) = input + action.type.name + ";"
        }
        val states = RunShortcut(executor, answers(null))(shortcutWith(ActionType.LOCATION, ActionType.TEXT)).toList()
        assertEquals(RunState.Done("LOCATION;TEXT;"), states.last())
    }

    @Test
    fun `an app is started over only the first time a run opens it`() = runTest {
        val seen = mutableListOf<Option?>()
        val spy = object : ActionExecutor {
            override suspend fun execute(action: Action, input: String): String = input.also { seen += action.option }
        }
        val apps = listOf("a.one", "a.two", "a.one").mapIndexed { index, app -> Action("$index", ActionType.OPEN_APP, app) }
        RunShortcut(spy, answers(null))(Shortcut("s", "S", Glyph.entries.first(), Tint.entries.first(), apps)).toList()
        assertEquals(listOf(null, null, Option.RESUME), seen)
    }

    @Test
    fun `a failing action stops the run`() = runTest {
        var calls = 0
        val executor = object : ActionExecutor {
            override suspend fun execute(action: Action, input: String): String {
                calls++
                error("boom")
            }
        }
        val states = RunShortcut(executor, answers(null))(shortcutWith(ActionType.TEXT, ActionType.TEXT)).toList()
        assertEquals("boom", (states.last() as RunState.Failed).error.message)
        assertEquals(1, calls)
    }

    private val echo = object : ActionExecutor {
        override suspend fun execute(action: Action, input: String) = action.param.replace("{input}", input)
    }

    @Test
    fun `the answer to a question feeds the next action`() = runTest {
        val states = RunShortcut(echo, answers("Anna"))(shortcutWith(ActionType.ASK_INPUT, ActionType.NOTIFICATION)).toList()
        assertEquals(RunState.Done("Anna"), states.last())
    }

    @Test
    fun `dismissing a question stops the run`() = runTest {
        val states = RunShortcut(echo, answers(null))(shortcutWith(ActionType.ASK_INPUT, ActionType.NOTIFICATION)).toList()
        val failed = states.last() as RunState.Failed
        assertEquals(Message.Key.CANCELLED, (failed.error as MessageException).msg.key)
    }

    @Test
    fun `shared text reaches the first action`() = runTest {
        val states = RunShortcut(echo, answers(null))(shortcutWith(ActionType.NOTIFICATION), "ciao").toList()
        assertEquals(RunState.Done("ciao"), states.last())
    }

    private fun note(id: String, text: String, source: String? = null) =
        Action(id, ActionType.TEXT, text, source = source)

    private suspend fun resultOf(vararg actions: Action): RunState =
        RunShortcut(echo, answers(null))(Shortcut("s", "s", Glyph.BOLT, Tint.BLUE, actions.toList())).toList().last()

    @Test
    fun `only the matching branch of a condition runs`() = runTest {
        suspend fun branch(value: String) = resultOf(
            note("v", value),
            Action("if", ActionType.IF, "10", Option.GREATER),
            note("a", "lontano"),
            Action("else", ActionType.ELSE),
            note("b", "vicino"),
            Action("end", ActionType.END_IF),
        )
        assertEquals(RunState.Done("lontano"), branch("25 min"))
        assertEquals(RunState.Done("vicino"), branch("5 min"))
    }

    @Test
    fun `nested repetitions multiply`() = runTest {
        val result = resultOf(
            Action("r1", ActionType.REPEAT, "2"),
            Action("r2", ActionType.REPEAT, "3"),
            note("t", "{input}x"),
            Action("e2", ActionType.END_REPEAT),
            Action("e1", ActionType.END_REPEAT),
        )
        assertEquals(RunState.Done("xxxxxx"), result)
    }

    @Test
    fun `an action can use any earlier result`() = runTest {
        val result = resultOf(note("a", "uno"), note("b", "due"), note("c", "{@a}+{input}"), note("d", "{input}", "b"))
        assertEquals(RunState.Done("due"), result)
        assertEquals(RunState.Done("uno+due"), resultOf(note("a", "uno"), note("b", "due"), note("c", "{@a}+{input}")))
    }

    @Test
    fun `blocks stay whole when edited`() = runTest {
        val shortcut = shortcutWith(ActionType.IF, ActionType.TEXT)
        val (start, _, end, text) = shortcut.actions
        EditShortcut(repository, manage).moveAction(shortcut.id, end.id, 0)
        assertEquals(shortcut.actions, repository.shortcuts.first().single().actions)
        EditShortcut(repository, manage).removeAction(shortcut.id, start.id)
        assertEquals(listOf(text), repository.shortcuts.first().single().actions)
    }

    @Test
    fun `actions can be moved`() = runTest {
        val shortcut = shortcutWith(ActionType.LOCATION, ActionType.TEXT, ActionType.NOTIFICATION)
        EditShortcut(repository, manage).moveAction(shortcut.id, shortcut.actions[2].id, 0)
        assertEquals(
            listOf(ActionType.NOTIFICATION, ActionType.LOCATION, ActionType.TEXT),
            repository.shortcuts.first().single().actions.map { it.type },
        )
    }

    @Test
    fun `blank names are ignored`() = runTest {
        val shortcut = shortcutWith()
        EditShortcut(repository, manage).rename(shortcut.id, "  ")
        assertEquals(shortcut.name, repository.shortcuts.first().single().name)
    }

    private suspend fun trigger(shortcut: Shortcut): List<String> {
        val events = mutableListOf<String>()
        val notifier = object : AutomationNotifier {
            override fun askToRun(automation: Automation, shortcut: Shortcut) { events += "ask" }
            override fun askToRun(shortcut: Shortcut, input: String) { events += "ask" }
            override fun report(title: Message, message: Message) { events += "report" }
            override fun reportFailure(shortcut: Shortcut, error: Throwable) { events += "failed" }
        }
        val executor = object : ActionExecutor {
            override suspend fun execute(action: Action, input: String) = input.also { events += "run" }
        }
        val automation = manage.create(Trigger.Time(7, 0), shortcut.id)
        TriggerAutomation(automations, repository, notifier, RunShortcut(executor, answers(null)))(automation.id)
        return events
    }

    @Test
    fun `background-safe shortcuts run without asking`() = runTest {
        assertEquals(listOf("run"), trigger(shortcutWith(ActionType.TEXT)))
    }

    @Test
    fun `an automation that begins by unlocking runs without asking`() = runTest {
        // Both actions run (one "run" each), and nothing is asked.
        assertEquals(listOf("run", "run"), trigger(shortcutWith(ActionType.UNLOCK, ActionType.TAP)))
    }

    @Test
    fun `an unlock that is not first still asks`() = runTest {
        assertEquals(listOf("ask"), trigger(shortcutWith(ActionType.TAP, ActionType.UNLOCK)))
    }

    @Test
    fun `shortcuts that need the screen ask first`() = runTest {
        assertEquals(listOf("ask"), trigger(shortcutWith(ActionType.TEXT, ActionType.SEND_MESSAGE)))
    }

    @Test
    fun `deleting a shortcut removes its automations`() = runTest {
        val shortcut = shortcutWith()
        manage.create(Trigger.Nfc, shortcut.id)
        EditShortcut(repository, manage).delete(shortcut.id)
        assertEquals(emptyList<Automation>(), scheduled)
    }

    @Test
    fun `a time already passed is scheduled for tomorrow`() {
        val now = ZonedDateTime.of(2026, 3, 10, 7, 0, 0, 0, ZoneId.of("Europe/Rome"))
        assertEquals(now.plusDays(1), nextOccurrence(7, 0, now))
        assertEquals(now.plusMinutes(1), nextOccurrence(7, 1, now))
    }

    @Test
    fun `shortcuts that act on other apps ask first`() = runTest {
        assertEquals(listOf("ask"), trigger(shortcutWith(ActionType.OPEN_APP, ActionType.TAP)))
    }

    @Test
    fun `a notification matches by text, ignoring case and accents`() {
        val rule = Trigger.Notification("Già arrivato")
        assertTrue(rule.matches(IncomingNotification("a.b", "Casa", "GIA ARRIVATO a casa")))
        assertTrue(rule.matches(IncomingNotification("a.b", "già arrivato", "")))
        assertFalse(rule.matches(IncomingNotification("a.b", "Casa", "in viaggio")))
    }

    @Test
    fun `a notification filter by app keeps other apps out`() {
        val rule = Trigger.Notification("macro", app = "com.google.android.apps.chromecast.app")
        assertTrue(rule.matches(IncomingNotification("com.google.android.apps.chromecast.app", "", "macro")))
        assertFalse(rule.matches(IncomingNotification("com.other", "", "macro")))
        assertFalse(Trigger.Notification("  ").matches(IncomingNotification("x", "qualunque", "cosa")))
    }

    @Test
    fun `a notification starts only the enabled automations waiting for it`() = runTest {
        val shortcut = shortcutWith(ActionType.TEXT)
        automations.automations.value = listOf(
            Automation("1", Trigger.Notification("ciao"), shortcut.id),
            Automation("2", Trigger.Notification("ciao"), shortcut.id, enabled = false),
            Automation("3", Trigger.Notification("altro"), shortcut.id),
            Automation("4", Trigger.Nfc, shortcut.id),
        )
        var runs = 0
        val executor = object : ActionExecutor {
            override suspend fun execute(action: Action, input: String) = input.also { runs++ }
        }
        val notifier = object : AutomationNotifier {
            override fun askToRun(automation: Automation, shortcut: Shortcut) {}
            override fun askToRun(shortcut: Shortcut, input: String) {}
            override fun report(title: Message, message: Message) {}
            override fun reportFailure(shortcut: Shortcut, error: Throwable) {}
        }
        val started = TriggerFromNotification(
            automations, TriggerAutomation(automations, repository, notifier, RunShortcut(executor, answers(null))),
        )(IncomingNotification("x", "Ciao!", ""))
        assertEquals(1, started)
        assertEquals(1, runs)
    }

    @Test
    fun `a recording keeps names, final text and one scroll per direction`() {
        val recorder = StepRecorder()
        recorder.app("com.example.shop")
        recorder.app("com.example.shop")
        recorder.tap("Cerca")
        recorder.text("p"); recorder.text("pa"); recorder.text("pane")
        recorder.tap("  ")
        recorder.scroll(down = true); recorder.scroll(down = true); recorder.scroll(down = false)
        recorder.tap("Invia")
        val steps = recorder.build()
        assertEquals(
            listOf(ActionType.OPEN_APP, ActionType.TAP, ActionType.TYPE_IN_FIELD, ActionType.SCROLL, ActionType.SCROLL, ActionType.TAP),
            steps.map { it.type },
        )
        assertEquals("pane", steps[2].param)
        assertEquals(listOf(Option.DOWN, Option.UP), steps.filter { it.type == ActionType.SCROLL }.map { it.option })
        assertEquals(1, recorder.skipped)
    }

    @Test
    fun `back asked while recording is a key press, after the text typed so far`() {
        val recorder = StepRecorder()
        recorder.text("Roma")
        recorder.back()
        assertEquals(listOf(ActionType.TYPE_IN_FIELD, ActionType.PRESS_KEY), recorder.build().map { it.type })
    }

    @Test
    fun `pauses asked in a row become a longer one`() {
        val recorder = StepRecorder()
        recorder.pause()
        recorder.pause()
        assertEquals(listOf("4"), recorder.build().map { it.param })
    }

    @Test
    fun `the same tap reported twice within a moment counts once`() {
        val recorder = StepRecorder()
        recorder.tap("Caffè", at = 1_000)
        recorder.tap("Caffè", at = 1_300)
        recorder.tap("Caffè", at = 5_000) // a real second tap, later
        assertEquals(2, recorder.build().size)
    }

    @Test
    fun `an app left with nothing done in it is dropped`() {
        val recorder = StepRecorder()
        recorder.app("com.google.app")
        recorder.app("com.android.settings")
        recorder.tap("Display")
        val steps = recorder.build()
        assertEquals(listOf("com.android.settings", "Display"), steps.map { it.param })
    }

    @Test
    fun `text typed and then erased is not recorded`() {
        val recorder = StepRecorder()
        recorder.text("ciao"); recorder.text("")
        assertTrue(recorder.build().isEmpty())
    }

    @Test
    fun `recorded actions are added at the end of the shortcut`() = runTest {
        val shortcut = shortcutWith(ActionType.TEXT)
        AppendActions(repository)(shortcut.id, listOf(Action("x", ActionType.TAP, "Invia")))
        assertEquals(listOf(ActionType.TEXT, ActionType.TAP), repository.shortcuts.first().single().actions.map { it.type })
    }

    @Test
    fun `a request is read as address, headers and body`() {
        val spec = HttpRequestSpec.parse("https://api.example.com/x\nAuthorization: Bearer abc\nContent-Type: application/json\n\n{\"a\": 1}")
        assertEquals("https://api.example.com/x", spec.url)
        assertEquals(listOf("Authorization" to "Bearer abc", "Content-Type" to "application/json"), spec.headers)
        assertEquals("{\"a\": 1}", spec.body)
        assertEquals("", HttpRequestSpec.parse("https://example.com").body)
    }

    @Test
    fun `plain http is only for the home network`() {
        assertEquals(true, HttpRequestSpec.isAllowed("https://example.com"))
        assertEquals(true, HttpRequestSpec.isAllowed("http://192.168.1.20:8080/hook"))
        assertEquals(true, HttpRequestSpec.isAllowed("http://10.0.0.5/x"))
        assertEquals(true, HttpRequestSpec.isAllowed("http://localhost:3000"))
        assertEquals(true, HttpRequestSpec.isAllowed("http://casa.local/x"))
        assertEquals(true, HttpRequestSpec.isAllowed("Http://localhost:8099/hook"))
        assertEquals(false, HttpRequestSpec.isAllowed("http://example.com"))
        assertEquals(false, HttpRequestSpec.isAllowed("http://172.32.0.1"))
        assertEquals(false, HttpRequestSpec.isAllowed("ftp://192.168.1.1"))
    }

    @Test
    fun `an intent is read field by field`() {
        val spec = IntentSpec.parse(
            "action=com.kitt.RUN\npackage=com.kitt.assistant\ndata=kitt://go\ncategory=android.intent.category.DEFAULT\n" +
                "extra.nome=Ciao\nextra.int.volte=3\nextra.bool.forte=true",
        )
        assertEquals("com.kitt.RUN", spec.action)
        assertEquals("com.kitt.assistant", spec.packageName)
        assertEquals(listOf("android.intent.category.DEFAULT"), spec.categories)
        assertEquals(
            listOf(IntentExtra(ExtraKind.STRING, "nome", "Ciao"), IntentExtra(ExtraKind.INT, "volte", "3"), IntentExtra(ExtraKind.BOOLEAN, "forte", "true")),
            spec.extras,
        )
    }

    @Test
    fun `intent fields are read whatever the capitals`() {
        val spec = IntentSpec.parse("Action=x.Y\nExtra.Int.N=3\nextra.Nome=Ab")
        assertEquals("x.Y", spec.action)
        assertEquals(listOf(IntentExtra(ExtraKind.INT, "N", "3"), IntentExtra(ExtraKind.STRING, "Nome", "Ab")), spec.extras)
    }

    @Test
    fun `a wrong intent says what is wrong`() {
        fun problem(text: String) = (runCatching { IntentSpec.parse(text) }.exceptionOrNull() as MessageException).msg
        assertEquals(Message(Message.Key.NEED_ACTION_OR_CLASS), problem("package=a.b"))
        assertEquals(Message(Message.Key.BAD_EXTRA_VALUE, listOf("volte")), problem("action=x\nextra.int.volte=tre"))
        assertEquals(Message(Message.Key.UNKNOWN_FIELD, listOf("foo")), problem("action=x\nfoo=1"))
    }

    private suspend fun byName(name: String?, input: String = ""): Pair<ExternalRun, List<String>> {
        val events = mutableListOf<String>()
        val notifier = object : AutomationNotifier {
            override fun askToRun(automation: Automation, shortcut: Shortcut) {}
            override fun askToRun(shortcut: Shortcut, input: String) { events += "ask:$input" }
            override fun report(title: Message, message: Message) { events += "report" }
            override fun reportFailure(shortcut: Shortcut, error: Throwable) { events += "failed" }
        }
        val executor = object : ActionExecutor {
            override suspend fun execute(action: Action, input: String) = input.also { events += "run:$input" }
        }
        val result = RunByName(repository, notifier, RunShortcut(executor, answers(null)))(name, input)
        return result to events
    }

    @Test
    fun `another app can run a shortcut by name`() = runTest {
        val id = shortcutWith(ActionType.TEXT).id
        EditShortcut(repository, manage).rename(id, "Sto arrivando")
        val (result, events) = byName("  STO   àrrivando ", input = "ciao")
        assertEquals(ExternalRun.Done("Sto arrivando"), result)
        assertEquals(listOf("run:ciao"), events)
    }

    @Test
    fun `an unknown or ambiguous name is reported, not run`() = runTest {
        val first = shortcutWith(ActionType.TEXT).id
        EditShortcut(repository, manage).rename(first, "Casa uno")
        val second = CreateShortcut(repository)()
        EditShortcut(repository, manage).rename(second, "Casa due")
        assertEquals(ExternalRun.NotFound to listOf("report"), byName("Garage"))
        assertEquals(ExternalRun.Ambiguous to listOf("report"), byName("casa"))
        assertEquals(ExternalRun.Done("Casa uno")::class, byName("casa uno").first::class)
    }

    @Test
    fun `a shortcut that needs the screen waits for a tap`() = runTest {
        val id = shortcutWith(ActionType.OPEN_APP).id
        EditShortcut(repository, manage).rename(id, "Mappe")
        assertEquals(ExternalRun.Asked("Mappe") to listOf("ask:x"), byName("mappe", input = "x"))
    }

    @Test
    fun `phone events match their triggers`() {
        assertTrue(Trigger.Charger(true).matches(DeviceEvent.Power(true)))
        assertFalse(Trigger.Charger(true).matches(DeviceEvent.Power(false)))
        assertTrue(Trigger.Bluetooth("Auto di Mario").matches(DeviceEvent.Bluetooth("auto di mario", true)))
        assertFalse(Trigger.Bluetooth("Cuffie").matches(DeviceEvent.Bluetooth("Auto", true)))
        assertTrue(Trigger.Wifi("", connected = false).matches(DeviceEvent.Wifi("Casa", false)))
        assertFalse(Trigger.Wifi("Casa").matches(DeviceEvent.Wifi("", true)))
    }

    @Test
    fun `the battery trigger fires once, when the level is crossed`() {
        val trigger = Trigger.Battery(20)
        assertTrue(trigger.matches(DeviceEvent.BatteryLevel(21, 20)))
        assertTrue(trigger.matches(DeviceEvent.BatteryLevel(25, 18)))
        assertFalse(trigger.matches(DeviceEvent.BatteryLevel(20, 19)))
        assertFalse(trigger.matches(DeviceEvent.BatteryLevel(19, 21)))
    }

    private suspend fun ran(matchAny: Boolean, vararg conditions: Condition): List<String> {
        val phone = object : ActionExecutor {
            val done = mutableListOf<String>()
            override suspend fun execute(action: Action, input: String) = input.also { done += action.id }
            override suspend fun holds(condition: Condition) = condition.kind == ConditionKind.SCREEN_LOCKED
        }
        RunShortcut(phone, answers(null))(
            Shortcut("s", "s", Glyph.BOLT, Tint.BLUE, listOf(
                Action("if", ActionType.IF, conditions = conditions.toList(), matchAny = matchAny),
                Action("then", ActionType.TEXT),
                Action("else", ActionType.ELSE),
                Action("other", ActionType.TEXT),
                Action("end", ActionType.END_IF),
            )),
        ).toList()
        return phone.done
    }

    @Test
    fun `conditions on the phone combine with all, any and not`() = runTest {
        val locked = Condition(ConditionKind.SCREEN_LOCKED)
        val charging = Condition(ConditionKind.CHARGING)
        assertEquals(listOf("then"), ran(false, locked))
        assertEquals(listOf("other"), ran(false, locked, charging))
        assertEquals(listOf("then"), ran(true, charging, locked))
        assertEquals(listOf("then"), ran(false, locked, charging.copy(negated = true)))
    }

    @Test
    fun `a time range may go past midnight`() {
        fun at(hour: Int) = inTimeRange("22:00-07:00", java.time.LocalTime.of(hour, 0))
        assertEquals(true, at(23))
        assertEquals(true, at(3))
        assertEquals(false, at(12))
        assertEquals(null, inTimeRange("sempre", java.time.LocalTime.NOON))
    }

    @Test
    fun `an else with actions in it is not removed`() = runTest {
        val repository = FakeRepository()
        val edit = EditShortcut(repository, ManageAutomations(FakeAutomations(), object : AutomationScheduler {
            override fun sync(automations: List<Automation>) = Unit
        }))
        val id = CreateShortcut(repository)()
        suspend fun actions() = repository.shortcuts.first().first { it.id == id }.actions
        edit.addAction(id, ActionType.IF)
        edit.configureIf(id, actions().first(), orElse = false)
        assertEquals(listOf(ActionType.IF, ActionType.END_IF), actions().map { it.type })
        edit.configureIf(id, actions().first(), orElse = true)
        edit.addAction(id, ActionType.TEXT, before = actions().last().id)
        edit.configureIf(id, actions().first(), orElse = false)
        assertEquals(listOf(ActionType.IF, ActionType.ELSE, ActionType.TEXT, ActionType.END_IF), actions().map { it.type })
    }

    @Test
    fun `an unlock inside an if still counts as unlocking first`() = runTest {
        val id = CreateShortcut(repository)()
        repository.update { list ->
            list.map {
                it.copy(actions = listOf(
                    Action("if", ActionType.IF, "", Option.EQUALS),
                    Action("unlock", ActionType.UNLOCK),
                    Action("end", ActionType.END_IF),
                    Action("tap", ActionType.TAP),
                ))
            }
        }
        assertEquals(listOf("run", "run"), trigger(repository.shortcuts.first().first { it.id == id }))
    }
}
