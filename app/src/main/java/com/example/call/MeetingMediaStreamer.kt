package com.example.call

import android.content.Context
import android.content.Intent
import android.graphics.ImageFormat
import android.graphics.Rect
import android.graphics.YuvImage
import android.media.projection.MediaProjection
import android.util.Base64
import android.util.Log
import com.example.util.AdaptiveQualityTier
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.webrtc.*
import java.io.ByteArrayOutputStream
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Hardened camera + screen-share media streamer for multi-participant Meetings.
 * Supports adaptive network bitrate/resolution/FPS scaling, virtual background bokeh/studio filters,
 * native MediaProjection ScreenCapturerAndroid, and fail-safe snapshot broadcasting for all attendees.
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

    private var eglBase: EglBase? = try {
        EglBase.create()
    } catch (t: Throwable) {
        Log.e(TAG, "EglBase.create failed: ${t.message}", t)
        null
    }

    private var factory: PeerConnectionFactory? = null
    private var videoCapturer: CameraVideoCapturer? = null
    private var screenCapturer: VideoCapturer? = null
    private var surfaceTextureHelper: SurfaceTextureHelper? = null
    private var screenTextureHelper: SurfaceTextureHelper? = null
    private var videoSource: VideoSource? = null
    private var localVideoTrack: VideoTrack? = null
    private var localRenderer: SurfaceViewRenderer? = null
    private var bgCapturerObserver: VirtualBackgroundCapturerObserver? = null
    private val initializedRenderers = java.util.Collections.newSetFromMap(java.util.WeakHashMap<SurfaceViewRenderer, Boolean>())

    private val _isScreenSharing = MutableStateFlow(false)
    val isScreenSharing: StateFlow<Boolean> = _isScreenSharing.asStateFlow()

    private val _isDataSaver = MutableStateFlow(false)
    val isDataSaver: StateFlow<Boolean> = _isDataSaver.asStateFlow()

    private val _virtualBgMode = MutableStateFlow(VirtualBackgroundMode.NONE)
    val virtualBgMode: StateFlow<VirtualBackgroundMode> = _virtualBgMode.asStateFlow()

    private var currentTier: AdaptiveQualityTier = AdaptiveQualityTier.BALANCED
    private var isFrontCamera = true
    private val disposedFlag = AtomicBoolean(false)
    private val disposeLock = Any()
    private var isStarted = false
    private var lastSnapshotMs = 0L

    private val snapshotSink = object : VideoSink {
        override fun onFrame(frame: VideoFrame) {
            if (disposedFlag.get() || localVideoTrack?.enabled() != true) return
            val now = System.currentTimeMillis()
            if (now - lastSnapshotMs >= currentTier.snapshotIntervalMs) {
                lastSnapshotMs = now
                encodeFrameSnapshot(frame)
            }
        }
    }

    init {
        try {
            if (!factoryInitialized) {
                val initOptions = PeerConnectionFactory.InitializationOptions.builder(context.applicationContext)
                    .setEnableInternalTracer(false)
                    .createInitializationOptions()
                PeerConnectionFactory.initialize(initOptions)
                factoryInitialized = true
            }
            val eglCtx = eglBase?.eglBaseContext
            val encoderFactory: VideoEncoderFactory = try {
                if (eglCtx != null) DefaultVideoEncoderFactory(eglCtx, true, true)
                else SoftwareVideoEncoderFactory()
            } catch (_: Throwable) {
                SoftwareVideoEncoderFactory()
            }
            factory = PeerConnectionFactory.builder()
                .setVideoEncoderFactory(encoderFactory)
                .createPeerConnectionFactory()
        } catch (t: Throwable) {
            Log.e(TAG, "MeetingMediaStreamer init failed: ${t.message}", t)
        }
    }

    fun cycleVirtualBackgroundMode(): VirtualBackgroundMode {
        val modes = VirtualBackgroundMode.entries
        val next = modes[(modes.indexOf(_virtualBgMode.value) + 1) % modes.size]
        setVirtualBackgroundMode(next)
        return next
    }

    fun setVirtualBackgroundMode(mode: VirtualBackgroundMode) {
        _virtualBgMode.value = mode
        bgCapturerObserver?.setMode(mode)
    }

    fun startCamera() {
        if (disposedFlag.get() || isStarted || _isScreenSharing.value) return
        val f = factory ?: return
        val eglCtx = eglBase?.eglBaseContext ?: return
        val capturer = createCameraCapturer(preferFront = isFrontCamera) ?: return
        isStarted = true
        try {
            videoCapturer = capturer
            surfaceTextureHelper = SurfaceTextureHelper.create("MeetingCaptureThread", eglCtx)
            videoSource = f.createVideoSource(false)
            val obs = VirtualBackgroundCapturerObserver(videoSource!!.capturerObserver).also {
                it.setMode(_virtualBgMode.value)
                bgCapturerObserver = it
            }
            capturer.initialize(surfaceTextureHelper, context.applicationContext, obs)
            try {
                capturer.startCapture(currentTier.videoWidth, currentTier.videoHeight, currentTier.fps)
            } catch (e: Throwable) {
                Log.w(TAG, "Meeting startCapture error: ${e.message}")
            }

            localVideoTrack = f.createVideoTrack("MEETINGv0", videoSource).apply {
                setEnabled(true)
            }
            localRenderer?.let {
                it.setMirror(isFrontCamera)
                localVideoTrack?.addSink(it)
            }
            localVideoTrack?.addSink(snapshotSink)
        } catch (t: Throwable) {
            Log.e(TAG, "startCamera error: ${t.message}", t)
            isStarted = false
        }
    }

    fun startScreenShare(mediaProjectionData: Intent): Boolean {
        if (disposedFlag.get()) return false
        val f = factory ?: return false
        val eglCtx = eglBase?.eglBaseContext ?: return false

        return try {
            try {
                videoCapturer?.stopCapture()
                videoCapturer?.dispose()
            } catch (_: Throwable) {}
            videoCapturer = null
            bgCapturerObserver = null
            try {
                surfaceTextureHelper?.dispose()
            } catch (_: Throwable) {}
            surfaceTextureHelper = null

            val capturer = ScreenCapturerAndroid(
                mediaProjectionData,
                object : MediaProjection.Callback() {
                    override fun onStop() {
                        stopScreenShare(resumeCamera = true)
                    }
                }
            )
            screenCapturer = capturer
            screenTextureHelper = SurfaceTextureHelper.create("MeetingScreenThread", eglCtx)
            val scrSource = f.createVideoSource(true)
            capturer.initialize(screenTextureHelper, context.applicationContext, scrSource.capturerObserver)
            capturer.startCapture(720, 1280, minOf(currentTier.fps, 18))

            val oldTrack = localVideoTrack
            if (oldTrack != null) {
                try {
                    localRenderer?.let { oldTrack.removeSink(it) }
                    oldTrack.removeSink(snapshotSink)
                } catch (_: Throwable) {}
            }

            val newTrack = f.createVideoTrack("MEETING_SCREEN", scrSource).apply {
                setEnabled(true)
            }
            localVideoTrack = newTrack
            localRenderer?.let { renderer ->
                renderer.setMirror(false)
                newTrack.addSink(renderer)
            }
            newTrack.addSink(snapshotSink)

            try { oldTrack?.dispose() } catch (_: Throwable) {}
            try { videoSource?.dispose() } catch (_: Throwable) {}
            videoSource = scrSource

            _isScreenSharing.value = true
            isStarted = true
            true
        } catch (t: Throwable) {
            Log.e(TAG, "startScreenShare failed: ${t.message}", t)
            _isScreenSharing.value = false
            false
        }
    }

    fun stopScreenShare(resumeCamera: Boolean = true) {
        if (!_isScreenSharing.value && screenCapturer == null) return
        _isScreenSharing.value = false
        try {
            screenCapturer?.stopCapture()
            screenCapturer?.dispose()
        } catch (_: Throwable) {}
        screenCapturer = null
        try {
            screenTextureHelper?.dispose()
        } catch (_: Throwable) {}
        screenTextureHelper = null

        val oldTrack = localVideoTrack
        if (oldTrack != null) {
            try {
                localRenderer?.let { oldTrack.removeSink(it) }
                oldTrack.removeSink(snapshotSink)
            } catch (_: Throwable) {}
            try { oldTrack.dispose() } catch (_: Throwable) {}
        }
        try { videoSource?.dispose() } catch (_: Throwable) {}
        localVideoTrack = null
        videoSource = null
        isStarted = false

        if (!disposedFlag.get() && resumeCamera) {
            startCamera()
        }
    }

    private fun createCameraCapturer(preferFront: Boolean): CameraVideoCapturer? {
        val enumerator: CameraEnumerator = try {
            if (Camera2Enumerator.isSupported(context.applicationContext)) {
                Camera2Enumerator(context.applicationContext)
            } else {
                Camera1Enumerator(true)
            }
        } catch (_: Throwable) {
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

    fun applyAdaptiveTier(tier: AdaptiveQualityTier) {
        if (disposedFlag.get()) return
        currentTier = tier
        _isDataSaver.value = (tier == AdaptiveQualityTier.DATA_SAVER || tier == AdaptiveQualityTier.OFFLINE)
        try {
            if (!_isScreenSharing.value) {
                videoCapturer?.changeCaptureFormat(tier.videoWidth, tier.videoHeight, tier.fps)
            } else {
                screenCapturer?.changeCaptureFormat(
                    maxOf(tier.videoWidth, 480),
                    maxOf(tier.videoHeight, 800),
                    minOf(tier.fps, 18)
                )
            }
        } catch (_: Throwable) {}
    }

    fun attachLocalRenderer(renderer: SurfaceViewRenderer) {
        if (disposedFlag.get() || localRenderer === renderer) return
        val eglCtx = eglBase?.eglBaseContext ?: return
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
                renderer.init(eglCtx, null)
                initializedRenderers.add(renderer)
            }
            renderer.setScalingType(RendererCommon.ScalingType.SCALE_ASPECT_FILL)
            renderer.setEnableHardwareScaler(true)
            renderer.setMirror(!_isScreenSharing.value && isFrontCamera)
            localVideoTrack?.addSink(renderer)
        } catch (e: Throwable) {
            Log.w(TAG, "attachLocalRenderer error: ${e.message}")
        }
    }

    fun setVideoEnabled(enabled: Boolean) {
        try {
            localVideoTrack?.setEnabled(enabled || _isScreenSharing.value)
        } catch (_: Throwable) {}
    }

    fun switchCamera() {
        if (_isScreenSharing.value || disposedFlag.get()) return
        try {
            videoCapturer?.switchCamera(object : CameraVideoCapturer.CameraSwitchHandler {
                override fun onCameraSwitchDone(isFront: Boolean) {
                    isFrontCamera = isFront
                    try {
                        localRenderer?.setMirror(isFront)
                    } catch (_: Throwable) {}
                }

                override fun onCameraSwitchError(err: String?) {}
            })
        } catch (_: Throwable) {}
    }

    private fun encodeFrameSnapshot(frame: VideoFrame) {
        if (disposedFlag.get()) return
        try {
            val i420 = frame.buffer.toI420() ?: return
            try {
                val width = i420.width
                val height = i420.height
                if (width <= 0 || height <= 0 || i420.strideY < width) return
                val ch = (height + 1) / 2
                val cw = (width + 1) / 2
                val nv21 = ByteArray(width * height + cw * ch * 2)
                val yBuffer = i420.dataY
                val uBuffer = i420.dataU
                val vBuffer = i420.dataV
                var pos = 0
                for (r in 0 until height) {
                    val rowOff = r * i420.strideY
                    if (rowOff + width > yBuffer.limit()) return
                    yBuffer.position(rowOff)
                    yBuffer.get(nv21, pos, width)
                    pos += width
                }
                for (r in 0 until ch) {
                    val vRow = r * i420.strideV
                    val uRow = r * i420.strideU
                    if (vRow + cw > vBuffer.limit() || uRow + cw > uBuffer.limit()) return
                    for (c in 0 until cw) {
                        nv21[pos++] = vBuffer.get(vRow + c)
                        nv21[pos++] = uBuffer.get(uRow + c)
                    }
                }
                val yuv = YuvImage(nv21, ImageFormat.NV21, width, height, null)
                val out = ByteArrayOutputStream()
                yuv.compressToJpeg(Rect(0, 0, width, height), currentTier.jpegQuality, out)
                val bytes = out.toByteArray()
                if (bytes.isNotEmpty() && bytes.size < 65_000) {
                    onLocalSnapshotReady(Base64.encodeToString(bytes, Base64.NO_WRAP))
                }
            } finally {
                i420.release()
            }
        } catch (_: Throwable) {}
    }

    fun dispose() {
        if (!disposedFlag.compareAndSet(false, true)) return
        synchronized(disposeLock) {
            try {
                localRenderer?.let { localVideoTrack?.removeSink(it) }
                localVideoTrack?.removeSink(snapshotSink)
            } catch (_: Throwable) {}
            try {
                screenCapturer?.stopCapture()
                screenCapturer?.dispose()
            } catch (_: Throwable) {}
            try {
                videoCapturer?.stopCapture()
                videoCapturer?.dispose()
            } catch (_: Throwable) {}
            try {
                screenTextureHelper?.dispose()
                surfaceTextureHelper?.dispose()
                localVideoTrack?.dispose()
                videoSource?.dispose()
                localRenderer?.release()
                factory?.dispose()
                eglBase?.release()
            } catch (_: Throwable) {}
        }
    }
}
