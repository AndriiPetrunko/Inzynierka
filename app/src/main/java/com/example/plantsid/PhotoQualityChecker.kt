package com.example.plantsid

import android.graphics.Bitmap
import kotlin.math.roundToInt

data class PhotoQuality(
    val message: String? = null,
    val blocked: Boolean = false
)

object PhotoQualityChecker {

    // Minimalna rozdzielczość zdjęcia
    private const val MIN_IMAGE_SIZE = 160

    // Maksymalny rozmiar obrazu używanego do analizy
    private const val ANALYSIS_SIZE = 384

    // Próg wykrywania rozmycia
    private const val BLUR_THRESHOLD = 30.0

    // Progi jasności pikseli
    private const val BLACK_THRESHOLD = 12
    private const val WHITE_THRESHOLD = 245

    private const val DARK_THRESHOLD = 60
    private const val BRIGHT_THRESHOLD = 205

    // Jaka część obrazu musi spełniać warunek
    private const val BLOCK_RATIO = 0.98
    private const val WARNING_RATIO = 0.90

    fun check(bitmap: Bitmap): PhotoQuality {

        // 1. Sprawdzenie rozdzielczości
        if (
            bitmap.width < MIN_IMAGE_SIZE ||
            bitmap.height < MIN_IMAGE_SIZE
        ) {
            return PhotoQuality(
                message =
                    "Zdjęcie ma zbyt małą rozdzielczość.\n\n" +
                            "Wybierz zdjęcie o wymiarach co najmniej " +
                            "160 × 160 pikseli.",
                blocked = true
            )
        }

        // 2. Zmniejszenie obrazu na potrzeby analizy
        val longestSide = maxOf(
            bitmap.width,
            bitmap.height
        )

        val scale = minOf(
            1f,
            ANALYSIS_SIZE.toFloat() / longestSide
        )

        val width = (bitmap.width * scale)
            .roundToInt()
            .coerceAtLeast(3)

        val height = (bitmap.height * scale)
            .roundToInt()
            .coerceAtLeast(3)

        val resizedBitmap = Bitmap.createScaledBitmap(
            bitmap,
            width,
            height,
            true
        )

        try {

            val pixels = IntArray(width * height)

            resizedBitmap.getPixels(
                pixels,
                0,
                width,
                0,
                0,
                width,
                height
            )

            var blackPixels = 0
            var whitePixels = 0
            var darkPixels = 0
            var brightPixels = 0

            var minBrightness = 255
            var maxBrightness = 0

            // 3. Analiza jasności wszystkich pikseli
            for (index in pixels.indices) {

                val pixel = pixels[index]

                val red = (pixel shr 16) and 0xFF
                val green = (pixel shr 8) and 0xFF
                val blue = pixel and 0xFF

                // Zamiana RGB na skalę szarości
                val brightness = (
                        77 * red +
                                150 * green +
                                29 * blue +
                                128
                        ) shr 8

                // Zachowujemy jasność do analizy ostrości
                pixels[index] = brightness

                if (brightness <= BLACK_THRESHOLD) {
                    blackPixels++
                }

                if (brightness >= WHITE_THRESHOLD) {
                    whitePixels++
                }

                if (brightness <= DARK_THRESHOLD) {
                    darkPixels++
                }

                if (brightness >= BRIGHT_THRESHOLD) {
                    brightPixels++
                }

                minBrightness = minOf(
                    minBrightness,
                    brightness
                )

                maxBrightness = maxOf(
                    maxBrightness,
                    brightness
                )
            }

            val totalPixels = pixels.size.toDouble()

            // 4. Wykrywanie prawie czarnego zdjęcia
            if (blackPixels / totalPixels >= BLOCK_RATIO) {

                return PhotoQuality(
                    message =
                        "Zdjęcie jest prawie całkowicie czarne.\n\n" +
                                "Sprawdź, czy obiektyw aparatu nie jest " +
                                "zasłonięty, i spróbuj ponownie.",
                    blocked = true
                )
            }

            // 5. Wykrywanie prawie białego zdjęcia
            if (whitePixels / totalPixels >= BLOCK_RATIO) {

                return PhotoQuality(
                    message =
                        "Zdjęcie jest prawie całkowicie białe.\n\n" +
                                "Zmniejsz ilość światła lub wybierz inne zdjęcie.",
                    blocked = true
                )
            }

            // 6. Wykrywanie jednolitego obrazu
            if (maxBrightness - minBrightness <= 2) {

                return PhotoQuality(
                    message =
                        "Na zdjęciu nie widać wystarczającej " +
                                "liczby szczegółów.\n\n" +
                                "Wybierz inne zdjęcie rośliny.",
                    blocked = true
                )
            }

            // 7. Sprawdzenie niedoświetlenia
            if (darkPixels / totalPixels >= WARNING_RATIO) {

                return PhotoQuality(
                    message =
                        "Zdjęcie może być zbyt ciemne.\n\n" +
                                "Spróbuj wykonać je w lepszym oświetleniu."
                )
            }

            // 8. Sprawdzenie prześwietlenia
            if (brightPixels / totalPixels >= WARNING_RATIO) {

                return PhotoQuality(
                    message =
                        "Zdjęcie może być prześwietlone.\n\n" +
                                "Spróbuj ograniczyć bezpośrednie światło."
                )
            }

            // 9. Sprawdzenie ostrości zdjęcia
            val sharpness = calculateLaplacianVariance(
                pixels,
                width,
                height
            )

            if (sharpness < BLUR_THRESHOLD) {

                return PhotoQuality(
                    message =
                        "Zdjęcie może być rozmazane.\n\n" +
                                "Ustaw ostrość aparatu na liściach " +
                                "i spróbuj ponownie."
                )
            }

            // Wszystkie testy zakończone poprawnie
            return PhotoQuality()

        } finally {

            // Usuwamy wyłącznie tymczasową kopię obrazu
            if (resizedBitmap !== bitmap) {
                resizedBitmap.recycle()
            }
        }
    }

    // Obliczanie wariancji Laplasjanu
    private fun calculateLaplacianVariance(
        pixels: IntArray,
        width: Int,
        height: Int
    ): Double {

        var sum = 0.0
        var sumSquared = 0.0
        var count = 0

        for (y in 1 until height - 1) {

            for (x in 1 until width - 1) {

                val index = y * width + x

                val center = pixels[index]

                val top = pixels[index - width]
                val bottom = pixels[index + width]
                val left = pixels[index - 1]
                val right = pixels[index + 1]

                // Filtr Laplasjanu
                val laplacian =
                    top +
                            bottom +
                            left +
                            right -
                            4 * center

                sum += laplacian

                sumSquared +=
                    laplacian.toDouble() * laplacian

                count++
            }
        }

        if (count == 0) return 0.0

        val mean = sum / count

        val variance =
            sumSquared / count - mean * mean

        return variance.coerceAtLeast(0.0)
    }
}