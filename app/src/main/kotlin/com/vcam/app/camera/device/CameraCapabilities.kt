package com.vcam.app.camera.device

import android.hardware.camera2.CameraCharacteristics
import android.graphics.SurfaceTexture
import android.util.Size

/**
 * Defines the capabilities and supported formats of the virtual camera device.
 */
data class CameraCapabilities(
    val supportedSizes: List<Size> = listOf(
        Size(1920, 1080),  // 1080p
        Size(1280, 720),   // 720p
        Size(640, 480),    // VGA
        Size(320, 240)     // QVGA
    ),
    val supportedFrameRates: List<Int> = listOf(24, 25, 30, 60),
    val previewFormat: Int = android.graphics.ImageFormat.YUV_420_888,
    val jpegFormat: Int = android.graphics.ImageFormat.JPEG,
    val focusModes: List<String> = listOf(
        CameraCharacteristics.LENS_FACING_FRONT.toString()
    ),
    val flashAvailable: Boolean = false,
    val autofocusAvailable: Boolean = false,
    val exposureCompensation: Boolean = true,
    val whiteBalance: Boolean = true,
    val colorCorrectionMode: Boolean = true,
    val minFocusDistance: Float = 0f,
    val maxDigitalZoom: Float = 1.0f,
    val focalLength: Float = 35f,
    val sensorOrientation: Int = 90
) {
    companion object {
        fun default(): CameraCapabilities = CameraCapabilities()
    }
}
