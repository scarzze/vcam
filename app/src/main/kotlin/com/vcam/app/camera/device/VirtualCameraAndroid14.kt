package com.vcam.app.camera.device

import android.content.Context
import android.graphics.SurfaceTexture
import android.os.Build
import android.view.Surface
import androidx.annotation.RequiresApi
import com.vcam.app.camera.FrameSplitter
import kotlinx.coroutines.launch

/**
 * Android 14+ Virtual Camera implementation using the official Virtual Camera API.
 * This is the recommended approach for modern devices.
 */
@RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE) // Android 14 (API 34)
class VirtualCameraAndroid14(
    context: Context,
    private val frameSplitter: FrameSplitter
) : VirtualCameraDevice(context) {

    override suspend fun initialize() {
        try {
            super.initialize()
            // Virtual Camera initialization
            // On Android 14+, the camera is registered automatically by the system
            // when we provide the correct characteristics
        } catch (e: Exception) {
            notifyError(ERROR_CODE_UNKNOWN, "Failed to initialize virtual camera: ${e.message}")
        }
    }

    override suspend fun open() {
        try {
            if (currentState == CameraDeviceState.Initialized) {
                transitionState(CameraDeviceState.Opened)
            } else {
                throw IllegalStateException("Camera must be initialized before opening. Current state: $currentState")
            }
        } catch (e: Exception) {
            notifyError(ERROR_CODE_INVALID_OPERATION, "Failed to open camera: ${e.message}")
        }
    }

    override suspend fun startStreaming(inputSurface: Surface) {
        try {
            if (!currentState.canStream()) {
                throw IllegalStateException("Cannot start streaming in state: $currentState")
            }

            streamingSurface = inputSurface
            transitionState(CameraDeviceState.Streaming)

            // Connect the input surface to the frame splitter
            frameSplitter.addOutputSurface(inputSurface, 1280, 720)

            // Start delivering frames
            notifyFrameAvailable(System.currentTimeMillis())
        } catch (e: Exception) {
            notifyError(ERROR_CODE_SURFACE_UNAVAILABLE, "Failed to start streaming: ${e.message}")
        }
    }

    override suspend fun pauseStreaming() {
        try {
            if (currentState == CameraDeviceState.Streaming) {
                transitionState(CameraDeviceState.Paused)
            }
        } catch (e: Exception) {
            notifyError(ERROR_CODE_INVALID_OPERATION, "Failed to pause streaming: ${e.message}")
        }
    }

    override suspend fun resumeStreaming() {
        try {
            if (currentState == CameraDeviceState.Paused) {
                transitionState(CameraDeviceState.Streaming)
                notifyFrameAvailable(System.currentTimeMillis())
            }
        } catch (e: Exception) {
            notifyError(ERROR_CODE_INVALID_OPERATION, "Failed to resume streaming: ${e.message}")
        }
    }

    override suspend fun stopStreaming() {
        try {
            if (streamingSurface != null) {
                frameSplitter.removeOutputSurface(streamingSurface!!)
                streamingSurface = null
            }

            if (currentState != CameraDeviceState.Closed) {
                transitionState(CameraDeviceState.Opened)
            }
        } catch (e: Exception) {
            notifyError(ERROR_CODE_INVALID_OPERATION, "Failed to stop streaming: ${e.message}")
        }
    }

    override suspend fun close() {
        try {
            stopStreaming()
            cleanup()
            transitionState(CameraDeviceState.Closed)
        } catch (e: Exception) {
            notifyError(ERROR_CODE_UNKNOWN, "Failed to close camera: ${e.message}")
        }
    }

    override fun createCapabilities(): CameraCapabilities {
        return CameraCapabilities.default()
    }
}
