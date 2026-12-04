package com.earlln.piano.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.earlln.piano.BuildConfig
import com.earlln.piano.music.Note
import com.earlln.piano.ui.library.ImportScreen
import com.earlln.piano.ui.library.LibraryScreen
import com.earlln.piano.ui.library.RepoSettingsScreen
import com.earlln.piano.ui.library.ScoreConvertScreen
import com.earlln.piano.ui.library.ScoreViewerScreen
import com.earlln.piano.ui.screens.AboutScreen
import com.earlln.piano.ui.screens.ChordDetailScreen
import com.earlln.piano.ui.screens.ChordListScreen
import com.earlln.piano.ui.screens.HomeScreen
import com.earlln.piano.ui.screens.ScaleScreen
import com.earlln.piano.ui.screens.SettingsScreen
import com.earlln.piano.ui.screens.SheetConverterScreen
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PianoCodeApp() {
    val navController = rememberNavController()
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val baseRoute = currentRoute?.substringBefore('?')

    val destination = Destination.entries.firstOrNull { it.route == baseRoute }
    val isConvertScore = currentRoute?.startsWith("convert/") == true
    val isBatchPage = baseRoute == "converter" && backStackEntry?.arguments?.getInt("batch", -1)?.let { it >= 0 } == true
    val isDetail = currentRoute?.startsWith("chord/") == true || isConvertScore || isBatchPage
    val isViewer = currentRoute?.startsWith("score/") == true

    fun go(item: Destination) {
        if (item.route == baseRoute) return
        navController.navigate(item.route) {
            popUpTo(Destination.HOME.route) { inclusive = false }
            launchSingleTop = true
        }
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        gesturesEnabled = !isViewer,
        drawerContent = {
            ModalDrawerSheet {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Spacer(Modifier.height(24.dp))
                    Text(
                        "EarllnPiano",
                        style = MaterialTheme.typography.headlineMedium,
                        modifier = Modifier.padding(horizontal = 28.dp),
                    )
                    Text(
                        "악보함 · 코드 변환 · 코드 사전",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 28.dp, vertical = 4.dp),
                    )
                    Spacer(Modifier.height(12.dp))
                    HorizontalDivider()
                    Spacer(Modifier.height(8.dp))

                    Destination.entries.forEach { item ->
                        NavigationDrawerItem(
                            icon = { Icon(item.icon, contentDescription = null) },
                            label = {
                                Column {
                                    Text(item.title, style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        item.subtitle,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            },
                            selected = item.route == baseRoute,
                            onClick = {
                                scope.launch { drawerState.close() }
                                go(item)
                            },
                            modifier = Modifier.padding(NavigationDrawerItemDefaults.ItemPadding),
                        )
                    }

                    Spacer(Modifier.height(12.dp))
                    HorizontalDivider()
                    Text(
                        "버전 ${BuildConfig.VERSION_NAME}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(24.dp),
                    )
                }
            }
        },
    ) {
        Scaffold(
            topBar = {
                // The score viewer is full screen and draws its own toolbar.
                if (!isViewer) {
                    TopAppBar(
                        title = {
                            Column {
                                Text(
                                    when {
                                        isConvertScore -> "악보 전체 코드 변환"
                                        isBatchPage -> "페이지 고치기"
                                        else -> destination?.title ?: "코드 상세"
                                    },
                                )
                                Text(
                                    "EarllnPiano v${BuildConfig.VERSION_NAME} by Earlln.com",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        },
                        navigationIcon = {
                            if (isDetail) {
                                IconButton(onClick = { navController.popBackStack() }) {
                                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "뒤로")
                                }
                            } else {
                                IconButton(onClick = { scope.launch { drawerState.open() } }) {
                                    Icon(Icons.Filled.Menu, contentDescription = "메뉴 열기")
                                }
                            }
                        },
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = MaterialTheme.colorScheme.surface,
                            titleContentColor = MaterialTheme.colorScheme.onSurface,
                        ),
                    )
                }
            },
        ) { innerPadding ->
            AppNavHost(
                navController = navController,
                contentPadding = innerPadding,
                onGo = ::go,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun AppNavHost(
    navController: NavHostController,
    contentPadding: PaddingValues,
    onGo: (Destination) -> Unit,
    modifier: Modifier = Modifier,
) {
    NavHost(
        navController = navController,
        startDestination = Destination.HOME.route,
        modifier = modifier,
    ) {
        composable(Destination.HOME.route) {
            HomeScreen(
                contentPadding = contentPadding,
                onNavigate = onGo,
                onOpenScore = { navController.navigate(Routes.score(it.id)) },
            )
        }
        composable(Destination.LIBRARY.route) {
            LibraryScreen(
                contentPadding = contentPadding,
                onOpen = { navController.navigate(Routes.score(it.id)) },
                onConnect = { onGo(Destination.REPO) },
            )
        }
        composable(Destination.IMPORT.route) {
            ImportScreen(
                contentPadding = contentPadding,
                onSaved = { id ->
                    navController.navigate(Routes.score(id)) {
                        popUpTo(Destination.IMPORT.route) { inclusive = true }
                    }
                },
                onConnect = { onGo(Destination.REPO) },
            )
        }
        composable(Destination.REPO.route) {
            RepoSettingsScreen(contentPadding = contentPadding)
        }
        composable(
            route = Routes.SCORE,
            arguments = listOf(
                navArgument("id") { type = NavType.StringType },
                navArgument("page") { type = NavType.IntType; defaultValue = 0 },
            ),
        ) { entry ->
            ScoreViewerScreen(
                scoreId = entry.arguments?.getString("id").orEmpty(),
                startPage = entry.arguments?.getInt("page") ?: 0,
                onBack = { navController.popBackStack() },
                onConvertPage = { file, key -> navController.navigate(Routes.converter(file, key)) },
                onConvertScore = { navController.navigate(Routes.convertScore(entry.arguments?.getString("id").orEmpty())) },
            )
        }
        composable(
            route = Routes.CONVERT_SCORE,
            arguments = listOf(navArgument("id") { type = NavType.StringType }),
        ) { entry ->
            ScoreConvertScreen(
                scoreId = entry.arguments?.getString("id").orEmpty(),
                contentPadding = contentPadding,
                onEditPage = { navController.navigate(Routes.converterBatchPage(it)) },
                onSavedInPlace = { navController.popBackStack() },
                onSavedNew = { id ->
                    navController.navigate(Routes.score(id)) {
                        popUpTo(Routes.CONVERT_SCORE) { inclusive = true }
                    }
                },
            )
        }
        composable(Destination.CHORDS.route) {
            ChordListScreen(
                contentPadding = contentPadding,
                onChordClick = { chord ->
                    navController.navigate(Routes.chordDetail(chord.root, chord.quality.id))
                },
            )
        }
        composable(Destination.SCALES.route) {
            ScaleScreen(
                contentPadding = contentPadding,
                onChordClick = { chord ->
                    navController.navigate(Routes.chordDetail(chord.root, chord.quality.id))
                },
            )
        }
        composable(
            route = Routes.CONVERTER,
            arguments = listOf(
                navArgument("file") { type = NavType.StringType; nullable = true; defaultValue = null },
                navArgument("key") { type = NavType.StringType; nullable = true; defaultValue = null },
                navArgument("batch") { type = NavType.IntType; defaultValue = -1 },
            ),
        ) { entry ->
            SheetConverterScreen(
                contentPadding = contentPadding,
                initialFile = entry.arguments?.getString("file"),
                initialKey = entry.arguments?.getString("key"),
                batchPage = entry.arguments?.getInt("batch")?.takeIf { it >= 0 },
                onBatchApplied = { navController.popBackStack() },
            )
        }
        composable(Destination.SETTINGS.route) {
            SettingsScreen(contentPadding = contentPadding)
        }
        composable(Destination.ABOUT.route) {
            AboutScreen(contentPadding = contentPadding)
        }
        composable(
            route = Routes.CHORD_DETAIL,
            arguments = listOf(
                navArgument("letter") { type = NavType.IntType },
                navArgument("accidental") { type = NavType.IntType },
                navArgument("qualityId") { type = NavType.StringType },
            ),
        ) { entry ->
            val letter = entry.arguments?.getInt("letter") ?: 0
            val accidental = (entry.arguments?.getInt("accidental") ?: Routes.ACCIDENTAL_OFFSET) -
                Routes.ACCIDENTAL_OFFSET
            val qualityId = entry.arguments?.getString("qualityId").orEmpty()
            ChordDetailScreen(
                root = Note(letter, accidental),
                qualityId = qualityId,
                contentPadding = contentPadding,
                onChordClick = { chord ->
                    navController.navigate(Routes.chordDetail(chord.root, chord.quality.id))
                },
            )
        }
    }
}
