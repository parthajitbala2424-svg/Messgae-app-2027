package com.example.data

import android.content.Context
import android.net.Uri
import android.util.Base64
import com.example.R
import com.example.model.ChatMessage
import com.example.model.ChatThread
import com.example.model.UserProfile
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.ai.ai
import com.google.firebase.ai.*
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import java.io.InputStream

class ChatRepository(context: Context) {
    private val dbId = context.getString(R.string.firestore_database_id)
    private val firestore = FirebaseFirestore.getInstance(dbId)
    private val generativeModel = Firebase.ai.generativeModel("gemini-1.5-flash")

    suspend fun saveOrUpdateUser(user: UserProfile) {
        firestore.collection("users").document(user.uid).set(user).await()
    }

    suspend fun getUser(uid: String): UserProfile? {
        val snapshot = firestore.collection("users").document(uid).get().await()
        return snapshot.toObject(UserProfile::class.java)
    }

    fun observeChats(currentUserId: String): Flow<List<ChatThread>> = callbackFlow {
        val listener = firestore.collection("chats")
            .whereArrayContains("participants", currentUserId)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    close(error)
                    return@addSnapshotListener
                }
                val chats = snapshot?.documents?.mapNotNull { doc ->
                    doc.toObject(ChatThread::class.java)?.copy(id = doc.id)
                } ?: emptyList()
                trySend(chats.sortedByDescending { it.updatedAt })
            }
        awaitClose { listener.remove() }
    }

    fun observeMessages(chatId: String): Flow<List<ChatMessage>> = callbackFlow {
        val listener = firestore.collection("chats").document(chatId)
            .collection("messages")
            .orderBy("timestamp", Query.Direction.ASCENDING)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    close(error)
                    return@addSnapshotListener
                }
                val messages = snapshot?.documents?.mapNotNull { doc ->
                    doc.toObject(ChatMessage::class.java)?.copy(id = doc.id)
                } ?: emptyList()
                trySend(messages)
            }
        awaitClose { listener.remove() }
    }

    suspend fun getOrCreateChat(currentUserId: String, otherUserId: String, otherName: String): String {
        val query = firestore.collection("chats")
            .whereArrayContains("participants", currentUserId)
            .get()
            .await()

        for (doc in query.documents) {
            val participants = doc.get("participants") as? List<*>
            if (participants != null && participants.contains(otherUserId) && participants.size == 2) {
                return doc.id
            }
        }

        val newChatRef = firestore.collection("chats").document()
        val chat = ChatThread(
            id = newChatRef.id,
            participants = listOf(currentUserId, otherUserId),
            participantNames = mapOf(currentUserId to "Me", otherUserId to otherName),
            lastMessage = "Chat started",
            updatedAt = Timestamp.now(),
            isAiChat = false
        )
        newChatRef.set(chat).await()
        return newChatRef.id
    }

    suspend fun getOrCreateAiChat(currentUserId: String): String {
        val query = firestore.collection("chats")
            .whereEqualTo("isAiChat", true)
            .whereArrayContains("participants", currentUserId)
            .get()
            .await()

        if (!query.isEmpty) {
            return query.documents[0].id
        }

        val newChatRef = firestore.collection("chats").document()
        val chat = ChatThread(
            id = newChatRef.id,
            participants = listOf(currentUserId, "chatwave_ai"),
            participantNames = mapOf(currentUserId to "Me", "chatwave_ai" to "ChatWave AI"),
            lastMessage = "Hello! Ask me anything.",
            updatedAt = Timestamp.now(),
            isAiChat = true
        )
        newChatRef.set(chat).await()
        return newChatRef.id
    }

    suspend fun sendMessage(
        chatId: String,
        senderId: String,
        senderName: String,
        text: String,
        fileData: String = "",
        fileName: String = "",
        fileType: String = ""
    ) {
        val messageRef = firestore.collection("chats").document(chatId).collection("messages").document()
        val message = ChatMessage(
            id = messageRef.id,
            senderId = senderId,
            senderName = senderName,
            text = text,
            fileData = fileData,
            fileName = fileName,
            fileType = fileType,
            timestamp = Timestamp.now()
        )
        messageRef.set(message).await()

        val summary = if (text.isNotBlank()) text else "Shared a $fileType"
        firestore.collection("chats").document(chatId).update(
            mapOf(
                "lastMessage" to summary,
                "updatedAt" to Timestamp.now()
            )
        ).await()

        val chatDoc = firestore.collection("chats").document(chatId).get().await()
        val isAi = chatDoc.getBoolean("isAiChat") ?: false
        if (isAi && senderId != "chatwave_ai") {
            try {
                val aiResponse = generativeModel.generateContent(text)
                val aiReplyText = aiResponse.text ?: "I am here to help!"
                val aiMsgRef = firestore.collection("chats").document(chatId).collection("messages").document()
                val aiMessage = ChatMessage(
                    id = aiMsgRef.id,
                    senderId = "chatwave_ai",
                    senderName = "ChatWave AI",
                    text = aiReplyText,
                    timestamp = Timestamp.now()
                )
                aiMsgRef.set(aiMessage).await()
                firestore.collection("chats").document(chatId).update(
                    mapOf(
                        "lastMessage" to aiReplyText,
                        "updatedAt" to Timestamp.now()
                    )
                ).await()
            } catch (e: Exception) {
                // Ignore AI error
            }
        }
    }

    suspend fun searchUsers(queryStr: String, currentUserId: String): List<UserProfile> {
        val trimmed = queryStr.trim().lowercase()
        if (trimmed.isEmpty()) return emptyList()

        val usersRef = firestore.collection("users")

        val byUsername = usersRef
            .whereGreaterThanOrEqualTo("username", trimmed)
            .whereLessThanOrEqualTo("username", trimmed + "\uf8ff")
            .get().await().documents.mapNotNull { it.toObject(UserProfile::class.java) }

        val byPhone = usersRef
            .whereGreaterThanOrEqualTo("phoneNumber", trimmed)
            .whereLessThanOrEqualTo("phoneNumber", trimmed + "\uf8ff")
            .get().await().documents.mapNotNull { it.toObject(UserProfile::class.java) }

        val byEmail = usersRef
            .whereGreaterThanOrEqualTo("email", trimmed)
            .whereLessThanOrEqualTo("email", trimmed + "\uf8ff")
            .get().await().documents.mapNotNull { it.toObject(UserProfile::class.java) }

        return (byUsername + byPhone + byEmail)
            .distinctBy { it.uid }
            .filter { it.uid != currentUserId }
    }

    fun uriToBase64(context: Context, uri: Uri): String? {
        return try {
            val inputStream: InputStream? = context.contentResolver.openInputStream(uri)
            val bytes = inputStream?.readBytes()
            inputStream?.close()
            if (bytes != null) {
                Base64.encodeToString(bytes, Base64.NO_WRAP)
            } else null
        } catch (e: Exception) {
            null
        }
    }
}
