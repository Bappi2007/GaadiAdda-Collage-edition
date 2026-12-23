package com.gaadiadda.college.gatekeeper.ocr

import androidx.annotation.OptIn
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import com.gaadiadda.college.gatekeeper.domain.IndianPlateParser
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions

/**
 * On-device CameraX analyzer backed by Google ML Kit's BUNDLED Latin text recognition model.
 * - Runs 100% offline with zero Play Services download.
 * - Processes frames strictly in memory; NEVER saves images to disk, cache, DB, or network.
 * - Throttles frames (~350ms) and uses 2-frame consensus to suppress flicker.
 */
class PlateOcrAnalyzer(
    private val onPlateDetected: (IndianPlateParser.ParsedPlate) -> Unit,
    private val isPaused: () -> Boolean,
    private val minIntervalMs: Long = 350L,
) : ImageAnalysis.Analyzer {

    private val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)

    @Volatile
    private var lastProcessedMs: Long = 0L

    @Volatile
    private var lastCandidate: String? = null

    @Volatile
    private var matchStreak: Int = 0

    @OptIn(ExperimentalGetImage::class)
    override fun analyze(imageProxy: ImageProxy) {
        val mediaImage = imageProxy.image
        val now = System.currentTimeMillis()
        if (mediaImage == null || isPaused() || (now - lastProcessedMs) < minIntervalMs) {
            imageProxy.close()
            return
        }
        lastProcessedMs = now

        val inputImage = InputImage.fromMediaImage(mediaImage, imageProxy.imageInfo.rotationDegrees)
        recognizer.process(inputImage)
            .addOnSuccessListener { visionText ->
                val lines = visionText.textBlocks.flatMap { block ->
                    block.lines.map { it.text }
                }
                val best = IndianPlateParser.extractBestPlate(lines)
                if (best != null) {
                    if (best.plateNormalized == lastCandidate) {
                        matchStreak++
                    } else {
                        lastCandidate = best.plateNormalized
                        matchStreak = 1
                    }
                    // Emit immediately on clean 2-frame agreement (or very clean exact state/BH match on streak >= 2).
                    if (matchStreak >= 2) {
                        onPlateDetected(best)
                    }
                }
            }
            .addOnCompleteListener {
                // Always release frame buffer immediately; zero image retention.
                imageProxy.close()
            }
    }

    fun resetConsensus() {
        lastCandidate = null
        matchStreak = 0
    }

    fun close() {
        runCatching { recognizer.close() }
    }
}
