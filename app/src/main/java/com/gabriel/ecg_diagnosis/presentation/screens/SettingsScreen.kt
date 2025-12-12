package com.gabriel.ecg_diagnosis.presentation.screens

import androidx.compose.foundation.layout.*
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

// Configurações
@Composable
fun SettingsScreen(onBack: () -> Unit) {
    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        Text("Configurações (placeholder)")
        Spacer(modifier = Modifier.height(8.dp))
        Button(onClick = onBack) { Text("Voltar") }
    }
}