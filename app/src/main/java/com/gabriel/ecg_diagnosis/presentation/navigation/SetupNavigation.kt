package com.gabriel.ecg_diagnosis.presentation.navigation

import android.net.Uri
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.compose.currentBackStackEntryAsState
import com.gabriel.ecg_diagnosis.presentation.components.BottomNavigationBar
import com.gabriel.ecg_diagnosis.presentation.screens.FileListScreen
import com.gabriel.ecg_diagnosis.presentation.screens.ProcessScreen
import com.gabriel.ecg_diagnosis.presentation.screens.ResultDetailScreen
import com.gabriel.ecg_diagnosis.presentation.screens.ResultsScreen
import com.gabriel.ecg_diagnosis.presentation.screens.SettingsScreen
import com.gabriel.ecg_diagnosis.presentation.theme.Screen
import com.gabriel.ecg_diagnosis.utils.readEcgCsvAbsolutePath
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun SetupNavigation() {
    val navController = rememberNavController()
    val coroutineScope = rememberCoroutineScope()

    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = navBackStackEntry?.destination

    val showBottomBar = currentDestination?.route?.let { route ->
        when {
            route.startsWith(Screen.FileList.route) -> true
            route.startsWith(Screen.Settings.route) -> true
            else -> false
        }
    } ?: false

    Scaffold(
        bottomBar = {
            BottomNavigationBar(navController = navController)
        }
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = Screen.FileList.route,
            modifier = Modifier.padding(innerPadding)
        ) {
            // Coletas / Lista de arquivos (tela principal de coletas)
            composable(route = Screen.FileList.route) {
                FileListScreen(
                    onOpenSettings = { navController.navigate(Screen.Settings.route) },
                    onOpenResults = { navController.navigate(Screen.Results.route) },
                    onOpenDetail = { navController.navigate(Screen.Results.route) },
                    navController = navController
                )
            }

            // Processamento (recebe Uri codificada)
            composable(route = Screen.Process.route) { backStackEntry ->
                val encoded = backStackEntry.arguments?.getString("encodedUri")
                val uri: Uri? = encoded?.let { Uri.parse(android.net.Uri.decode(it)) }
                ProcessScreen(
                    fileUri = uri,
                    onFinished = { navController.popBackStack() }
                )
            }

            // Resultados (histórico)
            composable(route = Screen.Results.route) {
                ResultsScreen(
                    onOpenDetail = { id -> navController.navigate(Screen.ResultDetail.createRoute(id)) }
                )
            }

            // Detalhe de resultado (esconde bottom bar)
            composable(route = Screen.ResultDetail.route) { backStackEntry ->
                val idStr = backStackEntry.arguments?.getString("resultId")
                val id = idStr?.toLongOrNull()
                ResultDetailScreen(resultId = id)
            }

            // Configurações (tela acessível pelo bottom bar)
            composable(route = Screen.Settings.route) {
                SettingsScreen(onBack = { navController.popBackStack() })
            }
        }
    }
}
