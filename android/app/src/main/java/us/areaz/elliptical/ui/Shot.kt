package us.areaz.elliptical.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.ImageFormat
import android.graphics.SurfaceTexture
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.media.ImageReader
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.util.Log
import android.view.Surface
import java.io.File
import us.areaz.elliptical.TAG

/** Takes one test photo with the console's camera, into the app's own private folder, then lets the camera go. */
class Shot(private val c: Context, private val done: (File?, String) -> Unit) {
    private val thread = HandlerThread("camera").apply { start() }
    private val work = Handler(thread.looper)
    private val texture = SurfaceTexture(0)
    private var surface: Surface? = null
    private var camera: CameraDevice? = null
    private var reader: ImageReader? = null
    private var ended = false

    fun take() {
        work.postDelayed({ end(null, "The camera took too long.") }, 10_000)
        work.post { try { open() } catch (e: Exception) { fail(e) } }
    }

    private fun fail(e: Exception) { Log.w(TAG, "camera", e); end(null, "The camera didn't work: ${e.message}") }

    @SuppressLint("MissingPermission") // Checked just below.
    private fun open() {
        if (c.checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) return end(null, "Camera access is off.")
        val m = c.getSystemService(CameraManager::class.java)
        val id = m.cameraIdList.firstOrNull() ?: return end(null, "No camera found.")
        val sizes = m.getCameraCharacteristics(id).get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
            ?.getOutputSizes(ImageFormat.JPEG).orEmpty()
        Log.i(TAG, "camera $id sizes ${sizes.joinToString()}")
        val size = sizes.filter { it.width <= 1920 }.maxByOrNull { it.width * it.height } ?: return end(null, "The camera has no photo size to use.")
        val r = ImageReader.newInstance(size.width, size.height, ImageFormat.JPEG, 1).also { reader = it }
        r.setOnImageAvailableListener({
            it.acquireLatestImage()?.use { image ->
                val bytes = image.planes[0].buffer.let { b -> ByteArray(b.remaining()).also(b::get) }
                val f = file(c)
                f.writeBytes(bytes)
                Log.i(TAG, "test photo ${size.width}x${size.height}, ${bytes.size} bytes")
                end(f, "")
            }
        }, work)
        texture.setDefaultBufferSize(640, 480)
        val s = Surface(texture).also { surface = it }
        m.openCamera(id, object : CameraDevice.StateCallback() {
            override fun onOpened(d: CameraDevice) { camera = d; try { start(d, s, r) } catch (e: Exception) { fail(e) } }
            override fun onDisconnected(d: CameraDevice) { camera = d; end(null, "Another app took the camera.") }
            override fun onError(d: CameraDevice, error: Int) { camera = d; end(null, "The camera gave error $error.") }
        }, work)
    }

    @Suppress("DEPRECATION")
    private fun start(d: CameraDevice, s: Surface, r: ImageReader) = d.createCaptureSession(listOf(s, r.surface), object : CameraCaptureSession.StateCallback() {
        override fun onConfigured(session: CameraCaptureSession) {
            try {
                session.setRepeatingRequest(d.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply { addTarget(s) }.build(), null, work)
                // Time for the brightness to settle.
                work.postDelayed({
                    if (!ended) try {
                        session.capture(d.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE).apply {
                            addTarget(r.surface); set(CaptureRequest.JPEG_QUALITY, 90)
                        }.build(), null, work)
                    } catch (e: Exception) { fail(e) }
                }, 2000)
            } catch (e: Exception) { fail(e) }
        }
        override fun onConfigureFailed(session: CameraCaptureSession) = end(null, "The camera would not start.")
    }, work)

    private fun end(f: File?, problem: String) {
        if (ended) return
        ended = true
        camera?.close(); reader?.close(); surface?.release(); texture.release()
        if (problem.isNotEmpty()) Log.w(TAG, "test photo: $problem")
        Handler(Looper.getMainLooper()).post { done(f, problem) }
        thread.quitSafely()
    }

    companion object { fun file(c: Context) = File(c.filesDir, "test-photo.jpg") }
}
