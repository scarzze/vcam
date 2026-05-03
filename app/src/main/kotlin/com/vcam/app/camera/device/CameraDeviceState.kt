package com.vcam.app.camera.device

/**
 * Represents the lifecycle states of the virtual camera device.
 */
sealed class CameraDeviceState {
    object Uninitialized : CameraDeviceState()
    object Initialized : CameraDeviceState()
    object Opened : CameraDeviceState()
    object Streaming : CameraDeviceState()
    object Paused : CameraDeviceState()
    data class Error(val exception: Exception) : CameraDeviceState()
    object Closed : CameraDeviceState()

    fun isActive(): Boolean = this is Opened || this is Streaming || this is Paused
    fun canStream(): Boolean = this is Opened || this is Paused
}

/**
 * Callback interface for camera device state changes and frame delivery.
 */
interface VirtualCameraDeviceCallback {
    /**
     * Called when the camera device state changes.
     */
    fun onStateChanged(newState: CameraDeviceState)

    /**
     * Called when a frame is ready for capture.
     */
    fun onFrameAvailable(frameIndex: Long, timestamp: Long)

    /**
     * Called on error conditions.
     */
    fun onError(code: Int, message: String)
}
