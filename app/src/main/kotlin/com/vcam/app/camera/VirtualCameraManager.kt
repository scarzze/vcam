package com.vcam.app.camera

import android.content.Context
import android.graphics.SurfaceTexture
import android.hardware.camera2.CameraManager
import android.view.Surface
import com.vcam.app.camera.device.CameraInjectionManager
import com.vcam.app.camera.device.CameraDeviceState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

class VirtualCameraManager private constructor(private val context: Context) {
    
    companion object {
        @Volatile
        private var instance: VirtualCameraManager? = null

        fun getInstance(context: Context): VirtualCameraManager {
            return instance ?: synchronized(this) {
                instance ?: VirtualCameraManager(context.applicationContext).also { instance = it }
            }
        }
    }

    private var activeSource: VideoSource? = null
    fun getSource(): VideoSource? = activeSource

    private var frameSplitter: FrameSplitter? = null
    private var injectionSurface: Surface? = null
    private var previewSurface: Surface? = null
    
    // New camera injection system
    private var cameraInjectionManager: CameraInjectionManager? = null
    private val managerScope = CoroutineScope(Dispatchers.Default + Job())
    
    // Video quality management
    private var sourceQualityManager: VideoSourceManager? = null

    init {
        // Initialize the camera injection manager
        initializeCameraInjection()
    }

    private fun initializeCameraInjection() {
        if (frameSplitter == null) {
            frameSplitter = FrameSplitter()
        }
        cameraInjectionManager = CameraInjectionManager(context, frameSplitter!!)
        
        managerScope.launch {
            cameraInjectionManager?.initialize()
        }
    }

    /**
     * Set the current source (Video/RTMP/Screen)
     */
    fun setSource(source: VideoSource) {
        activeSource?.stop()
        activeSource = source
    }

    /**
     * Start the virtual camera injection with the current source.
     * Uses Android 14+ Virtual Camera API when available.
     */
    fun startInjection() {
        if (activeSource == null) {
            throw IllegalStateException("No video source set. Call setSource() first.")
        }

        if (cameraInjectionManager == null) {
            initializeCameraInjection()
        }

        managerScope.launch {
            try {
                cameraInjectionManager?.startInjection(activeSource!!)
            } catch (e: Exception) {
                // Fallback to legacy mock injection if camera injection fails
                fallbackToMockInjection()
            }
        }
    }

    /**
     * Legacy mock injection (used as fallback).
     * This provides preview without actual camera injection.
     */
    private fun fallbackToMockInjection() {
        if (frameSplitter == null) {
            frameSplitter = FrameSplitter()
        }
        
        val inputSurface = frameSplitter!!.start()
        
        // Mock injection surface
        val mockST = SurfaceTexture(11)
        injectionSurface = Surface(mockST)
        frameSplitter!!.addOutputSurface(injectionSurface!!, 1280, 720)
        
        activeSource?.start(inputSurface)
    }

    /**
     * Register a listener for injection state changes.
     */
    fun setOnStateChangedListener(listener: (CameraDeviceState) -> Unit) {
        cameraInjectionManager?.setOnStateChangedListener(listener)
    }

    /**
     * Register a listener for injection errors.
     */
    fun setOnErrorListener(listener: (code: Int, message: String) -> Unit) {
        cameraInjectionManager?.setOnErrorListener(listener)
    }

    fun setPreviewSurface(surface: Surface, width: Int, height: Int) {
        previewSurface = surface
        frameSplitter?.addOutputSurface(surface, width, height)
    }

    fun removePreviewSurface(surface: Surface) {
        frameSplitter?.removeOutputSurface(surface)
        previewSurface = null
    }

    fun stopInjection() {
        managerScope.launch {
            try {
                activeSource?.stop()
                cameraInjectionManager?.stopInjection()
            } catch (e: Exception) {
                // Silent fail, proceed with cleanup
            }

            frameSplitter?.release()
            frameSplitter = null
            injectionSurface?.release()
            injectionSurface = null
        }
    }

    /**
     * Get current injection state.
     */
    fun getCurrentState(): CameraDeviceState? = cameraInjectionManager?.getCurrentState()

    /**
     * Get video source quality manager (creates if needed).
     */
    fun getSourceQualityManager(): VideoSourceManager {
        if (sourceQualityManager == null) {
            sourceQualityManager = VideoSourceManager(30)
        }
        return sourceQualityManager!!
    }

    /**
     * Get current source quality metrics.
     */
    fun getSourceQuality(): VideoQualityMetrics? = sourceQualityManager?.getCurrentQuality()

    /**
     * Register a listener for source quality changes.
     */
    fun setOnSourceQualityChangedListener(listener: (VideoQualityMetrics) -> Unit) {
        getSourceQualityManager().addQualityListener(listener)
    }

    /**
     * Register a listener for source errors.
     */
    fun setOnSourceErrorListener(listener: (SourceError) -> Unit) {
        getSourceQualityManager().addErrorListener(listener)
    }

    fun isRooted(): Boolean {
        // Basic check for su binary
        return try {
            Runtime.getRuntime().exec("su").destroy()
            true
        } catch (e: Exception) {
            false
        }
    }

    /**
     * Shutdown and cleanup.
     */
    fun shutdown() {
        managerScope.launch {
            try {
                stopInjection()
                cameraInjectionManager?.shutdown()
            } catch (e: Exception) {
                // Silent fail
            }
        }
    }
}
