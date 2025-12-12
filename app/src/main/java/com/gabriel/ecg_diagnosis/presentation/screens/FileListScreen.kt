package com.gabriel.ecg_diagnosis.presentation.screens

import android.app.Application
import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Divider
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.ViewModelProvider
import com.gabriel.ecg_diagnosis.presentation.components.TopHeader
import com.gabriel.ecg_diagnosis.presentation.viewmodels.FileListViewModel
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivity
import androidx.navigation.NavHostController
import com.gabriel.ecg_diagnosis.presentation.components.CollectItemCard
import com.gabriel.ecg_diagnosis.presentation.theme.Screen
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

private fun hasStorageAccess(context: android.content.Context): Boolean {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        Environment.isExternalStorageManager()
    } else {
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_EXTERNAL_STORAGE
        ) == PackageManager.PERMISSION_GRANTED
    }
}

/**
 * FileListScreen: lista coletas e inicia processamento/navegação para ProcessScreen.
 * Usa ViewModel com escopo Activity para garantir instância compartilhada.
 */
@Composable
fun FileListScreen(
    onOpenSettings: () -> Unit,
    onOpenResults: () -> Unit,
    onOpenDetail: (Long) -> Unit,
    navController: NavHostController
) {
    val coroutineScope = rememberCoroutineScope()
    val context = LocalContext.current

    // Activity-safe: pega a activity atual
    val activity = LocalActivity.current as? ComponentActivity

    // pega o ViewModel com escopo de Activity (mesma instância usada por ProcessScreen)
    val viewModel: FileListViewModel? = activity?.let { act ->
        ViewModelProvider(act, ViewModelProvider.AndroidViewModelFactory(act.application))
            .get(FileListViewModel::class.java)
    }

    // fallback razoável: em preview, etc.
    if (viewModel == null) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("Activity não disponível (preview?).")
        }
        return
    }

    val collectsState by viewModel.collects.collectAsState()

    LaunchedEffect(Unit) {
        snapshotFlow { hasStorageAccess(context) }
            .distinctUntilChanged()
            .collect { granted ->
                if (granted) {
                    Log.d("FileListScreen", "Permissão de storage garantida — carregando arquivos")
                    viewModel.loadFiles()
                } else {
                    Log.d("FileListScreen", "Sem permissão de storage no momento")
                }
            }
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            TopHeader(
                title = "Coletas",
                onOpenSettings = onOpenSettings,
                onOpenResults = onOpenResults
            )

            Divider()

            if (collectsState.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        text = "Nenhuma coleta encontrada.\nVerifique a pasta:\n/Download/Samsung Health Monitor/files",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(collectsState) { item ->
                        CollectItemCard(
                            item = item,
                            onClick = { },
                            onProcessFileClick = { path ->
                                // ao clicar: inicia processamento (não bloqueante) e navega para ProcessScreen
                                coroutineScope.launch {
                                    try {
                                        Log.d("FileListScreen", "Iniciando processamento para: $path")
                                        // inicia processamento no ViewModel (idempotente)
                                        viewModel.processFileAbsolutePath(path)
                                    } catch (t: Throwable) {
                                        Log.w("FileListScreen", "Falha ao iniciar processamento para $path", t)
                                    } finally {
                                        // navega imediatamente — ProcessScreen fará o await determinístico
                                        val fileUri = Uri.parse("file://$path")
                                        Log.d("FileListScreen", "Navegando para ProcessScreen -> $fileUri")
                                        navController.navigate(Screen.Process.createRoute(fileUri))
                                    }
                                }
                            }
                        )
                    }
                    item { Spacer(modifier = Modifier.height(24.dp)) }
                }
            }
        }
    }
}






