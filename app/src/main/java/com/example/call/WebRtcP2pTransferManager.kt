package com.example.call

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import com.example.data.TurnConfigPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONObject
import org.webrtc.*
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.charset.StandardCharsets
import java.util.concurrent.atomic.AtomicBoolean

sealed class P2pTransferUiState {
    data object Idle : P2pTransferUiState()
    data class PreparingOffer(val fileName: String, val fileSize: Long) : P2pTransferUiState()
    data class WaitingForPeer(val fileName: String, val fileSize: Long, val messageId: String) : P2pTransferUiState()
    data class Connecting(val fileName: String, val fileSize: Long) : P2pTransferUiState()
    data class Transferring(
        val fileName: String,
        val bytesTransferred: Long,
        val totalBytes: Long,
        val isSending: Boolean
    ) : P2pTransferUiState()
    data class Completed(val fileName: String, val totalBytes: Long, val isSending: Boolean) : P2pTransferUiState()
    data class Failed(val reason: String) : P2pTransferUiState()
}

/**
 * Direct device-to-device WebRTC DataChannel engine for transferring large videos, APKs,
 * archives, and documents (>700 KB) without Firestore payload limits.
 * Uses 16 KB chunked streaming + bufferedAmount backpressure control so even 200MB+ files
 * transfer cleanly with minimal RAM footprint.
 */
class WebRtcP2pTransferManager(private val context: Context) {
    companion object {
        private const val TAG = "WebRtcP2pTransfer"
        private const val CHUNK_SIZE = 16 * 1024
        private const val MAX_BUFFERED_BYTES = 512L * 1024L

        @Volatile
        private var factoryInitialized = false
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _state = MutableStateFlow<P2pTransferUiState>(P2pTransferUiState.Idle)
    val state: StateFlow<P2pTransferUiState> = _state.asStateFlow()

    private val disposed = AtomicBoolean(false)
    private var factory: PeerConnectionFactory? = null
    private var peerConnection: PeerConnection? = null
    private var dataChannel: DataChannel? = null
    private var sendJob: Job? = null

    private var remoteDescSet = false
    private val pendingCandidates = mutableListOf<IceCandidate>()
    private val gatheredCandidates = mutableListOf<String>()

    // Receiver file state
    private var incomingTempFile: File? = null
    private var incomingOut: BufferedOutputStream? = null
    private var incomingName: String = "P2P_File"
    private var incomingMime: String = "application/octet-stream"
    private var incomingTotalBytes: Long = 0L
    private var incomingBytesReceived: Long = 0L

    private fun ensureFactory(): PeerConnectionFactory? {
        if (factory != null) return factory
        return try {
            if (!factoryInitialized) {
                val initOptions = PeerConnectionFactory.InitializationOptions.builder(context.applicationContext)
                    .setEnableInternalTracer(false)
                    .createInitializationOptions()
                PeerConnectionFactory.initialize(initOptions)
                factoryInitialized = true
            }
            PeerConnectionFactory.builder()
                .createPeerConnectionFactory()
                .also { factory = it }
        } catch (t: Throwable) {
            Log.e(TAG, "Factory init failed: ${t.message}", t)
            null
        }
    }

    private fun createPeerConnection(
        onDataChannelReceived: (DataChannel) -> Unit,
        onIceFinished: (List<String>) -> Unit
    ): PeerConnection? {
        val f = ensureFactory() ?: return null
        val turnCfg = TurnConfigPreferences(context).load()
        val iceServers = mutableListOf<PeerConnection.IceServer>()

        val customUrl = turnCfg.customTurnUrl.trim()
        if (customUrl.startsWith("turn:", true) || customUrl.startsWith("turns:", true) || customUrl.startsWith("stun:", true)) {
            try {
                val b = PeerConnection.IceServer.builder(customUrl)
                if (turnCfg.username.isNotBlank()) b.setUsername(turnCfg.username.trim())
                if (turnCfg.password.isNotBlank()) b.setPassword(turnCfg.password)
                iceServers.add(b.createIceServer())
            } catch (_: Throwable) {}
        }
        iceServers.addAll(
            listOf(
                PeerConnection.IceServer.builder("stun:stun.l.google.com:19302").createIceServer(),
                PeerConnection.IceServer.builder("stun:stun1.l.google.com:19302").createIceServer(),
                PeerConnection.IceServer.builder("turn:openrelay.metered.ca:80")
                    .setUsername("openrelay").setPassword("openrelay").createIceServer(),
                PeerConnection.IceServer.builder("turn:openrelay.metered.ca:443?transport=tcp")
                    .setUsername("openrelay").setPassword("openrelay").createIceServer()
            )
        )

        val rtcConfig = PeerConnection.RTCConfiguration(iceServers).apply {
            sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
            continualGatheringPolicy = PeerConnection.ContinualGatheringPolicy.GATHER_ONCE
            iceTransportsType = if (turnCfg.relayOnlyMode) PeerConnection.IceTransportsType.RELAY else PeerConnection.IceTransportsType.ALL
        }

        val iceFinishedPosted = AtomicBoolean(false)
        return f.createPeerConnection(rtcConfig, object : PeerConnection.Observer {
            override fun onSignalingChange(newState: PeerConnection.SignalingState?) {}
            override fun onIceConnectionChange(newState: PeerConnection.IceConnectionState?) {
                if (disposed.get()) return
                if (newState == PeerConnection.IceConnectionState.FAILED) {
                    val cur = _state.value
                    if (cur !is P2pTransferUiState.Completed) {
                        _state.value = P2pTransferUiState.Failed("P2P connection failed (network/NAT blocked)")
                    }
                }
            }
            override fun onIceConnectionReceivingChange(receiving: Boolean) {}
            override fun onIceGatheringChange(newState: PeerConnection.IceGatheringState?) {
                if (newState == PeerConnection.IceGatheringState.COMPLETE && iceFinishedPosted.compareAndSet(false, true)) {
                    onIceFinished(synchronized(gatheredCandidates) { gatheredCandidates.toList() })
                }
            }
            override fun onIceCandidate(cand: IceCandidate?) {
                if (cand != null && !disposed.get()) {
                    synchronized(gatheredCandidates) {
                        gatheredCandidates.add("${cand.sdpMid ?: ""}###${cand.sdpMLineIndex}###${cand.sdp}")
                    }
                }
            }
            override fun onIceCandidatesRemoved(candidates: Array<out IceCandidate>?) {}
            override fun onAddStream(stream: MediaStream?) {}
            override fun onRemoveStream(stream: MediaStream?) {}
            override fun onDataChannel(dc: DataChannel?) {
                if (dc != null && !disposed.get()) onDataChannelReceived(dc)
            }
            override fun onRenegotiationNeeded() {}
        })
    }

    fun startSenderSession(
        uri: Uri,
        fileName: String,
        fileSize: Long,
        mimeType: String,
        onOfferAndCandidatesReady: suspend (offerSdp: String, candidates: List<String>) -> String
    ) {
        resetSession()
        disposed.set(false)
        _state.value = P2pTransferUiState.PreparingOffer(fileName, fileSize)

        var offerPosted = false
        val offerPostedLock = Any()
        var pendingOfferSdp = ""

        val pc = createPeerConnection(
            onDataChannelReceived = {},
            onIceFinished = { candidates ->
                if (!disposed.get() && pendingOfferSdp.isNotBlank()) {
                    scope.launch {
                        try {
                            val msgId = onOfferAndCandidatesReady(pendingOfferSdp, candidates)
                            if (msgId.isNotBlank() && _state.value is P2pTransferUiState.PreparingOffer) {
                                _state.value = P2pTransferUiState.WaitingForPeer(fileName, fileSize, msgId)
                            }
                        } catch (t: Throwable) {
                            _state.value = P2pTransferUiState.Failed(t.localizedMessage ?: "Failed to publish P2P offer")
                        }
                    }
                }
            }
        )
        if (pc == null) {
            _state.value = P2pTransferUiState.Failed("WebRTC unavailable on this device")
            return
        }
        peerConnection = pc

        val init = DataChannel.Init().apply {
            ordered = true
        }
        val dc = pc.createDataChannel("chatwave-p2p-file", init)
        dataChannel = dc
        dc.registerObserver(object : DataChannel.Observer {
            override fun onBufferedAmountChange(previousAmount: Long) {}
            override fun onStateChange() {
                if (disposed.get()) return
                if (dc.state() == DataChannel.State.OPEN) {
                    streamFileOverDataChannel(dc, uri, fileName, fileSize, mimeType)
                }
            }
            override fun onMessage(buffer: DataChannel.Buffer?) {}
        })

        pc.createOffer(object : SdpObserverAdapter() {
            override fun onCreateSuccess(desc: SessionDescription?) {
                if (desc == null || disposed.get()) return
                pc.setLocalDescription(object : SdpObserverAdapter() {
                    override fun onSetSuccess() {
                        synchronized(offerPostedLock) {
                            pendingOfferSdp = desc.description
                        }
                        // Fallback timer in case ICE gathering stalls on some networks
                        scope.launch {
                            delay(2200L)
                            val shouldPost = synchronized(offerPostedLock) {
                                if (!offerPosted && !disposed.get() && _state.value is P2pTransferUiState.PreparingOffer) {
                                    offerPosted = true
                                    true
                                } else false
                            }
                            if (shouldPost) {
                                val cands = synchronized(gatheredCandidates) { gatheredCandidates.toList() }
                                try {
                                    val msgId = onOfferAndCandidatesReady(desc.description, cands)
                                    if (msgId.isNotBlank() && _state.value is P2pTransferUiState.PreparingOffer) {
                                        _state.value = P2pTransferUiState.WaitingForPeer(fileName, fileSize, msgId)
                                    }
                                } catch (t: Throwable) {
                                    _state.value = P2pTransferUiState.Failed(t.localizedMessage ?: "Failed to publish offer")
                                }
                            }
                        }
                    }
                    override fun onSetFailure(error: String?) {
                        _state.value = P2pTransferUiState.Failed(error ?: "Failed setting local description")
                    }
                }, desc)
            }
            override fun onCreateFailure(error: String?) {
                _state.value = P2pTransferUiState.Failed(error ?: "Failed creating offer")
            }
        }, MediaConstraints())
    }

    fun applyRemoteAnswerAndCandidates(signalList: List<String>) {
        if (disposed.get() || signalList.isEmpty()) return
        val pc = peerConnection ?: return
        val answerSdp = signalList.firstOrNull { !it.contains("###") && it.contains("v=0") }
        val candidates = signalList.filter { it.contains("###") }

        if (!remoteDescSet && !answerSdp.isNullOrBlank()) {
            val fileInfo = _state.value
            val fName = (fileInfo as? P2pTransferUiState.WaitingForPeer)?.fileName ?: "File"
            val fSize = (fileInfo as? P2pTransferUiState.WaitingForPeer)?.fileSize ?: 0L
            _state.value = P2pTransferUiState.Connecting(fName, fSize)

            pc.setRemoteDescription(object : SdpObserverAdapter() {
                override fun onSetSuccess() {
                    remoteDescSet = true
                    addRawCandidates(candidates)
                }
            }, SessionDescription(SessionDescription.Type.ANSWER, answerSdp))
        } else {
            addRawCandidates(candidates)
        }
    }

    fun startReceiverSession(
        fileName: String,
        fileSize: Long,
        offerSdp: String,
        senderCandidates: List<String>,
        onAnswerAndCandidatesReady: suspend (List<String>) -> Unit
    ) {
        resetSession()
        disposed.set(false)
        incomingName = fileName.ifBlank { "P2P_File_${System.currentTimeMillis()}" }
        incomingTotalBytes = fileSize
        _state.value = P2pTransferUiState.Connecting(incomingName, fileSize)

        var pendingAnswerSdp = ""
        val answerPublished = AtomicBoolean(false)

        val pc = createPeerConnection(
            onDataChannelReceived = { dc ->
                dataChannel = dc
                attachReceiverDataChannel(dc)
            },
            onIceFinished = { myCandidates ->
                if (!disposed.get() && pendingAnswerSdp.isNotBlank() && answerPublished.compareAndSet(false, true)) {
                    scope.launch {
                        try {
                            onAnswerAndCandidatesReady(listOf(pendingAnswerSdp) + myCandidates)
                        } catch (_: Throwable) {}
                    }
                }
            }
        )
        if (pc == null) {
            _state.value = P2pTransferUiState.Failed("WebRTC unavailable on this device")
            return
        }
        peerConnection = pc

        pc.setRemoteDescription(object : SdpObserverAdapter() {
            override fun onSetSuccess() {
                remoteDescSet = true
                addRawCandidates(senderCandidates)
                pc.createAnswer(object : SdpObserverAdapter() {
                    override fun onCreateSuccess(ans: SessionDescription?) {
                        if (ans == null || disposed.get()) return
                        pc.setLocalDescription(object : SdpObserverAdapter() {
                            override fun onSetSuccess() {
                                pendingAnswerSdp = ans.description
                                scope.launch {
                                    delay(2000L)
                                    if (!disposed.get() && answerPublished.compareAndSet(false, true)) {
                                        val cands = synchronized(gatheredCandidates) { gatheredCandidates.toList() }
                                        try {
                                            onAnswerAndCandidatesReady(listOf(ans.description) + cands)
                                        } catch (_: Throwable) {}
                                    }
                                }
                            }
                        }, ans)
                    }
                }, MediaConstraints())
            }
            override fun onSetFailure(error: String?) {
                _state.value = P2pTransferUiState.Failed(error ?: "Invalid P2P offer")
            }
        }, SessionDescription(SessionDescription.Type.OFFER, offerSdp))
    }

    private fun attachReceiverDataChannel(dc: DataChannel) {
        dc.registerObserver(object : DataChannel.Observer {
            override fun onBufferedAmountChange(previousAmount: Long) {}
            override fun onStateChange() {}
            override fun onMessage(buffer: DataChannel.Buffer?) {
                if (buffer == null || disposed.get()) return
                val data = ByteArray(buffer.data.remaining())
                buffer.data.get(data)
                if (!buffer.binary) {
                    val jsonStr = String(data, StandardCharsets.UTF_8)
                    handleControlMessage(jsonStr)
                } else {
                    writeIncomingChunk(data)
                }
            }
        })
    }

    private fun handleControlMessage(jsonStr: String) {
        try {
            val obj = JSONObject(jsonStr)
            when (obj.optString("type")) {
                "meta" -> {
                    incomingName = obj.optString("name", incomingName)
                    incomingTotalBytes = obj.optLong("size", incomingTotalBytes)
                    incomingMime = obj.optString("mime", "application/octet-stream")
                    incomingBytesReceived = 0L
                    val tmp = File(context.cacheDir, "p2p_recv_${System.currentTimeMillis()}_${incomingName.replace(Regex("[^a-zA-Z0-9._-]"), "_")}")
                    incomingTempFile = tmp
                    incomingOut = BufferedOutputStream(FileOutputStream(tmp), 64 * 1024)
                    _state.value = P2pTransferUiState.Transferring(incomingName, 0L, incomingTotalBytes, isSending = false)
                }
                "eof" -> {
                    finalizeIncomingFile()
                }
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Control message parse error: ${t.message}")
        }
    }

    private fun writeIncomingChunk(bytes: ByteArray) {
        try {
            val out = incomingOut ?: run {
                val tmp = File(context.cacheDir, "p2p_recv_${System.currentTimeMillis()}")
                incomingTempFile = tmp
                BufferedOutputStream(FileOutputStream(tmp), 64 * 1024).also { incomingOut = it }
            }
            out.write(bytes)
            incomingBytesReceived += bytes.size
            _state.value = P2pTransferUiState.Transferring(
                fileName = incomingName,
                bytesTransferred = incomingBytesReceived,
                totalBytes = maxOf(incomingTotalBytes, incomingBytesReceived),
                isSending = false
            )
        } catch (t: Throwable) {
            _state.value = P2pTransferUiState.Failed("Disk write failed: ${t.localizedMessage}")
        }
    }

    private fun finalizeIncomingFile() {
        try {
            incomingOut?.flush()
            incomingOut?.close()
            incomingOut = null
            val tmp = incomingTempFile ?: return
            val saved = saveReceivedFileToDownloads(tmp, incomingName, incomingMime)
            try { tmp.delete() } catch (_: Throwable) {}
            if (saved) {
                _state.value = P2pTransferUiState.Completed(incomingName, incomingBytesReceived, isSending = false)
            } else {
                _state.value = P2pTransferUiState.Failed("Could not save received file to Downloads")
            }
        } catch (t: Throwable) {
            _state.value = P2pTransferUiState.Failed("Finalizing file failed: ${t.localizedMessage}")
        }
    }

    private fun saveReceivedFileToDownloads(src: File, displayName: String, mimeType: String): Boolean {
        return try {
            val safeMime = mimeType.ifBlank { "application/octet-stream" }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, displayName)
                    put(MediaStore.Downloads.MIME_TYPE, safeMime)
                    put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/ChatWave")
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return false
                resolver.openOutputStream(uri)?.use { out ->
                    src.inputStream().use { it.copyTo(out) }
                }
                true
            } else {
                @Suppress("DEPRECATION")
                val dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                if (!dir.exists()) dir.mkdirs()
                src.copyTo(File(dir, displayName), overwrite = true)
                true
            }
        } catch (_: Throwable) {
            false
        }
    }

    private fun streamFileOverDataChannel(
        dc: DataChannel,
        uri: Uri,
        fileName: String,
        fileSize: Long,
        mimeType: String
    ) {
        sendJob?.cancel()
        sendJob = scope.launch {
            try {
                val metaJson = JSONObject().apply {
                    put("type", "meta")
                    put("name", fileName)
                    put("size", fileSize)
                    put("mime", mimeType)
                }.toString()
                dc.send(DataChannel.Buffer(ByteBuffer.wrap(metaJson.toByteArray(StandardCharsets.UTF_8)), false))

                val input = context.contentResolver.openInputStream(uri)
                if (input == null) {
                    _state.value = P2pTransferUiState.Failed("Could not open selected file")
                    return@launch
                }

                val buf = ByteArray(CHUNK_SIZE)
                var sent = 0L
                input.use { stream ->
                    while (isActive && !disposed.get() && dc.state() == DataChannel.State.OPEN) {
                        while (dc.bufferedAmount() > MAX_BUFFERED_BYTES && isActive && !disposed.get() && dc.state() == DataChannel.State.OPEN) {
                            delay(12)
                        }
                        val read = stream.read(buf)
                        if (read <= 0) break
                        val slice = if (read == buf.size) buf.copyOf() else buf.copyOfRange(0, read)
                        val ok = dc.send(DataChannel.Buffer(ByteBuffer.wrap(slice), true))
                        if (!ok) {
                            delay(25)
                            if (!dc.send(DataChannel.Buffer(ByteBuffer.wrap(slice), true))) {
                                _state.value = P2pTransferUiState.Failed("P2P channel closed mid-transfer")
                                return@launch
                            }
                        }
                        sent += read
                        _state.value = P2pTransferUiState.Transferring(fileName, sent, maxOf(fileSize, sent), isSending = true)
                    }
                }

                if (dc.state() == DataChannel.State.OPEN && !disposed.get()) {
                    val eofJson = JSONObject().apply {
                        put("type", "eof")
                        put("bytesSent", sent)
                    }.toString()
                    dc.send(DataChannel.Buffer(ByteBuffer.wrap(eofJson.toByteArray(StandardCharsets.UTF_8)), false))
                    _state.value = P2pTransferUiState.Completed(fileName, sent, isSending = true)
                }
            } catch (t: Throwable) {
                _state.value = P2pTransferUiState.Failed(t.localizedMessage ?: "Transfer interrupted")
            }
        }
    }

    private fun addRawCandidates(rawList: List<String>) {
        val pc = peerConnection ?: return
        for (raw in rawList) {
            val parts = raw.split("###", limit = 3)
            if (parts.size == 3) {
                val cand = IceCandidate(parts[0], parts[1].toIntOrNull() ?: 0, parts[2])
                if (remoteDescSet) {
                    try { pc.addIceCandidate(cand) } catch (_: Throwable) {}
                } else {
                    pendingCandidates.add(cand)
                }
            }
        }
        if (remoteDescSet && pendingCandidates.isNotEmpty()) {
            pendingCandidates.forEach { try { pc.addIceCandidate(it) } catch (_: Throwable) {} }
            pendingCandidates.clear()
        }
    }

    fun resetSession() {
        disposed.set(true)
        sendJob?.cancel()
        sendJob = null
        remoteDescSet = false
        pendingCandidates.clear()
        synchronized(gatheredCandidates) { gatheredCandidates.clear() }
        try { incomingOut?.close() } catch (_: Throwable) {}
        incomingOut = null
        try { incomingTempFile?.delete() } catch (_: Throwable) {}
        incomingTempFile = null
        try { dataChannel?.close(); dataChannel?.dispose() } catch (_: Throwable) {}
        dataChannel = null
        try { peerConnection?.close(); peerConnection?.dispose() } catch (_: Throwable) {}
        peerConnection = null
        _state.value = P2pTransferUiState.Idle
    }

    fun dispose() {
        resetSession()
        try { factory?.dispose() } catch (_: Throwable) {}
        factory = null
        scope.cancel()
    }

    private open class SdpObserverAdapter : SdpObserver {
        override fun onCreateSuccess(desc: SessionDescription?) {}
        override fun onSetSuccess() {}
        override fun onCreateFailure(error: String?) {}
        override fun onSetFailure(error: String?) {}
    }
}
