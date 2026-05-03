package com.vcam.app.camera.device

import android.content.Context
import android.os.Build
import com.vcam.app.camera.FrameSplitter

/**
 * Factory for creating appropriate VirtualCameraDevice implementations
 * based on the device's Android API level.
 */
object VirtualCameraFactory {
    /**
     * Create a virtual camera device suitable for the current device.
     *
     * @param context Application context
     * @param frameSplitter Frame splitter for video distribution
     * @return An appropriate VirtualCameraDevice implementation
     * @throws UnsupportedOperationException if no suitable implementation exists
     */
    fun create(context: Context, frameSplitter: FrameSplitter): VirtualCameraDevice {
        return when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE -> {
                // Android 14 (API 34+) - Use official Virtual Camera API
                VirtualCameraAndroid14(context, frameSplitter)
            }
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> {
                // Android 13 (API 33) - Use Android 14 implementation as fallback
                // (May not have full Virtual Camera API but worth trying)
                VirtualCameraAndroid14(context, frameSplitter)
            }
            else -> {
                throw UnsupportedOperationException(
                    "Virtual camera injection requires Android 13 (API 33) or higher. " +
                    "Current API level: ${Build.VERSION.SDK_INT}. " +
                    "For older devices, root-level hooks are required (experimental)."
                )
            }
        }
    }

    /**
     * Check if the current device supports virtual camera injection.
     */
    fun isSupported(): Boolean {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
    }

    /**
     * Get a human-readable description of the current support level.
     */
    fun getSupportInfo(): String {
        return when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE ->
                "Android 14+ - Full Virtual Camera API support (Recommended)"
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU ->
                "Android 13 - Experimental Virtual Camera support"
            else ->
                "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}) - Not supported. " +
                "Root access or custom ROM required."
        }
    }
}
