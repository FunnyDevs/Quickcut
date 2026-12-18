package com.quickcut.app.ui.gallery

import androidx.compose.ui.res.stringResource
import com.quickcut.app.R
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.quickcut.app.ui.theme.Ink
import com.quickcut.app.ui.theme.Muted
import com.quickcut.app.ui.theme.color
import com.quickcut.app.ui.theme.icon
import com.quickcut.domain.model.Template
import com.quickcut.domain.usecase.CreateShortcut
import com.quickcut.domain.usecase.GetTemplates
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class GalleryViewModel @Inject constructor(
    getTemplates: GetTemplates,
    private val createShortcut: CreateShortcut,
) : ViewModel() {
    val templates = getTemplates()

    fun use(template: Template, onCreated: (String) -> Unit) {
        viewModelScope.launch { onCreated(createShortcut(template)) }
    }
}

@Composable
fun GalleryScreen(onCreated: (String) -> Unit, viewModel: GalleryViewModel = hiltViewModel()) {
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Text(stringResource(R.string.tab_gallery), fontSize = 30.sp, fontWeight = FontWeight.ExtraBold)
            Text(stringResource(R.string.gallery_subtitle), fontSize = 14.sp, color = Muted)
        }
        items(viewModel.templates, key = { it.id }) { template ->
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(template.tint.color).padding(18.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Icon(template.glyph.icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(30.dp))
                Column(Modifier.weight(1f)) {
                    Text(template.name, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                    Text(template.description, color = Color.White, fontSize = 13.sp)
                }
                Button(
                    onClick = { viewModel.use(template, onCreated) },
                    colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Ink),
                ) { Text(stringResource(R.string.gallery_use), fontWeight = FontWeight.Bold) }
            }
        }
    }
}
