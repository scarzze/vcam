package com.vcam.app.camera

import android.view.Surface
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.math.max

/**
 * Synchronizes frame rates across multiple video sources.
 * Ensures consistent frame delivery timing regardless of source type.
 */
class FrameRateSynchronizer(private val targetFrameRate: Int = 30) {
    
    private val sources = CopyOnWriteArrayList<EnhancedVideoSource>()
    private val frameTimeMs = 1000L / targetFrameRate
    private var lastFrameTime = 0L
    private var frameCount = 0L
    private var fps = 0f
    
    private var listeners = CopyOnWriteArrayList<(FrameRateSyncEvent) -> Unit>()

    /**
     * Register a video source for frame rate synchronization.
     */
    fun addSource(source: EnhancedVideoSource) {
        sources.add(source)
        source.setTargetFrameRate(targetFrameRate)
    }

    /**
     * Unregister a video source.
     */
    fun removeSource(source: EnhancedVideoSource) {
        sources.remove(source)
    }

    /**
     * Set the target frame rate for all sources.
     */
    fun setTargetFrameRate(fps: Int) {
        require(fps in 1..120) { "Frame rate must be between 1 and 120" }
        sources.forEach { it.setTargetFrameRate(fps) }
    }

    /**
     * Get actual achieved frame rate.
     */
    fun getActualFrameRate(): Float = fps

    /**
     * Get frame count since creation.
     */
    fun getFrameCount(): Long = frameCount

    /**
     * Record a frame and check if timing is correct.
     */
    fun recordFrame(): Long {
        val now = System.currentTimeMillis()
        frameCount++

        return if (lastFrameTime == 0L) {
            lastFrameTime = now
            0L
        } else {
            val timeSinceLastFrame = now - lastFrameTime
            
            // Calculate actual FPS every 30 frames
            if (frameCount % 30 == 0L) {
                fps = 30000f / timeSinceLastFrame
                notifyListeners(FrameRateSyncEvent.FpsUpdate(fps))
            }

            val sleepTime = max(0, frameTimeMs - timeSinceLastFrame)
            lastFrameTime = now + sleepTime

            sleepTime
        }
    }

    /**
     * Get source statistics.
     */
    fun getSourceStats(): List<SourceStats> {
        return sources.map { source ->
            val quality = source.getQualityMetrics()
            val error = source.getLastError()
            
            SourceStats(
                sourceInfo = source.getSourceInfo(),
                quality = quality,
                hasError = error != null,
                errorMessage = error?.message ?: "",
                isHealthy = error == null && quality.frameRate > 0
            )
        }
    }

    /**
     * Register a listener for synchronization events.
     */
    fun addListener(listener: (FrameRateSyncEvent) -> Unit) {
        listeners.add(listener)
    }

    /**
     * Unregister a listener.
     */
    fun removeListener(listener: (FrameRateSyncEvent) -> Unit) {
        listeners.remove(listener)
    }

    private fun notifyListeners(event: FrameRateSyncEvent) {
        listeners.forEach { it(event) }
    }

    /**
     * Get diagnostic information.
     */
    fun getDiagnostics(): String {
        return buildString {
            append("Frame Rate Synchronizer\n")
            append("Target FPS: $targetFrameRate\n")
            append("Actual FPS: $fps\n")
            append("Total Frames: $frameCount\n")
            append("Active Sources: ${sources.size}\n")
            append("\nSource Details:\n")
            
            sources.forEachIndexed { index, source ->
                val quality = source.getQualityMetrics()
                append("  Source $index: ${source.getSourceInfo()}\n")
                append("    Bitrate: ${quality.bitrate} kbps\n")
                append("    Format: ${quality.format}\n")
            }
        }
    }
}

/**
 * Events emitted by frame rate synchronizer.
 */
sealed class FrameRateSyncEvent {
    data class FpsUpdate(val fps: Float) : FrameRateSyncEvent()
    data class SourceChanged(val sourceIndex: Int) : FrameRateSyncEvent()
    data class QualityChanged(val sourceIndex: Int, val newQuality: VideoQualityMetrics) : FrameRateSyncEvent()
    data class ErrorDetected(val sourceIndex: Int, val error: SourceError) : FrameRateSyncEvent()
}

/**
 * Statistics for a single video source.
 */
data class SourceStats(
    val sourceInfo: String,
    val quality: VideoQualityMetrics,
    val hasError: Boolean,
    val errorMessage: String,
    val isHealthy: Boolean
)
