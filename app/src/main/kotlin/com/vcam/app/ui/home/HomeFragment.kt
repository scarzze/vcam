package com.vcam.app.ui.home

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.IBinder
import com.vcam.app.camera.FileVideoSource
import com.vcam.app.camera.RtmpVideoSource
import com.vcam.app.camera.ScreenVideoSource
import com.vcam.app.camera.device.CameraDeviceState
import com.vcam.app.camera.device.VirtualCameraFactory
import com.vcam.app.databinding.FragmentHomeBinding
import com.vcam.app.service.VCamService

class HomeFragment : Fragment() {

    private var _binding: FragmentHomeBinding? = null
    private val binding get() = _binding!!

    private var vcamService: VCamService? = null
    private var isBound = false
    private var currentInjectionState: CameraDeviceState = CameraDeviceState.Uninitialized

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            val binder = service as VCamService.VCamBinder
            vcamService = binder.getService()
            isBound = true
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            isBound = false
            vcamService = null
        }
    }

    private val requestPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        if (permissions[Manifest.permission.CAMERA] == true) {
            // Permission granted
        } else {
            Toast.makeText(context, "Camera permission denied", Toast.LENGTH_SHORT).show()
        }
    }

    private val pickVideoLauncher = registerForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri ->
        uri?.let {
            Toast.makeText(context, "Video selected: $it", Toast.LENGTH_SHORT).show()
            vcamService?.startVirtualCamera(FileVideoSource(requireContext(), it))
        }
    }

    private val screenCaptureLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == android.app.Activity.RESULT_OK) {
            val data = result.data
            if (data != null) {
                val mediaProjectionManager = requireContext().getSystemService(Context.MEDIA_PROJECTION_SERVICE) as android.media.projection.MediaProjectionManager
                val mediaProjection = mediaProjectionManager.getMediaProjection(result.resultCode, data)
                
                val metrics = resources.displayMetrics
                val screenSource = ScreenVideoSource(
                    requireContext(),
                    mediaProjection,
                    metrics.widthPixels,
                    metrics.heightPixels,
                    metrics.densityDpi
                )
                vcamService?.startVirtualCamera(screenSource)
                Toast.makeText(context, "Screen capture started", Toast.LENGTH_SHORT).show()
            }
        } else {
            Toast.makeText(context, "Screen capture permission denied", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentHomeBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        // Display device support info
        displayDeviceSupportInfo()
        checkPermissions()

        binding.cardVideo.setOnClickListener {
            pickVideoLauncher.launch("video/*")
        }

        binding.cardRtmp.setOnClickListener {
            val prefs = requireActivity().getSharedPreferences("vcam_prefs", Context.MODE_PRIVATE)
            val url = prefs.getString("rtmp_url", "")
            if (!url.isNullOrBlank()) {
                vcamService?.startVirtualCamera(RtmpVideoSource(requireContext(), url))
                Toast.makeText(context, "RTMP stream started", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(context, "Please set RTMP URL in settings", Toast.LENGTH_SHORT).show()
            }
        }

        binding.cardScreen.setOnClickListener {
            val mediaProjectionManager = requireContext().getSystemService(android.content.Context.MEDIA_PROJECTION_SERVICE) as android.media.projection.MediaProjectionManager
            screenCaptureLauncher.launch(mediaProjectionManager.createScreenCaptureIntent())
        }

        binding.btnStop.setOnClickListener {
            vcamService?.stopVirtualCamera()
            stopFloatService()
            updateInjectionStatus(CameraDeviceState.Closed)
            Toast.makeText(context, "Injection stopped", Toast.LENGTH_SHORT).show()
        }

        binding.switchPreview.setOnCheckedChangeListener { _, isChecked ->
            if (isChecked) {
                if (checkOverlayPermission()) {
                    startFloatService()
                } else {
                    binding.switchPreview.isChecked = false
                    Toast.makeText(context, "Overlay permission required", Toast.LENGTH_SHORT).show()
                }
            } else {
                stopFloatService()
            }
        }

        // Register listener for state changes from VCam service
        vcamService?.setOnInjectionStateChangedListener { state ->
            updateInjectionStatus(state)
        }

        vcamService?.setOnInjectionErrorListener { code, message ->
            updateInjectionStatus(CameraDeviceState.Error(Exception(message)))
            Toast.makeText(context, "Error: $message", Toast.LENGTH_LONG).show()
        }
    }

    private fun displayDeviceSupportInfo() {
        val supportInfo = VirtualCameraFactory.getSupportInfo()
        val isSupported = VirtualCameraFactory.isSupported()
        
        // In a real app, this could be displayed in a TextureView or overlay
        if (!isSupported) {
            Toast.makeText(context, "⚠️ Device may not support full virtual camera injection", Toast.LENGTH_LONG).show()
        }
    }

    private fun updateInjectionStatus(state: CameraDeviceState) {
        currentInjectionState = state
        // Update UI based on state
        when (state) {
            is CameraDeviceState.Streaming -> {
                binding.btnStop.alpha = 1f
                binding.btnStop.isEnabled = true
            }
            is CameraDeviceState.Paused -> {
                binding.btnStop.alpha = 0.7f
                binding.btnStop.isEnabled = true
            }
            is CameraDeviceState.Opened, CameraDeviceState.Initialized -> {
                binding.btnStop.alpha = 0.5f
                binding.btnStop.isEnabled = true
            }
            is CameraDeviceState.Error -> {
                binding.btnStop.alpha = 1f
                binding.btnStop.isEnabled = true
            }
            else -> {
                binding.btnStop.alpha = 0.3f
                binding.btnStop.isEnabled = false
            }
        }
    }

    private fun checkOverlayPermission(): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            if (!android.provider.Settings.canDrawOverlays(requireContext())) {
                val intent = Intent(
                    android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    android.net.Uri.parse("package:${requireContext().packageName}")
                )
                startActivity(intent)
                return false
            }
        }
        return true
    }

    private fun startFloatService() {
        val intent = Intent(requireContext(), com.vcam.app.service.FloatService::class.java)
        requireContext().startService(intent)
    }

    private fun stopFloatService() {
        val intent = Intent(requireContext(), com.vcam.app.service.FloatService::class.java)
        requireContext().stopService(intent)
    }

    private fun checkPermissions() {
        val permissions = mutableListOf(Manifest.permission.CAMERA)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            permissions.add(Manifest.permission.READ_MEDIA_VIDEO)
            permissions.add(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            permissions.add(Manifest.permission.READ_EXTERNAL_STORAGE)
        }

        val toRequest = permissions.filter {
            ContextCompat.checkSelfPermission(requireContext(), it) != PackageManager.PERMISSION_GRANTED
        }

        if (toRequest.isNotEmpty()) {
            requestPermissionLauncher.launch(toRequest.toTypedArray())
        }
    }

    override fun onStart() {
        super.onStart()
        Intent(requireContext(), VCamService::class.java).also { intent ->
            requireContext().bindService(intent, connection, Context.BIND_AUTO_CREATE)
        }
    }

    override fun onStop() {
        super.onStop()
        if (isBound) {
            requireContext().unbindService(connection)
            isBound = false
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
