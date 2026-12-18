package com.quickcut.app.ui

import androidx.compose.ui.res.stringResource
import com.quickcut.app.R
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.quickcut.app.ui.automations.AutomationsScreen
import com.quickcut.app.ui.editor.EditorScreen
import com.quickcut.app.ui.gallery.GalleryScreen
import com.quickcut.app.ui.home.HomeScreen
import com.quickcut.app.ui.theme.icon
import com.quickcut.domain.model.Glyph

private enum class Tab(val route: String, @androidx.annotation.StringRes val label: Int, val glyph: Glyph) {
    HOME("home", R.string.tab_shortcuts, Glyph.GRID),
    AUTOMATIONS("automations", R.string.tab_automations, Glyph.BOLT),
    GALLERY("gallery", R.string.tab_gallery, Glyph.STAR),
}

@Composable
fun AppRoot(requestedRun: String?, onRunHandled: () -> Unit) {
    val navigation = rememberNavController()
    val entry by navigation.currentBackStackEntryAsState()
    val route = entry?.destination?.route

    fun openEditor(id: String, run: Boolean = false) = navigation.navigate("editor/$id?run=$run")

    Scaffold(
        bottomBar = {
            if (Tab.entries.any { it.route == route }) {
                NavigationBar {
                    Tab.entries.forEach { tab ->
                        NavigationBarItem(
                            selected = route == tab.route,
                            onClick = {
                                navigation.navigate(tab.route) {
                                    popUpTo(navigation.graph.findStartDestination().id) { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = { Icon(tab.glyph.icon, contentDescription = null) },
                            label = { Text(stringResource(tab.label)) },
                        )
                    }
                }
            }
        },
    ) { padding ->
        NavHost(navigation, startDestination = Tab.HOME.route, modifier = Modifier.padding(padding)) {
            composable(Tab.HOME.route) {
                HomeScreen(onRun = { openEditor(it, run = true) }, onEdit = { openEditor(it) })
            }
            composable(Tab.AUTOMATIONS.route) { AutomationsScreen() }
            composable(Tab.GALLERY.route) { GalleryScreen(onCreated = { openEditor(it) }) }
            composable(
                "editor/{id}?run={run}",
                arguments = listOf(navArgument("run") { type = NavType.BoolType; defaultValue = false }),
            ) {
                EditorScreen(onBack = { navigation.popBackStack() })
            }
        }
    }

    // After the NavHost, so the graph exists when this runs.
    LaunchedEffect(requestedRun) {
        if (requestedRun != null) {
            openEditor(requestedRun, run = true)
            onRunHandled()
        }
    }
}
