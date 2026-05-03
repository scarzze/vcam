package com.vcam.app.camera.device

import android.content.Context
import android.graphics.SurfaceTexture
import android.view.Surface
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Abstract base class for virtual camera device implementations.
 * Handles the core functionality for injecting video into the system camera.
 */
abstract class VirtualCameraDevice(
    protected val context: Context,
    protected val cameraId: String = VIRTUAL_CAMERA_ID
) {
    protected var currentState: CameraDeviceState = CameraDeviceState.Uninitialized
    protected val callbacks = CopyOnWriteArrayList<VirtualCameraDeviceCallback>()
    protected val capabilities: CameraCapabilities
    protected var cameraScope = CoroutineScope(Dispatchers.Default + Job())

    protected var frameIndex: Long = 0
    protected var streamingSurface: Surface? = null

    init {
        capabilities = createCapabilities()
    }

    /**
     * Initialize the virtual camera device.
     * Must be called before opening.
     */
    open suspend fun initialize() {
        transitionState(CameraDeviceState.Initialized)
    }

    /**
     * Open the virtual camera device.
     * Prepares resources for frame streaming.
     */
    abstract suspend fun open()

    /**
     * Start streaming frames from the provided surface.
     */
    abstract suspend fun startStreaming(inputSurface: Surface)

    /**
     * Pause streaming (can resume).
     */
    abstract suspend fun pauseStreaming()

    /**
     * Resume streaming from paused state.
     */
    abstract suspend fun resumeStreaming()

    /**
     * Stop streaming frames.
     */
    abstract suspend fun stopStreaming()

    /**
     * Close the virtual camera device and release resources.
     */
    abstract suspend fun close()

    /**
     * Get current capabilities of this virtual camera.
     */
    fun getCapabilities(): CameraCapabilities = capabilities

    /**
     * Get the current device state.
     */
    fun getState(): CameraDeviceState = currentState

    /**
     * Register a callback for device state changes and frame events.
     */
    fun registerCallback(callback: VirtualCameraDeviceCallback) {
        callbacks.add(callback)
    }

    /**
     * Unregister a callback.
     */
    fun unregisterCallback(callback: VirtualCameraDeviceCallback) {
        callbacks.remove(callback)
    }

    /**
     * Subclasses should call this to transition to a new state.
     */
    protected fun transitionState(newState: CameraDeviceState) {
        currentState = newState
        cameraScope.launch {
            callbacks.forEach { it.onStateChanged(newState) }
        }
    }

    /**
     * Subclasses should call this when a frame is available.
     */
    protected fun notifyFrameAvailable(timestamp: Long) {
        val index = frameIndex++
        cameraScope.launch {
            callbacks.forEach { it.onFrameAvailable(index, timestamp) }
        }
    }

    /**
     * Subclasses should call this on error.
     */
    protected fun notifyError(code: Int, message: String) {
        cameraScope.launch {
            callbacks.forEach { it.onError(code, message) }
        }
        transitionState(CameraDeviceState.Error(Exception(message)))
    }

    /**
     * Subclasses override this to define their camera capabilities.
     */
    protected abstract fun createCapabilities(): CameraCapabilities

    /**
     * Release resources and cleanup.
     */
    protected open fun cleanup() {
        cameraScope.cancel()
        callbacks.clear()
        streamingSurface = null
    }

    companion object {
        const val VIRTUAL_CAMERA_ID = "vcam_virtual_0"
        const val ERROR_CODE_UNKNOWN = -1
        const val ERROR_CODE_DEVICE_IN_USE = 1
        const val ERROR_CODE_INVALID_OPERATION = 2
        const val ERROR_CODE_SURFACE_UNAVAILABLE = 3
    }
}
