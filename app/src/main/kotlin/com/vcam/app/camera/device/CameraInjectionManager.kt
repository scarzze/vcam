package com.vcam.app.camera.device

import android.content.Context
import android.os.Build
import android.view.Surface
import com.vcam.app.camera.FrameSplitter
import com.vcam.app.camera.VideoSource
import kotlinx.coroutines.*

/**
 * Manages the lifecycle and operations of the virtual camera injection system.
 * Orchestrates between VideoSource, FrameSplitter, and VirtualCameraDevice.
 */
class CameraInjectionManager(
    private val context: Context,
    private val frameSplitter: FrameSplitter
) : VirtualCameraDeviceCallback {

    private var virtualCamera: VirtualCameraDevice? = null
    private var currentVideoSource: VideoSource? = null
    private var injectionScope = CoroutineScope(Dispatchers.Main + Job())
    private var isInitialized = false

    // UI Callbacks
    private var onStateChangedListener: ((CameraDeviceState) -> Unit)? = null
    private var onErrorListener: ((code: Int, message: String) -> Unit)? = null
    private var onFrameAvailableListener: (() -> Unit)? = null

    /**
     * Initialize the injection manager and virtual camera device.
     * Must be called once before any injection operations.
     */
    suspend fun initialize() {
        if (isInitialized) return

        try {
            // Check device support
            if (!VirtualCameraFactory.isSupported()) {
                onErrorListener?.invoke(
                    VirtualCameraDevice.ERROR_CODE_UNKNOWN,
                    "Device does not support virtual camera injection. ${VirtualCameraFactory.getSupportInfo()}"
                )
                return
            }

            // Register virtual camera with system (Android 14+)
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                val registered = VirtualCameraRegistration.registerVirtualCamera(context)
                if (!registered) {
                    onErrorListener?.invoke(
                        VirtualCameraDevice.ERROR_CODE_UNKNOWN,
                        "Failed to register virtual camera with system"
                    )
                    return
                }

                // Log available cameras
                val cameras = VirtualCameraRegistration.getAvailableCameras(context)
                if (cameras.isEmpty()) {
                    onErrorListener?.invoke(
                        VirtualCameraDevice.ERROR_CODE_UNKNOWN,
                        "No cameras available on system"
                    )
                    return
                }
            }

            // Create the appropriate virtual camera device
            virtualCamera = VirtualCameraFactory.create(context, frameSplitter).apply {
                registerCallback(this@CameraInjectionManager)
            }

            // Initialize the device
            virtualCamera?.initialize()
            isInitialized = true
        } catch (e: Exception) {
            onErrorListener?.invoke(
                VirtualCameraDevice.ERROR_CODE_UNKNOWN,
                "Failed to initialize camera injection: ${e.message}"
            )
        }
    }

    /**
     * Start video injection with the given source.
     */
    suspend fun startInjection(videoSource: VideoSource) {
        if (!isInitialized) {
            throw IllegalStateException("CameraInjectionManager not initialized. Call initialize() first.")
        }

        injectionScope.launch {
            try {
                // Stop previous source if any
                currentVideoSource?.stop()

                // Set the new source
                currentVideoSource = videoSource

                // Open the camera device
                virtualCamera?.open()

                // Start the frame splitter
                val inputSurface = frameSplitter.start()

                // Start video source playback
                videoSource.start(inputSurface)

                // Start virtual camera streaming
                virtualCamera?.startStreaming(inputSurface)
            } catch (e: Exception) {
                onErrorListener?.invoke(
                    VirtualCameraDevice.ERROR_CODE_INVALID_OPERATION,
                    "Failed to start injection: ${e.message}"
                )
            }
        }
    }

    /**
     * Stop the current video injection.
     */
    suspend fun stopInjection() {
        injectionScope.launch {
            try {
                currentVideoSource?.stop()
                currentVideoSource = null

                virtualCamera?.stopStreaming()
                frameSplitter.release()
            } catch (e: Exception) {
                onErrorListener?.invoke(
                    VirtualCameraDevice.ERROR_CODE_INVALID_OPERATION,
                    "Failed to stop injection: ${e.message}"
                )
            }
        }
    }

    /**
     * Pause the current injection (can be resumed).
     */
    suspend fun pauseInjection() {
        injectionScope.launch {
            try {
                virtualCamera?.pauseStreaming()
            } catch (e: Exception) {
                onErrorListener?.invoke(
                    VirtualCameraDevice.ERROR_CODE_INVALID_OPERATION,
                    "Failed to pause injection: ${e.message}"
                )
            }
        }
    }

    /**
     * Resume a paused injection.
     */
    suspend fun resumeInjection() {
        injectionScope.launch {
            try {
                virtualCamera?.resumeStreaming()
            } catch (e: Exception) {
                onErrorListener?.invoke(
                    VirtualCameraDevice.ERROR_CODE_INVALID_OPERATION,
                    "Failed to resume injection: ${e.message}"
                )
            }
        }
    }

    /**
     * Get current camera capabilities.
     */
    fun getCapabilities(): CameraCapabilities? = virtualCamera?.getCapabilities()

    /**
     * Get current injection state.
     */
    fun getCurrentState(): CameraDeviceState = virtualCamera?.getState() ?: CameraDeviceState.Uninitialized

    /**
     * Register a listener for state changes.
     */
    fun setOnStateChangedListener(listener: (CameraDeviceState) -> Unit) {
        onStateChangedListener = listener
    }

    /**
     * Register a listener for errors.
     */
    fun setOnErrorListener(listener: (code: Int, message: String) -> Unit) {
        onErrorListener = listener
    }

    /**
     * Register a listener for frame availability.
     */
    fun setOnFrameAvailableListener(listener: () -> Unit) {
        onFrameAvailableListener = listener
    }

    /**
     * Clean up resources.
     */
    suspend fun shutdown() {
        injectionScope.launch {
            try {
                stopInjection()
                virtualCamera?.close()
                virtualCamera = null
                isInitialized = false
            } catch (e: Exception) {
                onErrorListener?.invoke(
                    VirtualCameraDevice.ERROR_CODE_UNKNOWN,
                    "Error during shutdown: ${e.message}"
                )
            }
        }
    }

    // VirtualCameraDeviceCallback implementations
    override fun onStateChanged(newState: CameraDeviceState) {
        onStateChangedListener?.invoke(newState)
    }

    override fun onFrameAvailable(frameIndex: Long, timestamp: Long) {
        onFrameAvailableListener?.invoke()
    }

    override fun onError(code: Int, message: String) {
        onErrorListener?.invoke(code, message)
    }
}
