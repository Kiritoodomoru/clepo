package com.twdict.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Style
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.twdict.app.core.ui.theme.TwDictTheme
import com.twdict.app.feature.detail.WordDetailScreen
import com.twdict.app.feature.detail.WordDetailViewModel
import com.twdict.app.feature.flashcards.FlashcardsScreen
import com.twdict.app.feature.flashcards.FlashcardsViewModel
import com.twdict.app.feature.ocr.OcrScreen
import com.twdict.app.feature.ocr.OcrViewModel
import com.twdict.app.feature.reader.ReaderScreen
import com.twdict.app.feature.reader.ReaderViewModel
import com.twdict.app.feature.saved.SavedScreen
import com.twdict.app.feature.saved.SavedViewModel
import com.twdict.app.feature.search.SearchScreen
import com.twdict.app.feature.search.SearchViewModel
import kotlinx.coroutines.flow.MutableStateFlow

private enum class TopTab(
    val route: String,
    val label: String,
    val icon: ImageVector,
) {
    SEARCH("search", "Search", Icons.Default.Search),
    READER("reader", "Reader", Icons.AutoMirrored.Filled.MenuBook),
    CARDS("cards", "Cards", Icons.Default.Style),
    OCR("ocr", "OCR", Icons.Default.CameraAlt),
    SAVED("saved", "Saved", Icons.Default.Bookmarks),
}

class MainActivity : ComponentActivity() {

    private val pendingOpenEntryId = MutableStateFlow<Long?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        consumeIntent(intent)

        val app = application as TwDictApp

        setContent {
            TwDictTheme {
                val navController = rememberNavController()
                val backStackEntry by navController.currentBackStackEntryAsState()
                val currentRoute = backStackEntry?.destination?.route
                val showBottomBar = TopTab.entries.any { it.route == currentRoute }

                LaunchedEffect(Unit) {
                    pendingOpenEntryId.collect { entryId ->
                        if (entryId != null && entryId > 0) {
                            pendingOpenEntryId.value = null
                            navController.navigate("detail/$entryId")
                        }
                    }
                }

                Scaffold(
                    bottomBar = {
                        if (showBottomBar) {
                            NavigationBar {
                                TopTab.entries.forEach { tab ->
                                    NavigationBarItem(
                                        selected = currentRoute == tab.route,
                                        onClick = {
                                            navController.navigate(tab.route) {
                                                popUpTo(navController.graph.findStartDestination().id) {
                                                    saveState = true
                                                }
                                                launchSingleTop = true
                                                restoreState = true
                                            }
                                        },
                                        icon = { Icon(tab.icon, contentDescription = tab.label) },
                                        label = { Text(tab.label) },
                                    )
                                }
                            }
                        }
                    },
                ) { innerPadding ->
                    NavHost(
                        navController = navController,
                        startDestination = TopTab.SEARCH.route,
                        modifier = Modifier.padding(innerPadding),
                    ) {
                        composable(TopTab.SEARCH.route) {
                            val vm: SearchViewModel = viewModel(
                                factory = SearchViewModel.Factory(app.dictionaryRepository, app.userDataRepository),
                            )
                            SearchScreen(
                                viewModel = vm,
                                onEntryClick = { entryId -> navController.navigate("detail/$entryId") },
                            )
                        }

                        composable(TopTab.READER.route) {
                            val vm: ReaderViewModel = viewModel(
                                factory = ReaderViewModel.Factory(app.dictionaryRepository, app.userDataRepository),
                            )
                            ReaderScreen(
                                viewModel = vm,
                                ttsEngine = app.ttsEngine,
                                onOpenFullDetail = { entryId -> navController.navigate("detail/$entryId") },
                            )
                        }

                        composable(TopTab.CARDS.route) {
                            val vm: FlashcardsViewModel = viewModel(
                                factory = FlashcardsViewModel.Factory(app.dictionaryRepository, app.userDataRepository),
                            )
                            FlashcardsScreen(
                                viewModel = vm,
                                ttsEngine = app.ttsEngine,
                            )
                        }

                        composable(TopTab.OCR.route) {
                            val vm: OcrViewModel = viewModel(
                                factory = OcrViewModel.Factory(app.dictionaryRepository, app.userDataRepository),
                            )
                            OcrScreen(
                                viewModel = vm,
                                ttsEngine = app.ttsEngine,
                                onOpenFullDetail = { entryId -> navController.navigate("detail/$entryId") },
                            )
                        }

                        composable(TopTab.SAVED.route) {
                            val vm: SavedViewModel = viewModel(
                                factory = SavedViewModel.Factory(app.userDataRepository),
                            )
                            SavedScreen(
                                viewModel = vm,
                                onEntryClick = { entryId -> navController.navigate("detail/$entryId") },
                            )
                        }

                        composable(
                            route = "detail/{entryId}",
                            arguments = listOf(navArgument("entryId") { type = NavType.LongType }),
                        ) { entry ->
                            val entryId = entry.arguments?.getLong("entryId") ?: return@composable
                            val vm: WordDetailViewModel = viewModel(
                                factory = WordDetailViewModel.Factory(
                                    entryId = entryId,
                                    repository = app.dictionaryRepository,
                                    userDataRepository = app.userDataRepository,
                                ),
                            )
                            WordDetailScreen(
                                viewModel = vm,
                                ttsEngine = app.ttsEngine,
                                onOpenEntry = { nextId -> navController.navigate("detail/$nextId") },
                                onBack = { navController.popBackStack() },
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        consumeIntent(intent)
    }

    private fun consumeIntent(intent: Intent?) {
        val openId = intent?.getLongExtra(EXTRA_OPEN_ENTRY_ID, -1L) ?: -1L
        if (openId > 0L) {
            pendingOpenEntryId.value = openId
        }
    }

    companion object {
        const val EXTRA_OPEN_ENTRY_ID = "com.twdict.app.EXTRA_OPEN_ENTRY_ID"
    }
}
