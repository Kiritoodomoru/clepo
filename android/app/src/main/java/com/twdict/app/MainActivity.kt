package com.twdict.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.twdict.app.core.ui.theme.TwDictTheme
import com.twdict.app.feature.detail.WordDetailScreen
import com.twdict.app.feature.detail.WordDetailViewModel
import com.twdict.app.feature.search.SearchScreen
import com.twdict.app.feature.search.SearchViewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val app = application as TwDictApp

        setContent {
            TwDictTheme {
                val navController = rememberNavController()

                // Future Phases 3–5 destinations (reader, flashcards, ocr) plug in cleanly here.
                NavHost(
                    navController = navController,
                    startDestination = "search",
                ) {
                    composable("search") {
                        val vm: SearchViewModel = viewModel(
                            factory = SearchViewModel.Factory(app.dictionaryRepository),
                        )
                        SearchScreen(
                            viewModel = vm,
                            onEntryClick = { entryId ->
                                navController.navigate("detail/$entryId")
                            },
                        )
                    }

                    composable(
                        route = "detail/{entryId}",
                        arguments = listOf(navArgument("entryId") { type = NavType.LongType }),
                    ) { backStackEntry ->
                        val entryId = backStackEntry.arguments?.getLong("entryId") ?: return@composable
                        val vm: WordDetailViewModel = viewModel(
                            factory = WordDetailViewModel.Factory(entryId, app.dictionaryRepository),
                        )
                        WordDetailScreen(
                            viewModel = vm,
                            ttsEngine = app.ttsEngine,
                            onBack = { navController.popBackStack() },
                        )
                    }
                }
            }
        }
    }
}
