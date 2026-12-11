package dev.tote.files.domain

object ThumbnailBounds {
    const val MAX_SOURCE_DIMENSION_PX = 16_384
    const val MAX_SOURCE_PIXELS = 64_000_000L
    const val DEFAULT_TARGET_PX = 320
    const val MAX_SAMPLE_SIZE = 1024

    fun isValidSourceDimensions(width: Int, height: Int): Boolean {
        if (width !in 1..MAX_SOURCE_DIMENSION_PX || height !in 1..MAX_SOURCE_DIMENSION_PX) {
            return false
        }
        return width.toLong() * height.toLong() <= MAX_SOURCE_PIXELS
    }

    fun calculateSampleSize(
        width: Int,
        height: Int,
        targetPx: Int = DEFAULT_TARGET_PX,
    ): Int {
        if (width <= 0 || height <= 0 || targetPx <= 0) return 1
        var sample = 1
        while (sample < MAX_SAMPLE_SIZE &&
            (width / (sample * 2) >= targetPx || height / (sample * 2) >= targetPx)
        ) {
            sample *= 2
        }
        return sample
    }
}
