package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.ViewModelProvider
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.ui.FoamViewModel
import com.example.ui.FoamViewModelFactory
import com.example.ui.screens.*
import com.example.ui.theme.FoamCounterTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val app = application as FoamCounterApp
        val viewModelFactory = FoamViewModelFactory(app.repository)
        val viewModel: FoamViewModel = ViewModelProvider(this, viewModelFactory)[FoamViewModel::class.java]
        if (savedInstanceState == null) {
            viewModel.loadActiveBatch()
        }

        setContent {
            FoamCounterTheme {
                val navController = rememberNavController()

                NavHost(navController = navController, startDestination = "home") {
                    composable("home") {
                        HomeScreen(
                            viewModel = viewModel,
                            onNewCount = { navController.navigate("new_count") },
                            onResumeBatch = { batchId ->
                                viewModel.openBatch(batchId) {
                                    navController.navigate("scanning/$batchId")
                                }
                            },
                            onHistory = { navController.navigate("history") },
                            onSettings = { navController.navigate("settings") },
                            onBatchClick = { batchId ->
                                viewModel.openBatch(batchId) {
                                    navController.navigate("batch_detail/$batchId")
                                }
                            }
                        )
                    }
                    composable("new_count") {
                        NewBatchScreen(
                            viewModel = viewModel,
                            onBack = { navController.popBackStack() },
                            onStartScanning = { batchId ->
                                navController.navigate("scanning/$batchId") {
                                    popUpTo("new_count") { inclusive = true }
                                }
                            }
                        )
                    }
                    composable(
                        route = "scanning/{batchId}",
                        arguments = listOf(navArgument("batchId") { type = NavType.IntType })
                    ) { backStackEntry ->
                        val batchId = backStackEntry.arguments?.getInt("batchId") ?: return@composable
                        ScanningScreen(
                            batchId = batchId,
                            viewModel = viewModel,
                            onBack = { navController.popBackStack() },
                            onViewResults = { navController.navigate("batch_detail/$batchId") }
                        )
                    }
                    composable(
                        route = "batch_detail/{batchId}",
                        arguments = listOf(navArgument("batchId") { type = NavType.IntType })
                    ) { backStackEntry ->
                        val batchId = backStackEntry.arguments?.getInt("batchId") ?: return@composable
                        BatchDetailScreen(
                            batchId = batchId,
                            viewModel = viewModel,
                            onBack = { navController.popBackStack() },
                            onResumeScanning = {
                                val prevRoute = navController.previousBackStackEntry?.destination?.route
                                if (prevRoute == "scanning/{batchId}") {
                                    navController.popBackStack()
                                } else {
                                    viewModel.openBatch(batchId) {
                                        navController.navigate("scanning/$batchId")
                                    }
                                }
                            },
                            onBatchDeleted = { navController.popBackStack() }
                        )
                    }
                    composable("history") {
                        HistoryScreen(
                            viewModel = viewModel,
                            onBack = { navController.popBackStack() },
                            onBatchClick = { batchId ->
                                viewModel.openBatch(batchId) {
                                    navController.navigate("batch_detail/$batchId")
                                }
                            },
                            onResumeBatch = { batchId ->
                                viewModel.openBatch(batchId) {
                                    navController.navigate("scanning/$batchId")
                                }
                            }
                        )
                    }
                    composable("settings") {
                        SettingsScreen(
                            viewModel = viewModel,
                            onBack = { navController.popBackStack() }
                        )
                    }
                }
            }
        }
    }
}
