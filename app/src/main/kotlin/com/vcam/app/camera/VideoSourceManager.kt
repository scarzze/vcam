package com.vcam.app.camera

import kotlinx.coroutines.*
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Manages video source quality, error handling, and recovery.
 * Monitors source health and automatically recovers from failures.
 */
class VideoSourceManager(private val defaultFrameRate: Int = 30) {
    
    private var currentSource: EnhancedVideoSource? = null
    private val synchronizer = FrameRateSynchronizer(defaultFrameRate)
    private val managerScope = CoroutineScope(Dispatchers.Default + Job())
    
    private val qualityListeners = CopyOnWriteArrayList<(VideoQualityMetrics) -> Unit>()
    private val errorListeners = CopyOnWriteArrayList<(SourceError) -> Unit>()
    private val stateListeners = CopyOnWriteArrayList<(SourceState) -> Unit>()
    
    private var currentState = SourceState.Idle
    private var healthCheckJob: Job? = null
    private val healthCheckIntervalMs = 1000L  // Check every second

    /**
     * Set the current video source.
     */
    fun setSource(source: EnhancedVideoSource) {
        managerScope.launch {
            try {
                currentSource?.stop()
                currentSource = source
                synchronizer.removeListener {} // Clear old listeners
                
                // Monitor quality changes
                source.setOnQualityChangedListener { quality ->
                    qualityListeners.forEach { it(quality) }
                }
                
                transitionState(SourceState.Ready)
            } catch (e: Exception) {
                transitionState(SourceState.Error)
                handleSourceError(SourceError(
                    code = SourceError.ERROR_INSUFFICIENT_RESOURCES,
                    message = "Failed to set source: ${e.message}"
                ))
            }
        }
    }

    /**
     * Start playing the current source.
     */
    fun start(surface: android.view.Surface) {
        managerScope.launch {
            try {
                val source = currentSource ?: throw IllegalStateException("No source set")
                
                transitionState(SourceState.Starting)
                source.start(surface)
                synchronizer.addSource(source)
                
                transitionState(SourceState.Playing)
                startHealthCheck()
            } catch (e: Exception) {
                transitionState(SourceState.Error)
                handleSourceError(SourceError(
                    code = SourceError.ERROR_INSUFFICIENT_RESOURCES,
                    message = "Failed to start source: ${e.message}"
                ))
            }
        }
    }

    /**
     * Stop playing the current source.
     */
    fun stop() {
        managerScope.launch {
            try {
                stopHealthCheck()
                currentSource?.stop()
                synchronizer.removeSource(currentSource ?: return@launch)
                transitionState(SourceState.Stopped)
            } catch (e: Exception) {
                handleSourceError(SourceError(
                    code = SourceError.ERROR_INSUFFICIENT_RESOURCES,
                    message = "Error stopping source: ${e.message}"
                ))
            }
        }
    }

    /**
     * Pause the current source.
     */
    fun pause() {
        managerScope.launch {
            try {
                stopHealthCheck()
                transitionState(SourceState.Paused)
            } catch (e: Exception) {
                handleSourceError(SourceError(
                    code = SourceError.ERROR_INSUFFICIENT_RESOURCES,
                    message = "Error pausing source: ${e.message}"
                ))
            }
        }
    }

    /**
     * Resume the current source.
     */
    fun resume() {
        managerScope.launch {
            try {
                startHealthCheck()
                transitionState(SourceState.Playing)
            } catch (e: Exception) {
                handleSourceError(SourceError(
                    code = SourceError.ERROR_INSUFFICIENT_RESOURCES,
                    message = "Error resuming source: ${e.message}"
                ))
            }
        }
    }

    /**
     * Get current source quality.
     */
    fun getCurrentQuality(): VideoQualityMetrics? = currentSource?.getQualityMetrics()

    /**
     * Set preferred quality.
     */
    fun setPreferredQuality(quality: VideoQualityMetrics) {
        currentSource?.setPreferredQuality(quality)
    }

    /**
     * Get available quality options.
     */
    fun getAvailableQualities(): List<VideoQualityMetrics> = currentSource?.getSupportedQualities() ?: emptyList()

    /**
     * Get frame rate synchronizer stats.
     */
    fun getFrameRateStats(): String = synchronizer.getDiagnostics()

    /**
     * Register listener for quality changes.
     */
    fun addQualityListener(listener: (VideoQualityMetrics) -> Unit) {
        qualityListeners.add(listener)
    }

    /**
     * Register listener for errors.
     */
    fun addErrorListener(listener: (SourceError) -> Unit) {
        errorListeners.add(listener)
    }

    /**
     * Register listener for state changes.
     */
    fun addStateListener(listener: (SourceState) -> Unit) {
        stateListeners.add(listener)
    }

    /**
     * Get current state.
     */
    fun getCurrentState(): SourceState = currentState

    /**
     * Shutdown the manager.
     */
    fun shutdown() {
        stopHealthCheck()
        managerScope.launch {
            stop()
        }
    }

    private fun startHealthCheck() {
        stopHealthCheck()
        
        healthCheckJob = managerScope.launch {
            while (isActive) {
                try {
                    delay(healthCheckIntervalMs)
                    
                    val source = currentSource ?: continue
                    val error = source.getLastError()
                    val quality = source.getQualityMetrics()
                    
                    // Check for errors
                    if (error != null) {
                        handleSourceError(error)
                        
                        // Attempt recovery if possible
                        if (error.recoverable) {
                            try {
                                transitionState(SourceState.Recovering)
                                source.recover()
                                transitionState(SourceState.Playing)
                            } catch (e: Exception) {
                                transitionState(SourceState.Error)
                            }
                        }
                    }
                    
                    // Check frame rate health
                    val fps = synchronizer.getActualFrameRate()
                    if (fps < (defaultFrameRate * 0.8f) && fps > 0) {
                        // Frame rate dropped below 80% of target
                        handleSourceError(SourceError(
                            code = SourceError.ERROR_INSUFFICIENT_RESOURCES,
                            message = "Frame rate dropped: ${fps.toInt()} fps (target: $defaultFrameRate fps)",
                            recoverable = true
                        ))
                    }
                } catch (e: Exception) {
                    // Continue health checks even on error
                }
            }
        }
    }

    private fun stopHealthCheck() {
        healthCheckJob?.cancel()
        healthCheckJob = null
    }

    private fun handleSourceError(error: SourceError) {
        errorListeners.forEach { it(error) }
    }

    private fun transitionState(newState: SourceState) {
        currentState = newState
        stateListeners.forEach { it(newState) }
    }
}

/**
 * Video source states.
 */
enum class SourceState {
    Idle,
    Ready,
    Starting,
    Playing,
    Paused,
    Recovering,
    Stopped,
    Error
}
