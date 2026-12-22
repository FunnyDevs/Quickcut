package com.quickcut.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.quickcut.domain.model.Action
import com.quickcut.domain.model.ActionType
import com.quickcut.domain.model.Automation
import com.quickcut.domain.model.Condition
import com.quickcut.domain.model.ConditionKind
import com.quickcut.domain.model.Glyph
import com.quickcut.domain.model.Option
import com.quickcut.domain.model.options
import com.quickcut.domain.model.Shortcut
import com.quickcut.domain.model.Tint
import com.quickcut.domain.model.Trigger
import com.quickcut.domain.repository.AutomationRepository
import com.quickcut.domain.repository.ShortcutRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

private val Context.store by preferencesDataStore("quickcut")

@Serializable
private data class ActionDto(
    val id: String,
    val type: String,
    val param: String,
    val option: String? = null,
    val source: String? = null,
    val conditions: List<ConditionDto> = emptyList(),
    val matchAny: Boolean = false,
)

@Serializable
private data class ConditionDto(
    val kind: String,
    val value: String = "",
    val op: String? = null,
    val negated: Boolean = false,
    val source: String? = null,
)

@Serializable
private data class ShortcutDto(
    val id: String,
    val name: String,
    val glyph: String,
    val tint: String,
    val actions: List<ActionDto>,
)

private fun ShortcutDto.toDomain() = Shortcut(
    id, name, Glyph.valueOf(glyph), Tint.valueOf(tint),
    actions.map { dto ->
        val type = ActionType.valueOf(dto.type)
        val option = dto.option?.let(Option::valueOf) ?: type.options.firstOrNull()
        // The unlock code is kept encrypted on disk and only opened here, in memory.
        Action(dto.id, type, if (type == ActionType.UNLOCK) SecretBox.open(dto.param) else dto.param, option, dto.source,
            dto.conditions.map { Condition(ConditionKind.valueOf(it.kind), it.value, it.op?.let(Option::valueOf), it.negated, it.source) },
            dto.matchAny,
        )
    },
)

private fun Shortcut.toDto() = ShortcutDto(
    id, name, glyph.name, tint.name,
    actions.map { ActionDto(it.id, it.type.name, if (it.type == ActionType.UNLOCK) SecretBox.seal(it.param) else it.param, it.option?.name, it.source,
        it.conditions.map { c -> ConditionDto(c.kind.name, c.value, c.op?.name, c.negated, c.source) }, it.matchAny) },
)

@Singleton
class DataStoreShortcutRepository @Inject constructor(
    @ApplicationContext private val context: Context,
) : ShortcutRepository {
    private val key = stringPreferencesKey("shortcuts")

    private fun decode(json: String?): List<Shortcut> =
        if (json == null) defaultShortcuts(context) else Json.decodeFromString<List<ShortcutDto>>(json).map { it.toDomain() }

    override val shortcuts = context.store.data.map { it[key] }.distinctUntilChanged().map(::decode)

    init {
        // Codes saved by earlier versions are in the clear: seal them once, the first time the app runs.
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            runCatching {
                context.store.edit { prefs ->
                    val json = prefs[key] ?: return@edit
                    val legacy = Json.decodeFromString<List<ShortcutDto>>(json).any { shortcut ->
                        shortcut.actions.any { it.type == ActionType.UNLOCK.name && it.param.isNotEmpty() && !SecretBox.isSealed(it.param) }
                    }
                    if (legacy) prefs[key] = Json.encodeToString(decode(json).map { it.toDto() })
                }
            }
        }
    }

    override suspend fun update(transform: (List<Shortcut>) -> List<Shortcut>) {
        context.store.edit { prefs ->
            prefs[key] = Json.encodeToString(transform(decode(prefs[key])).map { it.toDto() })
        }
    }
}

@Serializable
private data class AutomationDto(
    val id: String,
    val type: String,
    val shortcutId: String,
    val enabled: Boolean,
    val hour: Int = 0,
    val minute: Int = 0,
    val latitude: Double = 0.0,
    val longitude: Double = 0.0,
    val label: String = "",
    val text: String = "",
    val app: String = "",
    val connected: Boolean = true,
    val level: Int = 0,
)

private fun AutomationDto.toDomain() = Automation(
    id,
    when (type) {
        "TIME" -> Trigger.Time(hour, minute)
        "ARRIVE" -> Trigger.Arrive(latitude, longitude, label)
        "NOTIFICATION" -> Trigger.Notification(text, app)
        "CHARGER" -> Trigger.Charger(connected)
        "BATTERY" -> Trigger.Battery(level)
        "BLUETOOTH" -> Trigger.Bluetooth(text, connected)
        "WIFI" -> Trigger.Wifi(text, connected)
        else -> Trigger.Nfc
    },
    shortcutId,
    enabled,
)

private fun Automation.toDto(): AutomationDto = when (val t = trigger) {
    is Trigger.Time -> AutomationDto(id, "TIME", shortcutId, enabled, hour = t.hour, minute = t.minute)
    is Trigger.Arrive -> AutomationDto(id, "ARRIVE", shortcutId, enabled, latitude = t.latitude, longitude = t.longitude,
        label = t.label)
    Trigger.Nfc -> AutomationDto(id, "NFC", shortcutId, enabled)
    is Trigger.Notification -> AutomationDto(id, "NOTIFICATION", shortcutId, enabled, text = t.text, app = t.app)
    is Trigger.Charger -> AutomationDto(id, "CHARGER", shortcutId, enabled, connected = t.connected)
    is Trigger.Battery -> AutomationDto(id, "BATTERY", shortcutId, enabled, level = t.level)
    is Trigger.Bluetooth -> AutomationDto(id, "BLUETOOTH", shortcutId, enabled, text = t.device, connected = t.connected)
    is Trigger.Wifi -> AutomationDto(id, "WIFI", shortcutId, enabled, text = t.network, connected = t.connected)
}

@Singleton
class DataStoreAutomationRepository @Inject constructor(
    @ApplicationContext private val context: Context,
) : AutomationRepository {
    private val key = stringPreferencesKey("automations")

    private fun decode(json: String?): List<Automation> =
        if (json == null) emptyList() else Json.decodeFromString<List<AutomationDto>>(json).map { it.toDomain() }

    override val automations = context.store.data.map { it[key] }.distinctUntilChanged().map(::decode)

    override suspend fun update(transform: (List<Automation>) -> List<Automation>) {
        context.store.edit { prefs ->
            prefs[key] = Json.encodeToString(transform(decode(prefs[key])).map { it.toDto() })
        }
    }
}
