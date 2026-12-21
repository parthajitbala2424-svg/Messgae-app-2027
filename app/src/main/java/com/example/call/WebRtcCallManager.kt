package com.example.call

import android.content.Context
import android.content.Intent
import android.graphics.ImageFormat
import android.graphics.Rect
import android.graphics.YuvImage
import android.media.projection.MediaProjection
import android.util.Base64
import android.util.Log
import com.example.data.TurnConfigPreferences
import com.example.model.IceCandidateData
import com.example.util.AdaptiveQualityTier
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.webrtc.*
import org.webrtc.audio.JavaAudioDeviceModule
import java.io.ByteArrayOutputStream
import java.util.concurrent.atomic.AtomicBoolean

enum class WebRtcConnectionStage(val label: String) {
    INITIALIZING("Preparing media..."),
    RINGING("Ringing..."),
    CONNECTING("Connecting encrypted stream..."),
    CONNECTED("Connected • HD WebRTC"),
    RECONNECTING("Reconnecting..."),
    DISCONNECTED("Call ended")
}

class WebRtcCallManager(
    private val context: Context,
    private val isVideoCall: Boolean,
    private val currentUserId: String,
    private val onLocalOfferReady: (String) -> Unit,
    private val onLocalAnswerReady: (String) -> Unit,
    private val onIceCandidateGenerated: (IceCandidateData) -> Unit,
    private val onLocalSnapshotReady: ((String) -> Unit)? = null,
    private val onAudioSamplesReady: ((sampleRate: Int, channels: Int, data: ByteArray) -> Unit)? = null
) {
    companion object {
        private const val TAG = "WebRtcCallManager"

        @Volatile
        private var factoryInitialized = false
    }

    private var eglBase: EglBase? = try {
        EglBase.create()
    } catch (t: Throwable) {
        Log.e(TAG, "EglBase.create failed: ${t.message}", t)
        null
    }

    private val _stage = MutableStateFlow(WebRtcConnectionStage.INITIALIZING)
    val stage: StateFlow<WebRtcConnectionStage> = _stage.asStateFlow()

    private val _hasRemoteVideo = MutableStateFlow(false)
    val hasRemoteVideo: StateFlow<Boolean> = _hasRemoteVideo.asStateFlow()

    private val _networkModeLabel = MutableStateFlow("P2P • STUN/TURN")
    val networkModeLabel: StateFlow<String> = _networkModeLabel.asStateFlow()

    private val _isDataSaver = MutableStateFlow(false)
    val isDataSaver: StateFlow<Boolean> = _isDataSaver.asStateFlow()

    private val _isScreenSharing = MutableStateFlow(false)
    val isScreenSharing: StateFlow<Boolean> = _isScreenSharing.asStateFlow()

    private val _isMirrorEnabled = MutableStateFlow(true)
    val isMirrorEnabled: StateFlow<Boolean> = _isMirrorEnabled.asStateFlow()

    private val _aiNoiseSuppression = MutableStateFlow(true)
    val aiNoiseSuppression: StateFlow<Boolean> = _aiNoiseSuppression.asStateFlow()

    private val _virtualBgMode = MutableStateFlow(VirtualBackgroundMode.NONE)
    val virtualBgMode: StateFlow<VirtualBackgroundMode> = _virtualBgMode.asStateFlow()

    private val _qualityStats = MutableStateFlow(CallQualityStats())
    val qualityStats: StateFlow<CallQualityStats> = _qualityStats.asStateFlow()

    private val _micLevel = MutableStateFlow(0f)
    val micLevel: StateFlow<Float> = _micLevel.asStateFlow()

    private var lastMicUpdateMs = 0L
    private var lastBytesSent = 0L
    private var lastStatsTimeMs = 0L
    private var lastPacketsLost = 0L
    private var lastPacketsTotal = 0L
    private var iceRestartAttempts = 0
    private var lastIceRestartMs = 0L
    private var isCallerSide = false

    private var audioModule: JavaAudioDeviceModule? = null
    private var peerConnectionFactory: PeerConnectionFactory? = null
    private var peerConnection: PeerConnection? = null
    private var audioSource: AudioSource? = null
    private var localAudioTrack: AudioTrack? = null
    private var videoSource: VideoSource? = null
    private var localVideoTrack: VideoTrack? = null
    private var remoteVideoTrack: VideoTrack? = null
    private var videoCapturer: CameraVideoCapturer? = null
    private var screenCapturer: VideoCapturer? = null
    private var surfaceTextureHelper: SurfaceTextureHelper? = null
    private var screenTextureHelper: SurfaceTextureHelper? = null
    private var videoSender: RtpSender? = null
    private var bgCapturerObserver: VirtualBackgroundCapturerObserver? = null

    private var localRenderer: SurfaceViewRenderer? = null
    private var remoteRenderer: SurfaceViewRenderer? = null
    private val initializedRenderers = java.util.Collections.newSetFromMap(java.util.WeakHashMap<SurfaceViewRenderer, Boolean>())

    private val pendingIceCandidates = mutableListOf<IceCandidate>()
    private val appliedRemoteCandidateIds = mutableSetOf<String>()

    private val disposedFlag = AtomicBoolean(false)
    private val disposeLock = Any()
    private var remoteDescriptionSet = false
    private var offerSent = false
    private var answerSent = false
    private var lastAppliedOfferSdp = ""
    private var lastAppliedAnswerSdp = ""
    private var isFrontCamera = true
    private var hasCameraPermCached = false

    private var currentTier: AdaptiveQualityTier = AdaptiveQualityTier.BALANCED
    private var lastSnapshotTimestamp = 0L

    private val snapshotSink = object : VideoSink {
        override fun onFrame(frame: VideoFrame) {
            if (disposedFlag.get() || localVideoTrack?.enabled() != true) return
            val now = System.currentTimeMillis()
            if (now - lastSnapshotTimestamp >= currentTier.snapshotIntervalMs) {
                lastSnapshotTimestamp = now
                processFailSafeSnapshot(frame)
            }
        }
    }

    init {
        initFactory()
        createPeerConnection()
    }

    private fun initFactory() {
        try {
            if (!factoryInitialized) {
                val initOptions = PeerConnectionFactory.InitializationOptions.builder(context.applicationContext)
                    .setEnableInternalTracer(false)
                    .createInitializationOptions()
                PeerConnectionFactory.initialize(initOptions)
                factoryInitialized = true
            }

            val createdAudioModule = try {
                val builder = JavaAudioDeviceModule.builder(context.applicationContext)
                    .setUseHardwareAcousticEchoCanceler(true)
                    .setUseHardwareNoiseSuppressor(true)
                builder.setSamplesReadyCallback { samples ->
                    if (!disposedFlag.get()) {
                        val now = System.currentTimeMillis()
                        if (now - lastMicUpdateMs >= 80L) {
                            lastMicUpdateMs = now
                            val rawLevel = CallQualityHelper.computePcmMicLevel(samples.data)
                            val prev = _micLevel.value
                            val smoothed = if (localAudioTrack?.enabled() == true) {
                                prev * 0.45f + rawLevel * 0.55f
                            } else 0f
                            _micLevel.value = smoothed
                        }
                        onAudioSamplesReady?.invoke(
                            samples.sampleRate,
                            samples.channelCount,
                            samples.data
                        )
                    }
                }
                builder.createAudioDeviceModule()
            } catch (_: Throwable) {
                JavaAudioDeviceModule.builder(context.applicationContext).createAudioDeviceModule()
            }
            audioModule = createdAudioModule
            try {
                createdAudioModule.setNoiseSuppressorEnabled(_aiNoiseSuppression.value)
            } catch (_: Throwable) {}

            val eglCtx = eglBase?.eglBaseContext
            val encoderFactory: VideoEncoderFactory = try {
                if (eglCtx != null) DefaultVideoEncoderFactory(eglCtx, true, true)
                else SoftwareVideoEncoderFactory()
            } catch (_: Throwable) {
                SoftwareVideoEncoderFactory()
            }

            val decoderFactory: VideoDecoderFactory = try {
                if (eglCtx != null) DefaultVideoDecoderFactory(eglCtx)
                else SoftwareVideoDecoderFactory()
            } catch (_: Throwable) {
                SoftwareVideoDecoderFactory()
            }

            peerConnectionFactory = PeerConnectionFactory.builder()
                .setAudioDeviceModule(createdAudioModule)
                .setVideoEncoderFactory(encoderFactory)
                .setVideoDecoderFactory(decoderFactory)
                .createPeerConnectionFactory()
        } catch (e: Throwable) {
            Log.e(TAG, "WebRTC factory initialization error: ${e.message}", e)
        }
    }

    fun toggleAiNoiseSuppression(): Boolean {
        val next = !_aiNoiseSuppression.value
        _aiNoiseSuppression.value = next
        try {
            audioModule?.setNoiseSuppressorEnabled(next)
        } catch (_: Throwable) {}
        return next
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
        } catch (t: Throwable) {
            Log.w(TAG, "changeCaptureFormat ignored: ${t.message}")
        }

        try {
            val sender = videoSender ?: peerConnection?.senders?.firstOrNull { it.track()?.kind() == "video" }
            if (sender != null) {
                val params = sender.parameters
                if (params.encodings != null && params.encodings.isNotEmpty()) {
                    params.encodings.forEach { enc ->
                        enc.maxBitrateBps = tier.maxBitrateBps
                        enc.minBitrateBps = maxOf(80_000, tier.maxBitrateBps / 5)
                        enc.maxFramerate = if (_isScreenSharing.value) minOf(tier.fps, 18) else tier.fps
                    }
                    params.degradationPreference = if (_isScreenSharing.value) {
                        RtpParameters.DegradationPreference.MAINTAIN_RESOLUTION
                    } else {
                        RtpParameters.DegradationPreference.MAINTAIN_FRAMERATE
                    }
                    sender.parameters = params
                }
            }
        } catch (t: Throwable) {
            Log.w(TAG, "RtpSender bitrate cap ignored: ${t.message}")
        }

        if (_isScreenSharing.value) {
            _networkModeLabel.value = "Screen Share • ${tier.shortBadge}"
        } else {
            _networkModeLabel.value = tier.shortBadge
        }
    }

    fun toggleMirror(): Boolean {
        val next = !_isMirrorEnabled.value
        _isMirrorEnabled.value = next
        try {
            if (!_isScreenSharing.value) {
                localRenderer?.setMirror(next && isFrontCamera)
            }
        } catch (_: Throwable) {}
        return next
    }

    private fun createPeerConnection() {
        val factory = peerConnectionFactory ?: return
        try {
            val turnCfg = TurnConfigPreferences(context).load()
            val iceServers = mutableListOf<PeerConnection.IceServer>()

            val customUrl = turnCfg.customTurnUrl.trim()
            if (customUrl.startsWith("turn:", ignoreCase = true) ||
                customUrl.startsWith("turns:", ignoreCase = true) ||
                customUrl.startsWith("stun:", ignoreCase = true)
            ) {
                try {
                    val builder = PeerConnection.IceServer.builder(customUrl)
                    if (turnCfg.username.isNotBlank()) builder.setUsername(turnCfg.username.trim())
                    if (turnCfg.password.isNotBlank()) builder.setPassword(turnCfg.password)
                    iceServers.add(builder.createIceServer())
                } catch (t: Throwable) {
                    Log.w(TAG, "Skipping invalid custom TURN URL: ${t.message}")
                }
            }

            iceServers.addAll(
                listOf(
                    PeerConnection.IceServer.builder("stun:stun.l.google.com:19302").createIceServer(),
                    PeerConnection.IceServer.builder("stun:stun1.l.google.com:19302").createIceServer(),
                    PeerConnection.IceServer.builder("stun:stun2.l.google.com:19302").createIceServer(),
                    PeerConnection.IceServer.builder("stun:stun.cloudflare.com:3478").createIceServer(),
                    PeerConnection.IceServer.builder("turn:openrelay.metered.ca:80")
                        .setUsername("openrelay")
                        .setPassword("openrelay")
                        .createIceServer(),
                    PeerConnection.IceServer.builder("turn:openrelay.metered.ca:443")
                        .setUsername("openrelay")
                        .setPassword("openrelay")
                        .createIceServer(),
                    PeerConnection.IceServer.builder("turn:openrelay.metered.ca:443?transport=tcp")
                        .setUsername("openrelay")
                        .setPassword("openrelay")
                        .createIceServer()
                )
            )

            _networkModeLabel.value = when {
                customUrl.isNotBlank() && turnCfg.relayOnlyMode -> "Custom TURN • Strict"
                customUrl.isNotBlank() -> "Custom TURN • Hybrid"
                turnCfg.relayOnlyMode -> "Cloud Relay • Strict"
                else -> currentTier.shortBadge
            }

            val rtcConfig = PeerConnection.RTCConfiguration(iceServers).apply {
                sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
                bundlePolicy = PeerConnection.BundlePolicy.MAXBUNDLE
                rtcpMuxPolicy = PeerConnection.RtcpMuxPolicy.REQUIRE
                tcpCandidatePolicy = PeerConnection.TcpCandidatePolicy.ENABLED
                enableDscp = true
                continualGatheringPolicy = PeerConnection.ContinualGatheringPolicy.GATHER_CONTINUALLY
                iceTransportsType = if (turnCfg.relayOnlyMode) {
                    PeerConnection.IceTransportsType.RELAY
                } else {
                    PeerConnection.IceTransportsType.ALL
                }
            }

            peerConnection = factory.createPeerConnection(rtcConfig, object : PeerConnection.Observer {
                override fun onSignalingChange(newState: PeerConnection.SignalingState?) {}

                override fun onIceConnectionChange(newState: PeerConnection.IceConnectionState?) {
                    if (disposedFlag.get()) return
                    when (newState) {
                        PeerConnection.IceConnectionState.CHECKING -> _stage.value = WebRtcConnectionStage.CONNECTING
                        PeerConnection.IceConnectionState.CONNECTED,
                        PeerConnection.IceConnectionState.COMPLETED -> {
                            _stage.value = WebRtcConnectionStage.CONNECTED
                            iceRestartAttempts = 0
                        }
                        PeerConnection.IceConnectionState.DISCONNECTED -> {
                            _stage.value = WebRtcConnectionStage.RECONNECTING
                            if (isCallerSide && iceRestartAttempts < 3) {
                                triggerIceRestartInternal(force = false)
                            }
                        }
                        PeerConnection.IceConnectionState.FAILED -> {
                            if (isCallerSide && iceRestartAttempts < 3) {
                                _stage.value = WebRtcConnectionStage.RECONNECTING
                                triggerIceRestartInternal(force = true)
                            } else {
                                _stage.value = WebRtcConnectionStage.DISCONNECTED
                            }
                        }
                        PeerConnection.IceConnectionState.CLOSED -> _stage.value = WebRtcConnectionStage.DISCONNECTED
                        else -> {}
                    }
                }

                override fun onIceConnectionReceivingChange(receiving: Boolean) {}
                override fun onIceGatheringChange(newState: PeerConnection.IceGatheringState?) {}

                override fun onIceCandidate(candidate: IceCandidate?) {
                    if (disposedFlag.get() || candidate == null) return
                    onIceCandidateGenerated(
                        IceCandidateData(
                            senderId = currentUserId,
                            sdpMid = candidate.sdpMid ?: "",
                            sdpMLineIndex = candidate.sdpMLineIndex,
                            sdp = candidate.sdp
                        )
                    )
                }

                override fun onIceCandidatesRemoved(candidates: Array<out IceCandidate>?) {}

                override fun onAddStream(stream: MediaStream?) {
                    val track = stream?.videoTracks?.firstOrNull() ?: return
                    bindRemoteVideoTrack(track)
                }

                override fun onRemoveStream(stream: MediaStream?) {}
                override fun onDataChannel(dataChannel: DataChannel?) {}
                override fun onRenegotiationNeeded() {}

                override fun onTrack(transceiver: RtpTransceiver?) {
                    val track = transceiver?.receiver?.track()
                    if (track is VideoTrack) {
                        bindRemoteVideoTrack(track)
                    }
                }
            })
        } catch (t: Throwable) {
            Log.e(TAG, "createPeerConnection error: ${t.message}", t)
        }
    }

    private fun bindRemoteVideoTrack(track: VideoTrack) {
        if (disposedFlag.get()) return
        remoteVideoTrack = track
        try {
            track.setEnabled(true)
            remoteRenderer?.let { renderer ->
                track.removeSink(renderer)
                track.addSink(renderer)
            }
            _hasRemoteVideo.value = true
        } catch (t: Throwable) {
            Log.w(TAG, "bindRemoteVideoTrack error: ${t.message}")
        }
    }

    fun startLocalMedia(hasAudioPerm: Boolean, hasCameraPerm: Boolean) {
        if (disposedFlag.get()) return
        hasCameraPermCached = hasCameraPerm
        val factory = peerConnectionFactory ?: return
        val pc = peerConnection ?: return

        if (hasAudioPerm && localAudioTrack == null) {
            try {
                val constraints = MediaConstraints().apply {
                    mandatory.add(MediaConstraints.KeyValuePair("googEchoCancellation", "true"))
                    mandatory.add(MediaConstraints.KeyValuePair("googNoiseSuppression", "true"))
                    mandatory.add(MediaConstraints.KeyValuePair("googAutoGainControl", "true"))
                    mandatory.add(MediaConstraints.KeyValuePair("googHighpassFilter", "true"))
                }
                audioSource = factory.createAudioSource(constraints)
                localAudioTrack = factory.createAudioTrack("ARDAMSa0", audioSource).apply {
                    setEnabled(true)
                }
                pc.addTrack(localAudioTrack, listOf("ARDAMS"))
            } catch (t: Throwable) {
                Log.w(TAG, "Audio track init error: ${t.message}")
            }
        }

        if (isVideoCall && hasCameraPerm && localVideoTrack == null && !_isScreenSharing.value) {
            startCameraTrackInternal()
        }
    }

    private fun startCameraTrackInternal() {
        val factory = peerConnectionFactory ?: return
        val pc = peerConnection ?: return
        val eglCtx = eglBase?.eglBaseContext ?: return
        try {
            val capturer = createCameraCapturer(preferFront = isFrontCamera) ?: return
            videoCapturer = capturer
            surfaceTextureHelper = SurfaceTextureHelper.create("CaptureThread", eglCtx)
            if (videoSource == null) {
                videoSource = factory.createVideoSource(false)
            }
            val obs = VirtualBackgroundCapturerObserver(videoSource!!.capturerObserver).also {
                it.setMode(_virtualBgMode.value)
                bgCapturerObserver = it
            }
            capturer.initialize(surfaceTextureHelper, context.applicationContext, obs)
            val started = try {
                capturer.startCapture(currentTier.videoWidth, currentTier.videoHeight, currentTier.fps)
                true
            } catch (t: Throwable) {
                Log.w(TAG, "Primary camera capture failed, retrying 640x480: ${t.message}")
                try {
                    capturer.startCapture(640, 480, 24)
                    true
                } catch (t2: Throwable) {
                    Log.w(TAG, "Fallback 640x480 failed, retrying 320x240: ${t2.message}")
                    try {
                        capturer.startCapture(320, 240, 15)
                        true
                    } catch (t3: Throwable) {
                        Log.e(TAG, "All camera resolutions failed: ${t3.message}")
                        false
                    }
                }
            }
            if (!started) Log.w(TAG, "Proceeding without active local camera frames")
            if (localVideoTrack == null) {
                val track = factory.createVideoTrack("ARDAMSv0", videoSource).apply {
                    setEnabled(true)
                }
                localVideoTrack = track
                localRenderer?.let { renderer ->
                    renderer.setMirror(_isMirrorEnabled.value && isFrontCamera)
                    track.addSink(renderer)
                }
                if (onLocalSnapshotReady != null) {
                    track.addSink(snapshotSink)
                }
                videoSender = pc.addTrack(track, listOf("ARDAMS"))
                applyAdaptiveTier(currentTier)
            }
        } catch (t: Throwable) {
            Log.e(TAG, "startCameraTrackInternal failed: ${t.message}", t)
        }
    }

    fun startScreenShare(mediaProjectionData: Intent): Boolean {
        if (disposedFlag.get()) return false
        val factory = peerConnectionFactory ?: return false
        val pc = peerConnection ?: return false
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
                        stopScreenShare(resumeCamera = isVideoCall && hasCameraPermCached)
                    }
                }
            )
            screenCapturer = capturer
            screenTextureHelper = SurfaceTextureHelper.create("ScreenCaptureThread", eglCtx)
            val scrSource = factory.createVideoSource(true)
            capturer.initialize(screenTextureHelper, context.applicationContext, scrSource.capturerObserver)
            capturer.startCapture(720, 1280, minOf(currentTier.fps, 18))

            val newTrack = factory.createVideoTrack("ARDAMSvScreen", scrSource).apply {
                setEnabled(true)
            }
            val oldTrack = localVideoTrack
            if (oldTrack != null) {
                try {
                    localRenderer?.let { oldTrack.removeSink(it) }
                    oldTrack.removeSink(snapshotSink)
                } catch (_: Throwable) {}
            }
            localVideoTrack = newTrack
            localRenderer?.let { renderer ->
                renderer.setMirror(false)
                newTrack.addSink(renderer)
            }
            if (onLocalSnapshotReady != null) {
                newTrack.addSink(snapshotSink)
            }

            if (videoSender != null) {
                videoSender?.setTrack(newTrack, true)
            } else {
                videoSender = pc.addTrack(newTrack, listOf("ARDAMS"))
            }

            try { oldTrack?.dispose() } catch (_: Throwable) {}
            try { videoSource?.dispose() } catch (_: Throwable) {}
            videoSource = scrSource

            _isScreenSharing.value = true
            _networkModeLabel.value = "Screen Share • ${currentTier.shortBadge}"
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

        if (disposedFlag.get()) return
        val factory = peerConnectionFactory
        val eglCtx = eglBase?.eglBaseContext
        if (resumeCamera && factory != null && eglCtx != null && isVideoCall) {
            try {
                val capturer = createCameraCapturer(preferFront = isFrontCamera)
                if (capturer != null) {
                    videoCapturer = capturer
                    surfaceTextureHelper = SurfaceTextureHelper.create("CaptureThread", eglCtx)
                    val camSource = factory.createVideoSource(false)
                    val obs = VirtualBackgroundCapturerObserver(camSource.capturerObserver).also {
                        it.setMode(_virtualBgMode.value)
                        bgCapturerObserver = it
                    }
                    capturer.initialize(surfaceTextureHelper, context.applicationContext, obs)
                    capturer.startCapture(currentTier.videoWidth, currentTier.videoHeight, currentTier.fps)
                    val camTrack = factory.createVideoTrack("ARDAMSv0", camSource).apply { setEnabled(true) }

                    val oldTrack = localVideoTrack
                    if (oldTrack != null) {
                        try {
                            localRenderer?.let { oldTrack.removeSink(it) }
                            oldTrack.removeSink(snapshotSink)
                        } catch (_: Throwable) {}
                    }
                    localVideoTrack = camTrack
                    localRenderer?.let { renderer ->
                        renderer.setMirror(_isMirrorEnabled.value && isFrontCamera)
                        camTrack.addSink(renderer)
                    }
                    if (onLocalSnapshotReady != null) {
                        camTrack.addSink(snapshotSink)
                    }
                    videoSender?.setTrack(camTrack, true)
                    try { oldTrack?.dispose() } catch (_: Throwable) {}
                    try { videoSource?.dispose() } catch (_: Throwable) {}
                    videoSource = camSource
                }
            } catch (t: Throwable) {
                Log.w(TAG, "Failed to resume camera after screen share: ${t.message}")
            }
        }
        _networkModeLabel.value = currentTier.shortBadge
    }

    private fun processFailSafeSnapshot(frame: VideoFrame) {
        if (disposedFlag.get()) return
        try {
            val buffer = frame.buffer
            val i420 = buffer.toI420() ?: return
            try {
                val nv21 = i420ToNv21(i420) ?: return
                val yuvImage = YuvImage(nv21, ImageFormat.NV21, i420.width, i420.height, null)
                val out = ByteArrayOutputStream()
                yuvImage.compressToJpeg(Rect(0, 0, i420.width, i420.height), currentTier.jpegQuality, out)
                val bytes = out.toByteArray()
                if (bytes.isNotEmpty() && bytes.size < 65_000) {
                    val base64 = Base64.encodeToString(bytes, Base64.NO_WRAP)
                    onLocalSnapshotReady?.invoke(base64)
                }
            } finally {
                i420.release()
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Fail-safe snapshot capture error: ${t.message}")
        }
    }

    private fun i420ToNv21(i420: VideoFrame.I420Buffer): ByteArray? {
        val width = i420.width
        val height = i420.height
        if (width <= 0 || height <= 0) return null
        val yBuffer = i420.dataY
        val uBuffer = i420.dataU
        val vBuffer = i420.dataV
        val yStride = i420.strideY
        val uStride = i420.strideU
        val vStride = i420.strideV
        if (yStride < width) return null

        val chromaHeight = (height + 1) / 2
        val chromaWidth = (width + 1) / 2
        val neededLen = width * height + chromaWidth * chromaHeight * 2
        val nv21 = ByteArray(neededLen)

        var pos = 0
        for (row in 0 until height) {
            val rowOff = row * yStride
            if (rowOff + width > yBuffer.limit()) return null
            yBuffer.position(rowOff)
            yBuffer.get(nv21, pos, width)
            pos += width
        }

        for (row in 0 until chromaHeight) {
            val vRow = row * vStride
            val uRow = row * uStride
            if (vRow + chromaWidth > vBuffer.limit() || uRow + chromaWidth > uBuffer.limit()) return null
            for (col in 0 until chromaWidth) {
                nv21[pos++] = vBuffer.get(vRow + col)
                nv21[pos++] = uBuffer.get(uRow + col)
            }
        }
        return nv21
    }

    private fun createCameraCapturer(preferFront: Boolean): CameraVideoCapturer? {
        val enumerator: CameraEnumerator = try {
            if (Camera2Enumerator.isSupported(context.applicationContext)) {
                Camera2Enumerator(context.applicationContext)
            } else {
                Camera1Enumerator(true)
            }
        } catch (e: Throwable) {
            Log.w(TAG, "Camera2 check failed, falling back to Camera1: ${e.message}")
            Camera1Enumerator(true)
        }
        val devices = enumerator.deviceNames
        if (devices.isEmpty()) return null
        val preferred = devices.firstOrNull {
            if (preferFront) enumerator.isFrontFacing(it) else enumerator.isBackFacing(it)
        } ?: devices.firstOrNull()
        return preferred?.let { name ->
            isFrontCamera = enumerator.isFrontFacing(name)
            enumerator.createCapturer(name, null)
        }
    }

    fun attachLocalRenderer(renderer: SurfaceViewRenderer) {
        if (disposedFlag.get()) return
        val eglCtx = eglBase?.eglBaseContext ?: return
        if (localRenderer === renderer) return
        val old = localRenderer
        if (old != null && old !== renderer) {
            try {
                localVideoTrack?.removeSink(old)
                initializedRenderers.remove(old)
                old.release()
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
            renderer.setZOrderMediaOverlay(true)
            renderer.setMirror(!_isScreenSharing.value && _isMirrorEnabled.value && isFrontCamera)
            localVideoTrack?.addSink(renderer)
        } catch (t: Throwable) {
            Log.w(TAG, "attachLocalRenderer error: ${t.message}")
        }
    }

    fun attachRemoteRenderer(renderer: SurfaceViewRenderer) {
        if (disposedFlag.get()) return
        val eglCtx = eglBase?.eglBaseContext ?: return
        if (remoteRenderer === renderer) return
        val old = remoteRenderer
        if (old != null && old !== renderer) {
            try {
                remoteVideoTrack?.removeSink(old)
                initializedRenderers.remove(old)
                old.release()
            } catch (_: Throwable) {}
        }
        remoteRenderer = renderer
        try {
            if (!initializedRenderers.contains(renderer)) {
                renderer.init(eglCtx, null)
                initializedRenderers.add(renderer)
            }
            renderer.setScalingType(RendererCommon.ScalingType.SCALE_ASPECT_FILL)
            renderer.setEnableHardwareScaler(true)
            renderer.setMirror(false)
            remoteVideoTrack?.addSink(renderer)
        } catch (t: Throwable) {
            Log.w(TAG, "attachRemoteRenderer error: ${t.message}")
        }
    }

    fun createAndSendOffer() {
        if (disposedFlag.get() || offerSent) return
        val pc = peerConnection ?: return
        isCallerSide = true
        offerSent = true
        _stage.value = WebRtcConnectionStage.RINGING

        val constraints = MediaConstraints().apply {
            mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveAudio", "true"))
            mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveVideo", if (isVideoCall) "true" else "false"))
        }

        pc.createOffer(object : SimpleSdpObserver() {
            override fun onCreateSuccess(desc: SessionDescription?) {
                if (disposedFlag.get() || desc == null) return
                val tuned = SessionDescription(
                    desc.type,
                    CallQualityHelper.tuneOpusSdpForSmoothVoice(desc.description)
                )
                pc.setLocalDescription(object : SimpleSdpObserver() {
                    override fun onSetSuccess() {
                        if (!disposedFlag.get()) onLocalOfferReady(tuned.description)
                    }
                }, tuned)
            }
        }, constraints)
    }

    fun manualReconnect() {
        if (disposedFlag.get()) return
        iceRestartAttempts = 0
        triggerIceRestartInternal(force = true)
    }

    private fun triggerIceRestartInternal(force: Boolean) {
        if (disposedFlag.get()) return
        val pc = peerConnection ?: return
        val now = System.currentTimeMillis()
        if (!force && now - lastIceRestartMs < 8_000L) return
        lastIceRestartMs = now
        iceRestartAttempts += 1
        _stage.value = WebRtcConnectionStage.RECONNECTING
        try {
            val constraints = MediaConstraints().apply {
                mandatory.add(MediaConstraints.KeyValuePair("IceRestart", "true"))
                mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveAudio", "true"))
                mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveVideo", if (isVideoCall) "true" else "false"))
            }
            pc.createOffer(object : SimpleSdpObserver() {
                override fun onCreateSuccess(desc: SessionDescription?) {
                    if (disposedFlag.get() || desc == null) return
                    val tuned = SessionDescription(
                        desc.type,
                        CallQualityHelper.tuneOpusSdpForSmoothVoice(desc.description)
                    )
                    pc.setLocalDescription(object : SimpleSdpObserver() {
                        override fun onSetSuccess() {
                            if (!disposedFlag.get()) onLocalOfferReady(tuned.description)
                        }
                    }, tuned)
                }
            }, constraints)
        } catch (t: Throwable) {
            Log.w(TAG, "ICE restart failed: ${t.message}")
        }
    }

    fun pollQualityStats() {
        if (disposedFlag.get()) return
        val pc = peerConnection ?: return
        try {
            pc.getStats { report ->
                if (disposedFlag.get() || report == null) return@getStats
                var rttMs = -1
                var bytesSentNow = 0L
                var videoW = 0
                var videoH = 0
                var fps = 0
                var packetsLostNow = 0L
                var packetsRecvNow = 0L
                var codecName = "Opus"

                val statsMap = report.statsMap
                statsMap.values.forEach { stat ->
                    val m = stat.members
                    when (stat.type) {
                        "candidate-pair" -> {
                            val state = m["state"] as? String
                            val nominated = (m["nominated"] as? Boolean) == true
                            if (state == "succeeded" || nominated) {
                                val rttSec = (m["currentRoundTripTime"] as? Number)?.toDouble()
                                if (rttSec != null && rttSec >= 0.0) {
                                    rttMs = (rttSec * 1000.0).toInt()
                                }
                            }
                        }
                        "outbound-rtp" -> {
                            val kind = (m["kind"] ?: m["mediaType"]) as? String
                            val bs = (m["bytesSent"] as? Number)?.toLong() ?: 0L
                            bytesSentNow += bs
                            if (kind == "video") {
                                (m["frameWidth"] as? Number)?.toInt()?.let { if (it > 0) videoW = it }
                                (m["frameHeight"] as? Number)?.toInt()?.let { if (it > 0) videoH = it }
                                (m["framesPerSecond"] as? Number)?.toInt()?.let { if (it > 0) fps = it }
                            }
                        }
                        "inbound-rtp" -> {
                            packetsLostNow += (m["packetsLost"] as? Number)?.toLong() ?: 0L
                            packetsRecvNow += (m["packetsReceived"] as? Number)?.toLong() ?: 0L
                        }
                        "codec" -> {
                            val mime = (m["mimeType"] as? String).orEmpty()
                            if (mime.contains("h264", true)) codecName = "H.264"
                            else if (mime.contains("vp9", true)) codecName = "VP9"
                            else if (mime.contains("vp8", true) && codecName == "Opus") codecName = "VP8"
                        }
                    }
                }

                val nowMs = System.currentTimeMillis()
                var bitrateKbps = 0
                if (lastStatsTimeMs > 0 && nowMs > lastStatsTimeMs && bytesSentNow >= lastBytesSent) {
                    val deltaBytes = bytesSentNow - lastBytesSent
                    val deltaSec = (nowMs - lastStatsTimeMs) / 1000.0
                    bitrateKbps = ((deltaBytes * 8.0) / deltaSec / 1000.0).toInt()
                }
                lastBytesSent = bytesSentNow
                lastStatsTimeMs = nowMs

                val totalNow = packetsLostNow + packetsRecvNow
                val deltaLost = (packetsLostNow - lastPacketsLost).coerceAtLeast(0L)
                val deltaTotal = (totalNow - lastPacketsTotal).coerceAtLeast(0L)
                val lossPct = if (deltaTotal > 0) (deltaLost.toDouble() / deltaTotal.toDouble()) * 100.0 else 0.0
                lastPacketsLost = packetsLostNow
                lastPacketsTotal = totalNow

                val bars = CallQualityHelper.classifySignalBars(rttMs, lossPct)
                _qualityStats.value = CallQualityStats(
                    rttMs = rttMs,
                    packetLossPercent = lossPct,
                    videoWidth = videoW,
                    videoHeight = videoH,
                    fps = fps,
                    bitrateKbps = bitrateKbps,
                    signalBars = bars,
                    codec = codecName,
                    qualityLabel = CallQualityHelper.classifyQualityLabel(bars)
                )
            }
        } catch (t: Throwable) {
            Log.w(TAG, "pollQualityStats skipped: ${t.message}")
        }
    }

    fun handleIncomingOfferAndCreateAnswer(offerSdp: String) {
        if (disposedFlag.get() || offerSdp.isBlank()) return
        val pc = peerConnection ?: return
        // Skip duplicate offers, while allowing fresh ICE-restart offers even after initial answer
        if (offerSdp == lastAppliedOfferSdp) return
        val isIceRestartOffer = answerSent && offerSdp.contains("ice-ufrag")
        if (answerSent && !isIceRestartOffer) return
        lastAppliedOfferSdp = offerSdp
        answerSent = true
        _stage.value = if (isIceRestartOffer) WebRtcConnectionStage.RECONNECTING else WebRtcConnectionStage.CONNECTING

        val remoteDesc = SessionDescription(SessionDescription.Type.OFFER, offerSdp)
        pc.setRemoteDescription(object : SimpleSdpObserver() {
            override fun onSetSuccess() {
                if (disposedFlag.get()) return
                remoteDescriptionSet = true
                flushPendingIceCandidates()
                val constraints = MediaConstraints().apply {
                    mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveAudio", "true"))
                    mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveVideo", if (isVideoCall) "true" else "false"))
                }
                pc.createAnswer(object : SimpleSdpObserver() {
                    override fun onCreateSuccess(answerDesc: SessionDescription?) {
                        if (disposedFlag.get() || answerDesc == null) return
                        val tuned = SessionDescription(
                            answerDesc.type,
                            CallQualityHelper.tuneOpusSdpForSmoothVoice(answerDesc.description)
                        )
                        pc.setLocalDescription(object : SimpleSdpObserver() {
                            override fun onSetSuccess() {
                                if (!disposedFlag.get()) onLocalAnswerReady(tuned.description)
                            }
                        }, tuned)
                    }
                }, constraints)
            }
        }, remoteDesc)
    }

    fun handleRemoteAnswer(answerSdp: String) {
        if (disposedFlag.get() || answerSdp.isBlank()) return
        if (answerSdp == lastAppliedAnswerSdp) return
        if (remoteDescriptionSet && _stage.value != WebRtcConnectionStage.RECONNECTING) return
        val pc = peerConnection ?: return
        lastAppliedAnswerSdp = answerSdp
        _stage.value = WebRtcConnectionStage.CONNECTING

        val remoteDesc = SessionDescription(SessionDescription.Type.ANSWER, answerSdp)
        pc.setRemoteDescription(object : SimpleSdpObserver() {
            override fun onSetSuccess() {
                if (disposedFlag.get()) return
                remoteDescriptionSet = true
                flushPendingIceCandidates()
            }
        }, remoteDesc)
    }

    fun addRemoteIceCandidates(candidates: List<IceCandidateData>) {
        if (disposedFlag.get()) return
        for (item in candidates) {
            if (item.senderId == currentUserId || item.sdp.isBlank()) continue
            val key = item.id.ifBlank { "${item.sdpMid}:${item.sdpMLineIndex}:${item.sdp.hashCode()}" }
            if (!appliedRemoteCandidateIds.add(key)) continue

            val candidate = IceCandidate(item.sdpMid, item.sdpMLineIndex, item.sdp)
            if (remoteDescriptionSet) {
                try { peerConnection?.addIceCandidate(candidate) } catch (_: Throwable) {}
            } else {
                pendingIceCandidates.add(candidate)
            }
        }
    }

    fun addCandidateFromRaw(raw: String, senderId: String) {
        if (disposedFlag.get() || raw.isBlank() || senderId == currentUserId) return
        val parts = raw.split("###", limit = 3)
        if (parts.size == 3) {
            val mid = parts[0]
            val index = parts[1].toIntOrNull() ?: 0
            val sdp = parts[2]
            addRemoteIceCandidates(
                listOf(
                    IceCandidateData(
                        id = "${mid}_${index}_${sdp.hashCode()}",
                        senderId = senderId,
                        sdpMid = mid,
                        sdpMLineIndex = index,
                        sdp = sdp
                    )
                )
            )
        }
    }

    private fun flushPendingIceCandidates() {
        val pc = peerConnection ?: return
        pendingIceCandidates.forEach {
            try { pc.addIceCandidate(it) } catch (_: Throwable) {}
        }
        pendingIceCandidates.clear()
    }

    fun setMicMuted(muted: Boolean) {
        try { localAudioTrack?.setEnabled(!muted) } catch (_: Throwable) {}
    }

    fun setVideoEnabled(enabled: Boolean) {
        try { localVideoTrack?.setEnabled(enabled) } catch (_: Throwable) {}
    }

    fun switchCamera() {
        if (_isScreenSharing.value || disposedFlag.get()) return
        try {
            videoCapturer?.switchCamera(object : CameraVideoCapturer.CameraSwitchHandler {
                override fun onCameraSwitchDone(isFront: Boolean) {
                    isFrontCamera = isFront
                    try {
                        localRenderer?.setMirror(_isMirrorEnabled.value && isFront)
                    } catch (_: Throwable) {}
                }

                override fun onCameraSwitchError(errorDescription: String?) {}
            })
        } catch (_: Throwable) {}
    }

    fun dispose() {
        if (!disposedFlag.compareAndSet(false, true)) return
        synchronized(disposeLock) {
            _stage.value = WebRtcConnectionStage.DISCONNECTED
            try {
                localRenderer?.let { localVideoTrack?.removeSink(it) }
                remoteRenderer?.let { remoteVideoTrack?.removeSink(it) }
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
            } catch (_: Throwable) {}
            try {
                localAudioTrack?.dispose()
                localVideoTrack?.dispose()
                audioSource?.dispose()
                videoSource?.dispose()
            } catch (_: Throwable) {}
            try {
                localRenderer?.release()
                remoteRenderer?.release()
            } catch (_: Throwable) {}
            try {
                peerConnection?.close()
                peerConnection?.dispose()
                peerConnectionFactory?.dispose()
                audioModule?.release()
                eglBase?.release()
            } catch (_: Throwable) {}
        }
    }

    private open class SimpleSdpObserver : SdpObserver {
        override fun onCreateSuccess(desc: SessionDescription?) {}
        override fun onSetSuccess() {}
        override fun onCreateFailure(error: String?) {
            Log.w(TAG, "SDP create failure: $error")
        }
        override fun onSetFailure(error: String?) {
            Log.w(TAG, "SDP set failure: $error")
        }
    }
}
