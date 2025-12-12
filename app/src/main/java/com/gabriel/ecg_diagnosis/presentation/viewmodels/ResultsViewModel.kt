package com.gabriel.ecg_diagnosis.presentation.viewmodels

import android.app.Application
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.gabriel.ecg_diagnosis.data.model.CollectEntity
import com.gabriel.ecg_diagnosis.data.repository.CollectRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * ViewModel responsável pela tela de resultados (lista de coletas persistidas).
 * - carrega coletas do repository
 * - expõe listagem + estado de carregamento
 * - oferece operações: refresh, delete, reprocess placeholder
 */
class ResultsViewModel(application: Application) : AndroidViewModel(application) {

    companion object {
        private const val TAG = "ResultsViewModel"
    }

    private val repository = CollectRepository(application.applicationContext)

    private val _loading = MutableStateFlow(false)
    val loading: StateFlow<Boolean> = _loading.asStateFlow()

    // lista bruta carregada do DB
    private val _collects = MutableStateFlow<List<CollectEntity>>(emptyList())
    val collects: StateFlow<List<CollectEntity>> = _collects.asStateFlow()

    // ui-filtered list (aplicado pela tela)
    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()

    init {
        loadCollects()
    }

    fun loadCollects() {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                _loading.emit(true)
                val all = repository.getAllCollects()
                _collects.emit(all)
            } catch (t: Throwable) {
                Log.w(TAG, "Erro carregando coletas do DB", t)
                _collects.emit(emptyList())
            } finally {
                _loading.emit(false)
            }
        }
    }

    fun refresh() {
        loadCollects()
    }

    fun setQuery(q: String) {
        viewModelScope.launch {
            _query.emit(q)
        }
    }

    /**
     * Deleta uma coleta por id (retorna true se deletou com sucesso)
     */
    fun deleteCollect(id: Int, onComplete: (success: Boolean) -> Unit = {}) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                repository.deleteCollectById(id)
                // recarrega lista
                val all = repository.getAllCollects()
                _collects.emit(all)
                onComplete(true)
            } catch (t: Throwable) {
                Log.w(TAG, "Falha ao deletar collect id=$id", t)
                onComplete(false)
            }
        }
    }

    /**
     * Atualiza classificação de uma coleta (ou cria se não existir)
     */
    fun updateClassification(path: String, classification: String, onComplete: (Boolean) -> Unit = {}) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val existing = repository.getCollectByPath(path)
                if (existing != null) {
                    val updated = existing.copy(classification = classification)
                    repository.upsertCollect(updated)
                } else {
                    val filename = path.substringAfterLast('/')
                    val entity = CollectEntity(id = 0, filename = filename, path = path, classification = classification)
                    repository.upsertCollect(entity)
                }
                _collects.emit(repository.getAllCollects())
                onComplete(true)
            } catch (t: Throwable) {
                Log.w(TAG, "Falha ao atualizar classificação para $path", t)
                onComplete(false)
            }
        }
    }

    /**
     * Reprocessa uma coleta: aqui apenas re-dispara o processamento lógico.
     * A implementação real de reprocessamento (re-run do modelo) deve ser
     * feita no FileListViewModel (onde o TFLiteHelper vive). Aqui apenas expõe
     * um helper que a UI pode chamar que delega a FileListViewModel (via nav / callback).
     *
     * Para simplicidade, este método apenas recarrega a lista (opcional).
     */
    fun reprocessCollect(path: String) {
        // pode ligar com FileListViewModel via activity-scoped shared vm ou usar um use-case/serviço
        // aqui só atualizamos a view após reprocess (placeholder)
        loadCollects()
    }

    /**
     * Filtra a lista bruta por query (nome/path/classification).
     * A UI pode aplicar esse filtro localmente chamando viewModel.collects + viewModel.query.
     */
    fun getFilteredCollects(): List<CollectEntity> {
        val q = _query.value.trim().lowercase()
        if (q.isEmpty()) return _collects.value
        return _collects.value.filter { c ->
            c.filename.lowercase().contains(q) ||
                    c.path.lowercase().contains(q) ||
                    (c.classification?.lowercase()?.contains(q) ?: false)
        }
    }
}
