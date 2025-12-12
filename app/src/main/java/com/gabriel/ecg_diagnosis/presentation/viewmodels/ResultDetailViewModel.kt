package com.gabriel.ecg_diagnosis.presentation.viewmodels

import android.app.Application
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.gabriel.ecg_diagnosis.data.model.CollectEntity
import com.gabriel.ecg_diagnosis.data.repository.CollectRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class ResultDetailViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = CollectRepository(application.applicationContext)

    private val _collect = MutableStateFlow<CollectEntity?>(null)
    val collect = _collect.asStateFlow()

    private val _loading = MutableStateFlow(false)
    val loading = _loading.asStateFlow()

    companion object {
        private const val TAG = "ResultDetailVM"
    }

    fun loadById(id: Long?) {
        if (id == null) {
            _collect.value = null
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                _loading.emit(true)
                // repository não tem getById específico -> pega tudo e encontra
                val all = repository.getAllCollects()
                val found = all.firstOrNull { it.id.toLong() == id }
                _collect.emit(found)
            } catch (t: Throwable) {
                Log.w(TAG, "Erro carregando collect id=$id", t)
                _collect.emit(null)
            } finally {
                _loading.emit(false)
            }
        }
    }

    fun deleteById(id: Int, onComplete: (Boolean) -> Unit = {}) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                repository.deleteCollectById(id)
                onComplete(true)
            } catch (t: Throwable) {
                Log.w(TAG, "Erro deletando collect id=$id", t)
                onComplete(false)
            }
        }
    }

    fun updateClassification(path: String, classification: String, onComplete: (Boolean) -> Unit = {}) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                repository.updateClassification(path, classification)
                // reload
                val all = repository.getAllCollects()
                val found = all.firstOrNull { it.path == path }
                _collect.emit(found)
                onComplete(true)
            } catch (t: Throwable) {
                Log.w(TAG, "Erro atualizando classificação para $path", t)
                onComplete(false)
            }
        }
    }
}
