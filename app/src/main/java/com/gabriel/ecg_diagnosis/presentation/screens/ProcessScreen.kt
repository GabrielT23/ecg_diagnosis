package com.gabriel.ecg_diagnosis.presentation.screens

import android.net.Uri
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider
import com.gabriel.ecg_diagnosis.presentation.viewmodels.FileListViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProcessScreen(fileUri: Uri?, onFinished: () -> Unit) {
    val coroutineScope = rememberCoroutineScope()
    val TAG = "ProcessScreen"
    val filePath = fileUri?.path
    val activity = LocalActivity.current as? ComponentActivity

    val viewModel = activity?.let { act ->
        ViewModelProvider(act, ViewModelProvider.AndroidViewModelFactory(act.application))
            .get(FileListViewModel::class.java)
    } ?: run {
        // fallback UI quando não tem activity/viewmodel
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Activity/ViewModel não disponível.")
                Spacer(modifier = Modifier.height(12.dp))
                Button(onClick = onFinished) { Text("Voltar") }
            }
        }
        return
    }

    // Estados locais
    var awaiting by remember { mutableStateOf(true) }
    var prediction by remember { mutableStateOf<com.gabriel.ecg_diagnosis.presentation.viewmodels.PredictionResult?>(null) }
    var dbClassification by remember { mutableStateOf<String?>(null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    // tempo mínimo de animação para percepção (ms)
    val minLoadingMs = 2000L

    suspend fun processCollectAwait(filePath: String){
        Log.d(TAG, "Solicitando processamento/await para $filePath")
        val t0 = System.currentTimeMillis()
        val res = try {
            viewModel.processFileAndAwait(filePath, timeoutMillis = 30_000L)
        } catch (t: Throwable) {
            Log.w(TAG, "processFileAndAwait erro", t)
            null
        }

        val elapsed = System.currentTimeMillis() - t0
        if (elapsed < minLoadingMs) {
            delay(minLoadingMs - elapsed)
        }

        if (res != null) {
            Log.d(TAG, "Resultado obtido para $filePath -> ${res.labelName}")
            prediction = res
        } else {
            // fallback: ler classificação do DB (se existir)
            val cls = withContext(Dispatchers.IO) {
                try {
                    viewModel.getClassificationFromDb(filePath)
                } catch (t: Throwable) {
                    Log.w(TAG, "Erro consultando DB fallback", t)
                    null
                }
            }
            dbClassification = cls
            Log.d(TAG, "Fallback DB classification para $filePath -> $cls")
            if (cls == null) {
                errorMessage = "Nenhum resultado disponível (tempo esgotado ou erro)."
            }
        }
        awaiting = false
    }
    // dispara e aguarda processamento (determinístico) — respeitando mínimo visual
    LaunchedEffect(filePath) {
        if (filePath == null) {
            awaiting = false
            errorMessage = "Arquivo inválido"
            return@LaunchedEffect
        }
        processCollectAwait(filePath)
    }

    // UI
    Scaffold(
        topBar = {
            // use TopAppBar — amplamente disponível em Material3
            TopAppBar(
                title = { Text("Análise de ECG") },
                navigationIcon = {
                    TextButton(onClick = onFinished) { Text("Voltar") }
                }
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(16.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
            ) {
                // Header card: arquivo + status
                ElevatedCard(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = filePath?.substringAfterLast('/') ?: "Arquivo desconhecido",
                                style = MaterialTheme.typography.titleMedium
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = filePath ?: "",
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 1
                            )
                        }

                        Spacer(modifier = Modifier.width(12.dp))

                        // status chip
                        val chipLabel = when {
                            awaiting -> "Analisando"
                            prediction != null -> "Pronto"
                            dbClassification != null -> "Salvo"
                            else -> "Indefinido"
                        }
                        AssistChip(
                            onClick = { /* não clicável aqui */ },
                            label = { Text(chipLabel) },
                            colors = AssistChipDefaults.assistChipColors()
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                // Conteúdo principal
                if (awaiting) {
                    // Estado de processamento em destaque
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        // grande indicador circular
                        CircularProgressIndicator(modifier = Modifier.size(64.dp))
                        Spacer(modifier = Modifier.height(12.dp))
                        Text("Analisando os sinais do ECG", style = MaterialTheme.typography.titleMedium)
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            "Aguarde — isso pode levar alguns segundos. Não feche o aplicativo.",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                } else {
                    // terminou — exibir resultado, fallback ou erro
                    if (prediction != null) {
                        val p = prediction!!

                        // Resultado principal
                        ElevatedCard(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
                                Text(
                                    text = "Resultado",
                                    style = MaterialTheme.typography.labelLarge
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = p.labelName.replaceFirstChar { it.uppercaseChar() },
                                    style = MaterialTheme.typography.headlineSmall
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                Text("Janelas processadas: ${p.windowCount}", style = MaterialTheme.typography.bodyMedium)
                                Spacer(modifier = Modifier.height(12.dp))

                                // Probabilidades com barras
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    p.probabilities.forEachIndexed { idx, prob ->
                                        val lbl = when (idx) {
                                            0 -> "Ritmo sinusal"
                                            1 -> "Fibrilação atrial"
                                            2 -> "Outra"
                                            else -> "Clase $idx"
                                        }
                                        val pct = (prob * 100f).coerceIn(0f, 100f)
                                        val anim = animateFloatAsState(targetValue = pct / 100f)

                                        Column(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                                            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                                Text(lbl, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                                                Text("${pct.roundToInt()}%", style = MaterialTheme.typography.bodySmall)
                                            }
                                            Spacer(modifier = Modifier.height(6.dp))
                                            LinearProgressIndicator(
                                                progress = anim.value,
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(8.dp)
                                                    .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(8.dp))
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(16.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Button(onClick = {
                                // reprocessar (re-dispara a LaunchedEffect)
                                awaiting = true
                                prediction = null
                                dbClassification = null
                                errorMessage = null
                                // re-disparar processamento diretamente

                                if (filePath == null) {
                                    awaiting = false
                                    errorMessage = "Arquivo inválido"
                                    return@Button
                                }
                                coroutineScope.launch {
                                    processCollectAwait(filePath)
                                }
                            }, modifier = Modifier.weight(1f)) {
                                Text("Refazer análise")
                            }

                            OutlinedButton(onClick = onFinished, modifier = Modifier.weight(1f)) {
                                Text("Voltar")
                            }
                        }

                    } else if (dbClassification != null) {
                        ElevatedCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
                            Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
                                Text("Resultado (do banco)", style = MaterialTheme.typography.labelLarge)
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(dbClassification!!.replaceFirstChar { it.uppercaseChar() }, style = MaterialTheme.typography.headlineSmall)
                                Spacer(modifier = Modifier.height(8.dp))
                                Text("Observação: probabilidades não disponíveis no banco.", style = MaterialTheme.typography.bodyMedium)
                                Spacer(modifier = Modifier.height(12.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                                    Button(onClick = {
                                        // re-tentar processamento real
                                        awaiting = true
                                        prediction = null
                                        dbClassification = null
                                        errorMessage = null
                                    }, modifier = Modifier.weight(1f)) {
                                        Text("Reprocessar")
                                    }
                                    OutlinedButton(onClick = onFinished, modifier = Modifier.weight(1f)) {
                                        Text("Voltar")
                                    }
                                }
                            }
                        }

                    } else {
                        // erro / nada
                        ElevatedCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
                            Column(modifier = Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("Nenhum resultado disponível", style = MaterialTheme.typography.titleMedium)
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(errorMessage ?: "Ocorreu um erro ao processar o arquivo.", style = MaterialTheme.typography.bodyMedium)
                                Spacer(modifier = Modifier.height(12.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                                    Button(onClick = {
                                        // tentar novamente
                                        awaiting = true
                                        prediction = null
                                        dbClassification = null
                                        errorMessage = null
                                    }, modifier = Modifier.weight(1f)) {
                                        Text("Tentar novamente")
                                    }
                                    OutlinedButton(onClick = onFinished, modifier = Modifier.weight(1f)) {
                                        Text("Voltar")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}







