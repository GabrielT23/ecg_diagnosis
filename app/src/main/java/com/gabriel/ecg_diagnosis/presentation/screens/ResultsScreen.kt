package com.gabriel.ecg_diagnosis.presentation.screens

import android.app.Application
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import com.gabriel.ecg_diagnosis.data.model.CollectEntity
import com.gabriel.ecg_diagnosis.presentation.viewmodels.ResultsViewModel
import androidx.compose.material3.Icon
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ResultsScreen(
    onOpenDetail: (Long) -> Unit
) {
    val app = LocalContext.current.applicationContext as Application
    val viewModel: ResultsViewModel = viewModel(
        factory = ViewModelProvider.AndroidViewModelFactory(app)
    )

    val loading by viewModel.loading.collectAsState()
    val collectsRaw by viewModel.collects.collectAsState()
    var query by remember { mutableStateOf("") }
    // list filtered by query
    val filtered = remember(collectsRaw, query) {
        if (query.isBlank()) collectsRaw else collectsRaw.filter { c ->
            c.filename.contains(query, ignoreCase = true) ||
                    (c.classification?.contains(query, ignoreCase = true) ?: false) ||
                    c.path.contains(query, ignoreCase = true)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Histórico de Coletas") },
                actions = {
                    IconButton(onClick = { viewModel.refresh() }) {
                        Icon(Icons.Default.Refresh, contentDescription = "Atualizar")
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(modifier = Modifier
            .fillMaxSize()
            .padding(innerPadding)
            .padding(16.dp)
        ) {
            // Search field
            OutlinedTextField(
                value = query,
                onValueChange = {
                    query = it
                    viewModel.setQuery(it)
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .animateContentSize(),
                placeholder = { Text("Buscar por nome, classificação ou caminho") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = "Buscar") },
                singleLine = true
            )

            Spacer(modifier = Modifier.height(12.dp))

            // Summary Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Coletas: ${filtered.size}",
                    style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                    modifier = Modifier.weight(1f)
                )
                if (loading) {
                    Text("Carregando...", style = MaterialTheme.typography.bodySmall)
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // List
            if (filtered.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    if (loading) {
                        CircularProgressIndicator()
                    } else {
                        Text("Nenhuma coleta encontrada.", style = MaterialTheme.typography.bodyMedium)
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(filtered.size) { idx ->
                        val item = filtered[idx]
                        CollectResultRow(
                            collect = item,
                            onOpenDetail = { onOpenDetail(item.id.toLong()) },
                            onDelete = { viewModel.deleteCollect(item.id) },
                            onReprocess = { viewModel.reprocessCollect(item.path) }
                        )
                    }
                    item {
                        Spacer(modifier = Modifier.height(24.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun CollectResultRow(
    collect: CollectEntity,
    onOpenDetail: () -> Unit,
    onDelete: () -> Unit,
    onReprocess: () -> Unit
) {
    ElevatedCard(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onOpenDetail() },
        shape = RoundedCornerShape(12.dp)
    ) {
        Row(modifier = Modifier
            .fillMaxWidth()
            .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = collect.filename,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = collect.path,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AssistChip(
                        onClick = { /* opcional: filtrar por classificação */ },
                        label = { Text(collect.classification ?: "Não processado") }
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "ID: ${collect.id}",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.Gray
                    )
                }
            }

            Column(horizontalAlignment = Alignment.End) {
                // ações
                IconButton(onClick = onReprocess) {
                    Icon(Icons.Default.Refresh, contentDescription = "Reprocessar")
                }
                IconButton(onClick = onDelete) {
                    Icon(Icons.Default.Delete, contentDescription = "Remover")
                }
            }
        }
    }
}
