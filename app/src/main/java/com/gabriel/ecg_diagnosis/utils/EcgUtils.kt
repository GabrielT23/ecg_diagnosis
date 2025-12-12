package com.gabriel.ecg_diagnosis.utils

import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt

data class LoadRriResult(val rri: FloatArray, val labelInt: Int)

object EcgUtils {

    /** Lê um arquivo CSV com uma coluna (sinal físico) e retorna FloatArray */
    fun readSignalCsv(path: String): FloatArray {
        val p = Paths.get(path)
        val lines = Files.readAllLines(p)
        val values = ArrayList<Float>(lines.size)
        for (ln in lines) {
            val s = ln.trim()
            if (s.isEmpty()) continue
            // pula cabeçalho se houver
            if (s.matches(Regex("[a-zA-Z].*"))) continue
            val tokens = s.split(',', ';', '\t').map { it.trim() }.filter { it.isNotEmpty() }
            val first = tokens[0]
            values.add(first.toFloat())
        }
        return values.toFloatArray()
    }

    /** Lê arquivo CSV de labels com colunas 'record' e 'label_int' (sem header ou com header) */
    fun readLabelsCsv(path: String): Map<String, Int> {
        val p = Paths.get(path)
        val map = mutableMapOf<String, Int>()
        if (!Files.exists(p)) return map
        Files.readAllLines(p).forEachIndexed { idx, ln ->
            if (ln.isBlank()) return@forEachIndexed
            val cols = ln.split(',', ';', '\t').map { it.trim() }
            // tenta detectar header simples
            if (idx == 0 && cols.any { it.equals("record", true) || it.equals("label_int", true) }) {
                return@forEachIndexed // pula header
            }
            if (cols.size >= 2) {
                val record = cols[0]
                val lab = cols[1].toIntOrNull() ?: return@forEachIndexed
                map[record] = lab
            }
        }
        return map
    }

    /** Função principal equivalente a load_rri(record) do Python
     *  - recordIdentifier: nome do record (ou caminho para CSV)
     *  - signalPathOrRecord: caminho para CSV de sinal com 1 coluna (opcional)
     *  - labelsMap: mapa de labels (record -> label_int)
     *  - fs: sampling frequency (se null, precisa estar disponível nos metadados; aqui é obrigatório)
     */
    fun loadRriFromSignalCsv(
        recordIdentifier: String,
        signalCsvPath: String,
        labelsMap: Map<String, Int>,
        fs: Int
    ): LoadRriResult {
        val signal = readSignalCsv(signalCsvPath)
        val rpeaks = detectRPeaks(signal, fs)
        val rri = if (rpeaks.size < 2) FloatArray(0) else {
            FloatArray(rpeaks.size - 1) { i -> (rpeaks[i + 1] - rpeaks[i]).toFloat() / fs.toFloat() }
        }
        val labelInt = labelsMap[recordIdentifier] ?: throw IllegalArgumentException("Label não encontrado para: $recordIdentifier")
        return LoadRriResult(rri, labelInt)
    }

    /**
     * Detector Pan-Tompkins-like:
     * Steps:
     * 1) smoothing (moving average)
     * 2) derivative
     * 3) square
     * 4) moving-window integration
     * 5) peak detection with adaptive threshold + refractory period (200 ms)
     *
     * Retorna índices dos R-peaks (em samples).
     */
    fun detectRPeaks(signal: FloatArray, fs: Int): IntArray {
        val n = signal.size
        if (n == 0) return IntArray(0)

        // 1) Suavização simples: moving average window ~ 5-15 ms (aqui 10 ms)
        val smoothWin = max(1, (fs * 0.01).toInt()) // 10 ms
        val smoothed = movingAverage(signal, smoothWin)

        // 2) Derivada (discrete difference)
        val deriv = FloatArray(n)
        for (i in 1 until n) deriv[i] = smoothed[i] - smoothed[i - 1]

        // 3) Quadrado
        val squared = FloatArray(n) { i -> deriv[i] * deriv[i] }

        // 4) Integração (moving window) janela ~ 150 ms
        val integWin = max(1, (fs * 0.15).toInt()) // 150 ms
        val integrated = movingAverage(squared, integWin)

        // 5) Detect peaks in 'integrated' signal
        // threshold adaptativo: média + k * std
        val mean = integrated.average() // Double
        val std = sqrt(integrated.map { val d = it - mean.toFloat(); (d.toDouble()).pow(2.0) }.average())
        val threshold = mean + 0.5 * std // 0.5 é parâmetro que pode ser ajustado

        // Encontra máximos locais acima do threshold
        val candidatePeaks = ArrayList<Int>()
        val refractorySamples = max(1, (fs * 0.2).toInt()) // 200 ms refractory
        var i = 1
        while (i < n - 1) {
            if (integrated[i].toDouble() > threshold && integrated[i] > integrated[i - 1] && integrated[i] >= integrated[i + 1]) {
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
    }

    private fun movingAverage(x: FloatArray, win: Int): FloatArray {
        val n = x.size
        val y = FloatArray(n)
        if (win <= 1) {
            System.arraycopy(x, 0, y, 0, n)
            return y
        }
        val half = win / 2
        // inicial
        for (i in 0 until n) {
            val start = max(0, i - half)
            val end = min(n - 1, i + half)
            var s = 0.0f
            for (j in start..end) s += x[j]
            y[i] = s / (end - start + 1)
        }
        return y
    }
}


