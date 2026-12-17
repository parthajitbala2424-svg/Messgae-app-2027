package com.example.call

import android.content.Context
import android.util.Log
import com.example.model.IceCandidateData
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.webrtc.*
import org.webrtc.audio.JavaAudioDeviceModule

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
    private val onIceCandidateGenerated: (IceCandidateData) -> Unit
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

    private val pendingIceCandidates = mutableListOf<IceCandidate>()
    private val appliedRemoteCandidateIds = mutableSetOf<String>()

    private var isDisposed = false
    private var remoteDescriptionSet = false
    private var offerSent = false
    private var answerSent = false
    private var isFrontCamera = true

    init {
        initFactory()
        createPeerConnection()
    }

    private fun initFactory() {
        if (!factoryInitialized) {
            val initOptions = PeerConnectionFactory.InitializationOptions.builder(context.applicationContext)
                .setEnableInternalTracer(false)
                .createInitializationOptions()
            PeerConnectionFactory.initialize(initOptions)
            factoryInitialized = true
        }

        val audioModule = JavaAudioDeviceModule.builder(context.applicationContext)
            .setUseHardwareAcousticEchoCanceler(true)
            .setUseHardwareNoiseSuppressor(true)
            .createAudioDeviceModule()

        peerConnectionFactory = PeerConnectionFactory.builder()
            .setAudioDeviceModule(audioModule)
            .setVideoEncoderFactory(DefaultVideoEncoderFactory(eglBase.eglBaseContext, true, true))
            .setVideoDecoderFactory(DefaultVideoDecoderFactory(eglBase.eglBaseContext))
            .createPeerConnectionFactory()

        audioModule.release()
    }

    private fun createPeerConnection() {
        val factory = peerConnectionFactory ?: return
        val iceServers = listOf(
            PeerConnection.IceServer.builder("stun:stun.l.google.com:19302").createIceServer(),
            PeerConnection.IceServer.builder("stun:stun1.l.google.com:19302").createIceServer(),
            PeerConnection.IceServer.builder("stun:stun2.l.google.com:19302").createIceServer(),
            PeerConnection.IceServer.builder("stun:stun.cloudflare.com:3478").createIceServer()
        )
        val rtcConfig = PeerConnection.RTCConfiguration(iceServers).apply {
            sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
            continualGatheringPolicy = PeerConnection.ContinualGatheringPolicy.GATHER_CONTINUALLY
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
                    capturer.startCapture(640, 480, 24)
                } catch (e: Exception) {
                    Log.w(TAG, "Camera startCapture failed: ${e.message}")
                }
                localVideoTrack = factory.createVideoTrack("ARDAMSv0", videoSource).apply {
                    setEnabled(true)
                }
                localRenderer?.let { renderer ->
                    localVideoTrack?.addSink(renderer)
                }
                pc.addTrack(localVideoTrack, listOf("ARDAMS"))
            }
        }
    }

    private fun createCameraCapturer(preferFront: Boolean): CameraVideoCapturer? {
        val enumerator = Camera2Enumerator(context.applicationContext)
        val devices = enumerator.deviceNames
        val preferred = devices.firstOrNull {
            if (preferFront) enumerator.isFrontFacing(it) else enumerator.isBackFacing(it)
        } ?: devices.firstOrNull()
        return preferred?.let { name ->
            isFrontCamera = enumerator.isFrontFacing(name)
            enumerator.createCapturer(name, null)
        }
    }

    fun attachLocalRenderer(renderer: SurfaceViewRenderer) {
        if (isDisposed || localRenderer === renderer) return
        localRenderer = renderer
        try {
            renderer.init(eglBase.eglBaseContext, null)
            renderer.setScalingType(RendererCommon.ScalingType.SCALE_ASPECT_FILL)
            renderer.setEnableHardwareScaler(true)
            renderer.setZOrderMediaOverlay(true)
            renderer.setMirror(isFrontCamera)
            localVideoTrack?.addSink(renderer)
        } catch (e: Exception) {
            Log.w(TAG, "attachLocalRenderer error: ${e.message}")
        }
    }

    fun attachRemoteRenderer(renderer: SurfaceViewRenderer) {
        if (isDisposed || remoteRenderer === renderer) return
        remoteRenderer = renderer
        try {
            renderer.init(eglBase.eglBaseContext, null)
            renderer.setScalingType(RendererCommon.ScalingType.SCALE_ASPECT_FILL)
            renderer.setEnableHardwareScaler(true)
            renderer.setMirror(false)
            remoteVideoTrack?.addSink(renderer)
        } catch (e: Exception) {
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
