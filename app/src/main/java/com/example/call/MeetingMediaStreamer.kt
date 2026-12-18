package com.example.call

import android.content.Context
import android.graphics.ImageFormat
import android.graphics.Rect
import android.graphics.YuvImage
import android.util.Base64
import android.util.Log
import org.webrtc.*
import java.io.ByteArrayOutputStream

/**
 * Lightweight camera + local audio stream manager for multi-participant Meetings.
 * Renders crisp 30fps local preview in the host/participant tile and broadcasts
 * compressed live video snapshots so all conference attendees see live feeds.
 */
class MeetingMediaStreamer(
    private val context: Context,
    private val onLocalSnapshotReady: (String) -> Unit
) {
    companion object {
        private const val TAG = "MeetingMediaStreamer"

        @Volatile
        private var factoryInitialized = false
    }

    private val eglBase: EglBase = EglBase.create()
    private var factory: PeerConnectionFactory? = null
    private var videoCapturer: CameraVideoCapturer? = null
    private var surfaceTextureHelper: SurfaceTextureHelper? = null
    private var videoSource: VideoSource? = null
    private var localVideoTrack: VideoTrack? = null
    private var localRenderer: SurfaceViewRenderer? = null

    private var isFrontCamera = true
    private var isDisposed = false
    private var isStarted = false
    private var lastSnapshotMs = 0L
    private val snapshotIntervalMs = 1800L

    init {
        if (!factoryInitialized) {
            val initOptions = PeerConnectionFactory.InitializationOptions.builder(context.applicationContext)
                .setEnableInternalTracer(false)
                .createInitializationOptions()
            PeerConnectionFactory.initialize(initOptions)
            factoryInitialized = true
        }
        factory = PeerConnectionFactory.builder().createPeerConnectionFactory()
    }

    fun startCamera() {
        if (isDisposed || isStarted) return
        val f = factory ?: return
        val capturer = createCameraCapturer(preferFront = true) ?: return
        isStarted = true
        videoCapturer = capturer
        surfaceTextureHelper = SurfaceTextureHelper.create("MeetingCaptureThread", eglBase.eglBaseContext)
        videoSource = f.createVideoSource(capturer.isScreencast)
        capturer.initialize(surfaceTextureHelper, context.applicationContext, videoSource!!.capturerObserver)
        try {
            capturer.startCapture(480, 360, 20)
        } catch (e: Exception) {
            Log.w(TAG, "Meeting startCapture error: ${e.message}")
        }

        localVideoTrack = f.createVideoTrack("MEETINGv0", videoSource).apply {
            setEnabled(true)
        }
        localRenderer?.let { localVideoTrack?.addSink(it) }
        localVideoTrack?.addSink(object : VideoSink {
            override fun onFrame(frame: VideoFrame) {
                if (localVideoTrack?.enabled() != true) return
                val now = System.currentTimeMillis()
                val interval = if (isDataSaverMode) 4000L else snapshotIntervalMs
                if (now - lastSnapshotMs >= interval) {
                    lastSnapshotMs = now
                    encodeFrameSnapshot(frame)
                }
            }
        })
    }

    private fun createCameraCapturer(preferFront: Boolean): CameraVideoCapturer? {
        val enumerator: CameraEnumerator = try {
            if (Camera2Enumerator.isSupported(context.applicationContext)) {
                Camera2Enumerator(context.applicationContext)
            } else {
                Camera1Enumerator(true)
            }
        } catch (e: Exception) {
            Camera1Enumerator(true)
        }
        val names = enumerator.deviceNames
        if (names.isEmpty()) return null
        val chosen = names.firstOrNull {
            if (preferFront) enumerator.isFrontFacing(it) else enumerator.isBackFacing(it)
        } ?: names.firstOrNull()
        return chosen?.let {
            isFrontCamera = enumerator.isFrontFacing(it)
            enumerator.createCapturer(it, null)
        }
    }

    private val initializedRenderers = java.util.Collections.newSetFromMap(java.util.WeakHashMap<SurfaceViewRenderer, Boolean>())
    private var isDataSaverMode = false

    fun setDataSaver(enabled: Boolean) {
        isDataSaverMode = enabled
        try {
            if (enabled) {
                videoCapturer?.changeCaptureFormat(320, 240, 15)
            } else {
                videoCapturer?.changeCaptureFormat(480, 360, 20)
            }
        } catch (_: Exception) {}
    }

    fun attachLocalRenderer(renderer: SurfaceViewRenderer) {
        if (isDisposed || localRenderer === renderer) return
        val prev = localRenderer
        if (prev != null && prev !== renderer) {
            try {
                localVideoTrack?.removeSink(prev)
                initializedRenderers.remove(prev)
                prev.release()
            } catch (_: Throwable) {}
        }
        localRenderer = renderer
        try {
            if (!initializedRenderers.contains(renderer)) {
                renderer.init(eglBase.eglBaseContext, null)
                initializedRenderers.add(renderer)
            }
            renderer.setScalingType(RendererCommon.ScalingType.SCALE_ASPECT_FILL)
            renderer.setEnableHardwareScaler(true)
            renderer.setMirror(isFrontCamera)
            localVideoTrack?.addSink(renderer)
        } catch (e: Throwable) {
            Log.w(TAG, "attachLocalRenderer error: ${e.message}")
        }
    }

    fun setVideoEnabled(enabled: Boolean) {
        localVideoTrack?.setEnabled(enabled)
    }

    fun switchCamera() {
        videoCapturer?.switchCamera(object : CameraVideoCapturer.CameraSwitchHandler {
            override fun onCameraSwitchDone(isFront: Boolean) {
                isFrontCamera = isFront
                localRenderer?.setMirror(isFront)
            }

            override fun onCameraSwitchError(err: String?) {}
        })
    }

    private fun encodeFrameSnapshot(frame: VideoFrame) {
        try {
            val i420 = frame.buffer.toI420() ?: return
            try {
                val width = i420.width
                val height = i420.height
                val nv21 = ByteArray(width * height * 3 / 2)
                val yBuffer = i420.dataY
                val uBuffer = i420.dataU
                val vBuffer = i420.dataV
                var pos = 0
                for (r in 0 until height) {
                    yBuffer.position(r * i420.strideY)
                    yBuffer.get(nv21, pos, width)
                    pos += width
                }
                val ch = (height + 1) / 2
                val cw = (width + 1) / 2
                for (r in 0 until ch) {
                    for (c in 0 until cw) {
                        nv21[pos++] = vBuffer.get(r * i420.strideV + c)
                        nv21[pos++] = uBuffer.get(r * i420.strideU + c)
                    }
                }
                val yuv = YuvImage(nv21, ImageFormat.NV21, width, height, null)
                val out = ByteArrayOutputStream()
                val quality = if (isDataSaverMode) 28 else 42
                yuv.compressToJpeg(Rect(0, 0, width, height), quality, out)
                val bytes = out.toByteArray()
                if (bytes.isNotEmpty() && bytes.size < 55_000) {
                    onLocalSnapshotReady(Base64.encodeToString(bytes, Base64.NO_WRAP))
                }
            } finally {
                i420.release()
            }
        } catch (_: Exception) {}
    }

    fun dispose() {
        if (isDisposed) return
        isDisposed = true
        try {
            localRenderer?.let { localVideoTrack?.removeSink(it) }
        } catch (_: Exception) {}
        try {
            videoCapturer?.stopCapture()
            videoCapturer?.dispose()
        } catch (_: Exception) {}
        try {
            surfaceTextureHelper?.dispose()
            localVideoTrack?.dispose()
            videoSource?.dispose()
            localRenderer?.release()
            factory?.dispose()
            eglBase.release()
        } catch (_: Exception) {}
    }
}
