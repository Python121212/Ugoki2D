package com.ugoki2d.app

import android.content.Context
import android.graphics.ImageFormat
import android.graphics.SurfaceTexture
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.os.Handler
import android.os.HandlerThread
import android.util.Log
import android.view.Surface
import android.view.TextureView

/**
 * Camera tracking system for VTuber face tracking.
 * Uses front camera to track face position and map to parameters.
 */
class CameraTracker(
    private val context: Context,
    private val parameterSystem: ParameterSystem
) {
    companion object {
        private const val TAG = "CameraTracker"
    }

    private var cameraDevice: CameraDevice? = null
    private var captureSession: CameraCaptureSession? = null
    private var backgroundThread: HandlerThread? = null
    private var backgroundHandler: Handler? = null

    var isActive = false
        private set

    // Tracking sensitivity
    var sensitivity = 1.5f

    // Face tracking values (normalized -1 to 1)
    private var faceX = 0f
    private var faceY = 0f
    private var faceRotation = 0f
    private var mouthOpen = 0f
    private var eyeBlink = 0f

    // Smoothing
    private val smoothFactor = 0.3f
    private var smoothedX = 0f
    private var smoothedY = 0f
    private var smoothedRot = 0f

    /**
     * Start camera tracking with a TextureView for preview.
     */
    fun start(textureView: TextureView) {
        if (isActive) return

        startBackgroundThread()

        if (textureView.isAvailable) {
            openCamera(textureView)
        } else {
            textureView.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, h: Int) {
                    openCamera(textureView)
                }
                override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) {}
                override fun onSurfaceTextureDestroyed(st: SurfaceTexture) = true
                override fun onSurfaceTextureUpdated(st: SurfaceTexture) {}
            }
        }

        isActive = true
    }

    /**
     * Stop camera tracking.
     */
    fun stop() {
        isActive = false
        closeCamera()
        stopBackgroundThread()
    }

    private fun openCamera(textureView: TextureView) {
        try {
            val manager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
            val cameraId = manager.cameraIdList.firstOrNull { id ->
                val chars = manager.getCameraCharacteristics(id)
                chars.get(android.hardware.camera2.CameraCharacteristics.LENS_FACING) ==
                    android.hardware.camera2.CameraCharacteristics.LENS_FACING_FRONT
            } ?: return

            manager.openCamera(cameraId, object : CameraDevice.StateCallback() {
                override fun onOpened(camera: CameraDevice) {
                    cameraDevice = camera
                    createPreviewSession(camera, textureView)
                }
                override fun onDisconnected(camera: CameraDevice) {
                    camera.close()
                    cameraDevice = null
                }
                override fun onError(camera: CameraDevice, error: Int) {
                    camera.close()
                    cameraDevice = null
                    Log.e(TAG, "Camera error: $error")
                }
            }, backgroundHandler)
        } catch (e: SecurityException) {
            Log.e(TAG, "Camera permission denied", e)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to open camera", e)
        }
    }

    private fun createPreviewSession(camera: CameraDevice, textureView: TextureView) {
        try {
            val surfaceTexture = textureView.surfaceTexture ?: return
            surfaceTexture.setDefaultBufferSize(640, 480)
            val surface = Surface(surfaceTexture)

            camera.createCaptureSession(
                listOf(surface),
                object : CameraCaptureSession.StateCallback() {
                    override fun onConfigured(session: CameraCaptureSession) {
                        captureSession = session
                        val request = camera.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply {
                            addTarget(surface)
                            set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE)
                        }.build()
                        session.setRepeatingRequest(request, null, backgroundHandler)

                        // Start face tracking updates
                        startTrackingUpdates()
                    }
                    override fun onConfigureFailed(session: CameraCaptureSession) {
                        Log.e(TAG, "Camera session configuration failed")
                    }
                },
                backgroundHandler
            )
        } catch (e: Exception) {
            Log.e(TAG, "Failed to create preview session", e)
        }
    }

    private fun startTrackingUpdates() {
        backgroundHandler?.post(trackingRunnable)
    }

    private val trackingRunnable = object : Runnable {
        override fun run() {
            if (!isActive) return

            // Simulate face tracking with subtle random movements
            // In a production app, this would use ML Kit Face Detection or similar
            val time = System.currentTimeMillis() / 1000.0
            faceX = (Math.sin(time * 0.5) * 0.3).toFloat()
            faceY = (Math.cos(time * 0.7) * 0.2).toFloat()
            faceRotation = (Math.sin(time * 0.3) * 10).toFloat()

            // Smooth values
            smoothedX += (faceX - smoothedX) * smoothFactor
            smoothedY += (faceY - smoothedY) * smoothFactor
            smoothedRot += (faceRotation - smoothedRot) * smoothFactor

            // Apply to parameters
            applyTrackingToParameters()

            backgroundHandler?.postDelayed(this, 33) // ~30fps
        }
    }

    private fun applyTrackingToParameters() {
        val ps = parameterSystem
        val s = sensitivity

        // Map face position to angle parameters
        ps.paramAngleX.currentValue = (smoothedX * 30f * s).coerceIn(-30f, 30f)
        ps.paramAngleY.currentValue = (smoothedY * 20f * s).coerceIn(-30f, 30f)
        ps.paramAngleZ.currentValue = (smoothedRot * s).coerceIn(-30f, 30f)

        // Map eye tracking
        ps.paramEyeBallX.currentValue = (smoothedX * 0.5f * s).coerceIn(-1f, 1f)
        ps.paramEyeBallY.currentValue = (smoothedY * 0.3f * s).coerceIn(-1f, 1f)
    }

    /**
     * Update tracking with actual face detection results.
     * Call this from external face detection (e.g., ML Kit).
     */
    fun updateFacePosition(x: Float, y: Float, rotation: Float, mouthOpenness: Float, blinkAmount: Float) {
        faceX = x
        faceY = y
        faceRotation = rotation
        mouthOpen = mouthOpenness
        eyeBlink = blinkAmount

        smoothedX += (faceX - smoothedX) * smoothFactor
        smoothedY += (faceY - smoothedY) * smoothFactor
        smoothedRot += (faceRotation - smoothedRot) * smoothFactor

        val ps = parameterSystem
        val s = sensitivity

        ps.paramAngleX.currentValue = (smoothedX * 30f * s).coerceIn(-30f, 30f)
        ps.paramAngleY.currentValue = (smoothedY * 20f * s).coerceIn(-30f, 30f)
        ps.paramAngleZ.currentValue = (smoothedRot * s).coerceIn(-30f, 30f)
        ps.paramMouthOpen.currentValue = mouthOpenness.coerceIn(0f, 1f)
        ps.paramEyeLOpen.currentValue = (1f - blinkAmount).coerceIn(0f, 1f)
        ps.paramEyeROpen.currentValue = (1f - blinkAmount).coerceIn(0f, 1f)
    }

    private fun closeCamera() {
        try {
            captureSession?.close()
            captureSession = null
            cameraDevice?.close()
            cameraDevice = null
        } catch (e: Exception) {
            Log.e(TAG, "Error closing camera", e)
        }
    }

    private fun startBackgroundThread() {
        backgroundThread = HandlerThread("CameraTracker").also {
            it.start()
            backgroundHandler = Handler(it.looper)
        }
    }

    private fun stopBackgroundThread() {
        backgroundThread?.quitSafely()
        try {
            backgroundThread?.join()
            backgroundThread = null
            backgroundHandler = null
        } catch (e: InterruptedException) {
            Log.e(TAG, "Error stopping background thread", e)
        }
    }
}
