package com.classmate.app

import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Assessment
import androidx.compose.material.icons.outlined.FactCheck
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.School
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.*
import androidx.navigation.navArgument
import kotlinx.coroutines.flow.collect

private data class Tab(val route: String, val label: String, val icon: ImageVector)
private val tabs = listOf(
    Tab("home", "Home", Icons.Outlined.Home),
    Tab("classes", "Classes", Icons.Outlined.School),
    Tab("attendance", "Attend", Icons.Outlined.FactCheck),
    Tab("reports", "Reports", Icons.Outlined.Assessment),
    Tab("settings", "Settings", Icons.Outlined.Settings)
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppNavigation(vm: ClassMateViewModel, settings: Load<SettingsRow>) {
    val nav = rememberNavController()
    val current by nav.currentBackStackEntryAsState()
    val route = current?.destination?.route ?: "home"
    val glass = LocalGlass.current
    val motion = LocalMotion.current
    val classes by vm.classes.collectAsStateWithLifecycle()
    val snackbars = remember { SnackbarHostState() }

    LaunchedEffect(vm) {
        vm.messages.collect { snackbars.showSnackbar(it) }
    }

    fun goTab(target: String) {
        nav.navigate(target) {
            popUpTo(nav.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    val title = when (route) {
        "attendance" -> "Attendance"
        "classes" -> "Classes"
        "class/{id}" -> "Class details"
        "students" -> "Student directory"
        "reports" -> "Reports"
        "settings" -> "Settings"
        else -> "ClassMate"
    }

    GlassBackdrop {
        Scaffold(
            containerColor = Color.Transparent,
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(snackbars) },
            topBar = {
                Column {
                    TopAppBar(
                        title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        navigationIcon = {
                            if (route == "class/{id}" || route == "students") {
                                IconButton(onClick = { nav.popBackStack() }) {
                                    Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back")
                                }
                            }
                        },
                        colors = TopAppBarDefaults.topAppBarColors(containerColor = glass.card)
                    )
                    HorizontalDivider(color = glass.border)
                }
            },
            bottomBar = {
                if (tabs.any { it.route == route }) {
                    Surface(color = glass.card, shadowElevation = 4.dp) {
                        Column {
                            HorizontalDivider(color = glass.border)
                            NavigationBar(containerColor = Color.Transparent, tonalElevation = 0.dp) {
                                tabs.forEach { tab ->
                                    val scheme = MaterialTheme.colorScheme
                                    NavigationBarItem(
                                        selected = route == tab.route,
                                        onClick = { if (route != tab.route) goTab(tab.route) },
                                        icon = { Icon(tab.icon, contentDescription = null) },
                                        label = { Text(tab.label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                        colors = NavigationBarItemDefaults.colors(
                                            indicatorColor = scheme.primaryContainer,
                                            selectedIconColor = scheme.onPrimaryContainer,
                                            selectedTextColor = scheme.onSurface,
                                            unselectedIconColor = scheme.onSurfaceVariant,
                                            unselectedTextColor = scheme.onSurfaceVariant
                                        )
                                    )
                                }
                            }
                        }
                    }
                }
            }
        ) { padding ->
            NavHost(
                navController = nav,
                startDestination = "home",
                modifier = Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding),
                enterTransition = {
                    if (motion) fadeIn(tween(180)) + slideInHorizontally(tween(210)) { it / 28 }
                    else EnterTransition.None
                },
                exitTransition = { if (motion) fadeOut(tween(140)) else ExitTransition.None },
                popEnterTransition = {
                    if (motion) fadeIn(tween(180)) + slideInHorizontally(tween(210)) { -it / 28 }
                    else EnterTransition.None
                }
            ) {
                composable("home") { HomeScreen(vm, settings, classes, ::goTab) }
                composable("classes") {
                    ClassesScreen(vm, classes,
                        openClass = { nav.navigate("class/$it") },
                        openDirectory = { nav.navigate("students") })
                }
                composable("students") { StudentScreen(vm, classes) }
                composable(
                    "class/{id}",
                    arguments = listOf(navArgument("id") { type = NavType.LongType })
                ) { entry ->
                    StudentScreen(vm, classes, fixedClass = entry.arguments?.getLong("id") ?: 0L)
                }
                composable("attendance") {
                    AttendanceScreen(vm, classes, onBack = { nav.popBackStack() })
                }
                composable("reports") { ReportsScreen(vm, classes) }
                composable("settings") { SettingsScreen(vm, settings) }
            }
        }
    }
}
