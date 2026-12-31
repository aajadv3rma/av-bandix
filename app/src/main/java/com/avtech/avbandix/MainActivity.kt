package com.avtech.avbandix

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bookmarks
import androidx.compose.material.icons.outlined.CellTower
import androidx.compose.material.icons.outlined.Construction
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.SignalCellularAlt
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.avtech.avbandix.ui.AboutScreen
import com.avtech.avbandix.ui.ActivityScreen
import com.avtech.avbandix.ui.BandsScreen
import com.avtech.avbandix.ui.CellLockScreen
import com.avtech.avbandix.ui.DashboardScreen
import com.avtech.avbandix.ui.Muted
import com.avtech.avbandix.ui.NetworkScreen
import com.avtech.avbandix.ui.Pill
import com.avtech.avbandix.ui.ProfilesScreen
import com.avtech.avbandix.ui.SettingsScreen
import com.avtech.avbandix.ui.ThemeToggle
import com.avtech.avbandix.ui.ToolsScreen
import com.avtech.avbandix.ui.theme.BandixTheme
import com.avtech.avbandix.ui.theme.Good
import com.avtech.avbandix.ui.theme.Warn
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val vm: AppViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        configureHighRefreshRate()
        setContent {
            val ui by vm.ui.collectAsStateWithLifecycle()
            val dark = ui.settings.dark ?: isSystemInDarkTheme()
            DisposableEffect(dark) {
                val style = if (dark) SystemBarStyle.dark(Color.TRANSPARENT)
                else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
                onDispose {}
            }
            BandixTheme(dark) { App(ui, vm, dark) }
        }
    }

    private fun configureHighRefreshRate() {
        display?.supportedModes?.maxByOrNull { it.refreshRate }?.let { mode ->
            window.attributes = window.attributes.apply {
                preferredDisplayModeId = mode.modeId
            }
        }
    }

    override fun onStart() {
        super.onStart()
        vm.setForeground(true)
    }

    override fun onStop() {
        vm.setForeground(false)
        super.onStop()
    }
}

private data class Dest(val route: String, val title: String, val icon: androidx.compose.ui.graphics.vector.ImageVector, val group: String)

private val destinations = listOf(
    Dest("home", "Dashboard", Icons.Outlined.Dashboard, "MONITOR"),
    Dest("network", "Live network", Icons.Outlined.SignalCellularAlt, "MONITOR"),
    Dest("bands", "Bands & RAT", Icons.Outlined.Tune, "CONTROL"),
    Dest("cells", "Cell lock", Icons.Outlined.CellTower, "CONTROL"),
    Dest("profiles", "SIM profiles", Icons.Outlined.Bookmarks, "CONTROL"),
    Dest("tools", "Network tools", Icons.Outlined.Construction, "CONTROL"),
    Dest("activity", "Activity log", Icons.Outlined.History, "SYSTEM"),
    Dest("settings", "Device & settings", Icons.Outlined.Settings, "SYSTEM"),
    Dest("about", "About & licences", Icons.Outlined.Info, "SYSTEM"),
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun App(ui: UiState, vm: AppViewModel, dark: Boolean) {
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route ?: "home"
    val drawer = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }

    fun go(to: String) {
        nav.navigate(to) {
            popUpTo("home") { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    LaunchedEffect(ui.message) {
        ui.message?.let {
            vm.messageShown()
            scope.launch { snackbar.showSnackbar(it, withDismissAction = true) }
        }
    }

    ModalNavigationDrawer(
        drawerState = drawer,
        drawerContent = {
            ModalDrawerSheet(Modifier.width(300.dp)) {
                Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 12.dp)) {
                    Column(Modifier.padding(12.dp, 20.dp)) {
                        Text("AV Bandix", style = MaterialTheme.typography.headlineSmall)
                        Muted("Qualcomm modem console")
                        Spacer(Modifier.height(10.dp))
                        Pill(if (ui.online) "Modem connected" else "Not connected", if (ui.online) Good else Warn)
                    }
                    destinations.groupBy { it.group }.forEach { (group, items) ->
                        HorizontalDivider()
                        Text(group, Modifier.padding(16.dp, 14.dp, 16.dp, 6.dp), style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        items.forEach { d ->
                            NavigationDrawerItem(
                                label = { Text(d.title) },
                                icon = { Icon(d.icon, null) },
                                selected = d.route == route,
                                onClick = { go(d.route); scope.launch { drawer.close() } },
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                    }
                }
            }
        },
    ) {
        BackHandler(drawer.isOpen) { scope.launch { drawer.close() } }
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text(if (route == "home") "AV Bandix" else destinations.first { it.route == route }.title) },
                    navigationIcon = {
                        IconButton(onClick = { scope.launch { drawer.open() } }) { Icon(Icons.Outlined.Menu, "Open menu") }
                    },
                    actions = {
                        if (ui.online) IconButton(onClick = vm::refresh, enabled = ui.busy == null) { Icon(Icons.Outlined.Refresh, "Refresh modem data") }
                        if (route == "home") {
                            ThemeToggle(dark, { vm.saveSettings(ui.settings.copy(dark = it)) }, Modifier.padding(end = 8.dp))
                        }
                    },
                )
            },
            snackbarHost = { SnackbarHost(snackbar) },
        ) { padding ->
            Column(Modifier.padding(padding)) {
                ui.busy?.let {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                        Muted(it)
                    }
                }
                AnimatedVisibility(ui.guard != null) {
                    Surface(color = MaterialTheme.colorScheme.primaryContainer) {
                        Column(Modifier.fillMaxWidth().padding(16.dp, 10.dp)) {
                            Text("Safety guard: checking service · ${ui.guard?.secondsLeft ?: 0} s", style = MaterialTheme.typography.titleSmall)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Button(onClick = vm::keepChange) { Text("Keep") }
                                TextButton(onClick = vm::revertNow) { Text("Revert now") }
                            }
                        }
                    }
                }
                NavHost(nav, startDestination = "home") {
                    composable("home") { DashboardScreen(ui, vm, ::go) }
                    composable("network") { NetworkScreen(ui, vm) }
                    composable("bands") { BandsScreen(ui, vm) }
                    composable("cells") { CellLockScreen(ui, vm) }
                    composable("profiles") { ProfilesScreen(ui, vm) }
                    composable("tools") { ToolsScreen(ui, vm) }
                    composable("activity") { ActivityScreen(ui, vm) }
                    composable("settings") { SettingsScreen(ui, vm) }
                    composable("about") { AboutScreen() }
                }
            }
        }
    }
}
