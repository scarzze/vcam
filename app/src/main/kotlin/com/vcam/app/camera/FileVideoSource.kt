package com.vcam.app.camera

import android.content.Context
import android.net.Uri
import android.view.Surface
import com.google.android.exoplayer2.ExoPlayer
import com.google.android.exoplayer2.MediaItem
import com.google.android.exoplayer2.Player
import com.google.android.exoplayer2.video.VideoProcessor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.util.concurrent.CopyOnWriteArrayList

class FileVideoSource(
    private val context: Context,
    private val videoUri: Uri
) : EnhancedVideoSource, FrameRateController, AdaptiveBitrateController {
    
    private var player: ExoPlayer? = null
    private var currentQuality = VideoQualityMetrics(frameRate = 30, bitrate = 5000)
    private var lastError: SourceError? = null
    private val qualityListeners = CopyOnWriteArrayList<(VideoQualityMetrics) -> Unit>()
    private val sourceScope = CoroutineScope(Dispatchers.Default + Job())
    
    private var minBitrate = 1000  // kbps
    private var maxBitrate = 10000  // kbps
    private var adaptiveBitrateEnabled = true
    private var targetFrameRate = 30

    override fun start(surface: Surface) {
        try {
            player = ExoPlayer.Builder(context).build().apply {
                setVideoSurface(surface)
                val mediaItem = MediaItem.fromUri(videoUri)
                setMediaItem(mediaItem)
                repeatMode = Player.REPEAT_MODE_ALL
                prepare()
                play()
            }
            
            // Detect format and update quality
            detectVideoFormat()
            updateQualityMetrics()
        } catch (e: Exception) {
            lastError = SourceError(
                code = SourceError.ERROR_FILE_NOT_FOUND,
                message = "Failed to open video file: ${e.message}",
                recoverable = true
            )
        }
    }

    override fun stop() {
        try {
            player?.release()
            player = null
        } catch (e: Exception) {
            lastError = SourceError(
                code = SourceError.ERROR_INSUFFICIENT_RESOURCES,
                message = "Error stopping file source: ${e.message}"
            )
        }
    }

    override fun setOnFrameAvailableListener(listener: () -> Unit) {
        // ExoPlayer handles surface rendering internally
    }

    /**
     * Seek to a specific position in the video.
     */
    fun seekTo(positionMs: Long) {
        try {
            player?.seekTo(positionMs)
        } catch (e: Exception) {
            lastError = SourceError(
                code = SourceError.ERROR_FILE_CORRUPTED,
                message = "Failed to seek: ${e.message}",
                recoverable = true
            )
        }
    }

    /**
     * Get duration in milliseconds.
     */
    fun getDuration(): Long = player?.duration ?: 0L

    /**
     * Get current playback position.
     */
    fun getCurrentPosition(): Long = player?.currentPosition ?: 0L

    /**
     * Check if currently playing.
     */
    fun isPlaying(): Boolean = player?.isPlaying ?: false

    /**
     * Pause playback.
     */
    fun pause() {
        player?.pause()
    }

    /**
     * Resume playback.
     */
    fun resume() {
        player?.play()
    }

    override fun getQualityMetrics(): VideoQualityMetrics = currentQuality

    override fun setPreferredQuality(metrics: VideoQualityMetrics) {
        currentQuality = metrics
        qualityListeners.forEach { it(metrics) }
    }

    override fun getSupportedQualities(): List<VideoQualityMetrics> {
        return listOf(
            VideoQualityMetrics(frameRate = 24, bitrate = 2000, resolution = Pair(640, 480)),
            VideoQualityMetrics(frameRate = 30, bitrate = 5000, resolution = Pair(1280, 720)),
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
            if (player == null) {
                return
            }
            // Attempt to recover by restarting playback
            player?.seekTo(0)
            player?.play()
            lastError = null
        } catch (e: Exception) {
            lastError = SourceError(
                code = SourceError.ERROR_FILE_CORRUPTED,
                message = "Recovery failed: ${e.message}",
                recoverable = false
            )
        }
    }

    override fun getSourceInfo(): String {
        val duration = getDuration() / 1000  // Convert to seconds
        val position = getCurrentPosition() / 1000
        return "File: $videoUri | Duration: ${duration}s | Position: ${position}s | Quality: ${currentQuality.resolutionString}"
    }

    override fun setTargetFrameRate(fps: Int) {
        targetFrameRate = fps
        currentQuality = currentQuality.copy(frameRate = fps)
        qualityListeners.forEach { it(currentQuality) }
    }

    override fun getCurrentFrameRate(): Int = currentQuality.frameRate

    override fun getSupportedFrameRates(): List<Int> = listOf(24, 25, 30, 60)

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

    private fun detectVideoFormat() {
        try {
            val duration = player?.duration ?: 0L
            val videoFormat = player?.videoFormat
            
            if (videoFormat != null) {
                val bitrate = videoFormat.bitrate
                val frameRate = videoFormat.frameRate.toInt()
                val width = videoFormat.width
                val height = videoFormat.height
                
                currentQuality = VideoQualityMetrics(
                    frameRate = frameRate,
                    bitrate = if (bitrate > 0) bitrate / 1000 else 5000,  // Convert to kbps
                    resolution = Pair(width, height),
                    format = videoFormat.codecs.split(",").firstOrNull() ?: "Unknown"
                )
            }
        } catch (e: Exception) {
            lastError = SourceError(
                code = SourceError.ERROR_FORMAT_UNSUPPORTED,
                message = "Could not detect video format: ${e.message}",
                recoverable = true
            )
        }
    }

    private fun updateQualityMetrics() {
        qualityListeners.forEach { it(currentQuality) }
    }
}
