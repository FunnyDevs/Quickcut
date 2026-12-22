package com.quickcut.app.ui.editor

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import com.quickcut.data.seed
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.quickcut.app.PromptController
import com.quickcut.app.SharedRun
import com.quickcut.domain.model.Action
import com.quickcut.domain.model.ActionType
import com.quickcut.domain.model.Glyph
import com.quickcut.domain.model.Tint
import com.quickcut.domain.model.InstalledApp
import com.quickcut.domain.usecase.GetLaunchableApps
import com.quickcut.domain.model.Shortcut
import com.quickcut.domain.repository.ScreenRecorder
import com.quickcut.domain.usecase.EditShortcut
import com.quickcut.domain.usecase.ObserveShortcuts
import com.quickcut.domain.usecase.RunShortcut
import com.quickcut.domain.usecase.RunState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class EditorViewModel @Inject constructor(
    private val savedState: SavedStateHandle,
    observeShortcuts: ObserveShortcuts,
    private val edit: EditShortcut,
    private val runShortcut: RunShortcut,
    sharedRun: SharedRun,
    prompts: PromptController,
    private val getApps: GetLaunchableApps,
    private val recorder: ScreenRecorder,
    @ApplicationContext private val context: Context,
) : ViewModel() {
    private val id: String = checkNotNull(savedState["id"])

    private val _apps = MutableStateFlow<List<InstalledApp>>(emptyList())
    val apps = _apps.asStateFlow()

    init {
        viewModelScope.launch { _apps.value = getApps() }
    }

    val shortcut = observeShortcuts.byId(id)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _run = MutableStateFlow<RunState?>(null)
    val run = _run.asStateFlow()
    private var job: Job? = null
    private var sharedText = sharedRun.takeText(id)
    val question = prompts.pending

    /** True only the first time the editor is opened from a tile. */
    fun consumeAutoRun(): Boolean {
        val pending = savedState.get<Boolean>("run") == true
        savedState["run"] = false
        return pending
    }

    fun play(shortcut: Shortcut) {
        if (job?.isActive == true) return
        val input = sharedText.orEmpty()
        sharedText = null
        job = viewModelScope.launch {
            runShortcut(shortcut, input).collect {
                _run.value = it
                if (it is RunState.Running) delay(350) // keeps each step visible
            }
        }
    }

    private fun change(block: suspend () -> Unit) {
        job?.cancel()
        _run.value = null
        viewModelScope.launch { block() }
    }

    /** False if the accessibility service is not on. */
    fun startRecording(): Boolean = recorder.start(id)

    fun add(type: ActionType, before: String? = null) = change { edit.addAction(id, type, before) { it.seed(context) } }
    fun configureIf(action: Action, orElse: Boolean) = change { edit.configureIf(id, action, orElse) }
    fun remove(actionId: String) = change { edit.removeAction(id, actionId) }
    fun move(actionId: String, toIndex: Int) = change { edit.moveAction(id, actionId, toIndex) }
    fun configure(action: Action) = change { edit.configure(id, action) }
    fun setStyle(glyph: Glyph, tint: Tint) = change { edit.setStyle(id, glyph, tint) }
    fun rename(name: String) = change { edit.rename(id, name) }
    fun delete(onDeleted: () -> Unit) = change {
        edit.delete(id)
        onDeleted()
    }
}
