package com.curveguard.app.ui.navigation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Today
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.curveguard.app.AppContainer
import com.curveguard.app.data.local.ChapterStatus
import com.curveguard.app.domain.ForgettingCurveEngine
import com.curveguard.app.ui.chapter.ChapterDetailScreen
import com.curveguard.app.ui.chapter.RevisionTimerScreen
import com.curveguard.app.ui.components.AppMode
import com.curveguard.app.ui.components.AppModeSwitcherBar
import com.curveguard.app.ui.planner.PlannerScreen
import com.curveguard.app.ui.settings.DistractionShieldScreen
import com.curveguard.app.ui.settings.ReliabilitySetupScreen
import com.curveguard.app.ui.settings.SettingsScreen
import com.curveguard.app.ui.settings.WeeklyQuietHoursScreen
import com.curveguard.app.ui.subjects.SubjectDetailScreen
import com.curveguard.app.ui.subjects.SubjectsScreen
import com.curveguard.app.ui.theme.CurveColors
import com.curveguard.app.ui.today.TodayScreen
import com.curveguard.app.ui.vault.VaultScreen
import kotlinx.coroutines.launch

private object Routes {
    const val TODAY = "today"
    const val SUBJECTS = "subjects"
    const val ROADMAP = "roadmap"
    const val SETTINGS = "settings"
    const val VAULT = "vault"
    const val SUBJECT_DETAIL = "subject_detail/{subjectId}"
    const val CHAPTER_DETAIL = "chapter_detail/{chapterId}"
    const val REVISION_TIMER = "revision_timer/{chapterId}"
    const val WEEKLY_QUIET = "weekly_quiet"
    const val RELIABILITY_SETUP = "reliability_setup"
    const val DISTRACTION_SHIELD = "distraction_shield"
}

@Composable
fun CurveGuardNavHost(
    container: AppContainer,
    initialChapterTimerId: Long?,
    requestedAppMode: AppMode? = null,
    onConsumedInitialNav: () -> Unit,
    onConsumedAppMode: () -> Unit = {}
) {
    val navController = rememberNavController()
    val backStack by navController.currentBackStackEntryAsState()
    val currentRoute = backStack?.destination?.route
    val scope = rememberCoroutineScope()

    val undoState by container.studyRepository.undoRedoManager.state.collectAsStateWithLifecycle()
    val chapters by container.studyRepository.chaptersFlow.collectAsStateWithLifecycle(initialValue = emptyList())

    val now = System.currentTimeMillis()
    val completedCount = remember(chapters) {
        chapters.count { it.status != ChapterStatus.NOT_STARTED }
    }
    val dueCount = remember(chapters, now) {
        chapters.count { ForgettingCurveEngine.isOverdue(it, now) }
    }

    var activeMode by remember { mutableStateOf(AppMode.PLANNER) }

    LaunchedEffect(requestedAppMode) {
        if (requestedAppMode != null) {
            activeMode = requestedAppMode
            val targetRoute = if (requestedAppMode == AppMode.VAULT) Routes.VAULT else Routes.TODAY
            navController.navigate(targetRoute) {
                popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                launchSingleTop = true
                restoreState = true
            }
            onConsumedAppMode()
        }
    }

    LaunchedEffect(currentRoute) {
        if (currentRoute == Routes.VAULT) activeMode = AppMode.VAULT
        else if (currentRoute in setOf(Routes.TODAY, Routes.SUBJECTS, Routes.ROADMAP, Routes.SETTINGS)) {
            activeMode = AppMode.PLANNER
        }
    }

    LaunchedEffect(initialChapterTimerId) {
        if (initialChapterTimerId != null && initialChapterTimerId > 0L) {
            navController.navigate("revision_timer/$initialChapterTimerId")
            onConsumedInitialNav()
        }
    }

    val plannerTabs = listOf(
        Triple(Routes.TODAY, "Today", Icons.Rounded.Today),
        Triple(Routes.SUBJECTS, "Subjects", Icons.Rounded.AutoStories),
        Triple(Routes.ROADMAP, "Roadmap", Icons.Rounded.CalendarMonth),
        Triple(Routes.SETTINGS, "Settings", Icons.Rounded.Settings)
    )
    val isRootRoute = currentRoute == Routes.VAULT || plannerTabs.any { it.first == currentRoute }

    Scaffold(
        containerColor = CurveColors.CreamCanvas,
        topBar = {
            if (isRootRoute) {
                Column(modifier = Modifier.statusBarsPadding()) {
                    AppModeSwitcherBar(
                        activeMode = activeMode,
                        completedCount = completedCount,
                        dueCount = dueCount,
                        onSelectMode = { chosen ->
                            activeMode = chosen
                            val dest = if (chosen == AppMode.VAULT) Routes.VAULT else Routes.TODAY
                            navController.navigate(dest) {
                                popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        }
                    )
                }
            }
        },
        bottomBar = {
            if (isRootRoute) {
                Column {
                    if (undoState.canUndo || undoState.canRedo || undoState.lastBannerMessage.isNotEmpty()) {
                        Surface(
                            color = CurveColors.SurfaceElevated,
                            tonalElevation = 2.dp,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                val hintText = when {
                                    undoState.lastBannerMessage.isNotEmpty() -> undoState.lastBannerMessage
                                    undoState.canUndo -> "Last: ${undoState.undoLabel}"
                                    else -> "Redo: ${undoState.redoLabel}"
                                }
                                Text(
                                    text = hintText,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = CurveColors.GoldDeep,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    TextButton(
                                        onClick = { scope.launch { container.studyRepository.undo() } },
                                        enabled = undoState.canUndo,
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                                    ) {
                                        Icon(Icons.AutoMirrored.Rounded.Undo, contentDescription = "Undo", modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(3.dp))
                                        Text("Undo", style = MaterialTheme.typography.labelSmall)
                                    }
                                    TextButton(
                                        onClick = { scope.launch { container.studyRepository.redo() } },
                                        enabled = undoState.canRedo,
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                                    ) {
                                        Icon(Icons.AutoMirrored.Rounded.Redo, contentDescription = "Redo", modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(3.dp))
                                        Text("Redo", style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                            }
                        }
                    }
                    NavigationBar(containerColor = CurveColors.SurfaceCard) {
                        plannerTabs.forEach { (route, label, icon) ->
                            NavigationBarItem(
                                selected = activeMode == AppMode.PLANNER && currentRoute == route,
                                onClick = {
                                    activeMode = AppMode.PLANNER
                                    navController.navigate(route) {
                                        popUpTo(navController.graph.findStartDestination().id) {
                                            saveState = true
                                        }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                },
                                icon = { Icon(icon, contentDescription = label) },
                                label = { Text(label) }
                            )
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = Routes.TODAY,
            modifier = Modifier.padding(
                top = if (isRootRoute) innerPadding.calculateTopPadding() else 0.dp,
                bottom = innerPadding.calculateBottomPadding()
            )
        ) {
            composable(Routes.TODAY) {
                TodayScreen(
                    container = container,
                    onOpenChapterDetail = { chId -> navController.navigate("chapter_detail/$chId") },
                    onStartRevisionTimer = { chId -> navController.navigate("revision_timer/$chId") },
                    onOpenReliabilitySetup = { navController.navigate(Routes.RELIABILITY_SETUP) },
                    onOpenRoadmap = { navController.navigate(Routes.ROADMAP) },
                    onOpenSubjects = { navController.navigate(Routes.SUBJECTS) },
                    onOpenVault = {
                        activeMode = AppMode.VAULT
                        navController.navigate(Routes.VAULT) {
                            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                            launchSingleTop = true
                            restoreState = true
                        }
                    }
                )
            }
            composable(Routes.VAULT) {
                VaultScreen(
                    container = container,
                    onOpenChapterDetail = { chId -> navController.navigate("chapter_detail/$chId") },
                    onStartRevisionTimer = { chId -> navController.navigate("revision_timer/$chId") }
                )
            }
            composable(Routes.SUBJECTS) {
                SubjectsScreen(
                    container = container,
                    onOpenSubject = { subjId -> navController.navigate("subject_detail/$subjId") }
                )
            }
            composable(Routes.ROADMAP) {
                PlannerScreen(
                    container = container,
                    onOpenChapterDetail = { chId -> navController.navigate("chapter_detail/$chId") },
                    onStartRevisionTimer = { chId -> navController.navigate("revision_timer/$chId") },
                    onOpenSubjects = { navController.navigate(Routes.SUBJECTS) }
                )
            }
            composable(Routes.SETTINGS) {
                SettingsScreen(
                    container = container,
                    onOpenWeeklyQuietHours = { navController.navigate(Routes.WEEKLY_QUIET) },
                    onOpenReliabilitySetup = { navController.navigate(Routes.RELIABILITY_SETUP) },
                    onOpenDistractionShield = { navController.navigate(Routes.DISTRACTION_SHIELD) }
                )
            }
            composable(
                route = Routes.SUBJECT_DETAIL,
                arguments = listOf(navArgument("subjectId") { type = NavType.LongType })
            ) { entry ->
                val subjId = entry.arguments?.getLong("subjectId") ?: -1L
                SubjectDetailScreen(
                    subjectId = subjId,
                    container = container,
                    onBack = { navController.popBackStack() },
                    onOpenChapter = { chId -> navController.navigate("chapter_detail/$chId") }
                )
            }
            composable(
                route = Routes.CHAPTER_DETAIL,
                arguments = listOf(navArgument("chapterId") { type = NavType.LongType })
            ) { entry ->
                val chId = entry.arguments?.getLong("chapterId") ?: -1L
                ChapterDetailScreen(
                    chapterId = chId,
                    container = container,
                    onBack = { navController.popBackStack() },
                    onStartRevisionTimer = { id -> navController.navigate("revision_timer/$id") }
                )
            }
            composable(
                route = Routes.REVISION_TIMER,
                arguments = listOf(navArgument("chapterId") { type = NavType.LongType })
            ) { entry ->
                val chId = entry.arguments?.getLong("chapterId") ?: -1L
                RevisionTimerScreen(
                    chapterId = chId,
                    container = container,
                    onDone = { navController.popBackStack() }
                )
            }
            composable(Routes.WEEKLY_QUIET) {
                WeeklyQuietHoursScreen(
                    container = container,
                    onBack = { navController.popBackStack() }
                )
            }
            composable(Routes.RELIABILITY_SETUP) {
                ReliabilitySetupScreen(
                    container = container,
                    onBack = { navController.popBackStack() }
                )
            }
            composable(Routes.DISTRACTION_SHIELD) {
                DistractionShieldScreen(
                    container = container,
                    onBack = { navController.popBackStack() }
                )
            }
        }
    }
}
