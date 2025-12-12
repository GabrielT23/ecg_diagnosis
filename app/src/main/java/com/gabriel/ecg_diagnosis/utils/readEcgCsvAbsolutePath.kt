package com.gabriel.ecg_diagnosis.utils

// adiciona estes imports no topo do arquivo, se ainda não existirem
import java.io.BufferedReader
import java.io.FileReader
import java.io.IOException
import android.util.Log
import java.io.File

// ---- função para ler CSV de ECG e retornar FloatArray ----
/**
 * Lê um CSV contendo um cabeçalho de 14 linhas seguido pelos valores do ECG, um por linha.
 * Ignora as 14 primeiras linhas e extrai valores numéricos nas linhas subsequentes.
 *
 * @param absolutePath caminho absoluto do arquivo .csv no storage
 * @return FloatArray com os valores do ECG (em ordem), ou null se ocorrer erro / arquivo vazio
 */
fun readEcgCsvAbsolutePath(absolutePath: String): FloatArray? {
    val file = File(absolutePath)
    if (!file.exists() || !file.canRead()) {
        Log.w("FileListViewModel", "Arquivo não encontrado ou não acessível: $absolutePath")
        return null
    }

    val values = ArrayList<Float>()
    var reader: BufferedReader? = null
    try {
        reader = BufferedReader(FileReader(file))

        // pular as primeiras 14 linhas (cabeçalho)
        for (i in 0 until 14) {
            val skip = reader.readLine()
            if (skip == null) break
        }

        // regex para encontrar o primeiro número (aceita -0,123 | 0.123 | 1,234.56 etc.)
        val numRegex = Regex("""[-+]?\d{0,3}(?:[.\s]?\d{3})*(?:[.,]\d+)?|[-+]?\d+(?:[.,]\d+)?""")

        var line: String? = reader.readLine()
        while (line != null) {
            val s = line.trim()
            if (s.isNotEmpty()) {
                // tenta extrair o primeiro token numérico da linha
                val m = numRegex.find(s)
                if (m != null) {
                    var raw = m.value.trim()
                    // Normaliza: remover spaces/thousand separators e transformar vírgula->ponto
                    // Ex.: "1.234,56" -> remove dots thousands -> "1234,56" -> replace ','->'.' -> "1234.56"
                    // Cuidado: se o separador decimal for ponto (ex: 0.123) não remover ponto decimal.
                    // Heurística simples:
                    // Se houver ',' e '.' simultaneamente, assumimos '.' thousands e ',' decimal.
                    if (raw.contains(",") && raw.contains(".")) {
                        // remove dots (thousands), replace comma with dot
                        raw = raw.replace(".", "").replace(",", ".")
                    } else {
                        // se só tem vírgula, usa como decimal
                        if (raw.contains(",")) {
                            raw = raw.replace(",", ".")
                        }
                        // se só tem ponto, mantemos
                    }
                    // remover espaços remanescentes
                    raw = raw.replace("\\s".toRegex(), "")

                    val v = raw.toFloatOrNull()
                    if (v != null) {
                        values.add(v)
                    } else {
                        // fallback: tenta trocar vírgula por ponto em toda a linha e parsear
                        val fallback = s.replace(",", ".").split(Regex("\\s+|,")).firstOrNull { it.isNotBlank() }
                        val fv = fallback?.toFloatOrNull()
                        if (fv != null) values.add(fv)
                    }
                } else {
                    // não achou número na linha; ignora
                }
            }
            line = reader.readLine()
        }

        return if (values.isNotEmpty()) {
            values.toFloatArray()
        } else {
            Log.w("FileListViewModel", "Nenhum valor numérico encontrado em: $absolutePath")
            FloatArray(0) // ou null se preferir sinalizar ausência
        }
    } catch (ex: IOException) {
        Log.e("FileListViewModel", "Erro lendo CSV: $absolutePath", ex)
        return null
    } finally {
        try {
            reader?.close()
        } catch (_: Exception) { }
    }
}
