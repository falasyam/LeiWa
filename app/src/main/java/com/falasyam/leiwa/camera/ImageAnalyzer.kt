package com.falasyam.leiwa.camera

import android.graphics.Bitmap
import kotlin.math.abs

data class AnalysisResult(
    val histogramBins: List<Float>,
    val redBins: List<Float>,
    val greenBins: List<Float>,
    val blueBins: List<Float>,
    val peakingPoints: List<Pair<Float, Float>>,
    val zebraBlocks: List<Pair<Float, Float>>
)

object ImageAnalyzer {
    fun analyzeFrame(
        bitmap: Bitmap,
        computeHistogram: Boolean,
        computePeaking: Boolean,
        computeZebra: Boolean
    ): AnalysisResult {
        val w = bitmap.width
        val h = bitmap.height
        val bins = IntArray(32)
        val rBins = IntArray(32)
        val gBins = IntArray(32)
        val bBins = IntArray(32)
        val peaking = mutableListOf<Pair<Float, Float>>()
        val zebras = mutableListOf<Pair<Float, Float>>()

        val stepX = (w / 48).coerceAtLeast(2)
        val stepY = (h / 48).coerceAtLeast(2)

        var prevLuma = 0
        for (y in 0 until h step stepY) {
            for (x in 0 until w step stepX) {
                val pixel = bitmap.getPixel(x, y)
                val r = (pixel shr 16) and 0xFF
                val g = (pixel shr 8) and 0xFF
                val b = pixel and 0xFF
                val luma = (0.299 * r + 0.587 * g + 0.114 * b).toInt().coerceIn(0, 255)

                if (computeHistogram) {
                    bins[(luma * 31) / 255]++
                    rBins[(r * 31) / 255]++
                    gBins[(g * 31) / 255]++
                    bBins[(b * 31) / 255]++
                }

                if (computeZebra && luma >= 242) {
                    zebras.add(Pair(x.toFloat() / w, y.toFloat() / h))
                }

                if (computePeaking && x > 0) {
                    val diff = abs(luma - prevLuma)
                    if (diff > 48 && peaking.size < 350) {
                        peaking.add(Pair(x.toFloat() / w, y.toFloat() / h))
                    }
                }
                prevLuma = luma
            }
        }

        val maxBin = bins.maxOrNull()?.coerceAtLeast(1) ?: 1
        val maxR = rBins.maxOrNull()?.coerceAtLeast(1) ?: 1
        val maxG = gBins.maxOrNull()?.coerceAtLeast(1) ?: 1
        val maxB = bBins.maxOrNull()?.coerceAtLeast(1) ?: 1

        return AnalysisResult(
            histogramBins = bins.map { it.toFloat() / maxBin },
            redBins = rBins.map { it.toFloat() / maxR },
            greenBins = gBins.map { it.toFloat() / maxG },
            blueBins = bBins.map { it.toFloat() / maxB },
            peakingPoints = peaking,
            zebraBlocks = zebras
        )
    }
}
