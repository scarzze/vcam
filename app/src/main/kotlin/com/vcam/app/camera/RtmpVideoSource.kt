package com.vcam.app.camera

import android.content.Context
import android.view.Surface
import com.google.android.exoplayer2.ExoPlayer
import com.google.android.exoplayer2.MediaItem
import com.google.android.exoplayer2.Player
import com.google.android.exoplayer2.PlaybackException
import kotlinx.coroutines.*
import java.util.concurrent.CopyOnWriteArrayList

class RtmpVideoSource(
    private val context: Context,
    private val url: String
) : EnhancedVideoSource, FrameRateController, AdaptiveBitrateController {
    
    private var player: ExoPlayer? = null
    private var currentQuality = VideoQualityMetrics(frameRate = 30, bitrate = 5000)
    private var lastError: SourceError? = null
    private var isConnected = false
    private var reconnectAttempts = 0
    private val maxReconnectAttempts = 5
    private val reconnectDelayMs = 2000L
    
    private val qualityListeners = CopyOnWriteArrayList<(VideoQualityMetrics) -> Unit>()
    private val sourceScope = CoroutineScope(Dispatchers.Default + Job())
    
    private var minBitrate = 1000  // kbps
    private var maxBitrate = 10000  // kbps
    private var adaptiveBitrateEnabled = true
    private var targetFrameRate = 30

    override fun start(surface: Surface) {
        try {
            if (!url.startsWith("rtmp")) {
                throw IllegalArgumentException("Invalid RTMP URL: $url")
            }

            player = ExoPlayer.Builder(context).build().apply {
                setVideoSurface(surface)
                // Note: ExoPlayer requires extension-rtmp for rtmp:// streams
                setMediaItem(MediaItem.fromUri(url))
                prepare()
                play()

                // Add listener for connection events
                addListener(object : Player.Listener {
                    override fun onPlaybackStateChanged(playbackState: Int) {
                        when (playbackState) {
                            Player.STATE_READY -> {
                                isConnected = true
                                reconnectAttempts = 0
                                lastError = null
                                updateQualityMetrics()
                            }
                            Player.STATE_BUFFERING -> {
                                updateQualityMetrics()
                            }
                            else -> {}
                        }
                    }

                    override fun onPlayerError(error: PlaybackException) {
                        isConnected = false
                        handleRtmpError(error)
                        
                        // Attempt to reconnect if recoverable
                        if (lastError?.recoverable == true && reconnectAttempts < maxReconnectAttempts) {
                            sourceScope.launch {
                                delay(reconnectDelayMs)
                                reconnectAttempts++
                                reconnect(surface)
                            }
                        }
                    }
                })
            }
        } catch (e: Exception) {
            lastError = SourceError(
                code = SourceError.ERROR_RTMP_CONNECTION_FAILED,
                message = "Failed to start RTMP stream: ${e.message}",
                recoverable = true
            )
        }
    }

    override fun stop() {
        try {
            isConnected = false
            player?.release()
            player = null
            sourceScope.cancel()
        } catch (e: Exception) {
            lastError = SourceError(
                code = SourceError.ERROR_INSUFFICIENT_RESOURCES,
                message = "Error stopping RTMP source: ${e.message}"
            )
        }
    }

    override fun setOnFrameAvailableListener(listener: () -> Unit) {
        // ExoPlayer handles surface rendering internally
    }

    override fun getQualityMetrics(): VideoQualityMetrics = currentQuality

    override fun setPreferredQuality(metrics: VideoQualityMetrics) {
        currentQuality = metrics
        qualityListeners.forEach { it(metrics) }
    }

    override fun getSupportedQualities(): List<VideoQualityMetrics> {
        return listOf(
            VideoQualityMetrics(frameRate = 24, bitrate = 1000, resolution = Pair(640, 480)),
            VideoQualityMetrics(frameRate = 30, bitrate = 3000, resolution = Pair(1280, 720)),
            VideoQualityMetrics(frameRate = 30, bitrate = 6000, resolution = Pair(1920, 1080)),
            VideoQualityMetrics(frameRate = 60, bitrate = 10000, resolution = Pair(1920, 1080))
        )
    }

    override fun setOnQualityChangedListener(listener: (VideoQualityMetrics) -> Unit) {
        qualityListeners.add(listener)
    }

    override fun getLastError(): SourceError? = lastError

    override suspend fun recover() {
        try {
            reconnectAttempts = 0
            // Restart the stream
            if (player != null) {
                // Resume from current position or restart
                player?.play()
            }
        } catch (e: Exception) {
            lastError = SourceError(
                code = SourceError.ERROR_RTMP_CONNECTION_FAILED,
                message = "Recovery failed: ${e.message}",
                recoverable = false
            )
        }
    }

    override fun getSourceInfo(): String {
        return "RTMP: $url | Connected: $isConnected | Quality: ${currentQuality.resolutionString} | Bitrate: ${currentQuality.bitrate}kbps"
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

    private fun reconnect(surface: Surface) {
        try {
            player?.setVideoSurface(surface)
            player?.prepare()
            player?.play()
        } catch (e: Exception) {
            lastError = SourceError(
                code = SourceError.ERROR_RTMP_CONNECTION_FAILED,
                message = "Reconnection failed: ${e.message}",
                recoverable = reconnectAttempts < maxReconnectAttempts
            )
        }
    }

    private fun handleRtmpError(error: PlaybackException) {
        val (code, message, recoverable) = when {
            error.message?.contains("Connection refused") == true -> 
                Triple(SourceError.ERROR_RTMP_CONNECTION_FAILED, "Connection refused", true)
            error.message?.contains("Timeout") == true ->
                Triple(SourceError.ERROR_RTMP_TIMEOUT, "Connection timeout", true)
            error.message?.contains("401") == true || error.message?.contains("403") == true ->
                Triple(SourceError.ERROR_RTMP_AUTH_FAILED, "Authentication failed", false)
            error.message?.contains("404") == true ->
                Triple(SourceError.ERROR_RTMP_STREAM_NOT_FOUND, "Stream not found", false)
            else ->
                Triple(SourceError.ERROR_RTMP_CONNECTION_FAILED, "RTMP error: ${error.message}", true)
        }

        lastError = SourceError(
            code = code,
            message = message,
            recoverable = recoverable && reconnectAttempts < maxReconnectAttempts
        )
    }

    private fun updateQualityMetrics() {
        try {
            val videoFormat = player?.videoFormat
            if (videoFormat != null) {
                val bitrate = videoFormat.bitrate
                val frameRate = videoFormat.frameRate.toInt()

                currentQuality = VideoQualityMetrics(
                    frameRate = if (frameRate > 0) frameRate else 30,
                    bitrate = if (bitrate > 0) bitrate / 1000 else currentQuality.bitrate,
                    resolution = Pair(videoFormat.width, videoFormat.height),
                    format = videoFormat.codecs.split(",").firstOrNull() ?: "H.264"
                )

                qualityListeners.forEach { it(currentQuality) }
            }
        } catch (e: Exception) {
            // Silently continue
        }
    }
}
