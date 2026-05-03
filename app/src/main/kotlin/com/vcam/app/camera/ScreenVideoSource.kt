package com.vcam.app.camera

import android.content.Context
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.projection.MediaProjection
import android.view.Surface
import kotlinx.coroutines.*
import java.util.concurrent.CopyOnWriteArrayList

class ScreenVideoSource(
    private val context: Context,
    private val mediaProjection: MediaProjection,
    private val width: Int,
    private val height: Int,
    private val densityDpi: Int
) : EnhancedVideoSource, FrameRateController, AdaptiveBitrateController {
    
    private var virtualDisplay: VirtualDisplay? = null
    private var currentQuality = VideoQualityMetrics(
        frameRate = 30,
        bitrate = calculateBitrate(width, height),
        resolution = Pair(width, height),
        format = "VP8"
    )
    private var lastError: SourceError? = null
    
    private val qualityListeners = CopyOnWriteArrayList<(VideoQualityMetrics) -> Unit>()
    private val sourceScope = CoroutineScope(Dispatchers.Default + Job())
    
    private var scaledWidth = width
    private var scaledHeight = height
    private var minBitrate = 500  // kbps
    private var maxBitrate = 15000  // kbps
    private var adaptiveBitrateEnabled = true
    private var targetFrameRate = 30

    override fun start(surface: Surface) {
        try {
            virtualDisplay = mediaProjection.createVirtualDisplay(
                "VCamScreenCapture",
                scaledWidth,
                scaledHeight,
                densityDpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                surface,
                null,
                null
            )
            
            if (virtualDisplay == null) {
                throw Exception("Failed to create virtual display")
            }
            
            lastError = null
        } catch (e: Exception) {
            lastError = SourceError(
                code = SourceError.ERROR_SCREEN_CAPTURE_FAILED,
                message = "Failed to start screen capture: ${e.message}",
                recoverable = true
            )
        }
    }

    override fun stop() {
        try {
            virtualDisplay?.release()
            virtualDisplay = null
            mediaProjection.stop()
            sourceScope.cancel()
        } catch (e: Exception) {
            lastError = SourceError(
                code = SourceError.ERROR_INSUFFICIENT_RESOURCES,
                message = "Error stopping screen capture: ${e.message}"
            )
        }
    }

    override fun setOnFrameAvailableListener(listener: () -> Unit) {
        // MediaProjection renders directly to the surface
    }

    override fun getQualityMetrics(): VideoQualityMetrics = currentQuality

    override fun setPreferredQuality(metrics: VideoQualityMetrics) {
        currentQuality = metrics
        // Update scaled dimensions if resolution differs
        if (metrics.resolution != currentQuality.resolution) {
            scaledWidth = metrics.resolution.first
            scaledHeight = metrics.resolution.second
            // In a production app, we'd recreate the virtual display
        }
        qualityListeners.forEach { it(metrics) }
    }

    override fun getSupportedQualities(): List<VideoQualityMetrics> {
        return listOf(
            VideoQualityMetrics(frameRate = 30, bitrate = 2000, resolution = Pair(640, 480)),
            VideoQualityMetrics(frameRate = 30, bitrate = 4000, resolution = Pair(1280, 720)),
            VideoQualityMetrics(frameRate = 30, bitrate = 8000, resolution = Pair(1920, 1080)),
            VideoQualityMetrics(frameRate = 60, bitrate = 12000, resolution = Pair(1920, 1080))
        )
    }

    override fun setOnQualityChangedListener(listener: (VideoQualityMetrics) -> Unit) {
        qualityListeners.add(listener)
    }

    override fun getLastError(): SourceError? = lastError

    override suspend fun recover() {
        try {
            // Attempt to restart screen capture
            if (virtualDisplay == null && lastError?.recoverable == true) {
                // Need to restart the virtual display
                // In a real app, surface would be provided again
            }
            lastError = null
        } catch (e: Exception) {
            lastError = SourceError(
                code = SourceError.ERROR_SCREEN_CAPTURE_FAILED,
                message = "Recovery failed: ${e.message}",
                recoverable = false
            )
        }
    }

    override fun getSourceInfo(): String {
        return "Screen: ${scaledWidth}x${scaledHeight}@${currentQuality.frameRate}fps | Bitrate: ${currentQuality.bitrate}kbps"
    }

    /**
     * Scale the screen capture resolution.
     */
    fun setResolution(newWidth: Int, newHeight: Int) {
        scaledWidth = newWidth
        scaledHeight = newHeight
        currentQuality = currentQuality.copy(
            resolution = Pair(newWidth, newHeight),
            bitrate = calculateBitrate(newWidth, newHeight)
        )
        qualityListeners.forEach { it(currentQuality) }
    }

    /**
     * Get current captured resolution.
     */
    fun getResolution(): Pair<Int, Int> = Pair(scaledWidth, scaledHeight)

    override fun setTargetFrameRate(fps: Int) {
        if (fps in 1..120) {
            targetFrameRate = fps
            currentQuality = currentQuality.copy(frameRate = fps)
            qualityListeners.forEach { it(currentQuality) }
        }
    }

    override fun getCurrentFrameRate(): Int = currentQuality.frameRate

    override fun getSupportedFrameRates(): List<Int> = listOf(24, 30, 60)

    override fun setAdaptiveBitrateEnabled(enabled: Boolean) {
        adaptiveBitrateEnabled = enabled
    }

    override fun setMinBitrate(kbps: Int) {
        minBitrate = kbps
    }

    override fun setMaxBitrate(kbps: Int) {
        maxBitrate = kbps
    }

    override fun getCurrentBitrate(): Int = currentQuality.bitrate

    private fun calculateBitrate(width: Int, height: Int): Int {
        // Estimate bitrate based on resolution
        // 0.1 kbps per pixel at 30fps
        val pixelCount = width * height
        val baseBitrate = (pixelCount * 0.1L).toInt()
        return baseBitrate.coerceIn(500, 15000)
    }
}
