package com.example.data

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.util.Base64
import android.util.Log
import com.example.R
import com.example.model.BroadcastChannel
import com.example.model.CallSession
import com.example.model.CatalogProduct
import com.example.model.ChannelPost
import com.example.model.ChatMessage
import com.example.model.ChatThread
import com.example.model.CommunityHub
import com.example.model.DeviceSession
import com.example.model.IceCandidateData
import com.example.model.MeetingChatMessage
import com.example.model.MeetingSession
import com.example.model.SketchStroke
import com.example.model.StatusStory
import com.example.model.UserProfile
import com.example.util.BlurHashUtils
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.ImagePart
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ResponseModality
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.SetOptions
import com.google.firebase.storage.FirebaseStorage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.UUID

data class FileAttachmentPayload(
    val base64: String,
    val fileName: String,
    val fileSize: Long
)

class ChatRepository(context: Context) {
    private val appContext = context.applicationContext
    private val dbId by lazy {
        try { appContext.getString(R.string.firestore_database_id) } catch (_: Throwable) { "" }
    }
    private val firestore: FirebaseFirestore by lazy {
        try {
            if (dbId.isNotBlank() && dbId != "(default)") {
                FirebaseFirestore.getInstance(dbId)
            } else {
                FirebaseFirestore.getInstance()
            }
        } catch (_: Throwable) {
            FirebaseFirestore.getInstance()
        }
    }

    private val primaryAiModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig { thinkingLevel = ThinkingLevel.LOW }
            }
        )
    }

    private val fallbackAiModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig { thinkingLevel = ThinkingLevel.MINIMAL }
            }
        )
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val msg = e.message.orEmpty().lowercase()
            if ("app check" in msg || Regex("\\b(?:400|401|403)\\b").containsMatchIn(msg)) return false
            return Regex("\\b(?:429|503|504)\\b").containsMatchIn(msg) ||
                listOf("unavailable", "overloaded", "high demand", "quota", "rate limit", "too many requests").any { it in msg }
        }
        return false
    }

    private suspend fun runAiText(prompt: String): String {
        return try {
            withTimeout(25_000L) {
                primaryAiModel.generateContent(prompt).text?.trim().orEmpty()
            }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            withTimeout(35_000L) {
                fallbackAiModel.generateContent(prompt).text?.trim().orEmpty()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) throw e
            currentCoroutineContext().ensureActive()
            withTimeout(35_000L) {
                fallbackAiModel.generateContent(prompt).text?.trim().orEmpty()
            }
        }
    }

    private suspend fun runAiContent(promptContent: com.google.firebase.ai.type.Content): String {
        return try {
            withTimeout(25_000L) {
                primaryAiModel.generateContent(promptContent).text?.trim().orEmpty()
            }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            withTimeout(35_000L) {
                fallbackAiModel.generateContent(promptContent).text?.trim().orEmpty()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) throw e
            currentCoroutineContext().ensureActive()
            withTimeout(35_000L) {
                fallbackAiModel.generateContent(promptContent).text?.trim().orEmpty()
            }
        }
    }

    suspend fun saveOrUpdateUser(user: UserProfile) {
        val cleanName = user.name.trim()
        val data = mutableMapOf<String, Any>(
            "uid" to user.uid,
            "name" to cleanName,
            "email" to user.email.lowercase(),
            "username" to user.username.lowercase().removePrefix("@").trim(),
            "phoneNumber" to user.phoneNumber.trim(),
            "instagramHandle" to user.instagramHandle.lowercase().removePrefix("@").trim(),
            "photoUrl" to user.photoUrl,
            "status" to user.status,
            "online" to (user.online && user.showOnlineStatus),
            "showReadReceipts" to user.showReadReceipts,
            "showOnlineStatus" to user.showOnlineStatus,
            "lastSeenVisibility" to user.lastSeenVisibility,
            "photoVisibility" to user.photoVisibility,
            "bioVisibility" to user.bioVisibility,
            "statusVisibility" to user.statusVisibility,
            "businessAccount" to user.businessAccount,
            "businessCategory" to user.businessCategory.trim(),
            "businessGreeting" to user.businessGreeting.trim(),
            "businessAwayMessage" to user.businessAwayMessage.trim(),
            "awayReplyEnabled" to user.awayReplyEnabled,
            "catalogItems" to user.catalogItems.map { item ->
                mapOf(
                    "id" to item.id,
                    "title" to item.title,
                    "priceLabel" to item.priceLabel,
                    "description" to item.description,
                    "imageBase64" to item.imageBase64
                )
            },
            "lastSeen" to FieldValue.serverTimestamp()
        )
        if (user.e2eePublicKey.isNotBlank()) {
            data["e2eePublicKey"] = user.e2eePublicKey
        }
        firestore.collection("users").document(user.uid).set(data, SetOptions.merge()).await()

        // Best-effort sync of updated DP and display name across user's chat threads
        try {
            val chatDocs = firestore.collection("chats")
                .whereArrayContains("participants", user.uid)
                .get()
                .await()
            chatDocs.documents.forEach { doc ->
                val isVault = doc.getBoolean("savedVault") == true || doc.id.startsWith("vault_")
                if (!isVault) {
                    val updates = mutableMapOf<String, Any>(
                        "participantPhotos.${user.uid}" to user.photoUrl
                    )
                    if (cleanName.isNotBlank()) {
                        updates["participantNames.${user.uid}"] = cleanName
                    }
                    doc.reference.update(updates)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("ChatRepo", "Profile chat sync warning: ${e.message}")
        }
    }

    suspend fun updatePresence(uid: String, online: Boolean) {
        if (uid.isBlank()) return
        try {
            firestore.collection("users").document(uid).set(
                mapOf(
                    "online" to online,
                    "lastSeen" to FieldValue.serverTimestamp()
                ),
                SetOptions.merge()
            ).await()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("ChatRepo", "Presence update skipped: ${e.message}")
        }
    }

    suspend fun updateFcmToken(uid: String, token: String) {
        if (uid.isBlank() || token.isBlank()) return
        try {
            firestore.collection("users").document(uid)
                .set(mapOf("fcmToken" to token), SetOptions.merge())
                .await()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("ChatRepo", "FCM token sync skipped: ${e.message}")
        }
    }

    fun DocumentSnapshot.toUserProfileSafe(): UserProfile? {
        if (!exists()) return null
        return try {
            toObject(UserProfile::class.java)?.let { profile ->
                if (profile.uid.isBlank()) profile.copy(uid = id) else profile
            }
        } catch (_: Exception) {
            try {
                val d = data ?: return null
                UserProfile(
                    uid = (d["uid"] as? String)?.takeIf { it.isNotBlank() } ?: id,
                    name = d["name"] as? String ?: "",
                    email = d["email"] as? String ?: "",
                    username = d["username"] as? String ?: "",
                    phoneNumber = d["phoneNumber"] as? String ?: "",
                    instagramHandle = d["instagramHandle"] as? String ?: "",
                    photoUrl = d["photoUrl"] as? String ?: "",
                    status = d["status"] as? String ?: "Hey there! I am using ChatWave.",
                    online = d["online"] as? Boolean ?: false,
                    showReadReceipts = d["showReadReceipts"] as? Boolean ?: true,
                    showOnlineStatus = d["showOnlineStatus"] as? Boolean ?: true,
                    e2eePublicKey = d["e2eePublicKey"] as? String ?: "",
                    blockedUserIds = (d["blockedUserIds"] as? List<*>)?.filterIsInstance<String>() ?: emptyList(),
                    lastSeenVisibility = d["lastSeenVisibility"] as? String ?: "Everyone",
                    photoVisibility = d["photoVisibility"] as? String ?: "Everyone",
                    bioVisibility = d["bioVisibility"] as? String ?: "Everyone",
                    statusVisibility = d["statusVisibility"] as? String ?: "Everyone",
                    businessAccount = d["businessAccount"] as? Boolean ?: false,
                    businessCategory = d["businessCategory"] as? String ?: "",
                    businessGreeting = d["businessGreeting"] as? String ?: "",
                    businessAwayMessage = d["businessAwayMessage"] as? String ?: "",
                    awayReplyEnabled = d["awayReplyEnabled"] as? Boolean ?: false,
                    lastSeen = d["lastSeen"] as? Timestamp
                )
            } catch (_: Exception) {
                null
            }
        }
    }

    suspend fun getUser(uid: String): UserProfile? {
        if (uid.isBlank()) return null
        return try {
            val snapshot = firestore.collection("users").document(uid).get().await()
            snapshot.toUserProfileSafe()
        } catch (e: Exception) {
            Log.w("ChatRepo", "getUser warning for $uid: ${e.message}")
            null
        }
    }

    suspend fun ensureUserE2eeKey(uid: String, publicKeyB64: String) {
        if (uid.isBlank() || publicKeyB64.isBlank()) return
        try {
            firestore.collection("users").document(uid)
                .set(mapOf("e2eePublicKey" to publicKeyB64), SetOptions.merge())
                .await()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("ChatRepo", "E2EE key publish skipped: ${e.message}")
        }
    }

    suspend fun registerDeviceSession(
        uid: String,
        deviceId: String,
        deviceName: String,
        appVersion: String
    ) {
        if (uid.isBlank() || deviceId.isBlank()) return
        try {
            val data = mapOf(
                "deviceId" to deviceId,
                "deviceName" to deviceName,
                "platform" to "Android ${Build.VERSION.RELEASE}",
                "appVersion" to appVersion,
                "lastActive" to FieldValue.serverTimestamp()
            )
            firestore.collection("users").document(uid)
                .collection("sessions").document(deviceId)
                .set(data, SetOptions.merge())
                .await()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("ChatRepo", "Session sync skipped: ${e.message}")
        }
    }

    fun observeDeviceSessions(uid: String): Flow<List<DeviceSession>> = callbackFlow {
        if (uid.isBlank()) {
            trySend(emptyList())
            awaitClose { }
            return@callbackFlow
        }
        val listener = firestore.collection("users").document(uid)
            .collection("sessions")
            .orderBy("lastActive", Query.Direction.DESCENDING)
            .addSnapshotListener { snapshot, error ->
                if (error != null) return@addSnapshotListener
                val sessions = snapshot?.documents?.mapNotNull { doc ->
                    try { doc.toObject(DeviceSession::class.java)?.copy(id = doc.id) } catch (_: Exception) { null }
                } ?: emptyList()
                trySend(sessions)
            }
        awaitClose { listener.remove() }
    }

    suspend fun revokeDeviceSession(uid: String, sessionId: String) {
        if (uid.isBlank() || sessionId.isBlank()) return
        if (com.example.util.WebPairingHelper.isWebSessionDocId(sessionId)) {
            val rawId = com.example.util.WebPairingHelper.extractRawWebSessionId(sessionId)
            try {
                firestore.collection("webSessions").document(rawId)
                    .set(mapOf("status" to "revoked", "revokedAt" to FieldValue.serverTimestamp()), SetOptions.merge())
                    .await()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("ChatRepo", "Web session revoke note: ${e.message}")
            }
        }
        firestore.collection("users").document(uid)
            .collection("sessions").document(sessionId)
            .delete().await()
    }

    suspend fun approveWebSession(
        sessionId: String,
        pairKey: String,
        ownerUid: String,
        ownerName: String,
        browserName: String
    ): Result<String> {
        val cleanId = sessionId.trim()
        if (cleanId.length < 16 || ownerUid.isBlank()) {
            return Result.failure(IllegalArgumentException("Invalid QR pairing session"))
        }
        return try {
            val ref = firestore.collection("webSessions").document(cleanId)
            val snap = ref.get().await()
            if (!snap.exists()) {
                return Result.failure(IllegalStateException("Pairing session expired or not found. Refresh the QR code on desktop."))
            }
            val data = snap.data ?: emptyMap()
            val status = data["status"] as? String ?: ""
            if (status != "pending") {
                return Result.failure(IllegalStateException("This QR session is already $status. Click 'New QR' on desktop."))
            }
            if (pairKey.isNotBlank()) {
                val expectedHash = data["pairKeyHash"] as? String ?: ""
                val providedHash = com.example.util.WebPairingHelper.sha256Hex(pairKey)
                if (expectedHash.isNotBlank() && !expectedHash.equals(providedHash, ignoreCase = true)) {
                    return Result.failure(SecurityException("QR pairing key verification failed."))
                }
            }
            val resolvedBrowser = (data["browserName"] as? String)?.takeIf { it.isNotBlank() } ?: browserName.ifBlank { "Web / Desktop Browser" }
            val pairCode = data["pairCode"] as? String ?: ""
            ref.update(
                mapOf(
                    "status" to "approved",
                    "ownerUid" to ownerUid,
                    "ownerName" to ownerName.ifBlank { "ChatWave User" },
                    "approvedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            if (pairCode.isNotBlank()) {
                try { firestore.collection("pairingCodes").document(pairCode).delete().await() } catch (_: Exception) {}
            }
            firestore.collection("users").document(ownerUid)
                .collection("sessions").document("web_$cleanId")
                .set(
                    mapOf(
                        "deviceId" to "web_$cleanId",
                        "deviceName" to resolvedBrowser,
                        "platform" to "Web / Desktop",
                        "appVersion" to "Web v2.0",
                        "lastActive" to FieldValue.serverTimestamp()
                    ),
                    SetOptions.merge()
                ).await()
            Result.success(resolvedBrowser)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun approveWebSessionByCode(
        rawCode: String,
        ownerUid: String,
        ownerName: String
    ): Result<String> {
        val code = com.example.util.WebPairingHelper.normalizePairCode(rawCode)
        if (code.length != 8) {
            return Result.failure(IllegalArgumentException("Enter the full 8-character pairing code shown on desktop."))
        }
        return try {
            val lookup = firestore.collection("pairingCodes").document(code).get().await()
            if (!lookup.exists()) {
                return Result.failure(IllegalStateException("Pairing code '$code' not found or expired. Generate a new code on desktop."))
            }
            val sessionId = lookup.getString("sessionId").orEmpty()
            if (sessionId.length < 16) {
                return Result.failure(IllegalStateException("Invalid session linked to this pairing code."))
            }
            approveWebSession(
                sessionId = sessionId,
                pairKey = "",
                ownerUid = ownerUid,
                ownerName = ownerName,
                browserName = "Web / Desktop Browser"
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun observeAllUsers(currentUserId: String): Flow<List<UserProfile>> = callbackFlow {
        val listener = firestore.collection("users")
            .limit(100)
            .addSnapshotListener(
                com.google.firebase.firestore.MetadataChanges.EXCLUDE
            ) { snapshot, error ->
                if (error != null) {
                    Log.w("ChatRepo", "observeAllUsers error: ${error.message}")
                    return@addSnapshotListener
                }
                val users = snapshot?.documents?.mapNotNull { doc ->
                    doc.toUserProfileSafe()
                }?.filter { it.uid != currentUserId }
                    ?.sortedByDescending { it.online } ?: emptyList()
                trySend(users)
            }
        awaitClose { listener.remove() }
    }

    fun observeChats(currentUserId: String): Flow<List<ChatThread>> = callbackFlow {
        if (currentUserId.isBlank()) {
            trySend(emptyList())
            awaitClose { }
            return@callbackFlow
        }
        val listener = firestore.collection("chats")
            .whereArrayContains("participants", currentUserId)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    Log.w("ChatRepo", "observeChats error: ${error.message}")
                    return@addSnapshotListener
                }
                val chats = snapshot?.documents?.mapNotNull { doc ->
                    try {
                        val rawAi = doc.getBoolean("aiChat") ?: doc.getBoolean("isAiChat") ?: false
                        val rawVault = doc.getBoolean("savedVault") ?: doc.id.startsWith("vault_")
                        doc.toObject(ChatThread::class.java)?.copy(
                            id = doc.id,
                            aiChat = rawAi,
                            savedVault = rawVault
                        )
                    } catch (_: Exception) { null }
                } ?: emptyList()
                val sorted = chats.sortedWith(
                    compareByDescending<ChatThread> { currentUserId in it.pinnedBy }
                        .thenByDescending { it.updatedAt?.seconds ?: 0L }
                )
                trySend(sorted)
            }
        awaitClose { listener.remove() }
    }

    fun observeChat(chatId: String): Flow<ChatThread?> = callbackFlow {
        if (chatId.isBlank()) {
            trySend(null)
            awaitClose { }
            return@callbackFlow
        }
        val listener = firestore.collection("chats").document(chatId)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    Log.w("ChatRepo", "observeChat error: ${error.message}")
                    return@addSnapshotListener
                }
                val chat = snapshot?.takeIf { it.exists() }?.let { doc ->
                    try {
                        val rawAi = doc.getBoolean("aiChat") ?: doc.getBoolean("isAiChat") ?: false
                        val rawVault = doc.getBoolean("savedVault") ?: doc.id.startsWith("vault_")
                        doc.toObject(ChatThread::class.java)?.copy(
                            id = doc.id,
                            aiChat = rawAi,
                            savedVault = rawVault
                        )
                    } catch (_: Exception) { null }
                }
                trySend(chat)
            }
        awaitClose { listener.remove() }
    }

    fun observeMessages(chatId: String): Flow<List<ChatMessage>> = callbackFlow {
        if (chatId.isBlank()) {
            trySend(emptyList())
            awaitClose { }
            return@callbackFlow
        }
        val listener = firestore.collection("chats").document(chatId)
            .collection("messages")
            .orderBy("timestamp", Query.Direction.ASCENDING)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    Log.w("ChatRepo", "observeMessages error: ${error.message}")
                    return@addSnapshotListener
                }
                val messages = snapshot?.documents?.mapNotNull { doc ->
                    try { doc.toObject(ChatMessage::class.java)?.copy(id = doc.id) } catch (_: Exception) { null }
                } ?: emptyList()
                trySend(messages)
            }
        awaitClose { listener.remove() }
    }

    suspend fun getOrCreateChat(
        currentUser: UserProfile,
        otherUser: UserProfile
    ): String {
        val query = firestore.collection("chats")
            .whereArrayContains("participants", currentUser.uid)
            .get()
            .await()

        for (doc in query.documents) {
            val participants = doc.get("participants") as? List<*>
            val isGroup = doc.getBoolean("group") ?: false
            val isAi = doc.getBoolean("aiChat") ?: doc.getBoolean("isAiChat") ?: false
            if (!isGroup && !isAi && participants != null && participants.contains(otherUser.uid) && participants.size == 2) {
                return doc.id
            }
        }

        val newChatRef = firestore.collection("chats").document()
        val data = mapOf(
            "participants" to listOf(currentUser.uid, otherUser.uid),
            "participantNames" to mapOf(
                currentUser.uid to currentUser.name.ifBlank { currentUser.username },
                otherUser.uid to otherUser.name.ifBlank { otherUser.username }
            ),
            "participantPhotos" to mapOf(
                currentUser.uid to currentUser.photoUrl,
                otherUser.uid to otherUser.photoUrl
            ),
            "group" to false,
            "groupName" to "",
            "adminId" to currentUser.uid,
            "aiChat" to false,
            "lastMessage" to "Say hello!",
            "lastSenderId" to currentUser.uid,
            "updatedAt" to FieldValue.serverTimestamp(),
            "unreadCounts" to mapOf(currentUser.uid to 0, otherUser.uid to 0),
            "typingUsers" to emptyMap<String, Boolean>(),
            "pinnedBy" to emptyList<String>(),
            "mutedBy" to emptyList<String>(),
            "archivedBy" to emptyList<String>(),
            "pinnedMessageId" to "",
            "pinnedMessageText" to "",
            "disappearSeconds" to 0L,
            "lastMessageReadBy" to listOf(currentUser.uid)
        )
        newChatRef.set(data).await()
        return newChatRef.id
    }

    suspend fun createGroupChat(
        creator: UserProfile,
        groupName: String,
        members: List<UserProfile>
    ): String {
        val allUsers = (listOf(creator) + members).distinctBy { it.uid }
        val participants = allUsers.map { it.uid }
        val names = allUsers.associate { it.uid to it.name.ifBlank { it.username } }
        val photos = allUsers.associate { it.uid to it.photoUrl }
        val unread = participants.associateWith { 0 }

        val newChatRef = firestore.collection("chats").document()
        val data = mapOf(
            "participants" to participants,
            "participantNames" to names,
            "participantPhotos" to photos,
            "group" to true,
            "groupName" to groupName.trim(),
            "adminId" to creator.uid,
            "aiChat" to false,
            "lastMessage" to "${creator.name} created group \"$groupName\"",
            "lastSenderId" to creator.uid,
            "updatedAt" to FieldValue.serverTimestamp(),
            "unreadCounts" to unread,
            "typingUsers" to emptyMap<String, Boolean>(),
            "pinnedBy" to emptyList<String>(),
            "mutedBy" to emptyList<String>(),
            "archivedBy" to emptyList<String>(),
            "pinnedMessageId" to "",
            "pinnedMessageText" to "",
            "disappearSeconds" to 0L,
            "lastMessageReadBy" to listOf(creator.uid)
        )
        newChatRef.set(data).await()
        return newChatRef.id
    }

    suspend fun getOrCreateAiChat(currentUser: UserProfile): String {
        val query = firestore.collection("chats")
            .whereArrayContains("participants", currentUser.uid)
            .get()
            .await()

        val existing = query.documents.firstOrNull { doc ->
            doc.getBoolean("aiChat") == true || doc.getBoolean("isAiChat") == true
        }
        if (existing != null) return existing.id

        val newChatRef = firestore.collection("chats").document()
        val data = mapOf(
            "participants" to listOf(currentUser.uid, "chatwave_ai"),
            "participantNames" to mapOf(
                currentUser.uid to currentUser.name.ifBlank { "Me" },
                "chatwave_ai" to "ChatWave AI"
            ),
            "participantPhotos" to emptyMap<String, String>(),
            "group" to false,
            "groupName" to "",
            "adminId" to currentUser.uid,
            "aiChat" to true,
            "lastMessage" to "Hello! Ask me anything in Bengali or English.",
            "lastSenderId" to "chatwave_ai",
            "updatedAt" to FieldValue.serverTimestamp(),
            "unreadCounts" to mapOf(currentUser.uid to 0),
            "typingUsers" to emptyMap<String, Boolean>(),
            "pinnedBy" to listOf(currentUser.uid),
            "mutedBy" to emptyList<String>(),
            "archivedBy" to emptyList<String>(),
            "pinnedMessageId" to "",
            "pinnedMessageText" to "",
            "disappearSeconds" to 0L,
            "lastMessageReadBy" to listOf("chatwave_ai", currentUser.uid)
        )
        newChatRef.set(data).await()
        return newChatRef.id
    }

    suspend fun getOrCreateSavedVault(currentUser: UserProfile): String {
        val vaultId = "vault_${currentUser.uid}"
        val query = firestore.collection("chats")
            .whereArrayContains("participants", currentUser.uid)
            .get()
            .await()

        val existing = query.documents.firstOrNull { doc ->
            doc.id == vaultId || doc.getBoolean("savedVault") == true
        }
        if (existing != null) return existing.id

        val docRef = firestore.collection("chats").document(vaultId)
        val data = mapOf(
            "participants" to listOf(currentUser.uid),
            "participantNames" to mapOf(currentUser.uid to "Saved Vault"),
            "participantPhotos" to emptyMap<String, String>(),
            "group" to false,
            "groupName" to "",
            "adminId" to currentUser.uid,
            "aiChat" to false,
            "savedVault" to true,
            "lastMessage" to "Personal Cloud Vault • Save notes, links & files",
            "lastSenderId" to currentUser.uid,
            "updatedAt" to FieldValue.serverTimestamp(),
            "unreadCounts" to mapOf(currentUser.uid to 0),
            "typingUsers" to emptyMap<String, Boolean>(),
            "pinnedBy" to listOf(currentUser.uid),
            "mutedBy" to listOf(currentUser.uid),
            "archivedBy" to emptyList<String>(),
            "pinnedMessageId" to "",
            "pinnedMessageText" to "",
            "disappearSeconds" to 0L,
            "lastMessageReadBy" to listOf(currentUser.uid)
        )
        docRef.set(data).await()
        return vaultId
    }

    suspend fun setTypingStatus(chatId: String, userId: String, isTyping: Boolean) {
        try {
            firestore.collection("chats").document(chatId)
                .update("typingUsers.$userId", isTyping)
                .await()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {}
    }

    suspend fun togglePinChat(chatId: String, userId: String, currentlyPinned: Boolean) {
        val op = if (currentlyPinned) FieldValue.arrayRemove(userId) else FieldValue.arrayUnion(userId)
        firestore.collection("chats").document(chatId).update("pinnedBy", op).await()
    }

    suspend fun toggleMuteChat(chatId: String, userId: String, currentlyMuted: Boolean) {
        val op = if (currentlyMuted) FieldValue.arrayRemove(userId) else FieldValue.arrayUnion(userId)
        firestore.collection("chats").document(chatId).update("mutedBy", op).await()
    }

    suspend fun toggleArchiveChat(chatId: String, userId: String, currentlyArchived: Boolean) {
        val op = if (currentlyArchived) FieldValue.arrayRemove(userId) else FieldValue.arrayUnion(userId)
        firestore.collection("chats").document(chatId).update("archivedBy", op).await()
    }

    suspend fun pinMessageInChat(chatId: String, messageId: String, previewText: String) {
        firestore.collection("chats").document(chatId).update(
            mapOf(
                "pinnedMessageId" to messageId,
                "pinnedMessageText" to previewText.take(120)
            )
        ).await()
    }

    suspend fun unpinMessageInChat(chatId: String) {
        firestore.collection("chats").document(chatId).update(
            mapOf(
                "pinnedMessageId" to "",
                "pinnedMessageText" to ""
            )
        ).await()
    }

    suspend fun addMemberToGroup(chatId: String, newUser: UserProfile) {
        val ref = firestore.collection("chats").document(chatId)
        ref.update(
            mapOf(
                "participants" to FieldValue.arrayUnion(newUser.uid),
                "participantNames.${newUser.uid}" to newUser.name.ifBlank { newUser.username },
                "participantPhotos.${newUser.uid}" to newUser.photoUrl,
                "unreadCounts.${newUser.uid}" to 0
            )
        ).await()
    }

    suspend fun renameGroupChat(chatId: String, newName: String) {
        if (newName.isBlank()) return
        firestore.collection("chats").document(chatId)
            .update("groupName", newName.trim())
            .await()
    }

    suspend fun leaveGroupChat(chatId: String, userId: String, userName: String) {
        if (chatId.isBlank() || userId.isBlank()) return
        val ref = firestore.collection("chats").document(chatId)
        val snap = ref.get().await()
        val participants = (snap.get("participants") as? List<*>)?.mapNotNull { it as? String }.orEmpty()
        if (userId !in participants) return
        val currentAdmin = snap.getString("adminId").orEmpty()
        val remaining = participants.filter { it != userId }
        val updates = mutableMapOf<String, Any>(
            "participants" to FieldValue.arrayRemove(userId),
            "participantNames.$userId" to FieldValue.delete(),
            "participantPhotos.$userId" to FieldValue.delete(),
            "unreadCounts.$userId" to FieldValue.delete(),
            "pinnedBy" to FieldValue.arrayRemove(userId),
            "mutedBy" to FieldValue.arrayRemove(userId),
            "lastMessage" to "${userName.ifBlank { "Member" }} left the group",
            "lastSenderId" to userId,
            "updatedAt" to FieldValue.serverTimestamp()
        )
        if (currentAdmin == userId && remaining.isNotEmpty()) {
            updates["adminId"] = remaining.first()
        }
        ref.update(updates).await()
    }

    suspend fun toggleBlockUser(currentUid: String, targetUid: String, currentlyBlocked: Boolean) {
        if (currentUid.isBlank() || targetUid.isBlank() || currentUid == targetUid) return
        val op = if (currentlyBlocked) {
            FieldValue.arrayRemove(targetUid)
        } else {
            FieldValue.arrayUnion(targetUid)
        }
        firestore.collection("users").document(currentUid)
            .update("blockedUserIds", op)
            .await()
    }

    suspend fun addGroupTopic(chatId: String, topicName: String) {
        val clean = topicName.trim().removePrefix("#").take(24)
        if (chatId.isBlank() || clean.isBlank()) return
        firestore.collection("chats").document(chatId)
            .update("topics", FieldValue.arrayUnion(clean))
            .await()
    }

    suspend fun setDisappearingTimer(chatId: String, seconds: Long) {
        firestore.collection("chats").document(chatId)
            .update("disappearSeconds", seconds)
            .await()
    }

    suspend fun markChatAsRead(
        chatId: String,
        userId: String,
        messages: List<ChatMessage>,
        sendReadReceipt: Boolean = true
    ) {
        try {
            firestore.collection("chats").document(chatId)
                .update("unreadCounts.$userId", 0)
                .await()

            if (!sendReadReceipt) return

            firestore.collection("chats").document(chatId)
                .update("lastMessageReadBy", FieldValue.arrayUnion(userId))
                .await()

            val unreadMsgs = messages.filter {
                it.senderId != userId &&
                    it.senderId != "chatwave_ai" &&
                    userId !in it.readBy
            }
            if (unreadMsgs.isNotEmpty()) {
                unreadMsgs.chunked(400).forEach { chunk ->
                    val batch = firestore.batch()
                    chunk.forEach { msg ->
                        val ref = firestore.collection("chats").document(chatId)
                            .collection("messages").document(msg.id)
                        batch.update(ref, "readBy", FieldValue.arrayUnion(userId))
                    }
                    batch.commit().await()
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("ChatRepo", "markChatAsRead warning: ${e.message}")
        }
    }

    suspend fun markChatAsUnread(chatId: String, userId: String) {
        try {
            firestore.collection("chats").document(chatId)
                .update(
                    mapOf(
                        "unreadCounts.$userId" to 1,
                        "lastMessageReadBy" to FieldValue.arrayRemove(userId)
                    )
                )
                .await()

            val latest = firestore.collection("chats").document(chatId)
                .collection("messages")
                .orderBy("timestamp", Query.Direction.DESCENDING)
                .limit(1)
                .get()
                .await()
            val lastDoc = latest.documents.firstOrNull()
            if (lastDoc != null && lastDoc.getString("senderId") != userId) {
                lastDoc.reference.update("readBy", FieldValue.arrayRemove(userId)).await()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("ChatRepo", "markChatAsUnread warning: ${e.message}")
        }
    }

    suspend fun startCallSession(
        caller: UserProfile,
        callee: UserProfile,
        chatId: String,
        callType: String
    ): CallSession {
        val ref = firestore.collection("calls").document()
        val cleanType = if (callType == "video") "video" else "audio"
        val payload = mapOf(
            "callerId" to caller.uid,
            "callerName" to caller.name.ifBlank { caller.username },
            "callerPhoto" to caller.photoUrl,
            "calleeId" to callee.uid,
            "calleeName" to callee.name.ifBlank { callee.username },
            "calleePhoto" to callee.photoUrl,
            "chatId" to chatId,
            "callType" to cleanType,
            "status" to "ringing",
            "callerMicMuted" to false,
            "calleeMicMuted" to false,
            "callerVideoOn" to (cleanType == "video"),
            "calleeVideoOn" to (cleanType == "video"),
            "durationSec" to 0L,
            "offerSdp" to "",
            "answerSdp" to "",
            "createdAt" to FieldValue.serverTimestamp()
        )
        ref.set(payload).await()
        return CallSession(
            id = ref.id,
            callerId = caller.uid,
            callerName = caller.name.ifBlank { caller.username },
            callerPhoto = caller.photoUrl,
            calleeId = callee.uid,
            calleeName = callee.name.ifBlank { callee.username },
            calleePhoto = callee.photoUrl,
            chatId = chatId,
            callType = cleanType,
            status = "ringing",
            callerVideoOn = cleanType == "video",
            calleeVideoOn = cleanType == "video"
        )
    }

    fun observeIncomingCalls(userId: String): Flow<List<CallSession>> = callbackFlow {
        if (userId.isBlank()) {
            trySend(emptyList())
            awaitClose { }
            return@callbackFlow
        }
        val listener = firestore.collection("calls")
            .whereEqualTo("calleeId", userId)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    Log.w("ChatRepo", "observeIncomingCalls listener error: ${error.message}")
                    trySend(emptyList())
                    return@addSnapshotListener
                }
                val cutoffMs = System.currentTimeMillis() - 90_000L
                val calls = snapshot?.documents?.mapNotNull { doc ->
                    doc.toObject(CallSession::class.java)?.copy(id = doc.id)
                }?.filter { call ->
                    val ts = call.createdAt?.toDate()?.time ?: System.currentTimeMillis()
                    call.status == "ringing" && ts >= cutoffMs
                }?.sortedByDescending { it.createdAt?.toDate()?.time ?: 0L } ?: emptyList()
                trySend(calls)
            }
        awaitClose { listener.remove() }
    }

    fun observeRecentCalls(userId: String): Flow<List<CallSession>> = callbackFlow {
        if (userId.isBlank()) {
            trySend(emptyList())
            awaitClose { }
            return@callbackFlow
        }
        var asCaller = emptyList<CallSession>()
        var asCallee = emptyList<CallSession>()

        fun emitCombined() {
            val combined = (asCaller + asCallee)
                .distinctBy { it.id }
                .sortedByDescending { it.createdAt?.toDate()?.time ?: 0L }
                .take(30)
            trySend(combined)
        }

        val callerListener = firestore.collection("calls")
            .whereEqualTo("callerId", userId)
            .limit(20)
            .addSnapshotListener { snap, err ->
                if (err == null) {
                    asCaller = snap?.documents?.mapNotNull { it.toObject(CallSession::class.java)?.copy(id = it.id) } ?: emptyList()
                    emitCombined()
                }
            }
        val calleeListener = firestore.collection("calls")
            .whereEqualTo("calleeId", userId)
            .limit(20)
            .addSnapshotListener { snap, err ->
                if (err == null) {
                    asCallee = snap?.documents?.mapNotNull { it.toObject(CallSession::class.java)?.copy(id = it.id) } ?: emptyList()
                    emitCombined()
                }
            }
        awaitClose {
            callerListener.remove()
            calleeListener.remove()
        }
    }

    fun observeCallSession(callId: String): Flow<CallSession?> = callbackFlow {
        val listener = firestore.collection("calls").document(callId)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    Log.w("ChatRepo", "observeCallSession error: ${error.message}")
                    return@addSnapshotListener
                }
                val call = snapshot?.takeIf { it.exists() }?.let { doc ->
                    doc.toObject(CallSession::class.java)?.copy(id = doc.id)
                }
                trySend(call)
            }
        awaitClose { listener.remove() }
    }

    suspend fun saveCallOffer(callId: String, sdp: String) {
        if (callId.isBlank() || sdp.isBlank()) return
        try {
            firestore.collection("calls").document(callId)
                .update("offerSdp", sdp)
                .await()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("ChatRepo", "saveCallOffer failed: ${e.message}")
        }
    }

    suspend fun saveCallAnswer(callId: String, sdp: String) {
        if (callId.isBlank() || sdp.isBlank()) return
        try {
            firestore.collection("calls").document(callId)
                .update("answerSdp", sdp)
                .await()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("ChatRepo", "saveCallAnswer failed: ${e.message}")
        }
    }

    suspend fun addIceCandidate(callId: String, isCaller: Boolean, candidate: IceCandidateData) {
        if (callId.isBlank() || candidate.sdp.isBlank()) return
        val rawCandidate = "${candidate.sdpMid}###${candidate.sdpMLineIndex}###${candidate.sdp}"
        val field = if (isCaller) "callerCandidates" else "calleeCandidates"
        try {
            firestore.collection("calls").document(callId).update(
                field, FieldValue.arrayUnion(rawCandidate)
            ).await()
        } catch (_: Exception) {}

        try {
            firestore.collection("calls").document(callId)
                .collection("iceCandidates")
                .add(
                    mapOf(
                        "senderId" to candidate.senderId,
                        "sdpMid" to candidate.sdpMid,
                        "sdpMLineIndex" to candidate.sdpMLineIndex,
                        "sdp" to candidate.sdp
                    )
                )
                .await()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("ChatRepo", "addIceCandidate failed: ${e.message}")
        }
    }

    suspend fun addIceCandidate(callId: String, candidate: IceCandidateData) {
        addIceCandidate(callId, true, candidate)
    }

    fun observeIceCandidates(callId: String): Flow<List<IceCandidateData>> = callbackFlow {
        if (callId.isBlank()) {
            trySend(emptyList())
            awaitClose { }
            return@callbackFlow
        }
        val listener = firestore.collection("calls").document(callId)
            .collection("iceCandidates")
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    Log.w("ChatRepo", "observeIceCandidates error: ${error.message}")
                    return@addSnapshotListener
                }
                val list = snapshot?.documents?.mapNotNull { doc ->
                    doc.toObject(IceCandidateData::class.java)?.copy(id = doc.id)
                } ?: emptyList()
                trySend(list)
            }
        awaitClose { listener.remove() }
    }

    suspend fun updateCallSnapshot(callId: String, isCaller: Boolean, snapshotBase64: String) {
        if (callId.isBlank() || snapshotBase64.isBlank()) return
        try {
            val field = if (isCaller) "callerVideoSnapshot" else "calleeVideoSnapshot"
            firestore.collection("calls").document(callId)
                .update(field, snapshotBase64)
                .await()
        } catch (_: Exception) {}
    }

    suspend fun sendInCallReaction(callId: String, senderId: String, emoji: String) {
        if (callId.isBlank() || emoji.isBlank()) return
        try {
            firestore.collection("calls").document(callId).update(
                mapOf(
                    "activeReaction" to emoji,
                    "reactionSenderId" to senderId
                )
            ).await()
        } catch (_: Exception) {}
    }

    suspend fun updateCallStatus(callId: String, status: String, durationSec: Long = 0L) {
        if (callId.isBlank()) return
        try {
            val updates = mutableMapOf<String, Any>("status" to status)
            if (durationSec > 0L) updates["durationSec"] = durationSec
            firestore.collection("calls").document(callId).update(updates).await()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {}
    }

    suspend fun updateCallMediaState(
        callId: String,
        isCaller: Boolean,
        micMuted: Boolean,
        videoOn: Boolean
    ) {
        if (callId.isBlank()) return
        try {
            val updates = if (isCaller) {
                mapOf("callerMicMuted" to micMuted, "callerVideoOn" to videoOn)
            } else {
                mapOf("calleeMicMuted" to micMuted, "calleeVideoOn" to videoOn)
            }
            firestore.collection("calls").document(callId).update(updates).await()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {}
    }

    // ==========================================
    // MEETINGS & CONFERENCE ROOM OPERATIONS
    // ==========================================

    suspend fun createMeeting(hostUser: UserProfile, title: String): String {
        val meetingId = firestore.collection("meetings").document().id
        val randCode = "meet-" + (100..999).random() + "-" + (100..999).random()
        val data = mapOf(
            "meetingCode" to randCode,
            "title" to title.ifBlank { "ChatWave Meeting" },
            "hostId" to hostUser.uid,
            "hostName" to hostUser.name,
            "hostPhoto" to hostUser.photoUrl,
            "status" to "active",
            "participants" to listOf(hostUser.uid),
            "participantNames" to mapOf(hostUser.uid to hostUser.name),
            "participantPhotos" to mapOf(hostUser.uid to hostUser.photoUrl),
            "participantMuted" to mapOf(hostUser.uid to false),
            "participantVideoOff" to mapOf(hostUser.uid to false),
            "createdAt" to Timestamp.now()
        )
        firestore.collection("meetings").document(meetingId).set(data).await()
        return meetingId
    }

    suspend fun joinMeeting(codeOrId: String, user: UserProfile): MeetingSession? {
        val clean = codeOrId.trim()
        val doc = if (clean.startsWith("meet-")) {
            firestore.collection("meetings")
                .whereEqualTo("meetingCode", clean)
                .whereEqualTo("status", "active")
                .limit(1)
                .get().await().documents.firstOrNull()
        } else {
            val d = firestore.collection("meetings").document(clean).get().await()
            if (d.exists() && d.getString("status") == "active") d else null
        } ?: return null
        val meeting = doc.toObject(MeetingSession::class.java)?.copy(id = doc.id) ?: return null

        firestore.collection("meetings").document(doc.id).update(
            mapOf(
                "participants" to FieldValue.arrayUnion(user.uid),
                "participantNames.${user.uid}" to user.name,
                "participantPhotos.${user.uid}" to user.photoUrl,
                "participantMuted.${user.uid}" to false,
                "participantVideoOff.${user.uid}" to false
            )
        ).await()

        return meeting
    }

    suspend fun leaveMeeting(meetingId: String, userId: String, isHost: Boolean) {
        if (meetingId.isBlank()) return
        try {
            val doc = firestore.collection("meetings").document(meetingId).get().await()
            val meeting = doc.toObject(MeetingSession::class.java)
            if (meeting != null && isHost && meeting.participants.size <= 1) {
                firestore.collection("meetings").document(meetingId)
                    .update("status", "ended").await()
            } else {
                firestore.collection("meetings").document(meetingId).update(
                    mapOf(
                        "participants" to FieldValue.arrayRemove(userId),
                        "participantSnapshots.$userId" to FieldValue.delete()
                    )
                ).await()
            }
        } catch (_: Exception) {}
    }

    suspend fun endMeeting(meetingId: String) {
        if (meetingId.isBlank()) return
        try {
            firestore.collection("meetings").document(meetingId)
                .update("status", "ended").await()
        } catch (_: Exception) {}
    }

    suspend fun updateMeetingMedia(meetingId: String, userId: String, micMuted: Boolean, videoOff: Boolean) {
        if (meetingId.isBlank() || userId.isBlank()) return
        try {
            firestore.collection("meetings").document(meetingId).update(
                mapOf(
                    "participantMuted.$userId" to micMuted,
                    "participantVideoOff.$userId" to videoOff
                )
            ).await()
        } catch (_: Exception) {}
    }

    suspend fun updateMeetingSnapshot(meetingId: String, userId: String, snapshotBase64: String) {
        if (meetingId.isBlank() || userId.isBlank() || snapshotBase64.isBlank()) return
        try {
            firestore.collection("meetings").document(meetingId).update(
                "participantSnapshots.$userId", snapshotBase64
            ).await()
        } catch (_: Exception) {}
    }

    suspend fun setMeetingScreenSharing(meetingId: String, sharingUid: String) {
        if (meetingId.isBlank()) return
        try {
            firestore.collection("meetings").document(meetingId).update(
                "screenSharingUid", sharingUid
            ).await()
        } catch (_: Exception) {}
    }

    fun observeMeeting(meetingId: String): Flow<MeetingSession?> = callbackFlow {
        if (meetingId.isBlank()) {
            trySend(null)
            awaitClose { }
            return@callbackFlow
        }
        val listener = firestore.collection("meetings").document(meetingId)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    return@addSnapshotListener
                }
                val meeting = snapshot?.takeIf { it.exists() }?.let { doc ->
                    doc.toObject(MeetingSession::class.java)?.copy(id = doc.id)
                }
                trySend(meeting)
            }
        awaitClose { listener.remove() }
    }

    suspend fun sendMeetingMessage(meetingId: String, senderId: String, senderName: String, text: String) {
        if (meetingId.isBlank() || text.isBlank()) return
        val msg = MeetingChatMessage(
            senderId = senderId,
            senderName = senderName,
            text = text.trim(),
            timestamp = Timestamp.now()
        )
        firestore.collection("meetings").document(meetingId)
            .collection("messages").add(msg).await()
    }

    fun observeMeetingMessages(meetingId: String): Flow<List<MeetingChatMessage>> = callbackFlow {
        if (meetingId.isBlank()) {
            trySend(emptyList())
            awaitClose { }
            return@callbackFlow
        }
        val listener = firestore.collection("meetings").document(meetingId)
            .collection("messages")
            .orderBy("timestamp", Query.Direction.ASCENDING)
            .addSnapshotListener { snapshot, error ->
                if (error != null) return@addSnapshotListener
                val messages = snapshot?.documents?.mapNotNull { doc ->
                    doc.toObject(MeetingChatMessage::class.java)?.copy(id = doc.id)
                } ?: emptyList()
                trySend(messages)
            }
        awaitClose { listener.remove() }
    }

    fun observeActiveMeetings(): Flow<List<MeetingSession>> = callbackFlow {
        val listener = firestore.collection("meetings")
            .whereEqualTo("status", "active")
            .limit(20)
            .addSnapshotListener { snapshot, error ->
                if (error != null) return@addSnapshotListener
                val list = snapshot?.documents?.mapNotNull { doc ->
                    doc.toObject(MeetingSession::class.java)?.copy(id = doc.id)
                }?.sortedByDescending { it.createdAt?.toDate()?.time ?: 0L } ?: emptyList()
                trySend(list)
            }
        awaitClose { listener.remove() }
    }

    suspend fun generateMeetingRecapWithAi(
        title: String,
        participantNames: List<String>,
        messages: List<MeetingChatMessage>
    ): String {
        val transcript = messages.joinToString("\n") { "${it.senderName}: ${it.text}" }
        val prompt = """
            Generate a crisp, structured Meeting Recap & Action Items for:
            Meeting Title: $title
            Participants: ${participantNames.joinToString(", ").ifBlank { "Host" }}
            In-Meeting Notes / Chat:
            ${transcript.ifBlank { "No text messages sent yet during the meeting." }}
            
            Format with bullet points:
            - Summary
            - Action Items / Next Steps
            Keep it clear and concise.
        """.trimIndent()
        return try {
            runAiText(prompt).ifBlank { "No recap generated." }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            "Recap unavailable: ${e.localizedMessage}"
        }
    }

    suspend fun generateCallMeetingNotesWithAi(
        sessionTitle: String,
        durationSec: Long,
        participants: List<String>,
        notesOrChat: String
    ): String {
        val mins = durationSec / 60
        val secs = durationSec % 60
        val durLabel = "${mins}m ${secs}s"
        val prompt = """
            Create a structured bilingual (Bengali + English) Call/Meeting Notes & Actionable Task List.
            Session: $sessionTitle
            Duration: $durLabel
            Participants: ${participants.joinToString(", ").ifBlank { "Participants" }}
            Context / Discussion Notes:
            ${notesOrChat.ifBlank { "General call / meeting session completed. Generate starter follow-up & review tasks." }}

            Output cleanly using these exact section headers:
            SUMMARY (EN):
            - 2-3 concise bullet points

            সারাংশ (বাংলা):
            - ২-৩টি স্পষ্ট পয়েন্ট

            TASKS:
            - [Task 1 in English / বাংলা]
            - [Task 2 in English / বাংলা]
            - [Task 3 in English / বাংলা]
        """.trimIndent()
        return try {
            runAiText(prompt).ifBlank {
                "SUMMARY (EN):\n- Call completed ($durLabel)\n\nসারাংশ (বাংলা):\n- কল/মিটিং সম্পন্ন হয়েছে ($durLabel)\n\nTASKS:\n- Follow up on discussed points / আলোচিত বিষয়গুলো ফলো-আপ করুন"
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            "AI Notes unavailable: ${e.localizedMessage}"
        }
    }

    // --- Real-Time Raise Hand & Shared Sketchboard (Calls + Meetings) ---

    suspend fun toggleCallRaiseHand(callId: String, userId: String, currentlyRaised: Boolean) {
        val op = if (currentlyRaised) FieldValue.arrayRemove(userId) else FieldValue.arrayUnion(userId)
        firestore.collection("calls").document(callId).update("raisedHands", op).await()
    }

    suspend fun toggleMeetingRaiseHand(meetingId: String, userId: String, currentlyRaised: Boolean) {
        if (meetingId.isBlank() || userId.isBlank()) return
        try {
            val op = if (currentlyRaised) FieldValue.arrayRemove(userId) else FieldValue.arrayUnion(userId)
            firestore.collection("meetings").document(meetingId).update("raisedHands", op).await()
        } catch (_: Exception) {}
    }

    suspend fun sendMeetingReaction(meetingId: String, senderName: String, emoji: String) {
        if (meetingId.isBlank() || emoji.isBlank()) return
        try {
            firestore.collection("meetings").document(meetingId).update(
                mapOf(
                    "activeReaction" to emoji,
                    "reactionSenderName" to senderName
                )
            ).await()
        } catch (_: Exception) {}
    }

    fun observeCallStrokes(callId: String): Flow<List<SketchStroke>> = callbackFlow {
        if (callId.isBlank()) {
            trySend(emptyList())
            awaitClose { }
            return@callbackFlow
        }
        val listener = firestore.collection("calls").document(callId)
            .collection("strokes")
            .orderBy("createdAt", Query.Direction.ASCENDING)
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    Log.w("ChatRepo", "observeCallStrokes error: ${err.message}")
                    return@addSnapshotListener
                }
                val strokes = snap?.documents?.mapNotNull { doc ->
                    try { doc.toObject(SketchStroke::class.java)?.copy(id = doc.id) } catch (_: Exception) { null }
                } ?: emptyList()
                trySend(strokes)
            }
        awaitClose { listener.remove() }
    }

    suspend fun addCallStroke(callId: String, senderId: String, colorArgb: Long, strokeWidth: Float, points: List<String>) {
        if (points.size < 2) return
        val data = mapOf(
            "senderId" to senderId,
            "colorArgb" to colorArgb,
            "strokeWidth" to strokeWidth,
            "points" to points,
            "createdAt" to FieldValue.serverTimestamp()
        )
        firestore.collection("calls").document(callId).collection("strokes").add(data).await()
    }

    suspend fun clearCallStrokes(callId: String, strokeIds: List<String>) {
        strokeIds.forEach { sid ->
            try {
                firestore.collection("calls").document(callId).collection("strokes").document(sid).delete().await()
            } catch (_: Exception) {}
        }
    }

    fun observeMeetingStrokes(meetingId: String): Flow<List<SketchStroke>> = callbackFlow {
        if (meetingId.isBlank()) {
            trySend(emptyList())
            awaitClose { }
            return@callbackFlow
        }
        val listener = firestore.collection("meetings").document(meetingId)
            .collection("strokes")
            .orderBy("createdAt", Query.Direction.ASCENDING)
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    Log.w("ChatRepo", "observeMeetingStrokes error: ${err.message}")
                    return@addSnapshotListener
                }
                val strokes = snap?.documents?.mapNotNull { doc ->
                    try { doc.toObject(SketchStroke::class.java)?.copy(id = doc.id) } catch (_: Exception) { null }
                } ?: emptyList()
                trySend(strokes)
            }
        awaitClose { listener.remove() }
    }

    suspend fun addMeetingStroke(meetingId: String, senderId: String, colorArgb: Long, strokeWidth: Float, points: List<String>) {
        if (points.size < 2) return
        val data = mapOf(
            "senderId" to senderId,
            "colorArgb" to colorArgb,
            "strokeWidth" to strokeWidth,
            "points" to points,
            "createdAt" to FieldValue.serverTimestamp()
        )
        firestore.collection("meetings").document(meetingId).collection("strokes").add(data).await()
    }

    suspend fun clearMeetingStrokes(meetingId: String, strokeIds: List<String>) {
        strokeIds.forEach { sid ->
            try {
                firestore.collection("meetings").document(meetingId).collection("strokes").document(sid).delete().await()
            } catch (_: Exception) {}
        }
    }

    suspend fun logCallHistoryMessage(
        chatId: String,
        senderId: String,
        senderName: String,
        callType: String,
        status: String,
        durationSec: Long
    ) {
        if (chatId.isBlank()) return
        val icon = if (callType == "video") "📹" else "📞"
        val kind = if (callType == "video") "Video call" else "Voice call"
        val desc = when {
            status == "declined" -> "$icon $kind • Declined"
            status == "missed" || durationSec <= 0L -> "$icon $kind • No answer"
            else -> {
                val mins = durationSec / 60
                val secs = durationSec % 60
                "$icon $kind • ${mins}m ${secs}s"
            }
        }
        sendMessage(
            chatId = chatId,
            senderId = senderId,
            senderName = senderName,
            text = desc,
            fileType = "call"
        )
    }

    suspend fun sendMessage(
        chatId: String,
        senderId: String,
        senderName: String,
        text: String,
        fileData: String = "",
        fileName: String = "",
        fileType: String = "text",
        fileSize: Long = 0L,
        audioDurationSec: Int = 0,
        replyTo: ChatMessage? = null,
        forwarded: Boolean = false,
        spoiler: Boolean = false,
        silent: Boolean = false,
        viewOnce: Boolean = false,
        topicTag: String = "",
        mediaUrl: String = "",
        blurHash: String = ""
    ): String {
        val computedBlur = if (blurHash.isNotBlank()) {
            blurHash
        } else if (fileType == "image" && fileData.isNotBlank()) {
            withContext(Dispatchers.Default) {
                runCatching {
                    val bmp = com.example.util.BitmapSafeUtils.decodeBase64Safe(fileData, maxDim = 96)
                    val hash = bmp?.let { BlurHashUtils.encode(it) } ?: ""
                    bmp?.recycle()
                    hash
                }.getOrDefault("")
            }
        } else {
            ""
        }
        val messageRef = firestore.collection("chats").document(chatId).collection("messages").document()
        val msgMap = mapOf(
            "senderId" to senderId,
            "senderName" to senderName,
            "text" to text,
            "fileData" to fileData,
            "mediaUrl" to mediaUrl,
            "blurHash" to computedBlur,
            "fileName" to fileName,
            "fileType" to fileType,
            "fileSize" to fileSize,
            "audioDurationSec" to audioDurationSec,
            "replyToId" to (replyTo?.id ?: ""),
            "replyToSender" to (replyTo?.senderName ?: ""),
            "replyToText" to (replyTo?.let {
                when {
                    it.deleted -> "Deleted message"
                    it.spoiler -> "🔒 Secret message"
                    it.viewOnce -> "👁️ View-once photo"
                    it.text.startsWith("e2ee:") -> "🔐 Encrypted message"
                    it.text.isNotBlank() -> it.text.take(80)
                    it.fileType == "image" -> "📷 Photo"
                    it.fileType == "audio" -> "🎤 Voice message"
                    else -> "📎 ${it.fileName.ifBlank { "File" }}"
                }
            } ?: ""),
            "reactions" to emptyMap<String, String>(),
            "readBy" to listOf(senderId),
            "starredBy" to emptyList<String>(),
            "pollQuestion" to "",
            "pollOptions" to emptyList<String>(),
            "pollVotes" to emptyMap<String, Long>(),
            "edited" to false,
            "deleted" to false,
            "forwarded" to forwarded,
            "spoiler" to spoiler,
            "silent" to silent,
            "viewOnce" to viewOnce,
            "viewOnceOpened" to false,
            "topicTag" to topicTag,
            "queuedOffline" to false,
            "timestamp" to FieldValue.serverTimestamp()
        )
        messageRef.set(msgMap).await()

        val summary = when {
            viewOnce && fileType == "audio" -> "🔥 Disappearing Voice Note"
            viewOnce -> "👁️ View-Once Photo"
            spoiler -> "🔒 Secret Spoiler Message"
            text.startsWith("e2ee:") -> "🔐 Encrypted Message"
            text.isNotBlank() -> if (silent) "🔕 $text" else text
            fileType == "image" -> "📷 Photo"
            fileType == "video" -> "🎬 Video Clip"
            fileType == "audio" -> "🎤 Voice message (${audioDurationSec}s)"
            else -> "📎 ${fileName.ifBlank { "Document" }}"
        }

        val chatDoc = firestore.collection("chats").document(chatId).get().await()
        val participants = (chatDoc.get("participants") as? List<*>)?.mapNotNull { it as? String } ?: emptyList()

        val chatUpdates = mutableMapOf<String, Any>(
            "lastMessage" to summary,
            "lastSenderId" to senderId,
            "lastMessageReadBy" to listOf(senderId),
            "updatedAt" to FieldValue.serverTimestamp(),
            "typingUsers.$senderId" to false
        )
        for (uid in participants) {
            if (uid != senderId && uid != "chatwave_ai") {
                chatUpdates["unreadCounts.$uid"] = FieldValue.increment(1)
            }
        }
        firestore.collection("chats").document(chatId).update(chatUpdates).await()

        val isAi = chatDoc.getBoolean("aiChat") ?: chatDoc.getBoolean("isAiChat") ?: false
        if (isAi && senderId != "chatwave_ai" && text.isNotBlank()) {
            try {
                firestore.collection("chats").document(chatId)
                    .update("typingUsers.chatwave_ai", true).await()
                val aiReplyText = runAiText(text).ifBlank { "I am here to help!" }
                val aiMsgRef = firestore.collection("chats").document(chatId).collection("messages").document()
                val aiMsgMap = mapOf(
                    "senderId" to "chatwave_ai",
                    "senderName" to "ChatWave AI",
                    "text" to aiReplyText,
                    "fileData" to "",
                    "fileName" to "",
                    "fileType" to "text",
                    "fileSize" to 0L,
                    "audioDurationSec" to 0,
                    "replyToId" to "",
                    "replyToSender" to "",
                    "replyToText" to "",
                    "reactions" to emptyMap<String, String>(),
                    "readBy" to listOf("chatwave_ai", senderId),
                    "starredBy" to emptyList<String>(),
                    "pollQuestion" to "",
                    "pollOptions" to emptyList<String>(),
                    "pollVotes" to emptyMap<String, Long>(),
                    "edited" to false,
                    "deleted" to false,
                    "forwarded" to false,
                    "timestamp" to FieldValue.serverTimestamp()
                )
                aiMsgRef.set(aiMsgMap).await()
                firestore.collection("chats").document(chatId).update(
                    mapOf(
                        "lastMessage" to aiReplyText,
                        "lastSenderId" to "chatwave_ai",
                        "lastMessageReadBy" to listOf("chatwave_ai", senderId),
                        "updatedAt" to FieldValue.serverTimestamp(),
                        "typingUsers.chatwave_ai" to false
                    )
                ).await()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                try {
                    firestore.collection("chats").document(chatId)
                        .update("typingUsers.chatwave_ai", false).await()
                } catch (_: Exception) {}
            }
        }
        return messageRef.id
    }

    suspend fun markViewOnceOpened(chatId: String, messageId: String) {
        try {
            firestore.collection("chats").document(chatId)
                .collection("messages").document(messageId)
                .update(
                    mapOf(
                        "viewOnceOpened" to true,
                        "fileData" to ""
                    )
                ).await()
        } catch (_: Exception) {}
    }

    suspend fun sendP2pFileOfferMessage(
        chatId: String,
        senderId: String,
        senderName: String,
        fileName: String,
        fileSize: Long,
        mimeType: String,
        offerSdp: String,
        senderCandidates: List<String>
    ): String {
        val messageRef = firestore.collection("chats").document(chatId).collection("messages").document()
        val msgMap = mapOf(
            "senderId" to senderId,
            "senderName" to senderName,
            "text" to mimeType,
            "fileData" to offerSdp,
            "fileName" to fileName,
            "fileType" to "p2p_file",
            "fileSize" to fileSize,
            "audioDurationSec" to 0,
            "replyToId" to "",
            "replyToSender" to "",
            "replyToText" to "",
            "reactions" to emptyMap<String, String>(),
            "readBy" to listOf(senderId),
            "starredBy" to emptyList<String>(),
            "pollQuestion" to "",
            "pollOptions" to emptyList<String>(),
            "pollVotes" to emptyMap<String, Long>(),
            "taskTitle" to fileName,
            "taskItems" to senderCandidates,
            "taskDoneBy" to emptyMap<String, List<String>>(),
            "edited" to false,
            "deleted" to false,
            "forwarded" to false,
            "spoiler" to false,
            "silent" to false,
            "viewOnce" to false,
            "viewOnceOpened" to false,
            "topicTag" to "",
            "timestamp" to FieldValue.serverTimestamp()
        )
        messageRef.set(msgMap).await()
        val mbText = String.format(java.util.Locale.US, "%.1f MB", fileSize / (1024.0 * 1024.0))
        val preview = "⚡ P2P File: $fileName ($mbText)"
        val chatDoc = firestore.collection("chats").document(chatId).get().await()
        val participants = (chatDoc.get("participants") as? List<*>)?.mapNotNull { it as? String } ?: emptyList()
        val chatUpdates = mutableMapOf<String, Any>(
            "lastMessage" to preview,
            "lastSenderId" to senderId,
            "lastMessageReadBy" to listOf(senderId),
            "updatedAt" to FieldValue.serverTimestamp()
        )
        for (uid in participants) {
            if (uid != senderId && uid != "chatwave_ai") {
                chatUpdates["unreadCounts.$uid"] = FieldValue.increment(1)
            }
        }
        firestore.collection("chats").document(chatId).update(chatUpdates).await()
        return messageRef.id
    }

    suspend fun publishP2pAnswerSignals(
        chatId: String,
        messageId: String,
        receiverId: String,
        signals: List<String>
    ) {
        try {
            firestore.collection("chats").document(chatId)
                .collection("messages").document(messageId)
                .update("taskDoneBy.$receiverId", signals)
                .await()
        } catch (e: Exception) {
            Log.w("ChatRepo", "publishP2pAnswerSignals error: ${e.message}")
        }
    }

    suspend fun getRecentMessagesOnce(chatId: String, limit: Long = 50): List<ChatMessage> {
        return try {
            val snap = firestore.collection("chats").document(chatId)
                .collection("messages")
                .orderBy("timestamp", Query.Direction.DESCENDING)
                .limit(limit)
                .get()
                .await()
            snap.documents.mapNotNull { doc ->
                try {
                    doc.toObject(ChatMessage::class.java)?.copy(id = doc.id)
                } catch (_: Exception) { null }
            }.reversed()
        } catch (_: Exception) {
            emptyList()
        }
    }

    suspend fun sendPollMessage(
        chatId: String,
        senderId: String,
        senderName: String,
        question: String,
        options: List<String>
    ) {
        val cleanOptions = options.map { it.trim() }.filter { it.isNotBlank() }.take(4)
        if (question.isBlank() || cleanOptions.size < 2) return
        val messageRef = firestore.collection("chats").document(chatId).collection("messages").document()
        val msgMap = mapOf(
            "senderId" to senderId,
            "senderName" to senderName,
            "text" to "",
            "fileData" to "",
            "fileName" to "",
            "fileType" to "poll",
            "fileSize" to 0L,
            "audioDurationSec" to 0,
            "replyToId" to "",
            "replyToSender" to "",
            "replyToText" to "",
            "reactions" to emptyMap<String, String>(),
            "readBy" to listOf(senderId),
            "starredBy" to emptyList<String>(),
            "pollQuestion" to question.trim(),
            "pollOptions" to cleanOptions,
            "pollVotes" to emptyMap<String, Long>(),
            "edited" to false,
            "deleted" to false,
            "forwarded" to false,
            "timestamp" to FieldValue.serverTimestamp()
        )
        messageRef.set(msgMap).await()

        val chatDoc = firestore.collection("chats").document(chatId).get().await()
        val participants = (chatDoc.get("participants") as? List<*>)?.mapNotNull { it as? String } ?: emptyList()
        val chatUpdates = mutableMapOf<String, Any>(
            "lastMessage" to "📊 Poll: ${question.trim()}",
            "lastSenderId" to senderId,
            "lastMessageReadBy" to listOf(senderId),
            "updatedAt" to FieldValue.serverTimestamp()
        )
        for (uid in participants) {
            if (uid != senderId && uid != "chatwave_ai") {
                chatUpdates["unreadCounts.$uid"] = FieldValue.increment(1)
            }
        }
        firestore.collection("chats").document(chatId).update(chatUpdates).await()
    }

    suspend fun voteInPoll(chatId: String, messageId: String, userId: String, optionIndex: Long) {
        firestore.collection("chats").document(chatId)
            .collection("messages").document(messageId)
            .update("pollVotes.$userId", optionIndex)
            .await()
    }

    suspend fun toggleStarMessage(chatId: String, messageId: String, userId: String, currentlyStarred: Boolean) {
        val op = if (currentlyStarred) FieldValue.arrayRemove(userId) else FieldValue.arrayUnion(userId)
        firestore.collection("chats").document(chatId)
            .collection("messages").document(messageId)
            .update("starredBy", op)
            .await()
    }

    suspend fun toggleReaction(chatId: String, messageId: String, userId: String, emoji: String, currentEmoji: String?) {
        val ref = firestore.collection("chats").document(chatId)
            .collection("messages").document(messageId)
        if (currentEmoji == emoji) {
            ref.update("reactions.$userId", FieldValue.delete()).await()
        } else {
            ref.update("reactions.$userId", emoji).await()
        }
    }

    // --- Interactive Shared Task Checklists ---

    suspend fun sendTaskChecklistMessage(
        chatId: String,
        senderId: String,
        senderName: String,
        title: String,
        items: List<String>
    ) {
        val cleanItems = items.mapIndexedNotNull { idx, label ->
            val trimmed = label.trim()
            if (trimmed.isBlank()) null else "${idx + 1}|$trimmed"
        }
        if (cleanItems.isEmpty()) return

        val messageRef = firestore.collection("chats").document(chatId).collection("messages").document()
        val msgMap = mapOf(
            "senderId" to senderId,
            "senderName" to senderName,
            "text" to "",
            "fileData" to "",
            "fileName" to "",
            "fileType" to "task",
            "fileSize" to 0L,
            "audioDurationSec" to 0,
            "replyToId" to "",
            "replyToSender" to "",
            "replyToText" to "",
            "reactions" to emptyMap<String, String>(),
            "readBy" to listOf(senderId),
            "starredBy" to emptyList<String>(),
            "taskTitle" to title.trim().ifBlank { "Shared Checklist" },
            "taskItems" to cleanItems,
            "taskDoneBy" to emptyMap<String, List<String>>(),
            "edited" to false,
            "deleted" to false,
            "forwarded" to false,
            "spoiler" to false,
            "silent" to false,
            "timestamp" to FieldValue.serverTimestamp()
        )
        messageRef.set(msgMap).await()

        val chatDoc = firestore.collection("chats").document(chatId).get().await()
        val participants = (chatDoc.get("participants") as? List<*>)?.mapNotNull { it as? String } ?: emptyList()
        val chatUpdates = mutableMapOf<String, Any>(
            "lastMessage" to "✅ Checklist: ${title.trim().ifBlank { "Shared Tasks" }}",
            "lastSenderId" to senderId,
            "lastMessageReadBy" to listOf(senderId),
            "updatedAt" to FieldValue.serverTimestamp()
        )
        for (uid in participants) {
            if (uid != senderId && uid != "chatwave_ai") {
                chatUpdates["unreadCounts.$uid"] = FieldValue.increment(1)
            }
        }
        firestore.collection("chats").document(chatId).update(chatUpdates).await()
    }

    suspend fun toggleTaskItemCompletion(
        chatId: String,
        messageId: String,
        itemId: String,
        userId: String,
        currentlyDone: Boolean
    ) {
        val op = if (currentlyDone) FieldValue.arrayRemove(userId) else FieldValue.arrayUnion(userId)
        firestore.collection("chats").document(chatId)
            .collection("messages").document(messageId)
            .update("taskDoneBy.$itemId", op)
            .await()
    }

    // --- Live GPS Location Sharing ---

    suspend fun sendLocationMessage(
        chatId: String,
        senderId: String,
        senderName: String,
        latitude: Double,
        longitude: Double,
        label: String,
        liveDurationMinutes: Int = 0
    ): String {
        val untilMs = if (liveDurationMinutes > 0) {
            System.currentTimeMillis() + liveDurationMinutes * 60_000L
        } else 0L

        val messageRef = firestore.collection("chats").document(chatId).collection("messages").document()
        val msgMap = mapOf(
            "senderId" to senderId,
            "senderName" to senderName,
            "text" to "",
            "fileData" to "",
            "fileName" to "",
            "fileType" to "location",
            "fileSize" to 0L,
            "audioDurationSec" to 0,
            "replyToId" to "",
            "replyToSender" to "",
            "replyToText" to "",
            "reactions" to emptyMap<String, String>(),
            "readBy" to listOf(senderId),
            "starredBy" to emptyList<String>(),
            "latitude" to latitude,
            "longitude" to longitude,
            "locationLabel" to label,
            "liveLocationUntilMs" to untilMs,
            "edited" to false,
            "deleted" to false,
            "forwarded" to false,
            "spoiler" to false,
            "silent" to false,
            "timestamp" to FieldValue.serverTimestamp()
        )
        messageRef.set(msgMap).await()

        val chatDoc = firestore.collection("chats").document(chatId).get().await()
        val participants = (chatDoc.get("participants") as? List<*>)?.mapNotNull { it as? String } ?: emptyList()
        val summary = if (liveDurationMinutes > 0) "📍 Live Location (${liveDurationMinutes}m)" else "📍 Location: $label"
        val chatUpdates = mutableMapOf<String, Any>(
            "lastMessage" to summary,
            "lastSenderId" to senderId,
            "lastMessageReadBy" to listOf(senderId),
            "updatedAt" to FieldValue.serverTimestamp()
        )
        for (uid in participants) {
            if (uid != senderId && uid != "chatwave_ai") {
                chatUpdates["unreadCounts.$uid"] = FieldValue.increment(1)
            }
        }
        firestore.collection("chats").document(chatId).update(chatUpdates).await()
        return messageRef.id
    }

    suspend fun updateLiveLocationMessage(
        chatId: String,
        messageId: String,
        latitude: Double,
        longitude: Double,
        label: String
    ) {
        try {
            firestore.collection("chats").document(chatId)
                .collection("messages").document(messageId)
                .update(
                    mapOf(
                        "latitude" to latitude,
                        "longitude" to longitude,
                        "locationLabel" to label
                    )
                ).await()
        } catch (_: Exception) {}
    }

    suspend fun stopLiveLocationMessage(chatId: String, messageId: String) {
        try {
            firestore.collection("chats").document(chatId)
                .collection("messages").document(messageId)
                .update("liveLocationUntilMs", 0L)
                .await()
        } catch (_: Exception) {}
    }

    // --- Telegram-Style Broadcast Channels ---

    fun observeChannels(): Flow<List<BroadcastChannel>> = callbackFlow {
        val listener = firestore.collection("channels")
            .orderBy("updatedAt", Query.Direction.DESCENDING)
            .limit(60)
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    Log.w("ChatRepo", "observeChannels error: ${err.message}")
                    return@addSnapshotListener
                }
                val channels = snap?.documents?.mapNotNull { doc ->
                    try { doc.toObject(BroadcastChannel::class.java)?.copy(id = doc.id) } catch (_: Exception) { null }
                } ?: emptyList()
                trySend(channels)
            }
        awaitClose { listener.remove() }
    }

    fun observeChannelPosts(channelId: String): Flow<List<ChannelPost>> = callbackFlow {
        if (channelId.isBlank()) {
            trySend(emptyList())
            awaitClose { }
            return@callbackFlow
        }
        val listener = firestore.collection("channels").document(channelId)
            .collection("posts")
            .orderBy("timestamp", Query.Direction.DESCENDING)
            .limit(100)
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    Log.w("ChatRepo", "observeChannelPosts error: ${err.message}")
                    return@addSnapshotListener
                }
                val posts = snap?.documents?.mapNotNull { doc ->
                    try { doc.toObject(ChannelPost::class.java)?.copy(id = doc.id) } catch (_: Exception) { null }
                }?.reversed() ?: emptyList()
                trySend(posts)
            }
        awaitClose { listener.remove() }
    }

    suspend fun createChannel(
        owner: UserProfile,
        name: String,
        handle: String,
        description: String,
        category: String
    ): String {
        val cleanHandle = handle.lowercase().removePrefix("@").replace(Regex("[^a-z0-9_]"), "").ifBlank {
            name.lowercase().replace(Regex("[^a-z0-9]"), "").take(12).ifBlank { "channel_${System.currentTimeMillis() % 10000}" }
        }
        val ref = firestore.collection("channels").document()
        val data = mapOf(
            "name" to name.trim(),
            "handle" to cleanHandle,
            "description" to description.trim(),
            "category" to category.trim().ifBlank { "Community" },
            "ownerId" to owner.uid,
            "adminIds" to listOf(owner.uid),
            "subscriberIds" to listOf(owner.uid),
            "verified" to false,
            "lastPostText" to "Channel created by ${owner.name.ifBlank { owner.username }}",
            "updatedAt" to FieldValue.serverTimestamp(),
            "createdAt" to FieldValue.serverTimestamp()
        )
        ref.set(data).await()
        return ref.id
    }

    suspend fun toggleSubscribeChannel(channelId: String, userId: String, currentlySubscribed: Boolean) {
        val op = if (currentlySubscribed) FieldValue.arrayRemove(userId) else FieldValue.arrayUnion(userId)
        firestore.collection("channels").document(channelId).update("subscriberIds", op).await()
    }

    suspend fun publishChannelPost(
        channelId: String,
        author: UserProfile,
        text: String,
        imageData: String = "",
        pollQuestion: String = "",
        pollOptions: List<String> = emptyList()
    ) {
        val postRef = firestore.collection("channels").document(channelId).collection("posts").document()
        val postMap = mapOf(
            "authorId" to author.uid,
            "authorName" to author.name.ifBlank { author.username },
            "text" to text.trim(),
            "imageData" to imageData,
            "pollQuestion" to pollQuestion.trim(),
            "pollOptions" to pollOptions.map { it.trim() }.filter { it.isNotBlank() },
            "pollVotes" to emptyMap<String, Long>(),
            "reactions" to emptyMap<String, String>(),
            "viewedBy" to listOf(author.uid),
            "pinned" to false,
            "timestamp" to FieldValue.serverTimestamp()
        )
        postRef.set(postMap).await()
        val preview = when {
            pollQuestion.isNotBlank() -> "📊 Poll: ${pollQuestion.trim()}"
            text.isNotBlank() -> text.trim()
            else -> "📷 Photo Broadcast"
        }
        firestore.collection("channels").document(channelId).update(
            mapOf(
                "lastPostText" to preview,
                "updatedAt" to FieldValue.serverTimestamp()
            )
        ).await()
    }

    suspend fun toggleChannelPostReaction(
        channelId: String,
        postId: String,
        userId: String,
        emoji: String,
        currentEmoji: String?
    ) {
        val ref = firestore.collection("channels").document(channelId).collection("posts").document(postId)
        if (currentEmoji == emoji) {
            ref.update("reactions.$userId", FieldValue.delete()).await()
        } else {
            ref.update("reactions.$userId", emoji).await()
        }
    }

    suspend fun voteChannelPostPoll(channelId: String, postId: String, userId: String, optionIndex: Long) {
        firestore.collection("channels").document(channelId)
            .collection("posts").document(postId)
            .update("pollVotes.$userId", optionIndex)
            .await()
    }

    suspend fun markChannelPostViewed(channelId: String, postId: String, userId: String) {
        try {
            firestore.collection("channels").document(channelId)
                .collection("posts").document(postId)
                .update("viewedBy", FieldValue.arrayUnion(userId))
                .await()
        } catch (_: Exception) {}
    }

    suspend fun generateChannelDraftWithAi(channelName: String, topic: String): String {
        if (topic.isBlank()) return ""
        return try {
            val prompt = "Write an engaging Telegram-style broadcast announcement for a channel named \"$channelName\" about: \"$topic\". Match the language (Bengali or English) of the topic and return ONLY the post text."
            runAiText(prompt).ifBlank { topic }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            topic
        }
    }

    suspend fun editMessage(chatId: String, messageId: String, newText: String) {
        firestore.collection("chats").document(chatId)
            .collection("messages").document(messageId)
            .update(
                mapOf(
                    "text" to newText.trim(),
                    "edited" to true
                )
            ).await()
    }

    suspend fun deleteMessage(chatId: String, messageId: String) {
        firestore.collection("chats").document(chatId)
            .collection("messages").document(messageId)
            .update(
                mapOf(
                    "deleted" to true,
                    "text" to "",
                    "fileData" to "",
                    "fileName" to ""
                )
            ).await()
    }

    suspend fun translateMessageWithAi(text: String): String {
        return try {
            val prompt = "If the following message is in Bengali, translate it cleanly into English. Otherwise translate it cleanly into natural Bengali. Return only the translation:\n\n$text"
            runAiText(prompt).ifBlank { text }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            "Translation unavailable: ${e.localizedMessage}"
        }
    }

    suspend fun translateToLanguageWithAi(text: String, targetLanguage: String): String {
        if (text.isBlank()) return ""
        return try {
            val prompt = "Translate the following text cleanly and naturally into $targetLanguage. Return ONLY the translated text:\n\n$text"
            runAiText(prompt).ifBlank { text }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            "Translation unavailable: ${e.localizedMessage}"
        }
    }

    suspend fun rewriteMessageToneWithAi(draft: String, tone: String): String {
        if (draft.isBlank()) return draft
        return try {
            val prompt = "Rewrite the following chat message in a $tone tone. Keep it natural, concise, and return ONLY the rewritten message:\n\n$draft"
            runAiText(prompt).ifBlank { draft }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            draft
        }
    }

    suspend fun summarizeChatWithAi(messages: List<ChatMessage>): String {
        val snippet = messages.filter { !it.deleted && it.text.isNotBlank() }
            .takeLast(25)
            .joinToString("\n") { "${it.senderName}: ${it.text}" }
        if (snippet.isBlank()) return "No recent text messages to summarize."
        return try {
            val prompt = "Summarize this conversation in 3-5 short, clear bullet points highlighting key decisions or topics. Reply in the dominant language used (Bengali or English):\n\n$snippet"
            runAiText(prompt).ifBlank { "Could not generate summary." }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            "Summary unavailable: ${e.localizedMessage}"
        }
    }

    suspend fun generateSmartReplies(lastIncomingText: String): List<String> {
        if (lastIncomingText.isBlank()) return emptyList()
        return try {
            val prompt = "Generate 3 very short, natural chat quick-reply options (max 5 words each, separated by |) for this message in the same language: \"$lastIncomingText\""
            val raw = runAiText(prompt)
            if (raw.isBlank()) return emptyList()
            raw.split("|").map { it.trim().removeSurrounding("\"") }.filter { it.isNotBlank() }.take(3)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }
    }

    suspend fun generateSocialMessageDraft(channel: String, topic: String): String {
        if (topic.isBlank()) return ""
        return try {
            val prompt = "Write a ready-to-send $channel message about: \"$topic\". Match the language of the topic (Bengali or English). Keep it crisp, engaging, and return ONLY the message text."
            runAiText(prompt).ifBlank { topic }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            topic
        }
    }

    suspend fun analyzeWebLinkWithAi(url: String, title: String, description: String): String {
        return try {
            val prompt = """
                A user received this web link in chat:
                URL: $url
                Title: $title
                Description: $description
                
                Provide a short, helpful 3-bullet overview in simple Bengali & English explaining what this website/link is for, plus 1 quick safety tip (e.g., HTTPS check or phishing awareness).
            """.trimIndent()
            runAiText(prompt).ifBlank { "Could not analyze link." }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            "Link analysis unavailable: ${e.localizedMessage}"
        }
    }

    suspend fun transcribeAudioMessageWithAi(base64Audio: String): String {
        if (base64Audio.isBlank()) return "Empty audio note."
        return try {
            val bytes = Base64.decode(base64Audio, Base64.DEFAULT)
            if (bytes.isEmpty() || bytes.size > 15_000_000) {
                return "Audio size is out of supported range."
            }
            val audioPrompt = content {
                inlineData(bytes = bytes, mimeType = "audio/mp4")
                text(
                    "Listen carefully to this voice message and transcribe what was said cleanly in its original language (e.g., Bengali, English, or Hindi). " +
                        "If it contains non-English speech, keep the original transcript and optionally add a brief translation on a new line."
                )
            }
            runAiContent(audioPrompt).ifBlank { "No speech detected in voice note." }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            "Transcription failed: ${e.localizedMessage ?: "AI error"}"
        }
    }

    suspend fun generateAiImageWithGemini(prompt: String): String? {
        if (prompt.isBlank()) return null
        return try {
            val imageModel = Firebase.ai.generativeModel(
                modelName = "gemini-nano-banana-2.1",
                generationConfig = generationConfig {
                    responseModalities = listOf(ResponseModality.IMAGE)
                }
            )
            val response = withTimeout(60_000L) {
                imageModel.generateContent(prompt.trim())
            }
            val bitmap = response.candidates.firstOrNull()
                ?.content?.parts
                ?.filterIsInstance<ImagePart>()
                ?.firstOrNull()
                ?.image
                ?: return null
            val b64 = com.example.util.BitmapSafeUtils.compressBitmapToBase64(
                bitmap = bitmap,
                quality = 78,
                maxBytes = 720_000
            )
            b64
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("ChatRepo", "AI image generation failed: ${e.message}")
            throw e
        }
    }

    suspend fun askCopilotWithAi(question: String): String {
        if (question.isBlank()) return ""
        return try {
            val prompt = "You are ChatWave Copilot, a super-helpful assistant. Answer clearly, concisely, and use Markdown (**bold**, bullet points, or ```code``` blocks when helpful). Match the user's language (Bengali or English):\n\n$question"
            runAiText(prompt).ifBlank { "No response generated." }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            "AI unavailable: ${e.localizedMessage ?: "Network error"}"
        }
    }

    suspend fun enhanceArtPromptWithAi(idea: String): String {
        if (idea.isBlank()) return idea
        return try {
            val prompt = "Expand this short image idea into a vivid, studio-quality 1-sentence visual prompt (lighting, composition, details). Return ONLY the enhanced prompt:\n\n$idea"
            runAiText(prompt).ifBlank { idea }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            idea
        }
    }

    suspend fun summarizeUnreadBriefingWithAi(
        unreadSummaryLines: List<String>,
        preferBengali: Boolean
    ): String {
        if (unreadSummaryLines.isEmpty()) {
            return if (preferBengali) "সব চ্যাট পড়া হয়ে গেছে—কোনো আনরিড মেসেজ নেই!" else "All caught up — no unread chats right now!"
        }
        return try {
            val langHint = if (preferBengali) "Bengali" else "English"
            val payload = unreadSummaryLines.take(15).joinToString("\n")
            val prompt = """
                Create a crisp, executive Daily Briefing in $langHint summarizing these unread chats.
                Highlight urgent items first using **bold** chat titles and short bullet points:
                
                $payload
            """.trimIndent()
            runAiText(prompt).ifBlank { unreadSummaryLines.joinToString("\n• ", prefix = "• ") }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            "Briefing unavailable: ${e.localizedMessage ?: "Network error"}"
        }
    }

    fun observeStatuses(): Flow<List<StatusStory>> = callbackFlow {
        val cutoffMillis = System.currentTimeMillis() - 24L * 60L * 60L * 1000L
        val listener = firestore.collection("statuses")
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(50)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    Log.w("ChatRepo", "observeStatuses error: ${error.message}")
                    return@addSnapshotListener
                }
                val list = snapshot?.documents?.mapNotNull { doc ->
                    try { doc.toObject(StatusStory::class.java)?.copy(id = doc.id) } catch (_: Exception) { null }
                }?.filter { story ->
                    val ts = story.createdAt?.toDate()?.time ?: System.currentTimeMillis()
                    ts >= cutoffMillis
                } ?: emptyList()
                trySend(list)
            }
        awaitClose { listener.remove() }
    }

    suspend fun postStatusStory(
        user: UserProfile,
        text: String,
        imageData: String = "",
        bgColorHex: Long = 0xFF008069,
        audioData: String = "",
        audioDurationSec: Int = 0
    ) {
        val ref = firestore.collection("statuses").document()
        val data = mapOf(
            "userId" to user.uid,
            "userName" to user.name.ifBlank { user.username },
            "userPhoto" to user.photoUrl,
            "text" to text.trim(),
            "imageData" to imageData,
            "audioData" to audioData,
            "audioDurationSec" to audioDurationSec,
            "bgColorHex" to bgColorHex,
            "viewedBy" to listOf(user.uid),
            "createdAt" to FieldValue.serverTimestamp()
        )
        ref.set(data).await()
    }

    suspend fun markStatusViewed(statusId: String, userId: String) {
        try {
            firestore.collection("statuses").document(statusId)
                .update("viewedBy", FieldValue.arrayUnion(userId))
                .await()
        } catch (_: Exception) {}
    }

    suspend fun deleteStatusStory(statusId: String) {
        firestore.collection("statuses").document(statusId).delete().await()
    }

    suspend fun searchUsers(queryStr: String, currentUserId: String): List<UserProfile> {
        val trimmed = queryStr.trim().lowercase().removePrefix("@")
        if (trimmed.isEmpty()) return emptyList()

        val usersRef = firestore.collection("users")

        val byUsername = usersRef
            .whereGreaterThanOrEqualTo("username", trimmed)
            .whereLessThanOrEqualTo("username", trimmed + "\uf8ff")
            .get().await().documents.mapNotNull { it.toUserProfileSafe() }

        val byPhone = usersRef
            .whereGreaterThanOrEqualTo("phoneNumber", trimmed)
            .whereLessThanOrEqualTo("phoneNumber", trimmed + "\uf8ff")
            .get().await().documents.mapNotNull { it.toUserProfileSafe() }

        val byEmail = usersRef
            .whereGreaterThanOrEqualTo("email", trimmed)
            .whereLessThanOrEqualTo("email", trimmed + "\uf8ff")
            .get().await().documents.mapNotNull { it.toUserProfileSafe() }

        return (byUsername + byPhone + byEmail)
            .distinctBy { it.uid }
            .filter { it.uid != currentUserId }
    }

    suspend fun compressImageToBase64(context: Context, uri: Uri): String? = withContext(Dispatchers.IO) {
        try {
            val scaled = com.example.util.BitmapSafeUtils.decodeUriDownsampled(context, uri, maxDim = 1080)
                ?: return@withContext null
            val b64 = com.example.util.BitmapSafeUtils.compressBitmapToBase64(scaled, quality = 74, maxBytes = 740_000)
            scaled.recycle()
            b64
        } catch (t: Throwable) {
            Log.w("ChatRepo", "compressImageToBase64 failed: ${t.message}")
            null
        }
    }

    suspend fun compressAvatarToBase64(context: Context, uri: Uri): String? = withContext(Dispatchers.IO) {
        try {
            val original = com.example.util.BitmapSafeUtils.decodeUriDownsampled(context, uri, maxDim = 720)
                ?: return@withContext null

            val side = minOf(original.width, original.height).coerceAtLeast(1)
            val xOff = ((original.width - side) / 2).coerceAtLeast(0)
            val yOff = ((original.height - side) / 2).coerceAtLeast(0)
            val cropped = Bitmap.createBitmap(original, xOff, yOff, side, side)
            if (cropped !== original) original.recycle()

            val targetSize = 360.coerceAtMost(side)
            val scaled = if (side != targetSize) {
                Bitmap.createScaledBitmap(cropped, targetSize, targetSize, true)
            } else cropped
            if (scaled !== cropped) cropped.recycle()

            val b64 = com.example.util.BitmapSafeUtils.compressBitmapToBase64(scaled, quality = 78, maxBytes = 240_000)
            scaled.recycle()
            b64?.let { "data:image/jpeg;base64,$it" }
        } catch (t: Throwable) {
            Log.e("ChatRepo", "Avatar compression failed", t)
            null
        }
    }

    suspend fun readFileWithMetadata(context: Context, uri: Uri): FileAttachmentPayload? = withContext(Dispatchers.IO) {
        try {
            var fileName = "Shared_File"
            var fileSize = 0L
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (cursor.moveToFirst()) {
                    if (nameIndex >= 0) fileName = cursor.getString(nameIndex) ?: fileName
                    if (sizeIndex >= 0) fileSize = cursor.getLong(sizeIndex)
                }
            }
            val inputStream = context.contentResolver.openInputStream(uri) ?: return@withContext null
            val bytes = inputStream.readBytes()
            inputStream.close()
            if (bytes.size > 720_000) return@withContext null // Firestore 1MB doc limit guard
            FileAttachmentPayload(
                base64 = Base64.encodeToString(bytes, Base64.NO_WRAP),
                fileName = fileName,
                fileSize = if (fileSize > 0L) fileSize else bytes.size.toLong()
            )
        } catch (e: Exception) {
            null
        }
    }

    suspend fun saveBase64ToDownloads(
        context: Context,
        base64Data: String,
        fileName: String,
        mimeType: String
    ): Boolean = withContext(Dispatchers.IO) {
        try {
            val bytes = Base64.decode(base64Data, Base64.DEFAULT)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                    put(MediaStore.Downloads.MIME_TYPE, mimeType)
                    put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/ChatWave")
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return@withContext false
                resolver.openOutputStream(uri)?.use { out ->
                    out.write(bytes)
                }
                true
            } else {
                @Suppress("DEPRECATION")
                val dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                if (!dir.exists()) dir.mkdirs()
                val outFile = java.io.File(dir, fileName)
                outFile.writeBytes(bytes)
                true
            }
        } catch (e: Exception) {
            Log.e("ChatRepo", "Save to downloads failed", e)
            false
        }
    }

    // ─── Cloud Storage Resumable Upload ──────────────────────────────────────────────────────

    suspend fun uploadMediaToStorage(
        chatId: String,
        uri: Uri,
        extensionHint: String = "bin"
    ): String? = withContext(Dispatchers.IO) {
        try {
            val safeExt = extensionHint.filter { it.isLetterOrDigit() }.ifBlank { "bin" }
            val ref = FirebaseStorage.getInstance().reference
                .child("chats/$chatId/${UUID.randomUUID()}.$safeExt")
            ref.putFile(uri).await()
            ref.downloadUrl.await().toString()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("ChatRepo", "Cloud Storage upload skipped (using inline fallback): ${e.message}")
            null
        }
    }

    // ─── Group Admin Controls & Labels ─────────────────────────────────────────────────────────

    suspend fun updateGroupAdminSettings(
        chatId: String,
        adminOnlyMessages: Boolean? = null,
        slowModeSeconds: Int? = null,
        requireMemberApproval: Boolean? = null
    ) {
        val updates = mutableMapOf<String, Any>()
        if (adminOnlyMessages != null) updates["adminOnlyMessages"] = adminOnlyMessages
        if (slowModeSeconds != null) updates["slowModeSeconds"] = slowModeSeconds.coerceAtLeast(0)
        if (requireMemberApproval != null) updates["requireMemberApproval"] = requireMemberApproval
        if (updates.isNotEmpty()) {
            firestore.collection("chats").document(chatId).update(updates).await()
        }
    }

    suspend fun toggleCoAdmin(chatId: String, targetUid: String, makeCoAdmin: Boolean) {
        val op = if (makeCoAdmin) FieldValue.arrayUnion(targetUid) else FieldValue.arrayRemove(targetUid)
        firestore.collection("chats").document(chatId)
            .update("coAdminIds", op)
            .await()
    }

    suspend fun requestJoinGroup(chatId: String, userId: String) {
        if (chatId.isBlank() || userId.isBlank()) return
        firestore.collection("chats").document(chatId)
            .update("pendingMemberIds", FieldValue.arrayUnion(userId))
            .await()
    }

    suspend fun approvePendingMember(chatId: String, user: UserProfile) {
        firestore.collection("chats").document(chatId).update(
            mapOf(
                "pendingMemberIds" to FieldValue.arrayRemove(user.uid),
                "participants" to FieldValue.arrayUnion(user.uid),
                "participantNames.${user.uid}" to user.name.ifBlank { user.username },
                "participantPhotos.${user.uid}" to user.photoUrl,
                "unreadCounts.${user.uid}" to 0
            )
        ).await()
    }

    suspend fun rejectPendingMember(chatId: String, userId: String) {
        firestore.collection("chats").document(chatId)
            .update("pendingMemberIds", FieldValue.arrayRemove(userId))
            .await()
    }

    suspend fun setChatLabel(chatId: String, label: String) {
        firestore.collection("chats").document(chatId)
            .update("chatLabel", label.trim())
            .await()
    }

    // ─── Group Split Bill & Business Order Cards ─────────────────────────────────────────────

    suspend fun sendSplitBillMessage(
        chatId: String,
        senderId: String,
        senderName: String,
        title: String,
        totalAmount: Double,
        currency: String = "₹",
        participantShares: Map<String, Double>
    ): String {
        val messageRef = firestore.collection("chats").document(chatId).collection("messages").document()
        val msgMap = mapOf(
            "senderId" to senderId,
            "senderName" to senderName,
            "text" to title.trim().ifBlank { "Group Bill Split" },
            "fileData" to "",
            "mediaUrl" to "",
            "blurHash" to "",
            "fileName" to "",
            "fileType" to "split_bill",
            "fileSize" to 0L,
            "audioDurationSec" to 0,
            "replyToId" to "",
            "replyToSender" to "",
            "replyToText" to "",
            "reactions" to emptyMap<String, String>(),
            "readBy" to listOf(senderId),
            "starredBy" to emptyList<String>(),
            "edited" to false,
            "deleted" to false,
            "forwarded" to false,
            "splitTotalAmount" to totalAmount,
            "splitCurrency" to currency.ifBlank { "₹" },
            "splitPaidByMap" to participantShares,
            "timestamp" to FieldValue.serverTimestamp()
        )
        messageRef.set(msgMap).await()

        val summary = "💸 Split Bill: ${title.trim()} ($currency${String.format("%.0f", totalAmount)})"
        val chatDoc = firestore.collection("chats").document(chatId).get().await()
        val participants = (chatDoc.get("participants") as? List<*>)?.mapNotNull { it as? String }.orEmpty()
        val updates = mutableMapOf<String, Any>(
            "lastMessage" to summary,
            "lastSenderId" to senderId,
            "lastMessageReadBy" to listOf(senderId),
            "updatedAt" to FieldValue.serverTimestamp()
        )
        for (uid in participants) {
            if (uid != senderId) updates["unreadCounts.$uid"] = FieldValue.increment(1)
        }
        firestore.collection("chats").document(chatId).update(updates).await()
        return messageRef.id
    }

    suspend fun markSplitPaid(chatId: String, messageId: String, userId: String) {
        if (chatId.isBlank() || messageId.isBlank() || userId.isBlank()) return
        firestore.collection("chats").document(chatId)
            .collection("messages").document(messageId)
            .update("splitPaidByMap.$userId", 0.0)
            .await()
    }

    suspend fun sendOrderCardMessage(
        chatId: String,
        senderId: String,
        senderName: String,
        productTitle: String,
        priceLabel: String,
        note: String = "",
        productImageBase64: String = ""
    ): String {
        val messageRef = firestore.collection("chats").document(chatId).collection("messages").document()
        val msgMap = mapOf(
            "senderId" to senderId,
            "senderName" to senderName,
            "text" to note.trim(),
            "fileData" to productImageBase64,
            "mediaUrl" to "",
            "blurHash" to "",
            "fileName" to "",
            "fileType" to "order",
            "fileSize" to 0L,
            "audioDurationSec" to 0,
            "replyToId" to "",
            "replyToSender" to "",
            "replyToText" to "",
            "reactions" to emptyMap<String, String>(),
            "readBy" to listOf(senderId),
            "starredBy" to emptyList<String>(),
            "edited" to false,
            "deleted" to false,
            "forwarded" to false,
            "orderTitle" to productTitle.trim(),
            "orderPrice" to priceLabel.trim(),
            "orderStatus" to "New Order",
            "timestamp" to FieldValue.serverTimestamp()
        )
        messageRef.set(msgMap).await()

        val summary = "🛍️ Order: ${productTitle.trim()} ($priceLabel)"
        val chatDoc = firestore.collection("chats").document(chatId).get().await()
        val participants = (chatDoc.get("participants") as? List<*>)?.mapNotNull { it as? String }.orEmpty()
        val updates = mutableMapOf<String, Any>(
            "lastMessage" to summary,
            "lastSenderId" to senderId,
            "lastMessageReadBy" to listOf(senderId),
            "updatedAt" to FieldValue.serverTimestamp()
        )
        for (uid in participants) {
            if (uid != senderId) updates["unreadCounts.$uid"] = FieldValue.increment(1)
        }
        firestore.collection("chats").document(chatId).update(updates).await()
        return messageRef.id
    }

    suspend fun updateOrderStatus(chatId: String, messageId: String, nextStatus: String) {
        firestore.collection("chats").document(chatId)
            .collection("messages").document(messageId)
            .update("orderStatus", nextStatus)
            .await()
    }

    // ─── Communities Hub ─────────────────────────────────────────────────────────────────────

    fun observeCommunities(): Flow<List<CommunityHub>> = callbackFlow {
        val listener = firestore.collection("communities")
            .orderBy("updatedAt", Query.Direction.DESCENDING)
            .limit(40)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    Log.w("ChatRepo", "observeCommunities error: ${error.message}")
                    return@addSnapshotListener
                }
                val list = snapshot?.documents?.mapNotNull { doc ->
                    try { doc.toObject(CommunityHub::class.java)?.copy(id = doc.id) } catch (_: Exception) { null }
                } ?: emptyList()
                trySend(list)
            }
        awaitClose { listener.remove() }
    }

    suspend fun createCommunity(
        owner: UserProfile,
        name: String,
        description: String
    ): String {
        val ref = firestore.collection("communities").document()
        val data = mapOf(
            "name" to name.trim(),
            "description" to description.trim(),
            "ownerId" to owner.uid,
            "adminIds" to listOf(owner.uid),
            "memberIds" to listOf(owner.uid),
            "linkedChatIds" to emptyList<String>(),
            "announcementText" to "Welcome to ${name.trim()} Community!",
            "updatedAt" to FieldValue.serverTimestamp(),
            "createdAt" to FieldValue.serverTimestamp()
        )
        ref.set(data).await()
        return ref.id
    }

    suspend fun joinCommunity(communityId: String, userId: String) {
        firestore.collection("communities").document(communityId)
            .update(
                mapOf(
                    "memberIds" to FieldValue.arrayUnion(userId),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
    }

    suspend fun linkChatToCommunity(communityId: String, chatId: String) {
        firestore.collection("communities").document(communityId)
            .update(
                mapOf(
                    "linkedChatIds" to FieldValue.arrayUnion(chatId),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
        firestore.collection("chats").document(chatId)
            .update("communityId", communityId)
            .await()
    }

    suspend fun postCommunityAnnouncement(communityId: String, announcement: String) {
        firestore.collection("communities").document(communityId)
            .update(
                mapOf(
                    "announcementText" to announcement.trim(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
    }

    suspend fun submitSpamReport(
        targetId: String,
        targetType: String,
        reason: String
    ): Boolean {
        val reporter = com.google.firebase.auth.FirebaseAuth.getInstance().currentUser ?: return false
        return try {
            firestore.collection("reports").add(
                mapOf(
                    "reporterId" to reporter.uid,
                    "targetId" to targetId,
                    "targetType" to targetType,
                    "reason" to reason.trim().take(500),
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).await()
            true
        } catch (e: Exception) {
            Log.w("ChatRepo", "submitSpamReport failed: ${e.message}")
            false
        }
    }
}
