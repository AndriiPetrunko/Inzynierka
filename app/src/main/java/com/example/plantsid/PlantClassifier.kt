package com.example.plantsid   // zostaw ten sam package co w MainActivity

import android.content.Context
import android.graphics.Bitmap
import org.tensorflow.lite.DataType
import org.tensorflow.lite.Interpreter
import org.tensorflow.lite.support.common.FileUtil
import java.nio.ByteBuffer
import java.nio.ByteOrder

data class ClassificationResult(
    val label: String,
    val confidence: Float
)

class PlantClassifier(context: Context) {

    private val interpreter: Interpreter
    private val labels: List<String>

    private val inputWidth: Int
    private val inputHeight: Int
    private val numChannels: Int
    private val numClasses: Int
    private val isQuantized: Boolean

    init {
        val modelBuffer = FileUtil.loadMappedFile(context, "model.tflite")
        interpreter = Interpreter(modelBuffer)

        val inputTensor = interpreter.getInputTensor(0)
        val inputShape = inputTensor.shape()          // [1, height, width, channels]
        val inputType = inputTensor.dataType()

        inputHeight = inputShape[1]
        inputWidth = inputShape[2]
        numChannels = if (inputShape.size > 3) inputShape[3] else 1
        isQuantized = (inputType == DataType.UINT8)

        val outputTensor = interpreter.getOutputTensor(0)
        val outputShape = outputTensor.shape()        // [1, numClasses]
        numClasses = outputShape[1]

        labels = FileUtil.loadLabels(context, "labels.txt")

        if (labels.size != numClasses) {
            android.util.Log.w(
                "PlantClassifier",
                "Liczba etykiet (${labels.size}) różni się od liczby klas w modelu ($numClasses)"
            )
        }

        if (isQuantized) {
            throw IllegalArgumentException(
                "Model jest skwantowany (UINT8). Aktualny kod zakłada wejście FLOAT32. " +
                        "Wyeksportuj model jako float lub dostosuj preprocess."
            )
        }
    }

    fun classify(bitmap: Bitmap): ClassificationResult {
        val resized = Bitmap.createScaledBitmap(bitmap, inputWidth, inputHeight, true)

        val inputBuffer = convertBitmapToFloatBuffer(resized)

        val outputArray = Array(1) { FloatArray(numClasses) }

        interpreter.run(inputBuffer, outputArray)

        val probs = outputArray[0]

        var maxIndex = 0
        var maxProb = probs[0]
        for (i in 1 until probs.size) {
            if (probs[i] > maxProb) {
                maxProb = probs[i]
                maxIndex = i
            }
        }

        val safeLabel = if (maxIndex < labels.size) labels[maxIndex] else "unknown_$maxIndex"

        return ClassificationResult(
            label = safeLabel,
            confidence = maxProb
        )
    }
    fun classifyTopK(bitmap: Bitmap, k: Int = 3): List<ClassificationResult> {
        val resized = Bitmap.createScaledBitmap(bitmap, inputWidth, inputHeight, true)

        val inputBuffer = convertBitmapToFloatBuffer(resized)

        val outputArray = Array(1) { FloatArray(numClasses) }
        interpreter.run(inputBuffer, outputArray)

        val probs = outputArray[0]

        val indices = probs.indices
            .sortedByDescending { probs[it] }
            .take(k)

        return indices.map { idx ->
            val label = if (idx < labels.size) labels[idx] else "unknown_$idx"
            ClassificationResult(label, probs[idx])
        }
    }


    private fun convertBitmapToFloatBuffer(bitmap: Bitmap): ByteBuffer {
        val bufferSize = 4 * inputWidth * inputHeight * numChannels
        val byteBuffer = ByteBuffer.allocateDirect(bufferSize)
        byteBuffer.order(ByteOrder.nativeOrder())

        val intValues = IntArray(inputWidth * inputHeight)
        bitmap.getPixels(intValues, 0, inputWidth, 0, 0, inputWidth, inputHeight)

        var pixelIndex = 0
        for (y in 0 until inputHeight) {
            for (x in 0 until inputWidth) {
                val pixel = intValues[pixelIndex++]
                val r = ((pixel shr 16) and 0xFF) / 255.0f
                val g = ((pixel shr 8) and 0xFF) / 255.0f
                val b = (pixel and 0xFF) / 255.0f

                byteBuffer.putFloat(r)
                byteBuffer.putFloat(g)
                byteBuffer.putFloat(b)
            }
        }

        return byteBuffer
    }

}
