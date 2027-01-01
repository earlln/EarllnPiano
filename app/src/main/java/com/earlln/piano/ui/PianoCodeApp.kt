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
import androidx.compose.material.icons.filled.Settings
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.material3.AlertDialog
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import com.earlln.piano.util.CrashLog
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
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import com.earlln.piano.ui.notation.ImportTargetDialog
import com.earlln.piano.ui.notation.NotationScreen
import com.earlln.piano.ui.notation.SharedImport
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.earlln.piano.BuildConfig
import com.earlln.piano.music.Note
import com.earlln.piano.library.BatchMode
import com.earlln.piano.library.BatchRequest
import com.earlln.piano.ui.library.BatchHubScreen
import com.earlln.piano.ui.library.BatchReadScreen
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
import com.earlln.piano.update.AppUpdater
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PianoCodeApp() {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val baseRoute = currentRoute?.substringBefore('?')

    val destination = Destination.entries.firstOrNull { it.route == baseRoute }
    val isHome = baseRoute == Destination.HOME.route
    // Full-screen pages that draw their own toolbar: the score viewer and the notation. The
    // app bar over the notation covered its toolbar, keys and all, under a "코드 상세" title.
    val isViewer = currentRoute?.startsWith("score/") == true || currentRoute?.startsWith("notation/") == true
    val isConvertScore = currentRoute?.startsWith("convert/") == true
    val batchMode = if (currentRoute?.startsWith("batchread/") == true) {
        BatchMode.entries.firstOrNull { it.route == backStackEntry?.arguments?.getString("mode") }
    } else {
        null
    }
    val isBatchPage = baseRoute == "converter" && backStackEntry?.arguments?.getInt("batch", -1)?.let { it >= 0 } == true

    fun go(item: Destination) {
        if (item.route == baseRoute) return
        navController.navigate(item.route) {
            popUpTo(Destination.HOME.route) { inclusive = false }
            launchSingleTop = true
        }
    }

    fun back() {
        if (!navController.popBackStack()) go(Destination.HOME)
    }

    var settingsOpen by remember { mutableStateOf(false) }
    val context = LocalContext.current
    var crash by remember { mutableStateOf(CrashLog.last(context)) }

    // MusicXML handed over by another app: which song is it the notes of?
    if (SharedImport.incoming != null) {
        ImportTargetDialog(
            onChosen = { id ->
                SharedImport.assign(id)
                navController.navigate(Routes.notation(id)) { launchSingleTop = true }
            },
            onDismiss = { SharedImport.cancel() },
        )
    }

    // The app stopped last time: show what happened, so it can be copied and sent on.
    crash?.let { report ->
        val clipboard = LocalClipboardManager.current
        AlertDialog(
            onDismissRequest = {},
            title = { Text("지난번에 앱이 비정상 종료되었습니다") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text(
                        "아래 오류 내용을 복사해서 알려주시면 원인을 찾을 수 있습니다.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(report, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
                }
            },
            confirmButton = {
                TextButton(onClick = { clipboard.setText(AnnotatedString(report)) }) { Text("복사") }
            },
            dismissButton = {
                TextButton(onClick = {
                    CrashLog.clear(context)
                    crash = null
                }) { Text("닫기") }
            },
        )
    }

    // A newer release on GitHub: offered once per launch at most, after any crash report.
    LaunchedEffect(Unit) { AppUpdater.checkOnLaunch() }
    if (crash == null) UpdateDialog()

    // Everything is reached from the home buttons and left with ←, as in Earlln Sheet Music;
    // settings sit behind ⚙ at the top right of the home screen.
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            // The score viewer and the notation are full screen and draw their own toolbars.
            if (!isViewer) {
                TopAppBar(
                    title = {
                        if (!isHome) {
                            Text(
                                when {
                                    isConvertScore -> "악보 전체 코드 변환"
                                    batchMode != null -> batchMode.title
                                    isBatchPage -> "페이지 고치기"
                                    else -> destination?.title ?: "코드 상세"
                                },
                                maxLines = 1,
                            )
                        }
                    },
                    navigationIcon = {
                        if (!isHome) {
                            IconButton(onClick = ::back) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "뒤로")
                            }
                        }
                    },
                    actions = {
                        if (baseRoute == Destination.LIBRARY.route) {
                            TextButton(onClick = { go(Destination.IMPORT) }) { Text("+ 가져오기") }
                        }
                        if (isHome) {
                            Box {
                                IconButton(onClick = { settingsOpen = true }) {
                                    Icon(Icons.Filled.Settings, contentDescription = "설정")
                                }
                                DropdownMenu(expanded = settingsOpen, onDismissRequest = { settingsOpen = false }) {
                                    Destination.entries.filter { it.isSetting }.forEach { item ->
                                        DropdownMenuItem(
                                            leadingIcon = { Icon(item.icon, contentDescription = null) },
                                            text = {
                                                Column {
                                                    Text(item.title, style = MaterialTheme.typography.titleSmall)
                                                    Text(
                                                        item.subtitle,
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    )
                                                }
                                            },
                                            onClick = {
                                                settingsOpen = false
                                                go(item)
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background,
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
                onOpenScore = { navController.navigate(openRoute(it)) },
            )
        }
        composable(Destination.LIBRARY.route) {
            LibraryScreen(
                contentPadding = contentPadding,
                onOpen = { navController.navigate(openRoute(it)) },
                onConnect = { onGo(Destination.REPO) },
                onBatchRead = { mode, ids ->
                    BatchRequest.ids = ids
                    navController.navigate("batchread/${mode.route}")
                },
            )
        }
        composable(Destination.BATCH.route) {
            BatchHubScreen(
                contentPadding = contentPadding,
                onRun = { mode, ids ->
                    BatchRequest.ids = ids
                    navController.navigate("batchread/${mode.route}")
                },
                onPick = {
                    BatchRequest.openPicking = true
                    navController.navigate(Destination.LIBRARY.route)
                },
                onConnect = { onGo(Destination.REPO) },
            )
        }
        composable(
            route = "batchread/{mode}",
            arguments = listOf(navArgument("mode") { type = NavType.StringType }),
        ) { entry ->
            val mode = BatchMode.entries.firstOrNull { it.route == entry.arguments?.getString("mode") } ?: BatchMode.TITLE
            BatchReadScreen(
                mode = mode,
                contentPadding = contentPadding,
                onDone = { navController.popBackStack() },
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
                onOpenNotation = {
                    // Came here from the notes: go back to them rather than open them again.
                    if (navController.previousBackStackEntry?.destination?.route == Routes.NOTATION) navController.popBackStack()
                    else navController.navigate(Routes.notation(entry.arguments?.getString("id").orEmpty()))
                },
            )
        }
        composable(
            route = Routes.NOTATION,
            arguments = listOf(navArgument("id") { type = NavType.StringType }),
        ) { entry ->
            NotationScreen(
                scoreId = entry.arguments?.getString("id").orEmpty(),
                onBack = { navController.popBackStack() },
                onOpenOriginal = {
                    if (navController.previousBackStackEntry?.destination?.route == Routes.SCORE) navController.popBackStack()
                    else navController.navigate(Routes.score(entry.arguments?.getString("id").orEmpty()))
                },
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

/** A score opens as notes when it has them, else as its pages (the original). */
private fun openRoute(score: com.earlln.piano.library.Score): String =
    if (score.notation != null) Routes.notation(score.id) else Routes.score(score.id)
