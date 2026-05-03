package com.vcam.app.service

import android.app.Service
import android.content.Intent
import android.os.Binder
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.vcam.app.App
import com.vcam.app.R
import com.vcam.app.camera.VideoSource
import com.vcam.app.camera.VirtualCameraManager
import com.vcam.app.camera.device.CameraDeviceState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

class VCamService : Service() {

    private val binder = VCamBinder()
    private lateinit var cameraManager: VirtualCameraManager
    private val serviceScope = CoroutineScope(Dispatchers.Main + Job())

    // Callback listeners
    private var onStateChangedListener: ((CameraDeviceState) -> Unit)? = null
    private var onErrorListener: ((code: Int, message: String) -> Unit)? = null

    override fun onCreate() {
        super.onCreate()
        cameraManager = VirtualCameraManager.getInstance(this)
        setupInjectionListeners()
    }

    inner class VCamBinder : Binder() {
        fun getService(): VCamService = this@VCamService
    }

    override fun onBind(intent: Intent?): IBinder = binder

    fun startVirtualCamera(source: VideoSource) {
        startForeground(NOTIFICATION_ID, createNotification())
        cameraManager.setSource(source)
        
        serviceScope.launch {
            cameraManager.startInjection()
        }
    }

    fun stopVirtualCamera() {
        serviceScope.launch {
            cameraManager.stopInjection()
            stopForeground(STOP_FOREGROUND_REMOVE)
        }
    }

    /**
     * Register listener for injection state changes.
     */
    fun setOnInjectionStateChangedListener(listener: (CameraDeviceState) -> Unit) {
        onStateChangedListener = listener
        cameraManager.setOnStateChangedListener(listener)
    }

    /**
     * Register listener for injection errors.
     */
    fun setOnInjectionErrorListener(listener: (code: Int, message: String) -> Unit) {
        onErrorListener = listener
        cameraManager.setOnErrorListener(listener)
    }

    private fun setupInjectionListeners() {
        // Forward state changes from camera manager
        cameraManager.setOnStateChangedListener { state ->
            onStateChangedListener?.invoke(state)
        }

        // Forward errors from camera manager
        cameraManager.setOnErrorListener { code, message ->
            onErrorListener?.invoke(code, message)
        }
    }

    private fun createNotification(): android.app.Notification {
        return NotificationCompat.Builder(this, App.CHANNEL_ID)
            .setContentTitle("VCam Active")
            .setContentText("Injecting video to virtual camera")
            .setSmallIcon(android.R.drawable.ic_menu_camera)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    override fun onDestroy() {
        super.onDestroy()
        serviceScope.cancel()
    }

    companion object {
        private const val NOTIFICATION_ID = 2001
    }
}
