package com.gabriel.ecg_diagnosis.domain.IA

import android.content.Context
import android.content.res.AssetFileDescriptor
import android.util.Log
import org.tensorflow.lite.DataType
import org.tensorflow.lite.Interpreter
import org.tensorflow.lite.Tensor
import java.io.FileInputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.MappedByteBuffer
import java.nio.channels.FileChannel
import kotlin.math.exp
import kotlin.math.roundToInt

class TFLiteHelper(
    private val context: Context,
    private val modelAssetPath: String = "ecg_model_with_select_ops.tflite",
    numThreads: Int = 4,
    private val useNNAPI: Boolean = false // parametro opcional para ativar NNAPI
) : AutoCloseable {

    companion object {
        const val SEQ_LEN = 30 // conforme o notebook
        const val NUM_CHANNELS = 1
        const val FLOAT_SIZE = 4
        private const val TAG = "TFLiteHelper"
    }

    private val interpreter: Interpreter
    private val inputTensor: Tensor
    private val outputTensor: Tensor
    private val inputDataType: DataType
    private val inputQuantScale: Float
    private val inputQuantZeroPoint: Int
    private val outputDataType: DataType
    private val outputQuantScale: Float
    private val outputQuantZeroPoint: Int

    init {
        // Carrega o modelo a partir do assets (MappedByteBuffer)
        val modelBuf = try {
            loadModelFile(context, modelAssetPath)
        } catch (e: Exception) {
            Log.e(TAG, "Erro ao carregar modelo do asset: $modelAssetPath", e)
            throw e
        }

        val options = Interpreter.Options().apply {
            setNumThreads(numThreads)
            if (useNNAPI) setUseNNAPI(true)
            // aqui você poderia configurar delegates (GPU) se desejar e disponível
        }

        interpreter = Interpreter(modelBuf, options)

        // obter info do tensor para pre-processamento/pos-processamento
        inputTensor = interpreter.getInputTensor(0)
        outputTensor = interpreter.getOutputTensor(0)
        inputDataType = inputTensor.dataType()
        outputDataType = outputTensor.dataType()

        // quantization params: dependendo da versão da lib os nomes dos getters podem variar.
        val inQ = inputTensor.quantizationParams()
        inputQuantScale = inQ.scale
        inputQuantZeroPoint = inQ.zeroPoint

        val outQ = outputTensor.quantizationParams()
        outputQuantScale = outQ.scale
        outputQuantZeroPoint = outQ.zeroPoint

        // Log útil para dev/debug
        Log.d(TAG, "Model loaded from asset='$modelAssetPath'")
        Log.d(TAG, "Input tensor shape: ${inputTensor.shape().contentToString()}, dtype=$inputDataType, quant=(scale=$inputQuantScale, zp=$inputQuantZeroPoint)")
        Log.d(TAG, "Output tensor shape: ${outputTensor.shape().contentToString()}, dtype=$outputDataType, quant=(scale=$outputQuantScale, zp=$outputQuantZeroPoint)")
    }

    private fun loadModelFile(context: Context, modelPath: String): MappedByteBuffer {
        var afd: AssetFileDescriptor? = null
        var inputStream: FileInputStream? = null
        try {
            afd = context.assets.openFd(modelPath)
            inputStream = FileInputStream(afd.fileDescriptor)
            val channel: FileChannel = inputStream.channel
            val start = afd.startOffset
            val declaredLength = afd.declaredLength
            return channel.map(FileChannel.MapMode.READ_ONLY, start, declaredLength)
        } catch (e: IOException) {
            throw e
        } finally {
            try {
                inputStream?.close()
            } catch (ignored: Exception) { }
            try {
                afd?.close()
            } catch (ignored: Exception) { }
        }
    }

    /**
     * inputSignal: FloatArray do tamanho SEQ_LEN (ou maior — será truncado/pad)
     * retorna: Pair<labelIndex, FloatArray(probabilities)>
     */
    fun runInference(inputSignal: FloatArray): Pair<Int, FloatArray> {
        // Prepara vetor com tamanho fixo
        val inputSize = SEQ_LEN * NUM_CHANNELS
        val inputArr = FloatArray(inputSize)
        val copyLen = minOf(inputSignal.size, inputArr.size)
        System.arraycopy(inputSignal, 0, inputArr, 0, copyLen)
        if (copyLen < inputArr.size) {
            for (i in copyLen until inputArr.size) inputArr[i] = 0f
        }

        // Preparar entrada conforme dtype
        val inputBuffer: Any = when (inputDataType) {
            DataType.FLOAT32 -> {
                val bb = ByteBuffer.allocateDirect(FLOAT_SIZE * inputArr.size).order(ByteOrder.nativeOrder())
                for (v in inputArr) bb.putFloat(v)
                bb.rewind()
                bb
            }
            DataType.UINT8, DataType.INT8 -> {
                // quantize -> 1 byte por elemento
                val byteBuf = ByteBuffer.allocateDirect(1 * inputArr.size).order(ByteOrder.nativeOrder())
                for (v in inputArr) {
                    // proteção: se scale==0 -> avoid div-by-zero (mas scale praticamente nunca é 0 se quantizado)
                    val scale = if (inputQuantScale == 0f) 1e-6f else inputQuantScale
                    val quantized = ((v / scale) + inputQuantZeroPoint).roundToInt()
                    val b: Byte = when (inputDataType) {
                        DataType.UINT8 -> (quantized.coerceIn(0, 255) and 0xFF).toByte()
                        else -> (quantized.coerceIn(-128, 127)).toByte()
                    }
                    byteBuf.put(b)
                }
                byteBuf.rewind()
                byteBuf
            }
            else -> throw IllegalStateException("Input data type $inputDataType not supported")
        }

        // Preparar saída
        val outShape = outputTensor.shape() // e.g. [1, numClasses] ou [numClasses]
        val numClasses = if (outShape.isNotEmpty()) outShape.last() else throw IllegalStateException("Output shape inválida")
        val outputObj: Any = when (outputDataType) {
            DataType.FLOAT32 -> Array(1) { FloatArray(numClasses) }
            DataType.UINT8, DataType.INT8 -> Array(1) { ByteArray(numClasses) }
            else -> throw IllegalStateException("Output data type $outputDataType not supported")
        }

        // Rodar inferência
        interpreter.run(inputBuffer, outputObj)

        // Converter saída para float probabilities
        val probs: FloatArray = when (outputDataType) {
            DataType.FLOAT32 -> (outputObj as Array<FloatArray>)[0]
            DataType.UINT8, DataType.INT8 -> {
                val raw = (outputObj as Array<ByteArray>)[0]
                val pf = FloatArray(raw.size)
                for (i in raw.indices) {
                    val q = raw[i].toInt()
                    val qInt = if (outputDataType == DataType.UINT8) (q and 0xFF) else q
                    pf[i] = (qInt - outputQuantZeroPoint) * outputQuantScale
                }
                pf
            }
            else -> FloatArray(numClasses)
        }

        // Nota: se o modelo retorna logits quantizados (não probabilidades),
        // aqui você pode querer aplicar softmax para obter probabilidades:
        // val probsNormalized = maybeApplySoftmaxIfNeeded(probs)

        // argmax
        var bestIdx = 0
        var bestVal = probs[0]
        for (i in 1 until probs.size) {
            if (probs[i] > bestVal) {
                bestVal = probs[i]; bestIdx = i
            }
        }
        return Pair(bestIdx, probs)
    }

    /**
     * opcional: detecta se é necessário aplicar softmax (heurística simples)
     * se os valores não somarem perto de 1, aplica softmax e retorna o vetor normalizado.
     */
    private fun maybeApplySoftmaxIfNeeded(arr: FloatArray): FloatArray {
        val sum = arr.sum()
        if (sum <= 0.0f || kotlin.math.abs(sum - 1.0f) > 0.1f) {
            // aplicar softmax
            val exps = arr.map { exp(it.toDouble()).toFloat() }
            val expsSum = exps.sum()
            return exps.map { it / expsSum }.toFloatArray()
        }
        return arr
    }

    /**
     * opcional: expõe informações do modelo para debug
     */
    fun getModelInfo(): String {
        return "Input shape=${inputTensor.shape().contentToString()} dtype=$inputDataType quant=(scale=$inputQuantScale zp=$inputQuantZeroPoint)\n" +
                "Output shape=${outputTensor.shape().contentToString()} dtype=$outputDataType quant=(scale=$outputQuantScale zp=$outputQuantZeroPoint)"
    }

    override fun close() {
        try {
            interpreter.close()
        } catch (e: Exception) {
            Log.w(TAG, "Erro ao fechar interpreter", e)
        }
    }
}
