package com.example.util

import android.content.Context
import android.util.Log
import com.example.data.ChatRepository
import com.example.model.ChatMessage
import com.example.model.ChatThread
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

data class DesktopWebServerState(
    val isRunning: Boolean = false,
    val url: String = "",
    val directUrl: String = "",
    val pinCode: String = "",
    val port: Int = 0,
    val connectedCount: Int = 0,
    val error: String? = null
)

/**
 * Lightweight, zero-dependency HTTP server embedded in ChatWave Android so users can
 * run a full live-synced Web Companion right in any laptop/PC browser without deploying
 * external hosting or running local PC terminal commands.
 *
 * Security: CSPRNG 6-digit PIN + 32-char token, constant-time compare, 5-attempt lockout.
 */
class DesktopWebServer(
    private val context: Context,
    private val chatRepository: ChatRepository
) {
    private val _state = MutableStateFlow(DesktopWebServerState())
    val state: StateFlow<DesktopWebServerState> = _state.asStateFlow()

    @Volatile private var serverSocket: ServerSocket? = null
    @Volatile private var activeToken: String = ""
    @Volatile private var activePin: String = ""
    @Volatile private var ownerUid: String = ""
    @Volatile private var ownerName: String = "ChatWave User"
    @Volatile private var chatsProvider: () -> List<ChatThread> = { emptyList() }

    private val executor = Executors.newCachedThreadPool()
    private val failedAttempts = AtomicInteger(0)
    private val lockedUntilMs = AtomicLong(0L)
    private val authenticatedClients = mutableSetOf<String>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun start(
        uid: String,
        displayName: String,
        getCurrentChats: () -> List<ChatThread>
    ): DesktopWebServerState {
        stop()
        ownerUid = uid
        ownerName = displayName.ifBlank { "ChatWave User" }
        chatsProvider = getCurrentChats
        failedAttempts.set(0)
        lockedUntilMs.set(0L)
        synchronized(authenticatedClients) { authenticatedClients.clear() }

        val ip = findLocalIpv4Address() ?: "127.0.0.1"

        val socket = bindAvailablePort(8080..8092)
        if (socket == null) {
            val err = DesktopWebServerState(error = "No open local port found (8080-8092).")
            _state.value = err
            return err
        }

        val rng = SecureRandom()
        activePin = (100000 + rng.nextInt(900000)).toString()
        val tokenBytes = ByteArray(16).also { rng.nextBytes(it) }
        activeToken = tokenBytes.joinToString("") { "%02x".format(it) }
        serverSocket = socket

        val port = socket.localPort
        val baseUrl = "http://$ip:$port"
        val directUrl = "$baseUrl/?t=$activeToken"

        val next = DesktopWebServerState(
            isRunning = true,
            url = baseUrl,
            directUrl = directUrl,
            pinCode = activePin,
            port = port,
            connectedCount = 0,
            error = null
        )
        _state.value = next

        executor.execute { acceptLoop(socket) }
        return next
    }

    fun stop() {
        try { serverSocket?.close() } catch (_: Throwable) {}
        serverSocket = null
        activeToken = ""
        activePin = ""
        synchronized(authenticatedClients) { authenticatedClients.clear() }
        _state.value = DesktopWebServerState(isRunning = false)
    }

    private fun acceptLoop(socket: ServerSocket) {
        while (!socket.isClosed) {
            try {
                val client = socket.accept()
                executor.execute { handleClient(client) }
            } catch (_: Throwable) {
                break
            }
        }
    }

    private fun handleClient(client: Socket) {
        client.use { sock ->
            try {
                sock.soTimeout = 10_000
                val input = BufferedInputStream(sock.getInputStream())
                val out = sock.getOutputStream()

                val requestLine = readAsciiLine(input) ?: return
                val parts = requestLine.split(" ")
                if (parts.size < 2) return
                val method = parts[0].uppercase()
                val fullPath = parts[1]
                val path = fullPath.substringBefore("?")
                val query = fullPath.substringAfter("?", "")
                val queryParams = parseQuery(query)

                val headers = mutableMapOf<String, String>()
                while (true) {
                    val line = readAsciiLine(input) ?: break
                    if (line.isEmpty()) break
                    val idx = line.indexOf(':')
                    if (idx > 0) {
                        headers[line.substring(0, idx).trim().lowercase()] = line.substring(idx + 1).trim()
                    }
                }

                val contentLength = headers["content-length"]?.toIntOrNull()?.coerceIn(0, 65_536) ?: 0
                val body = if (contentLength > 0) readFixedBytes(input, contentLength).toString(Charsets.UTF_8) else ""

                if (method == "OPTIONS") {
                    writeResponse(out, 204, "No Content", "text/plain", ByteArray(0))
                    return
                }

                val remoteIp = sock.inetAddress?.hostAddress ?: "browser"
                val suppliedToken = headers["x-chatwave-token"].orEmpty().ifBlank { queryParams["t"].orEmpty() }

                when {
                    method == "GET" && (path == "/" || path == "/index.html") -> {
                        val htmlBytes = loadWebIndexHtml().toByteArray(Charsets.UTF_8)
                        writeResponse(out, 200, "OK", "text/html; charset=utf-8", htmlBytes)
                    }
                    method == "GET" && path == "/api/status" -> {
                        val paired = verifyConstantTime(activeToken, suppliedToken)
                        if (paired) registerClient(remoteIp)
                        val json = JSONObject()
                            .put("running", true)
                            .put("paired", paired)
                            .put("userName", if (paired) ownerName else "")
                        writeJson(out, 200, json)
                    }
                    method == "POST" && path == "/api/pair" -> {
                        val now = System.currentTimeMillis()
                        if (now < lockedUntilMs.get()) {
                            writeJson(out, 429, JSONObject().put("ok", false).put("error", "Too many attempts. Wait 30 seconds."))
                            return
                        }
                        val req = runCatching { JSONObject(body) }.getOrNull()
                        val pin = req?.optString("pin", "").orEmpty().filter(Char::isDigit)
                        if (verifyConstantTime(activePin, pin)) {
                            failedAttempts.set(0)
                            registerClient(remoteIp)
                            writeJson(
                                out, 200,
                                JSONObject().put("ok", true).put("token", activeToken).put("userName", ownerName)
                            )
                        } else {
                            val fails = failedAttempts.incrementAndGet()
                            if (fails >= 5) {
                                lockedUntilMs.set(now + 30_000L)
                                failedAttempts.set(0)
                            }
                            writeJson(out, 401, JSONObject().put("ok", false).put("error", "Invalid 6-digit PIN."))
                        }
                    }
                    method == "GET" && path == "/api/chats" -> {
                        if (!requireAuth(out, suppliedToken, remoteIp)) return
                        val chats = chatsProvider()
                            .sortedByDescending { it.updatedAt?.toDate()?.time ?: 0L }
                        val arr = JSONArray()
                        chats.forEach { c ->
                            arr.put(
                                JSONObject()
                                    .put("id", c.id)
                                    .put("title", resolveChatTitle(c))
                                    .put("lastMessage", if (c.lastMessage.startsWith("e2ee:")) "🔒 Encrypted message" else c.lastMessage)
                                    .put("group", c.group)
                                    .put("unread", c.unreadCounts[ownerUid] ?: 0)
                                    .put("updatedMs", c.updatedAt?.toDate()?.time ?: 0L)
                            )
                        }
                        writeJson(out, 200, JSONObject().put("chats", arr).put("ownerUid", ownerUid).put("ownerName", ownerName))
                    }
                    method == "GET" && path == "/api/messages" -> {
                        if (!requireAuth(out, suppliedToken, remoteIp)) return
                        val chatId = queryParams["chatId"].orEmpty().trim()
                        if (chatId.isBlank()) {
                            writeJson(out, 400, JSONObject().put("error", "Missing chatId"))
                            return
                        }
                        if (chatsProvider().none { it.id == chatId }) {
                            writeJson(out, 403, JSONObject().put("error", "Chat access denied"))
                            return
                        }
                        val msgs = runBlocking(Dispatchers.IO) {
                            withTimeoutOrNull(5_000L) {
                                chatRepository.observeMessages(chatId).first()
                            } ?: emptyList()
                        }
                        val arr = JSONArray()
                        msgs.filterNot { it.deleted }.takeLast(120).forEach { m: ChatMessage ->
                            val text = when {
                                m.text.startsWith("e2ee:") -> "🔒 Encrypted message (view on Android)"
                                m.text.isNotBlank() -> m.text
                                else -> "[${m.fileType}] ${m.fileName}"
                            }
                            arr.put(
                                JSONObject()
                                    .put("id", m.id)
                                    .put("senderId", m.senderId)
                                    .put("senderName", m.senderName)
                                    .put("isMine", m.senderId == ownerUid)
                                    .put("text", text)
                                    .put("timeMs", m.timestamp?.toDate()?.time ?: 0L)
                            )
                        }
                        writeJson(out, 200, JSONObject().put("messages", arr))
                    }
                    method == "POST" && path == "/api/send" -> {
                        if (!requireAuth(out, suppliedToken, remoteIp)) return
                        val req = runCatching { JSONObject(body) }.getOrNull()
                        val chatId = req?.optString("chatId", "").orEmpty().trim()
                        val text = req?.optString("text", "").orEmpty().trim()
                        if (chatId.isBlank() || text.isBlank()) {
                            writeJson(out, 400, JSONObject().put("error", "Missing chatId or text"))
                            return
                        }
                        if (chatsProvider().none { it.id == chatId }) {
                            writeJson(out, 403, JSONObject().put("error", "Chat access denied"))
                            return
                        }
                        val result = runBlocking(Dispatchers.IO) {
                            runCatching {
                                chatRepository.sendMessage(
                                    chatId = chatId,
                                    senderId = ownerUid,
                                    senderName = ownerName,
                                    text = text
                                )
                            }
                        }
                        result.fold(
                            onSuccess = { msgId -> writeJson(out, 200, JSONObject().put("ok", true).put("id", msgId)) },
                            onFailure = { err -> writeJson(out, 500, JSONObject().put("ok", false).put("error", err.message ?: "Send failed")) }
                        )
                    }
                    else -> {
                        writeJson(out, 404, JSONObject().put("error", "Not found"))
                    }
                }
            } catch (e: Throwable) {
                Log.w("DesktopWebServer", "Client error: ${e.message}")
            }
        }
    }

    private fun requireAuth(out: OutputStream, token: String, remoteIp: String): Boolean {
        return if (verifyConstantTime(activeToken, token)) {
            registerClient(remoteIp)
            true
        } else {
            writeJson(out, 401, JSONObject().put("error", "Unauthorized. Enter the 6-digit PIN shown on your phone."))
            false
        }
    }

    private fun registerClient(ip: String) {
        val count = synchronized(authenticatedClients) {
            authenticatedClients.add(ip)
            authenticatedClients.size
        }
        val cur = _state.value
        if (cur.isRunning && cur.connectedCount != count) {
            _state.value = cur.copy(connectedCount = count)
        }
    }

    private fun resolveChatTitle(chat: ChatThread): String {
        if (chat.savedVault) return "Saved Messages"
        if (chat.group) return chat.groupName.ifBlank { "Group Chat" }
        if (chat.aiChat) return "ChatWave AI"
        val otherUid = chat.participants.firstOrNull { it != ownerUid }
        return otherUid?.let { chat.participantNames[it] }?.takeIf { it.isNotBlank() } ?: "Chat"
    }

    private fun loadWebIndexHtml(): String {
        return try {
            context.assets.open("desktop-web/index.html").bufferedReader(Charsets.UTF_8).use { it.readText() }
        } catch (_: Throwable) {
            "<!doctype html><html><body><h2>ChatWave Web Companion</h2><p>UI asset unavailable.</p></body></html>"
        }
    }

    private fun writeJson(out: OutputStream, status: Int, json: JSONObject) {
        val reason = when (status) {
            200 -> "OK"; 204 -> "No Content"; 400 -> "Bad Request"; 401 -> "Unauthorized"
            404 -> "Not Found"; 429 -> "Too Many Requests"; else -> "Internal Error"
        }
        writeResponse(out, status, reason, "application/json; charset=utf-8", json.toString().toByteArray(Charsets.UTF_8))
    }

    private fun writeResponse(out: OutputStream, code: Int, reason: String, contentType: String, payload: ByteArray) {
        val header = buildString {
            append("HTTP/1.1 $code $reason\r\n")
            append("Content-Type: $contentType\r\n")
            append("Content-Length: ${payload.size}\r\n")
            append("Cache-Control: no-store\r\n")
            append("X-Content-Type-Options: nosniff\r\n")
            append("Referrer-Policy: no-referrer\r\n")
            append("Connection: close\r\n\r\n")
        }
        out.write(header.toByteArray(Charsets.US_ASCII))
        if (payload.isNotEmpty()) out.write(payload)
        out.flush()
    }

    private fun readAsciiLine(input: BufferedInputStream): String? {
        val buf = ByteArrayOutputStream()
        while (true) {
            val b = input.read()
            if (b == -1) return if (buf.size() == 0) null else buf.toString(Charsets.US_ASCII.name())
            if (b == '\n'.code) break
            if (b != '\r'.code) buf.write(b)
            if (buf.size() > 8192) break
        }
        return buf.toString(Charsets.US_ASCII.name())
    }

    private fun readFixedBytes(input: BufferedInputStream, len: Int): ByteArray {
        val result = ByteArray(len)
        var offset = 0
        while (offset < len) {
            val read = input.read(result, offset, len - offset)
            if (read == -1) break
            offset += read
        }
        return if (offset == len) result else result.copyOf(offset)
    }

    private fun bindAvailablePort(range: IntRange): ServerSocket? {
        for (port in range) {
            try {
                return ServerSocket(port).apply { reuseAddress = true }
            } catch (_: Throwable) {}
        }
        return null
    }

    companion object {
        fun verifyConstantTime(expected: String, provided: String): Boolean {
            if (expected.isEmpty() || provided.isEmpty()) return false
            return MessageDigest.isEqual(
                expected.toByteArray(Charsets.UTF_8),
                provided.toByteArray(Charsets.UTF_8)
            )
        }

        fun parseQuery(query: String): Map<String, String> {
            if (query.isBlank()) return emptyMap()
            val map = mutableMapOf<String, String>()
            query.split("&").forEach { part ->
                val eq = part.indexOf('=')
                if (eq > 0) {
                    val k = part.substring(0, eq).trim()
                    val v = runCatching {
                        URLDecoder.decode(part.substring(eq + 1), StandardCharsets.UTF_8.name())
                    }.getOrDefault(part.substring(eq + 1))
                    map[k] = v
                }
            }
            return map
        }

        fun findLocalIpv4Address(): String? {
            return try {
                val ifaces = NetworkInterface.getNetworkInterfaces() ?: return null
                var fallback: String? = null
                for (iface in ifaces) {
                    if (!iface.isUp || iface.isLoopback) continue
                    val name = iface.name.orEmpty().lowercase()
                    val isPreferred = name.startsWith("wlan") || name.startsWith("ap") ||
                        name.startsWith("swlan") || name.startsWith("eth")
                    val isAvoided = name.startsWith("tun") || name.startsWith("ppp") ||
                        name.startsWith("rmnet") || name.startsWith("ccmni")
                    val addrs = iface.inetAddresses
                    while (addrs.hasMoreElements()) {
                        val addr = addrs.nextElement()
                        if (addr is Inet4Address && !addr.isLoopbackAddress && addr.isSiteLocalAddress) {
                            val ip = addr.hostAddress ?: continue
                            if (isPreferred) return ip
                            if (!isAvoided && fallback == null) fallback = ip
                        }
                    }
                }
                fallback
            } catch (_: Throwable) {
                null
            }
        }
    }
}
