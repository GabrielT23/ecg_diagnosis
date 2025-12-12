package com.gabriel.ecg_diagnosis.presentation.screens

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider
import com.gabriel.ecg_diagnosis.data.model.CollectEntity
import com.gabriel.ecg_diagnosis.presentation.viewmodels.FileListViewModel
import com.gabriel.ecg_diagnosis.presentation.viewmodels.ResultDetailViewModel
import com.gabriel.ecg_diagnosis.presentation.viewmodels.PredictionResult
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ResultDetailScreen(resultId: Long?, onBack: () -> Unit = {}) {
    // activity + app ViewModel factories (AndroidViewModel)
    val activity = LocalActivity.current as? ComponentActivity
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    // ViewModel para detalhes (banco)
    val detailVm: ResultDetailViewModel? = activity?.let { act ->
        ViewModelProvider(act, ViewModelProvider.AndroidViewModelFactory(act.application))
            .get(ResultDetailViewModel::class.java)
    }

    // FileListViewModel compartilhado (possível fonte de probabilidades em memória)
    val sharedVm: FileListViewModel? = activity?.let { act ->
        ViewModelProvider(act, ViewModelProvider.AndroidViewModelFactory(act.application))
            .get(FileListViewModel::class.java)
    }

    if (detailVm == null) {
        // fallback (preview)
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("Activity/ViewModel indisponível")
        }
        return
    }

    // carregar dados do DB para o id
    LaunchedEffect(resultId) {
        detailVm.loadById(resultId)
    }

    // NOTE: usando collectAsState (compose) em vez de collectAsStateWithLifecycle()
    val collectState by detailVm.collect.collectAsState(initial = null)
    val loading by detailVm.loading.collectAsState(initial = false)

    // probabilidades vindas do FileListViewModel (map path->PredictionResult)
    // fallback Flow explicitamente tipado para evitar inferência ambígua
    val fallbackProcFlow = remember { MutableStateFlow<Map<String, PredictionResult>>(emptyMap()) }

    val procMapFlow = sharedVm?.processingResults ?: fallbackProcFlow
    val procMap by procMapFlow.collectAsState(initial = emptyMap())

    // caso exista um resultado em memória para o path da coleta, usamos
    val predicted = remember(collectState, procMap) {
        collectState?.let { procMap[it.path] }
    }

    var showDeleteDialog by remember { mutableStateOf(false) }
    var showShareSheet by remember { mutableStateOf(false) } // placeholder - share not implemented here

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(text = "Detalhe da Coleta", maxLines = 1) },
                navigationIcon = {
                    IconButton(onClick = { onBack() }) {
                        Icon(Icons.Default.PlayArrow, contentDescription = "Voltar")
                    }
                },
                actions = {
                    IconButton(onClick = { showShareSheet = true }) { Icon(Icons.Default.Share, contentDescription = "Compartilhar") }
                    IconButton(onClick = { showDeleteDialog = true }) { Icon(Icons.Default.Delete, contentDescription = "Excluir") }
                }
            )
        }
    ) { innerPadding ->
        Box(modifier = Modifier
            .fillMaxSize()
            .padding(innerPadding)
            .padding(16.dp)
        ) {
            if (loading) {
                // loading skeleton
                Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator()
                    Spacer(modifier = Modifier.height(12.dp))
                    Text("Carregando detalhes...", style = MaterialTheme.typography.bodyMedium)
                }
                return@Box
            }

            val collect: CollectEntity? = collectState

            if (collect == null) {
                Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Coleta não encontrada.", style = MaterialTheme.typography.bodyLarge)
                    Spacer(modifier = Modifier.height(8.dp))
                    Text("Talvez tenha sido removida.", style = MaterialTheme.typography.bodyMedium, color = Color.Gray)
                }
                return@Box
            }

            // Main content
            Column(modifier = Modifier.fillMaxSize()) {
                // Header card with filename + classification
                ElevatedCard(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Row(modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // left: circular badge with first letter or icon
                        Box(
                            modifier = Modifier
                                .size(56.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = collect.filename.firstOrNull()?.uppercase() ?: "?",
                                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.primary
                            )
                        }

                        Spacer(modifier = Modifier.width(12.dp))

                        Column(modifier = Modifier.weight(1f)) {
                            Text(collect.filename, style = MaterialTheme.typography.titleMedium, maxLines = 1)
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(collect.path, style = MaterialTheme.typography.bodySmall, maxLines = 1, color = Color.Gray)
                            Spacer(modifier = Modifier.height(8.dp))
                            AssistChip(
                                onClick = { /* opcional: edição */ },
                                label = { Text(collect.classification ?: "Não processado") }
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                // Section: Probabilities (either from in-memory prediction or fallback message)
                Text("Detalhes da classificação", style = MaterialTheme.typography.titleMedium)
                Spacer(modifier = Modifier.height(8.dp))

                if (predicted != null) {
                    // show probabilities nicely
                    ElevatedCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Text("Fonte: resultado em memória (processamento recente)", style = MaterialTheme.typography.bodySmall, color = Color.Gray)
                            Spacer(modifier = Modifier.height(8.dp))
                            predicted.probabilities.forEachIndexed { idx, p ->
                                val label = when (idx) {
                                    0 -> "Ritmo sinusal"
                                    1 -> "Fibrilação atrial"
                                    2 -> "Outra"
                                    else -> "Classe $idx"
                                }
                                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(label, style = MaterialTheme.typography.bodyMedium)
                                        Spacer(modifier = Modifier.height(6.dp))
                                        LinearProgressIndicator(progress = p.coerceIn(0f,1f), modifier = Modifier
                                            .fillMaxWidth()
                                            .height(8.dp))
                                    }
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Text("${(p * 100).roundToInt()}%", style = MaterialTheme.typography.bodyMedium)
                                }
                                Spacer(modifier = Modifier.height(12.dp))
                            }
                            Text("Janelas processadas: ${predicted.windowCount}", style = MaterialTheme.typography.bodySmall, color = Color.Gray)
                        }
                    }
                } else {
                    // fallback: classification from DB (no probabilities)
                    ElevatedCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Text("Fonte: banco de dados", style = MaterialTheme.typography.bodySmall, color = Color.Gray)
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = collect.classification ?: "Não processado",
                                style = MaterialTheme.typography.headlineSmall
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text("Observação: probabilidades detalhadas não estão disponíveis no banco.", style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                // Actions row
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Button(onClick = {
                        // reprocess: delegate to shared FileListViewModel
                        val path = collect.path
                        if (sharedVm != null) {
                            sharedVm.processFileAbsolutePath(path)
                        }
                    }) {
                        Icon(Icons.Default.PlayArrow, contentDescription = "Reprocessar")
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Reprocessar")
                    }

                    OutlinedButton(onClick = {
                        // quick copy / share path using Android share sheet
                        val sendIntent = android.content.Intent().apply {
                            action = android.content.Intent.ACTION_SEND
                            putExtra(android.content.Intent.EXTRA_TEXT, "ECG file: ${collect.path}")
                            type = "text/plain"
                        }
                        val chooser = android.content.Intent.createChooser(sendIntent, "Compartilhar arquivo")
                        context.startActivity(chooser)
                    }) {
                        Icon(Icons.Default.Share, contentDescription = "Compartilhar")
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Compartilhar")
                    }
                }
            }

            // Delete confirmation dialog
            if (showDeleteDialog) {
                AlertDialog(
                    onDismissRequest = { showDeleteDialog = false },
                    confirmButton = {
                        TextButton(onClick = {
                            showDeleteDialog = false
                            // delete and navigate back
                            scope.launch {
                                detailVm.deleteById(collect.id) { success ->
                                    // navigate back if success
                                    if (success) onBack()
                                }
                            }
                        }) { Text("Excluir") }
                    },
                    dismissButton = {
                        TextButton(onClick = { showDeleteDialog = false }) { Text("Cancelar") }
                    },
                    title = { Text("Excluir coleta") },
                    text = { Text("Tem certeza que deseja excluir a coleta \"${collect.filename}\"? Esta ação não pode ser desfeita.") }
                )
            }
        }
    }
}

