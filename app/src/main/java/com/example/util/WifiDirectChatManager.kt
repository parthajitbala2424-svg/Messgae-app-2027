package com.example.util

import android.Manifest
import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.NetworkInfo
import android.net.wifi.WpsInfo
import android.net.wifi.p2p.WifiP2pConfig
import android.net.wifi.p2p.WifiP2pDevice
import android.net.wifi.p2p.WifiP2pInfo
import android.net.wifi.p2p.WifiP2pManager
import android.os.Build
import android.os.Looper
import android.util.Log
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket

data class WifiDirectMessage(
    val id: String = System.nanoTime().toString(),
    val senderName: String,
    val text: String,
    val fileName: String = "",
    val fileBase64: String = "",
    val isMine: Boolean,
    val timestampMs: Long = System.currentTimeMillis()
)

class WifiDirectChatManager(
    private val context: Context,
    private val localUserName: String
) {
    private val appContext = context.applicationContext
    private val manager: WifiP2pManager? =
        appContext.getSystemService(Context.WIFI_P2P_SERVICE) as? WifiP2pManager
    private var channel: WifiP2pManager.Channel? = null
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _peers = MutableStateFlow<List<WifiP2pDevice>>(emptyList())
    val peers: StateFlow<List<WifiP2pDevice>> = _peers.asStateFlow()

    private val _statusText = MutableStateFlow("Ready to scan nearby Wi-Fi Direct devices")
    val statusText: StateFlow<String> = _statusText.asStateFlow()

    private val _isConnected = MutableStateFlow(false)
    val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

    private val _messages = MutableStateFlow<List<WifiDirectMessage>>(emptyList())
    val messages: StateFlow<List<WifiDirectMessage>> = _messages.asStateFlow()

    private var serverSocket: ServerSocket? = null
    private var activeSocket: Socket? = null
    private var writer: BufferedWriter? = null
    private var receiverRegistered = false

    private val p2pReceiver = object : BroadcastReceiver() {
        @SuppressLint("MissingPermission")
        override fun onReceive(ctx: Context?, intent: Intent?) {
            val mgr = manager ?: return
            val ch = channel ?: return
            when (intent?.action) {
                WifiP2pManager.WIFI_P2P_PEERS_CHANGED_ACTION -> {
                    if (hasRequiredPermission(appContext)) {
                        mgr.requestPeers(ch) { peerList ->
                            _peers.value = peerList?.deviceList?.toList().orEmpty()
                            if (_peers.value.isNotEmpty() && !_isConnected.value) {
                                _statusText.value = "Found ${_peers.value.size} nearby device(s). Tap one to connect."
                            }
                        }
                    }
                }

                WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION -> {
                    @Suppress("DEPRECATION")
                    val netInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        intent.getParcelableExtra(WifiP2pManager.EXTRA_NETWORK_INFO, NetworkInfo::class.java)
                    } else {
                        intent.getParcelableExtra(WifiP2pManager.EXTRA_NETWORK_INFO)
                    }
                    if (netInfo?.isConnected == true) {
                        mgr.requestConnectionInfo(ch) { info -> handleConnectionInfo(info) }
                    } else {
                        _isConnected.value = false
                    }
                }
            }
        }
    }

    fun start() {
        val mgr = manager ?: run {
            _statusText.value = "Wi-Fi Direct hardware is unavailable on this device"
            return
        }
        if (channel == null) {
            channel = mgr.initialize(appContext, Looper.getMainLooper(), null)
        }
        if (!receiverRegistered) {
            val filter = IntentFilter().apply {
                addAction(WifiP2pManager.WIFI_P2P_STATE_CHANGED_ACTION)
                addAction(WifiP2pManager.WIFI_P2P_PEERS_CHANGED_ACTION)
                addAction(WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION)
            }
            ContextCompat.registerReceiver(appContext, p2pReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
            receiverRegistered = true
        }
    }

    @SuppressLint("MissingPermission")
    fun discoverPeers() {
        val mgr = manager ?: return
        val ch = channel ?: return
        if (!hasRequiredPermission(appContext)) {
            _statusText.value = "Nearby Wi-Fi / Location permission required to scan."
            return
        }
        _statusText.value = "Scanning for nearby ChatWave devices..."
        mgr.discoverPeers(ch, object : WifiP2pManager.ActionListener {
            override fun onSuccess() {
                _statusText.value = "Scanning nearby peers (Wi-Fi Direct active)..."
            }

            override fun onFailure(reason: Int) {
                _statusText.value = "Scan unavailable (code $reason). Ensure Wi-Fi is turned on."
            }
        })
    }

    @SuppressLint("MissingPermission")
    fun connectToPeer(device: WifiP2pDevice) {
        val mgr = manager ?: return
        val ch = channel ?: return
        if (!hasRequiredPermission(appContext)) return
        val config = WifiP2pConfig().apply {
            deviceAddress = device.deviceAddress
            wps.setup = WpsInfo.PBC
        }
        _statusText.value = "Connecting to ${device.deviceName.ifBlank { device.deviceAddress }}..."
        mgr.connect(ch, config, object : WifiP2pManager.ActionListener {
            override fun onSuccess() {
                _statusText.value = "Pairing with ${device.deviceName.ifBlank { "peer" }}..."
            }

            override fun onFailure(reason: Int) {
                _statusText.value = "Connection failed (code $reason). Try again."
            }
        })
    }

    private fun handleConnectionInfo(info: WifiP2pInfo?) {
        if (info == null || !info.groupFormed) return
        ioScope.launch {
            try {
                if (info.isGroupOwner) {
                    _statusText.value = "Connected (Host). Waiting for peer socket..."
                    serverSocket?.close()
                    val srv = ServerSocket(PORT)
                    serverSocket = srv
                    val sock = srv.accept()
                    attachSocket(sock)
                } else {
                    val host = info.groupOwnerAddress?.hostAddress ?: return@launch
                    _statusText.value = "Connecting offline channel to $host..."
                    val sock = Socket()
                    sock.bind(null)
                    sock.connect(InetSocketAddress(host, PORT), 8_000)
                    attachSocket(sock)
                }
            } catch (t: Throwable) {
                Log.w("WifiDirect", "Socket setup error: ${t.message}")
                _statusText.value = "Offline socket paused: ${t.localizedMessage ?: "retry"}"
            }
        }
    }

    private fun attachSocket(sock: Socket) {
        activeSocket = sock
        writer = BufferedWriter(OutputStreamWriter(sock.getOutputStream(), Charsets.UTF_8))
        _isConnected.value = true
        _statusText.value = "Connected via Wi-Fi Direct! Ready for zero-internet chat & files."
        ioScope.launch {
            try {
                val reader = BufferedReader(InputStreamReader(sock.getInputStream(), Charsets.UTF_8))
                while (true) {
                    val line = reader.readLine() ?: break
                    val obj = runCatching { JSONObject(line) }.getOrNull() ?: continue
                    val sender = obj.optString("sender", "Nearby Peer")
                    val text = obj.optString("text", "")
                    val fileName = obj.optString("fileName", "")
                    val fileB64 = obj.optString("fileBase64", "")
                    _messages.value = _messages.value + WifiDirectMessage(
                        senderName = sender,
                        text = text,
                        fileName = fileName,
                        fileBase64 = fileB64,
                        isMine = false
                    )
                }
            } catch (_: Throwable) {
            } finally {
                _isConnected.value = false
                _statusText.value = "Peer disconnected."
            }
        }
    }

    fun sendText(text: String) {
        val clean = text.trim()
        if (clean.isBlank()) return
        val localMsg = WifiDirectMessage(
            senderName = localUserName.ifBlank { "Me" },
            text = clean,
            isMine = true
        )
        _messages.value = _messages.value + localMsg
        ioScope.launch {
            try {
                val json = JSONObject().apply {
                    put("sender", localMsg.senderName)
                    put("text", clean)
                }.toString()
                writer?.let {
                    it.write(json)
                    it.newLine()
                    it.flush()
                }
            } catch (t: Throwable) {
                Log.w("WifiDirect", "Send text error: ${t.message}")
            }
        }
    }

    fun sendFileBase64(fileName: String, base64Data: String) {
        if (base64Data.isBlank()) return
        val localMsg = WifiDirectMessage(
            senderName = localUserName.ifBlank { "Me" },
            text = "Shared offline file: $fileName",
            fileName = fileName,
            fileBase64 = base64Data,
            isMine = true
        )
        _messages.value = _messages.value + localMsg
        ioScope.launch {
            try {
                val json = JSONObject().apply {
                    put("sender", localMsg.senderName)
                    put("text", localMsg.text)
                    put("fileName", fileName)
                    put("fileBase64", base64Data)
                }.toString()
                writer?.let {
                    it.write(json)
                    it.newLine()
                    it.flush()
                }
            } catch (t: Throwable) {
                Log.w("WifiDirect", "Send file error: ${t.message}")
            }
        }
    }

    fun stop() {
        try {
            if (receiverRegistered) {
                appContext.unregisterReceiver(p2pReceiver)
                receiverRegistered = false
            }
        } catch (_: Throwable) {}
        try { activeSocket?.close() } catch (_: Throwable) {}
        try { serverSocket?.close() } catch (_: Throwable) {}
        activeSocket = null
        serverSocket = null
        writer = null
        channel?.let { ch ->
            runCatching { manager?.removeGroup(ch, null) }
        }
        ioScope.cancel()
    }

    companion object {
        private const val PORT = 8988

        fun requiredPermission(): String =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                Manifest.permission.NEARBY_WIFI_DEVICES
            } else {
                Manifest.permission.ACCESS_FINE_LOCATION
            }

        fun hasRequiredPermission(context: Context): Boolean =
            ContextCompat.checkSelfPermission(context, requiredPermission()) == PackageManager.PERMISSION_GRANTED
    }
}
