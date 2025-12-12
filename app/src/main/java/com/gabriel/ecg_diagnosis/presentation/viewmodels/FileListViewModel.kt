package com.gabriel.ecg_diagnosis.presentation.viewmodels

import android.app.Application
import android.os.Environment
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.gabriel.ecg_diagnosis.data.model.CollectEntity
import com.gabriel.ecg_diagnosis.data.repository.CollectRepository
import com.gabriel.ecg_diagnosis.domain.IA.TFLiteHelper
import com.gabriel.ecg_diagnosis.utils.EcgUtils.detectRPeaks
import com.gabriel.ecg_diagnosis.utils.readEcgCsvAbsolutePath
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.withContext
import kotlin.collections.set
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * AndroidViewModel que mantém um TFLiteHelper vivo durante o ciclo do ViewModel.
 * - inicializa o helper em background
 * - processa arquivos .csv em background (leitura + detecção R + janelamento + inferência)
 *
 * Agora também integra persistência via CollectRepository (SQLite).
 */
class FileListViewModel(application: Application) : AndroidViewModel(application) {

    private val pendingResults = mutableMapOf<String, CompletableDeferred<PredictionResult?>>()

    companion object {
        private const val TAG = "FileListViewModel"
        private const val MODEL_ASSET_NAME = "ecg_model_with_select_ops.tflite" // ajuste se necessário
        private const val WIN_RR = 30
        private const val STRIDE = 10
    }

    // repository de persistência (SQLite)
    private val collectRepository: CollectRepository = CollectRepository(application.applicationContext)

    // lista de coletas exibida na UI
    private val _collects = MutableStateFlow<List<CollectItem>>(emptyList())
    val collects = _collects.asStateFlow()

    // mapa de resultados de processamento por caminho absoluto
    private val _processingResults = MutableStateFlow<Map<String, PredictionResult>>(emptyMap())
    val processingResults = _processingResults.asStateFlow()

    // status do helper (ready / erro)
    private val _helperReady = MutableStateFlow(false)
    val helperReady = _helperReady.asStateFlow()

    // labels (mesma ordem do treino)
    private val labelNames = listOf("ritmo sinusal", "fibrilação atrial", "outra")

    // o helper e lock para sincronizar inferências
    private var tfliteHelper: TFLiteHelper? = null
    private val inferenceLock = Any()

    init {
        // inicializa o TFLiteHelper em background
        viewModelScope.launch(Dispatchers.IO) {
            try {
                Log.d(TAG, "Inicializando TFLiteHelper a partir do asset: $MODEL_ASSET_NAME")
                // use applicationContext para evitar vazamento de Activity
                tfliteHelper = TFLiteHelper(getApplication(), MODEL_ASSET_NAME)
                _helperReady.emit(true)
                Log.d(TAG, "TFLiteHelper inicializado com sucesso")
            } catch (t: Throwable) {
                Log.e(TAG, "Falha ao inicializar TFLiteHelper", t)
                _helperReady.emit(false)
            }
        }
    }

    /**
     * Carrega arquivos .csv da pasta Download/Samsung Health Monitor/files,
     * monta CollectItem list e persiste no DB se for a primeira vez.
     */

    suspend fun processFileAndAwait(absolutePath: String, timeoutMillis: Long = 30_000L): PredictionResult? {
        // 1) checa se já há resultado final em memória
        val existing = _processingResults.value[absolutePath]
        if (existing != null) return existing

        // 2) obtém/insere o deferred de forma thread-safe, mas sem aguardar dentro do synchronized
        var deferredToAwait: CompletableDeferred<PredictionResult?>? = null
        var shouldStartProcessing = false

        synchronized(pendingResults) {
            val existingDeferred = pendingResults[absolutePath]
            if (existingDeferred != null) {
                deferredToAwait = existingDeferred
            } else {
                val newDeferred = CompletableDeferred<PredictionResult?>()
                pendingResults[absolutePath] = newDeferred
                deferredToAwait = newDeferred
                shouldStartProcessing = true
            }
        }

        // 3) se criamos o deferred agora, disparamos o processamento (idempotente).
        if (shouldStartProcessing) {
            // disparar sem bloquear a coroutine atual; processFileAbsolutePath já usa viewModelScope.launch internamente
            processFileAbsolutePath(absolutePath)
        }

        // 4) aguardar fora do synchronized (com timeout)
        val res = withTimeoutOrNull(timeoutMillis) {
            deferredToAwait?.await()
        }

        // opcional: cleanup se o deferred já foi completado/temporalmente expirou
        synchronized(pendingResults) {
            val def = pendingResults[absolutePath]
            if (def != null && def.isCompleted) {
                pendingResults.remove(absolutePath)
            }
        }

        return res
    }

    fun getClassificationFromDb(path: String): String? {
        return try {
            val entity = collectRepository.getCollectByPath(path)
            entity?.classification
        } catch (t: Throwable) {
            Log.w(TAG, "Erro ao buscar classificação no DB para $path", t)
            null
        }
    }

    fun loadFiles() {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                Log.d(TAG, "Base dir:")
                val base = File(Environment.getExternalStorageDirectory(), "Download/Samsung Health Monitor/files")
                if (!base.exists()) {
                    _collects.emit(emptyList())
                    return@launch
                }

                Log.d(TAG, "Base dir: ${base.absolutePath}")
                val firstDir = base.listFiles()?.firstOrNull { it.isDirectory } ?: base

                val csvFiles: List<File> = firstDir.listFiles()
                    ?.filter { file -> file.isFile && file.extension.equals("csv", ignoreCase = true) }
                    ?.sortedByDescending { it.lastModified() }
                    ?: emptyList()

                // consulta DB para decidir se é a primeira vez
                val dbAll = try {
                    collectRepository.getAllCollects()
                } catch (t: Throwable) {
                    Log.w(TAG, "Erro consultando DB (continuando sem DB): ${t.message}")
                    emptyList()
                }

                val isFirstSync = dbAll.isEmpty()

                val list = csvFiles.mapIndexed { idx, file ->
                    // se existir registro no DB para esse path, usa classification armazenada
                    val stored = try {
                        collectRepository.getCollectByPath(file.absolutePath)
                    } catch (t: Throwable) {
                        null
                    }

                    val classification = stored?.classification ?: "Não processado"

                    CollectItem(
                        id = file.absolutePath.hashCode().toLong() + idx,
                        sourceFilename = file.name,
                        dateMillis = file.lastModified(),
                        heartRate = 75,
                        classification = classification,
                        absolutePath = file.absolutePath
                    )
                }

                // Se for a primeira sincronização, salve todos os arquivos no DB
                if (isFirstSync) {
                    Log.d(TAG, "Primeira sincronização: salvando ${list.size} coletas no DB")
                    for (it in list) {
                        try {
                            val entity = CollectEntity(
                                id = 0,
                                filename = it.sourceFilename,
                                path = it.absolutePath,
                                classification = it.classification
                            )
                            collectRepository.upsertCollect(entity)
                        } catch (t: Throwable) {
                            Log.w(TAG, "Falha ao inserir no DB: ${it.absolutePath}", t)
                        }
                    }
                } else {
                    Log.d(TAG, "DB já possui registros — não fazendo inserção em massa")
                }

                _collects.emit(list)
            } catch (ex: Exception) {
                Log.e(TAG, "loadFiles error", ex)
                _collects.emit(emptyList())
            }
        }
    }

    /**
     * Processa um arquivo .csv dado o caminho absoluto:
     * (mesma lógica que você já tinha)
     */
    fun processFileAbsolutePath(absolutePath: String) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                Log.d(TAG, "Iniciando processamento de: $absolutePath")
                // 1) ler sinais do CSV (essa função está em utils)
                val signalArr = try {
                    readEcgCsvAbsolutePath(absolutePath)
                } catch (t: Throwable) {
                    Log.e(TAG, "Erro ao ler CSV: $absolutePath", t)
                    null
                }

                if (signalArr == null || signalArr.isEmpty()) {
                    Log.w(TAG, "Sem dados no arquivo: $absolutePath")
                    updateClassificationForPath(absolutePath, "Sem dados")
                    return@launch
                }

                Log.d(TAG, "Leitura OK: ${signalArr.size} amostras")

                // tentar inferir sampling rate da linha do cabeçalho? readEcgCsvAbsolutePath não retorna taxa,
                // como fallback aqui assumimos 500 Hz (ajuste se você extrair a taxa em readEcgCsvAbsolutePath)
                val samplingRate = 500 // ajuste se você extrair a taxa em readEcgCsvAbsolutePath

                // 2) detectar R-peaks
                val rPeaks = detectRPeaks(signalArr, samplingRate)
                Log.d(TAG, "R-peaks detectados: ${rPeaks.size}")

                if (rPeaks.size < 2) {
                    Log.w(TAG, "R-peaks insuficientes em: $absolutePath")
                    updateClassificationForPath(absolutePath, "Insuficiente")
                    return@launch
                }

                // 3) calcular RRIs (em segundos)
                val rris = FloatArray(rPeaks.size - 1)
                for (i in 0 until rPeaks.size - 1) {
                    rris[i] = (rPeaks[i + 1] - rPeaks[i]) / samplingRate.toFloat()
                }

                if (rris.size < WIN_RR) {
                    Log.w(TAG, "RRIs insuficientes (${rris.size}) para janelamento")
                    updateClassificationForPath(absolutePath, "Insuficiente")
                    return@launch
                }

                // 4) janelamento
                val windows = ArrayList<FloatArray>()
                var start = 0
                while (start + WIN_RR <= rris.size) {
                    val seg = FloatArray(WIN_RR)
                    System.arraycopy(rris, start, seg, 0, WIN_RR)
                    windows.add(seg)
                    start += STRIDE
                }
                Log.d(TAG, "Janelas geradas: ${windows.size}")

                if (windows.isEmpty()) {
                    updateClassificationForPath(absolutePath, "Insuficiente")
                    return@launch
                }

                // 5) inferência — usar tfliteHelper (já inicializado)
                val helper = tfliteHelper
                if (helper == null) {
                    Log.w(TAG, "TFLiteHelper não inicializado, abortando inferência")
                    updateClassificationForPath(absolutePath, "Erro (modelo não pronto)")
                    return@launch
                }

                // agrega probabilidades por janela
                var numClasses = -1
                val sumProbs: FloatArray
                synchronized(inferenceLock) {
                    // primeiro reconhecimento do número de classes
                    val (_, sampleProbs) = helper.runInference(normalizeWindow(windows[0]))
                    numClasses = sampleProbs.size
                    sumProbs = FloatArray(numClasses) { 0f }
                    for (w in windows) {
                        val (lbl, probs) = helper.runInference(normalizeWindow(w))
                        for (i in probs.indices) sumProbs[i] += probs[i]
                    }
                }
                // média
                for (i in sumProbs.indices) sumProbs[i] = sumProbs[i] / windows.size.toFloat()
                val bestIdx = argmax(sumProbs)
                val labelName = labelNames.getOrElse(bestIdx) { "Desconhecido" }

                // salvar resultado
                val pred = PredictionResult(
                    labelIndex = bestIdx,
                    labelName = labelName,
                    probabilities = sumProbs,
                    windowCount = windows.size
                )

                // emite para memória e atualiza UI state
                _processingResults.emit(_processingResults.value + (absolutePath to pred))
                updateClassificationForPath(absolutePath, labelName) // já salva no DB

                // completa deferred (se existir)
                synchronized(pendingResults) {
                    pendingResults.remove(absolutePath)?.complete(pred)
                }
            } catch (t: Throwable) {
                // em caso de erro, atualiza UI/DB e completa deferred com null
                updateClassificationForPath(absolutePath, "Erro")
                synchronized(pendingResults) {
                    pendingResults.remove(absolutePath)?.complete(null)
                }
            }
        }
    }

    private fun updateClassificationForPath(absolutePath: String, classification: String) {
        viewModelScope.launch(Dispatchers.IO) {
            // atualiza UI
            val current = _collects.value
            val updated = current.map { item ->
                if (item.absolutePath == absolutePath) item.copy(classification = classification) else item
            }
            _collects.emit(updated)

            // persiste no DB (se existir registro, atualiza; se não, insere)
            try {
                val existing = collectRepository.getCollectByPath(absolutePath)
                if (existing != null) {
                    collectRepository.updateClassification(absolutePath, classification)
                } else {
                    // insere novo registro
                    val filename = File(absolutePath).name
                    val entity = CollectEntity(
                        id = 0,
                        filename = filename,
                        path = absolutePath,
                        classification = classification
                    )
                    collectRepository.upsertCollect(entity)
                }
            } catch (t: Throwable) {
                Log.w(TAG, "Falha ao persistir classificação no DB: $absolutePath", t)
            }
        }
    }

    // ----- auxiliares: detecção de picos R simples, normalização, argmax -----
    /*private fun detectRPeaks(signal: FloatArray, fs: Int): IntArray {
        val n = signal.size
        if (n == 0) return IntArray(0)

        // 1) Suavização simples: moving average window ~ 5-15 ms (aqui 10 ms)
        val smoothWin = max(1, (fs * 0.01).toInt()) // 10 ms
        val smoothed = movingAverage(signal, smoothWin)

        // 2) Derivada (discrete difference)
        val deriv = DoubleArray(n)
        for (i in 1 until n) deriv[i] = smoothed[i] - smoothed[i - 1]

        // 3) Quadrado
        val squared = DoubleArray(n) { i -> deriv[i] * deriv[i] }

        // 4) Integração (moving window) janela ~ 150 ms
        val integWin = max(1, (fs * 0.15).toInt()) // 150 ms
        val integrated = movingAverage(squared, integWin)

        // 5) Detect peaks in 'integrated' signal
        // threshold adaptativo: média + k * std
        val mean = integrated.average()
        val std = sqrt(integrated.map { (it - mean).pow(2.0) }.average())
        val threshold = mean + 0.5 * std // 0.5 é parâmetro que pode ser ajustado

        // Encontra máximos locais acima do threshold
        val candidatePeaks = ArrayList<Int>()
        val refractorySamples = max(1, (fs * 0.2).toInt()) // 200 ms refractory
        var i = 1
        while (i < n - 1) {
            if (integrated[i] > threshold && integrated[i] > integrated[i - 1] && integrated[i] >= integrated[i + 1]) {
                // refine: procura o pico máximo local na vizinhança de +- intWin/2 no sinal original
                val searchWindow = max(1, (fs * 0.05).toInt()) // 50 ms para localizar posição real em sinal físico
                val left = max(0, i - searchWindow)
                val right = min(n - 1, i + searchWindow)
                var maxIdx = left
                var maxVal = signal[left]
                for (j in left..right) {
                    if (signal[j] > maxVal) {
                        maxVal = signal[j]
                        maxIdx = j
                    }
                }
                // aplica refratário: garante distância mínima entre picos
                if (candidatePeaks.isEmpty() || (maxIdx - candidatePeaks.last()) >= refractorySamples) {
                    candidatePeaks.add(maxIdx)
                } else {
                    // se estiver dentro do refratário, substitui se este pico for maior
                    val lastIdx = candidatePeaks.last()
                    if (signal[maxIdx] > signal[lastIdx]) {
                        candidatePeaks[candidatePeaks.size - 1] = maxIdx
                    }
                }
                // pula um pouco para evitar reclutar o mesmo pico
                i += refractorySamples
                continue
            }
            i++
        }

        return candidatePeaks.toIntArray()
    } */

    private fun normalizeWindow(w: FloatArray): FloatArray {
        if (w.isEmpty()) return FloatArray(WIN_RR) { 0f }
        val mean = w.average().toFloat()
        val std = sqrt(w.map { (it - mean) * (it - mean) }.average()).toFloat().coerceAtLeast(1e-6f)
        return w.map { (it - mean) / std }.toFloatArray()
    }

    private fun argmax(arr: FloatArray): Int {
        var best = 0
        var bestv = arr[0]
        for (i in 1 until arr.size) {
            if (arr[i] > bestv) {
                bestv = arr[i]
                best = i
            }
        }
        return best
    }

    override fun onCleared() {
        super.onCleared()
        try {
            tfliteHelper?.close()
            Log.d(TAG, "TFLiteHelper fechado em onCleared()")
        } catch (t: Throwable) {
            Log.w(TAG, "Erro ao fechar TFLiteHelper", t)
        } finally {
            tfliteHelper = null
        }
    }
}

/**
 * Dados retornados por uma predição por arquivo
 */
data class PredictionResult(
    val labelIndex: Int,
    val labelName: String,
    val probabilities: FloatArray,
    val windowCount: Int
)

/**
 * Modelo usado para exibir cada arquivo de coleta na UI.
 */
data class CollectItem(
    val id: Long,
    val sourceFilename: String,
    val dateMillis: Long,
    val heartRate: Int,
    val classification: String = "Não processado",
    val absolutePath: String
)




