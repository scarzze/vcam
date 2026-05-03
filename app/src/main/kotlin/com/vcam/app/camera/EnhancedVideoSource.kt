package com.vcam.app.camera

import android.view.Surface

/**
 * Quality metrics for video sources.
 */
data class VideoQualityMetrics(
    val frameRate: Int = 30,
    val bitrate: Int = 5000,  // kbps
    val resolution: Pair<Int, Int> = Pair(1280, 720),
    val format: String = "H.264",
    val latency: Long = 0  // milliseconds
) {
    val resolutionString: String
        get() = "${resolution.first}x${resolution.second}"
}

/**
 * Enhanced video source interface with quality and error handling.
 */
interface EnhancedVideoSource : VideoSource {
    
    /**
     * Get the current video quality metrics.
     */
    fun getQualityMetrics(): VideoQualityMetrics
    
    /**
     * Set preferred quality metrics (source may adapt based on available resources).
     */
    fun setPreferredQuality(metrics: VideoQualityMetrics)
    
    /**
     * Get supported quality presets for this source.
     */
    fun getSupportedQualities(): List<VideoQualityMetrics>
    
    /**
     * Register a listener for quality changes.
     */
    fun setOnQualityChangedListener(listener: (VideoQualityMetrics) -> Unit)
    
    /**
     * Get source-specific error details.
     */
    fun getLastError(): SourceError?
    
    /**
     * Attempt to recover from an error.
     */
    suspend fun recover()
    
    /**
     * Get human-readable source info.
     */
    fun getSourceInfo(): String
}

/**
 * Source-specific error information.
 */
data class SourceError(
    val code: Int,
    val message: String,
    val timestamp: Long = System.currentTimeMillis(),
    val recoverable: Boolean = false
) {
    companion object {
        const val ERROR_FILE_NOT_FOUND = 1001
        const val ERROR_FILE_CORRUPTED = 1002
        const val ERROR_FORMAT_UNSUPPORTED = 1003
        
        const val ERROR_RTMP_CONNECTION_FAILED = 2001
        const val ERROR_RTMP_TIMEOUT = 2002
        const val ERROR_RTMP_AUTH_FAILED = 2003
        const val ERROR_RTMP_STREAM_NOT_FOUND = 2004
        
        const val ERROR_SCREEN_CAPTURE_FAILED = 3001
        const val ERROR_SCREEN_PERMISSION_DENIED = 3002
        
        const val ERROR_CODEC_NOT_SUPPORTED = 4001
        const val ERROR_INSUFFICIENT_RESOURCES = 4002
    }
}

/**
 * Frame rate control interface.
 */
interface FrameRateController {
    
    /**
     * Set target frame rate.
     */
    fun setTargetFrameRate(fps: Int)
    
    /**
     * Get current frame rate.
     */
    fun getCurrentFrameRate(): Int
    
    /**
     * Get supported frame rates for this source.
     */
    fun getSupportedFrameRates(): List<Int>
}

/**
 * Adaptive bitrate controller.
 */
interface AdaptiveBitrateController {
    
    /**
     * Enable or disable adaptive bitrate.
     */
    fun setAdaptiveBitrateEnabled(enabled: Boolean)
    
    /**
     * Set minimum bitrate (kbps).
     */
    fun setMinBitrate(kbps: Int)
    
    /**
     * Set maximum bitrate (kbps).
     */
    fun setMaxBitrate(kbps: Int)
    
    /**
     * Get current bitrate.
     */
    fun getCurrentBitrate(): Int
}
