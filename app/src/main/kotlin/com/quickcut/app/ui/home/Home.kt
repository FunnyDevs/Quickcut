package com.quickcut.app.ui.home

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.pluralStringResource
import com.quickcut.app.R
import androidx.compose.foundation.background
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.quickcut.app.ui.theme.Icons
import com.quickcut.app.ui.theme.Muted
import com.quickcut.app.ui.theme.color
import com.quickcut.app.ui.theme.icon
import com.quickcut.domain.model.Shortcut
import com.quickcut.domain.usecase.CreateShortcut
import com.quickcut.domain.usecase.EditShortcut
import com.quickcut.domain.usecase.ObserveShortcuts
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class HomeViewModel @Inject constructor(
    observeShortcuts: ObserveShortcuts,
    private val createShortcut: CreateShortcut,
    private val edit: EditShortcut,
    @ApplicationContext private val context: Context,
) : ViewModel() {
    val shortcuts = observeShortcuts()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun create(onCreated: (String) -> Unit) {
        viewModelScope.launch { onCreated(createShortcut(name = context.getString(R.string.shortcut_new_name))) }
    }

    /** Each takes its automations with it. One after the other: they all rewrite the same list. */
    fun delete(ids: Collection<String>) {
        viewModelScope.launch { ids.forEach { edit.delete(it) } }
    }
}

@Composable
fun HomeScreen(
    onRun: (String) -> Unit,
    onEdit: (String) -> Unit,
    viewModel: HomeViewModel = hiltViewModel(),
) {
    val shortcuts by viewModel.shortcuts.collectAsStateWithLifecycle()
    var chosen by rememberSaveable { mutableStateOf(emptyList<String>()) }
    var confirming by rememberSaveable { mutableStateOf(false) }
    // Something deleted elsewhere must not stay counted.
    val selected = chosen.filter { id -> shortcuts.any { it.id == id } }
    val selecting = selected.isNotEmpty()
    fun toggle(id: String) {
        chosen = if (id in selected) selected - id else selected + id
    }
    BackHandler(enabled = selecting) { chosen = emptyList() }
    if (confirming && selecting) {
        val name = shortcuts.find { it.id == selected.first() }?.name.orEmpty()
        AlertDialog(
            onDismissRequest = { confirming = false },
            title = {
                Text(
                    if (selected.size == 1) stringResource(R.string.home_delete_one, name)
                    else pluralStringResource(R.plurals.home_delete_many, selected.size, selected.size),
                )
            },
            text = { Text(stringResource(R.string.home_delete_note)) },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.delete(selected)
                    chosen = emptyList()
                    confirming = false
                }) { Text(stringResource(R.string.delete)) }
            },
            dismissButton = { TextButton(onClick = { confirming = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    Column(Modifier.fillMaxSize()) {
    if (selecting) {
        // Stays on top while the list scrolls.
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { chosen = emptyList() }) { Text(stringResource(R.string.cancel)) }
            Text(
                pluralStringResource(R.plurals.home_selected, selected.size, selected.size),
                fontSize = 18.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, modifier = Modifier.weight(1f),
            )
            TextButton(onClick = {
                chosen = if (selected.size == shortcuts.size) emptyList() else shortcuts.map { it.id }
            }) { Text(stringResource(if (selected.size == shortcuts.size) R.string.select_none else R.string.select_all)) }
            IconButton(onClick = { confirming = true }) {
                Icon(Icons.Delete, contentDescription = stringResource(R.string.home_delete_selected))
            }
        }
    }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(150.dp),
        contentPadding = PaddingValues(20.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxWidth().weight(1f),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.home_title), fontSize = 30.sp, lineHeight = 36.sp, fontWeight = FontWeight.ExtraBold)
                Text(stringResource(R.string.home_hint), fontSize = 14.sp, color = Muted)
            }
        }
        items(shortcuts, key = { it.id }) {
            Tile(
                it, onRun, onEdit,
                selecting = selecting,
                selected = it.id in selected,
                onToggle = ::toggle,
            )
        }
        item(span = { GridItemSpan(maxLineSpan) }) {
            Button(onClick = { viewModel.create(onEdit) }, modifier = Modifier.fillMaxWidth().height(52.dp)) {
                Text(stringResource(R.string.home_new), fontSize = 16.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Tile(
    shortcut: Shortcut,
    onRun: (String) -> Unit,
    onEdit: (String) -> Unit,
    selecting: Boolean,
    selected: Boolean,
    onToggle: (String) -> Unit,
) {
    Box(
        Modifier
            .heightIn(min = 124.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(shortcut.tint.color)
            .then(if (selected) Modifier.border(4.dp, Color.Black, RoundedCornerShape(22.dp)) else Modifier)
            .semantics { this.selected = selected }
            .combinedClickable(
                onClickLabel = stringResource(if (selecting) R.string.select else R.string.run),
                onClick = { if (selecting) onToggle(shortcut.id) else onRun(shortcut.id) },
                onLongClickLabel = stringResource(R.string.select),
                onLongClick = { onToggle(shortcut.id) },
            ),
    ) {
        Column(Modifier.padding(16.dp)) {
            Icon(shortcut.glyph.icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(28.dp))
            Spacer(Modifier.height(22.dp))
            Text(shortcut.name, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            val count = shortcut.actions.size
            Text(pluralStringResource(R.plurals.actions_count, count, count), color = Color.White, fontSize = 12.sp)
        }
        if (selecting) {
            // In place of the three dots: a round mark, ticked when chosen.
            Box(
                Modifier.align(Alignment.TopEnd).padding(12.dp).size(26.dp).clip(CircleShape)
                    .background(if (selected) Color.White else Color.Transparent)
                    .border(2.dp, Color.White, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                if (selected) Text("✓", color = shortcut.tint.color, fontWeight = FontWeight.ExtraBold)
            }
        } else {
            IconButton(onClick = { onEdit(shortcut.id) }, modifier = Modifier.align(Alignment.TopEnd)) {
                Icon(Icons.More, contentDescription = stringResource(R.string.edit_named, shortcut.name), tint = Color.White)
            }
        }
    }
}
