package com.example.call

import android.content.Context
import android.graphics.ImageFormat
import android.graphics.Rect
import android.graphics.YuvImage
import android.util.Base64
import android.util.Log
import com.example.data.TurnConfigPreferences
import com.example.model.IceCandidateData
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.webrtc.*
import org.webrtc.audio.JavaAudioDeviceModule
import java.io.ByteArrayOutputStream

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
    private val onLocalSnapshotReady: ((String) -> Unit)? = null
) {
    companion object {
        private const val TAG = "WebRtcCallManager"

        @Volatile
        private var factoryInitialized = false
    }

    val eglBase: EglBase = EglBase.create()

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

    private var peerConnectionFactory: PeerConnectionFactory? = null
    private var peerConnection: PeerConnection? = null
    private var audioSource: AudioSource? = null
    private var localAudioTrack: AudioTrack? = null
    private var videoSource: VideoSource? = null
    private var localVideoTrack: VideoTrack? = null
    private var remoteVideoTrack: VideoTrack? = null
    private var videoCapturer: CameraVideoCapturer? = null
    private var surfaceTextureHelper: SurfaceTextureHelper? = null

    private var localRenderer: SurfaceViewRenderer? = null
    private var remoteRenderer: SurfaceViewRenderer? = null
    private val initializedRenderers = java.util.Collections.newSetFromMap(java.util.WeakHashMap<SurfaceViewRenderer, Boolean>())

    private val pendingIceCandidates = mutableListOf<IceCandidate>()
    private val appliedRemoteCandidateIds = mutableSetOf<String>()

    private var isDisposed = false
    private var remoteDescriptionSet = false
    private var offerSent = false
    private var answerSent = false
    private var isFrontCamera = true

    private var lastSnapshotTimestamp = 0L
    private val snapshotIntervalMs = 2500L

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

            val audioModule = try {
                JavaAudioDeviceModule.builder(context.applicationContext)
                    .setUseHardwareAcousticEchoCanceler(true)
                    .setUseHardwareNoiseSuppressor(true)
                    .createAudioDeviceModule()
            } catch (_: Throwable) {
                JavaAudioDeviceModule.builder(context.applicationContext).createAudioDeviceModule()
            }

            val encoderFactory: VideoEncoderFactory = try {
                DefaultVideoEncoderFactory(eglBase.eglBaseContext, true, true)
            } catch (_: Throwable) {
                SoftwareVideoEncoderFactory()
            }

            val decoderFactory: VideoDecoderFactory = try {
                DefaultVideoDecoderFactory(eglBase.eglBaseContext)
            } catch (_: Throwable) {
                SoftwareVideoDecoderFactory()
            }

            peerConnectionFactory = PeerConnectionFactory.builder()
                .setAudioDeviceModule(audioModule)
                .setVideoEncoderFactory(encoderFactory)
                .setVideoDecoderFactory(decoderFactory)
                .createPeerConnectionFactory()

            audioModule.release()
        } catch (e: Throwable) {
            Log.e(TAG, "WebRTC factory initialization error: ${e.message}", e)
        }
    }

    fun toggleDataSaver(): Boolean {
        val next = !_isDataSaver.value
        _isDataSaver.value = next
        try {
            if (next) {
                videoCapturer?.changeCaptureFormat(320, 240, 15)
                _networkModeLabel.value = "Data Saver • 240p Low Data"
            } else {
                videoCapturer?.changeCaptureFormat(480, 360, 24)
                _networkModeLabel.value = "HD WebRTC • Auto ICE"
            }
        } catch (_: Exception) {}
        return next
    }

    fun setScreenSharing(active: Boolean) {
        _isScreenSharing.value = active
        if (active) {
            _networkModeLabel.value = "Screen Share Active • Live"
        } else {
            _networkModeLabel.value = if (_isDataSaver.value) "Data Saver • Low Data" else "HD WebRTC • Auto ICE"
        }
    }

    private fun createPeerConnection() {
        val factory = peerConnectionFactory ?: return
        val turnCfg = TurnConfigPreferences(context).load()
        val iceServers = mutableListOf<PeerConnection.IceServer>()

        if (turnCfg.customTurnUrl.isNotBlank()) {
            val builder = PeerConnection.IceServer.builder(turnCfg.customTurnUrl.trim())
            if (turnCfg.username.isNotBlank()) builder.setUsername(turnCfg.username.trim())
            if (turnCfg.password.isNotBlank()) builder.setPassword(turnCfg.password)
            iceServers.add(builder.createIceServer())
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
            turnCfg.customTurnUrl.isNotBlank() && turnCfg.relayOnlyMode -> "Custom TURN • Strict"
            turnCfg.customTurnUrl.isNotBlank() -> "Custom TURN • Hybrid"
            turnCfg.relayOnlyMode -> "Cloud Relay • Strict"
            else -> "HD WebRTC • Auto ICE"
        }

        val rtcConfig = PeerConnection.RTCConfiguration(iceServers).apply {
            sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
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
                when (newState) {
                    PeerConnection.IceConnectionState.CHECKING -> {
                        _stage.value = WebRtcConnectionStage.CONNECTING
                    }
                    PeerConnection.IceConnectionState.CONNECTED,
                    PeerConnection.IceConnectionState.COMPLETED -> {
                        _stage.value = WebRtcConnectionStage.CONNECTED
                    }
                    PeerConnection.IceConnectionState.DISCONNECTED -> {
                        _stage.value = WebRtcConnectionStage.RECONNECTING
                    }
                    PeerConnection.IceConnectionState.FAILED,
                    PeerConnection.IceConnectionState.CLOSED -> {
                        _stage.value = WebRtcConnectionStage.DISCONNECTED
                    }
                    else -> {}
                }
            }

            override fun onIceConnectionReceivingChange(receiving: Boolean) {}

            override fun onIceGatheringChange(newState: PeerConnection.IceGatheringState?) {}

            override fun onIceCandidate(candidate: IceCandidate?) {
                candidate ?: return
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
    }

    private fun bindRemoteVideoTrack(track: VideoTrack) {
        if (isDisposed) return
        remoteVideoTrack = track
        track.setEnabled(true)
        remoteRenderer?.let { renderer ->
            try {
                track.removeSink(renderer)
                track.addSink(renderer)
            } catch (_: Exception) {}
        }
        _hasRemoteVideo.value = true
    }

    fun startLocalMedia(hasAudioPerm: Boolean, hasCameraPerm: Boolean) {
        if (isDisposed) return
        val factory = peerConnectionFactory ?: return
        val pc = peerConnection ?: return

        if (hasAudioPerm && localAudioTrack == null) {
            val constraints = MediaConstraints().apply {
                mandatory.add(MediaConstraints.KeyValuePair("googEchoCancellation", "true"))
                mandatory.add(MediaConstraints.KeyValuePair("googNoiseSuppression", "true"))
                mandatory.add(MediaConstraints.KeyValuePair("googAutoGainControl", "true"))
            }
            audioSource = factory.createAudioSource(constraints)
            localAudioTrack = factory.createAudioTrack("ARDAMSa0", audioSource).apply {
                setEnabled(true)
            }
            pc.addTrack(localAudioTrack, listOf("ARDAMS"))
        }

        if (isVideoCall && hasCameraPerm && localVideoTrack == null) {
            val capturer = createCameraCapturer(preferFront = true)
            if (capturer != null) {
                videoCapturer = capturer
                surfaceTextureHelper = SurfaceTextureHelper.create("CaptureThread", eglBase.eglBaseContext)
                videoSource = factory.createVideoSource(capturer.isScreencast)
                capturer.initialize(surfaceTextureHelper, context.applicationContext, videoSource!!.capturerObserver)
                try {
                    capturer.startCapture(480, 360, 24)
                } catch (e: Exception) {
                    Log.w(TAG, "Camera startCapture failed: ${e.message}")
                }
                localVideoTrack = factory.createVideoTrack("ARDAMSv0", videoSource).apply {
                    setEnabled(true)
                }
                localRenderer?.let { renderer ->
                    localVideoTrack?.addSink(renderer)
                }

                // Add snapshot generator sink to periodically extract fail-safe camera frame
                if (onLocalSnapshotReady != null) {
                    localVideoTrack?.addSink(object : VideoSink {
                        override fun onFrame(frame: VideoFrame) {
                            val now = System.currentTimeMillis()
                            if (now - lastSnapshotTimestamp > snapshotIntervalMs) {
                                lastSnapshotTimestamp = now
                                processFailSafeSnapshot(frame)
                            }
                        }
                    })
                }

                pc.addTrack(localVideoTrack, listOf("ARDAMS"))
            }
        }
    }

    private fun processFailSafeSnapshot(frame: VideoFrame) {
        try {
            val buffer = frame.buffer
            val i420 = buffer.toI420() ?: return
            try {
                val nv21 = i420ToNv21(i420)
                val yuvImage = YuvImage(nv21, ImageFormat.NV21, i420.width, i420.height, null)
                val out = ByteArrayOutputStream()
                yuvImage.compressToJpeg(Rect(0, 0, i420.width, i420.height), 45, out)
                val bytes = out.toByteArray()
                if (bytes.isNotEmpty() && bytes.size < 60_000) {
                    val base64 = Base64.encodeToString(bytes, Base64.NO_WRAP)
                    onLocalSnapshotReady?.invoke(base64)
                }
            } finally {
                i420.release()
            }
        } catch (e: Exception) {
            Log.w(TAG, "Fail-safe snapshot capture error: ${e.message}")
        }
    }

    private fun i420ToNv21(i420: VideoFrame.I420Buffer): ByteArray {
        val width = i420.width
        val height = i420.height
        val nv21 = ByteArray(width * height * 3 / 2)
        val yBuffer = i420.dataY
        val uBuffer = i420.dataU
        val vBuffer = i420.dataV
        val yStride = i420.strideY
        val uStride = i420.strideU
        val vStride = i420.strideV

        var pos = 0
        for (row in 0 until height) {
            yBuffer.position(row * yStride)
            yBuffer.get(nv21, pos, width)
            pos += width
        }

        val chromaHeight = (height + 1) / 2
        val chromaWidth = (width + 1) / 2
        for (row in 0 until chromaHeight) {
            for (col in 0 until chromaWidth) {
                val vVal = vBuffer.get(row * vStride + col)
                val uVal = uBuffer.get(row * uStride + col)
                nv21[pos++] = vVal
                nv21[pos++] = uVal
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
        } catch (e: Exception) {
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
        if (isDisposed) return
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
                renderer.init(eglBase.eglBaseContext, null)
                initializedRenderers.add(renderer)
            }
            renderer.setScalingType(RendererCommon.ScalingType.SCALE_ASPECT_FILL)
            renderer.setEnableHardwareScaler(true)
            renderer.setZOrderMediaOverlay(true)
            renderer.setMirror(isFrontCamera)
            localVideoTrack?.addSink(renderer)
        } catch (e: Throwable) {
            Log.w(TAG, "attachLocalRenderer error: ${e.message}")
        }
    }

    fun attachRemoteRenderer(renderer: SurfaceViewRenderer) {
        if (isDisposed) return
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
                renderer.init(eglBase.eglBaseContext, null)
                initializedRenderers.add(renderer)
            }
            renderer.setScalingType(RendererCommon.ScalingType.SCALE_ASPECT_FILL)
            renderer.setEnableHardwareScaler(true)
            renderer.setMirror(false)
            remoteVideoTrack?.addSink(renderer)
        } catch (e: Throwable) {
            Log.w(TAG, "attachRemoteRenderer error: ${e.message}")
        }
    }

    fun createAndSendOffer() {
        if (isDisposed || offerSent) return
        val pc = peerConnection ?: return
        offerSent = true
        _stage.value = WebRtcConnectionStage.RINGING

        val constraints = MediaConstraints().apply {
            mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveAudio", "true"))
            mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveVideo", if (isVideoCall) "true" else "false"))
        }

        pc.createOffer(object : SimpleSdpObserver() {
            override fun onCreateSuccess(desc: SessionDescription?) {
                desc ?: return
                pc.setLocalDescription(object : SimpleSdpObserver() {
                    override fun onSetSuccess() {
                        onLocalOfferReady(desc.description)
                    }
                }, desc)
            }
        }, constraints)
    }

    fun handleIncomingOfferAndCreateAnswer(offerSdp: String) {
        if (isDisposed || offerSdp.isBlank() || answerSent) return
        val pc = peerConnection ?: return
        answerSent = true
        _stage.value = WebRtcConnectionStage.CONNECTING

        val remoteDesc = SessionDescription(SessionDescription.Type.OFFER, offerSdp)
        pc.setRemoteDescription(object : SimpleSdpObserver() {
            override fun onSetSuccess() {
                remoteDescriptionSet = true
                flushPendingIceCandidates()
                val constraints = MediaConstraints().apply {
                    mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveAudio", "true"))
                    mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveVideo", if (isVideoCall) "true" else "false"))
                }
                pc.createAnswer(object : SimpleSdpObserver() {
                    override fun onCreateSuccess(answerDesc: SessionDescription?) {
                        answerDesc ?: return
                        pc.setLocalDescription(object : SimpleSdpObserver() {
                            override fun onSetSuccess() {
                                onLocalAnswerReady(answerDesc.description)
                            }
                        }, answerDesc)
                    }
                }, constraints)
            }
        }, remoteDesc)
    }

    fun handleRemoteAnswer(answerSdp: String) {
        if (isDisposed || answerSdp.isBlank() || remoteDescriptionSet) return
        val pc = peerConnection ?: return
        _stage.value = WebRtcConnectionStage.CONNECTING

        val remoteDesc = SessionDescription(SessionDescription.Type.ANSWER, answerSdp)
        pc.setRemoteDescription(object : SimpleSdpObserver() {
            override fun onSetSuccess() {
                remoteDescriptionSet = true
                flushPendingIceCandidates()
            }
        }, remoteDesc)
    }

    fun addRemoteIceCandidates(candidates: List<IceCandidateData>) {
        if (isDisposed) return
        for (item in candidates) {
            if (item.senderId == currentUserId || item.sdp.isBlank()) continue
            val key = item.id.ifBlank { "${item.sdpMid}:${item.sdpMLineIndex}:${item.sdp.hashCode()}" }
            if (!appliedRemoteCandidateIds.add(key)) continue

            val candidate = IceCandidate(item.sdpMid, item.sdpMLineIndex, item.sdp)
            if (remoteDescriptionSet) {
                peerConnection?.addIceCandidate(candidate)
            } else {
                pendingIceCandidates.add(candidate)
            }
        }
    }

    fun addCandidateFromRaw(raw: String, senderId: String) {
        if (isDisposed || raw.isBlank() || senderId == currentUserId) return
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
        pendingIceCandidates.forEach { pc.addIceCandidate(it) }
        pendingIceCandidates.clear()
    }

    fun setMicMuted(muted: Boolean) {
        localAudioTrack?.setEnabled(!muted)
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

            override fun onCameraSwitchError(errorDescription: String?) {}
        })
    }

    fun dispose() {
        if (isDisposed) return
        isDisposed = true
        _stage.value = WebRtcConnectionStage.DISCONNECTED
        try {
            localRenderer?.let { localVideoTrack?.removeSink(it) }
            remoteRenderer?.let { remoteVideoTrack?.removeSink(it) }
        } catch (_: Exception) {}
        try {
            videoCapturer?.stopCapture()
        } catch (_: Exception) {}
        try {
            videoCapturer?.dispose()
        } catch (_: Exception) {}
        try {
            surfaceTextureHelper?.dispose()
        } catch (_: Exception) {}
        try {
            localAudioTrack?.dispose()
            localVideoTrack?.dispose()
            audioSource?.dispose()
            videoSource?.dispose()
        } catch (_: Exception) {}
        try {
            localRenderer?.release()
            remoteRenderer?.release()
        } catch (_: Exception) {}
        try {
            peerConnection?.close()
            peerConnection?.dispose()
            peerConnectionFactory?.dispose()
            eglBase.release()
        } catch (_: Exception) {}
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
