package com.quickcut.app.ui.editor

import androidx.compose.ui.res.stringResource
import com.quickcut.app.R
import androidx.annotation.StringRes
import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.quickcut.domain.model.Place
import com.quickcut.domain.usecase.FindPlaces
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

data class PlaceSearch(val results: List<Place> = emptyList(), @StringRes val message: Int = 0)

@HiltViewModel
class PlaceViewModel @Inject constructor(private val find: FindPlaces) : ViewModel() {
    private val _search = MutableStateFlow(PlaceSearch())
    val search = _search.asStateFlow()

    fun byName(query: String) {
        viewModelScope.launch {
            _search.value = PlaceSearch(message = R.string.place_searching)
            _search.value = runCatching { find.byName(query) }.fold(
                { PlaceSearch(it, if (it.isEmpty()) R.string.place_no_results else 0) },
                { PlaceSearch(message = R.string.place_search_failed) },
            )
        }
    }

    fun current(onFound: (Place) -> Unit) {
        viewModelScope.launch {
            val place = find.current()
            if (place != null) onFound(place)
            _search.value = PlaceSearch(message = if (place == null) R.string.place_unavailable else 0)
        }
    }

    fun clear() {
        _search.value = PlaceSearch()
    }
}

/** Choose a place by address or by taking the current position. [selected] is what is chosen now. */
@Composable
fun PlacePicker(selected: String, onPick: (Place) -> Unit, viewModel: PlaceViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val search by viewModel.search.collectAsStateWithLifecycle()
    var query by rememberSaveable { mutableStateOf("") }
    val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        viewModel.current(onPick)
    }
    DisposableEffect(Unit) { onDispose(viewModel::clear) }

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (selected.isNotBlank()) Text(selected, fontWeight = FontWeight.Bold)
        OutlinedTextField(
            query,
            { query = it },
            label = { Text(stringResource(R.string.place_search_label)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { viewModel.byName(query) }),
        )
        Row {
            TextButton(onClick = { viewModel.byName(query) }) { Text(stringResource(R.string.search)) }
            TextButton(
                onClick = {
                    val permission = Manifest.permission.ACCESS_FINE_LOCATION
                    if (context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED) {
                        viewModel.current(onPick)
                    } else {
                        permissions.launch(arrayOf(permission, Manifest.permission.ACCESS_COARSE_LOCATION))
                    }
                },
            ) { Text(stringResource(R.string.my_location)) }
        }
        if (search.message != 0) Text(stringResource(search.message))
        search.results.forEach { place ->
            Text(
                place.label,
                Modifier.fillMaxWidth().clickable { onPick(place); viewModel.clear() }.padding(vertical = 10.dp),
            )
        }
    }
}
