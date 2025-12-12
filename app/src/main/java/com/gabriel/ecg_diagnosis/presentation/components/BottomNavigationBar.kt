package com.gabriel.ecg_diagnosis.presentation.components

import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.navigation.NavHostController
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Settings
import androidx.navigation.navOptions
import com.gabriel.ecg_diagnosis.presentation.theme.Screen

@Composable
fun BottomNavigationBar(navController: NavHostController) {
    val items = listOf(
        Screen.FileList to Pair(Icons.Default.List, "Coletas"),
        Screen.Results to Pair(Icons.Default.Check, "Resultados"),
        Screen.Settings to Pair(Icons.Default.Settings, "Configurações")
    )

    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route

    NavigationBar {
        items.forEach { (screen, iconAndLabel) ->
            val selected = when {
                // atenção: rotas com args precisam verificar prefixo
                screen == Screen.FileList -> (currentRoute == Screen.FileList.route)
                screen == Screen.Settings -> (currentRoute == Screen.Settings.route)
                screen == Screen.Settings -> (currentRoute == Screen.Results.route)
                else -> false
            }

            NavigationBarItem(
                selected = selected,
                onClick = {
                    // navega de forma segura: evita empilhar múltiplas instâncias e restaura estado
                    navController.navigate(screen.route) {
                        popUpTo(navController.graph.startDestinationId) {
                            saveState = true
                        }
                        launchSingleTop = true
                        restoreState = true
                    }
                },
                icon = {
                    Icon(imageVector = iconAndLabel.first, contentDescription = iconAndLabel.second)
                },
                label = { Text(iconAndLabel.second) }
            )
        }
    }
}