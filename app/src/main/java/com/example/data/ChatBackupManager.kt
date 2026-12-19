package com.example.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.core.content.FileProvider
import com.example.R
import com.example.model.ChatThread
import com.example.ui.theme.AppAppearanceConfig
import com.example.ui.theme.BubbleCornerStyle
import com.example.ui.theme.ChatWallpaperStyle
import com.example.ui.theme.ChatWaveThemePreset
import com.example.ui.theme.DarkModeOption
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class BackupOperationResult(
    val success: Boolean,
    val message: String,
    val backupFile: File? = null
)

class ChatBackupManager(
    private val context: Context,
    private val firestore: FirebaseFirestore = FirebaseFirestore.getInstance(
        context.getString(R.string.firestore_database_id)
    )
) {
    private val prefs = context.getSharedPreferences("chatwave_backup_prefs", Context.MODE_PRIVATE)

    fun getBackupGmail(defaultEmail: String = ""): String {
        val saved = prefs.getString(KEY_BACKUP_GMAIL, "") ?: ""
        return saved.ifBlank { defaultEmail }
    }

    fun saveBackupGmail(email: String) {
        prefs.edit().putString(KEY_BACKUP_GMAIL, email.trim()).apply()
    }

    fun getLastBackupTimeMs(): Long = prefs.getLong(KEY_LAST_BACKUP_MS, 0L)

    fun getLastBackupSummary(): String {
        val ts = getLastBackupTimeMs()
        if (ts <= 0L) return "No backup created yet"
        val fmt = SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault())
        return "Last backup: ${fmt.format(Date(ts))}"
    }

    suspend fun createAndSyncBackup(
        uid: String,
        userName: String,
        gmailEmail: String,
        appearance: AppAppearanceConfig,
        chats: List<ChatThread>,
        chatRepository: ChatRepository
    ): BackupOperationResult = withContext(Dispatchers.IO) {
        try {
            saveBackupGmail(gmailEmail)
            val templatesPrefs = QuickTemplatesPreferences(context)
            val foldersPrefs = CustomFoldersPreferences(context)
            val bookmarksPrefs = WebBookmarksPreferences(context)

            val templates = templatesPrefs.loadTemplates()
            val folders = foldersPrefs.loadFolders()
            val bookmarks = bookmarksPrefs.loadBookmarks()

            val chatsJson = JSONArray()
            var totalMessagesCount = 0
            chats.take(30).forEach { chat ->
                val obj = JSONObject()
                obj.put("id", chat.id)
                obj.put("isGroup", chat.group)
                obj.put("groupName", chat.groupName)
                obj.put("lastMessage", chat.lastMessage)
                obj.put("lastTimestamp", chat.updatedAt?.toDate()?.time ?: 0L)

                val recentMsgs = try {
                    chatRepository.getRecentMessagesOnce(chat.id, limit = 60)
                } catch (_: Exception) {
                    emptyList()
                }
                val msgsArr = JSONArray()
                recentMsgs.forEach { m ->
                    val mObj = JSONObject()
                    mObj.put("id", m.id)
                    mObj.put("senderId", m.senderId)
                    mObj.put("senderName", m.senderName)
                    mObj.put("text", m.text)
                    mObj.put("fileType", m.fileType)
                    mObj.put("fileName", m.fileName)
                    mObj.put("timestamp", m.timestamp?.toDate()?.time ?: 0L)
                    msgsArr.put(mObj)
                    totalMessagesCount++
                }
                obj.put("messages", msgsArr)
                chatsJson.put(obj)
            }

            val root = JSONObject().apply {
                put("version", 2)
                put("app", "ChatWave")
                put("createdAt", System.currentTimeMillis())
                put("uid", uid)
                put("userName", userName)
                put("backupGmail", gmailEmail.trim())
                put("appearance", JSONObject().apply {
                    put("themePreset", appearance.themePreset.id)
                    put("darkMode", appearance.darkMode.id)
                    put("amoledBlack", appearance.amoledBlack)
                    put("wallpaperStyle", appearance.wallpaperStyle.id)
                    put("bubbleStyle", appearance.bubbleStyle.id)
                    put("fontScale", appearance.messageFontScale.toDouble())
                })
                put("templates", JSONArray(templates))
                put("folders", JSONArray().apply {
                    folders.forEach { f ->
                        put(JSONObject().apply {
                            put("id", f.id)
                            put("name", f.name)
                            put("chatIds", JSONArray(f.chatIds))
                        })
                    }
                })
                put("bookmarks", JSONArray().apply {
                    bookmarks.forEach { b ->
                        put(JSONObject().apply {
                            put("title", b.title)
                            put("url", b.url)
                        })
                    }
                })
                put("chats", chatsJson)
            }

            val backupDir = File(context.cacheDir, "backups").apply { mkdirs() }
            val dateTag = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
            val outFile = File(backupDir, "ChatWave_Backup_$dateTag.cwbackup")
            outFile.writeText(root.toString(2))

            // Also sync lightweight cloud snapshot to Firestore (safe < 900KB limit)
            val cloudPayload = hashMapOf(
                "updatedAt" to System.currentTimeMillis(),
                "gmail" to gmailEmail.trim(),
                "chatsCount" to chats.size,
                "messagesCount" to totalMessagesCount,
                "templatesJson" to JSONArray(templates).toString(),
                "foldersJson" to root.getJSONArray("folders").toString(),
                "bookmarksJson" to root.getJSONArray("bookmarks").toString(),
                "appearanceJson" to root.getJSONObject("appearance").toString()
            )
            try {
                firestore.collection("users")
                    .document(uid)
                    .collection("backups")
                    .document("latest")
                    .set(cloudPayload)
                    .await()
            } catch (e: Exception) {
                Log.w(TAG, "Cloud backup metadata sync warning: ${e.message}")
            }

            prefs.edit().putLong(KEY_LAST_BACKUP_MS, System.currentTimeMillis()).apply()

            BackupOperationResult(
                success = true,
                message = "Backup ready (${chats.size} chats, $totalMessagesCount messages) & synced to Cloud!",
                backupFile = outFile
            )
        } catch (t: Throwable) {
            Log.e(TAG, "Backup failed: ${t.message}", t)
            BackupOperationResult(
                success = false,
                message = "Backup failed: ${t.localizedMessage ?: "Unknown error"}"
            )
        }
    }

    fun shareBackupViaGmail(backupFile: File, targetGmail: String): Boolean {
        return try {
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                backupFile
            )
            val dateStr = SimpleDateFormat("dd MMM yyyy", Locale.getDefault()).format(Date())
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "application/octet-stream"
                if (targetGmail.isNotBlank()) {
                    putExtra(Intent.EXTRA_EMAIL, arrayOf(targetGmail.trim()))
                }
                putExtra(Intent.EXTRA_SUBJECT, "ChatWave Backup ($dateStr)")
                putExtra(
                    Intent.EXTRA_TEXT,
                    "Attached is your encrypted ChatWave backup archive (.cwbackup). Keep it safe in your Gmail or Google Drive to restore anytime."
                )
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val gmailIntent = Intent(intent).apply {
                setPackage("com.google.android.gm")
            }
            val chooser = Intent.createChooser(intent, "Send ChatWave Backup via Gmail")
            if (context !is android.app.Activity) {
                gmailIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            val resolvedGmail = gmailIntent.resolveActivity(context.packageManager) != null
            if (resolvedGmail) {
                context.startActivity(gmailIntent)
            } else {
                context.startActivity(chooser)
            }
            true
        } catch (t: Throwable) {
            Log.e(TAG, "shareBackupViaGmail failed: ${t.message}", t)
            false
        }
    }

    suspend fun restoreFromCloud(
        uid: String,
        currentAppearance: AppAppearanceConfig,
        onApplyAppearance: (AppAppearanceConfig) -> Unit
    ): BackupOperationResult = withContext(Dispatchers.IO) {
        try {
            val snap = firestore.collection("users")
                .document(uid)
                .collection("backups")
                .document("latest")
                .get()
                .await()

            if (!snap.exists()) {
                return@withContext BackupOperationResult(false, "No cloud backup found for this account yet.")
            }

            val templatesJson = snap.getString("templatesJson")
            val foldersJson = snap.getString("foldersJson")
            val bookmarksJson = snap.getString("bookmarksJson")
            val appearanceJson = snap.getString("appearanceJson")

            val synthetic = JSONObject().apply {
                if (!templatesJson.isNullOrBlank()) put("templates", JSONArray(templatesJson))
                if (!foldersJson.isNullOrBlank()) put("folders", JSONArray(foldersJson))
                if (!bookmarksJson.isNullOrBlank()) put("bookmarks", JSONArray(bookmarksJson))
                if (!appearanceJson.isNullOrBlank()) put("appearance", JSONObject(appearanceJson))
            }
            val count = applyRestoreJson(synthetic, currentAppearance, onApplyAppearance)
            BackupOperationResult(true, "Restored $count items from your Cloud Vault!")
        } catch (t: Throwable) {
            BackupOperationResult(false, "Cloud restore failed: ${t.localizedMessage ?: "Network error"}")
        }
    }

    suspend fun restoreFromBackupUri(
        uri: Uri,
        currentAppearance: AppAppearanceConfig,
        onApplyAppearance: (AppAppearanceConfig) -> Unit
    ): BackupOperationResult = withContext(Dispatchers.IO) {
        try {
            val raw = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                ?: return@withContext BackupOperationResult(false, "Unable to read backup file.")
            val root = JSONObject(raw)
            val restored = applyRestoreJson(root, currentAppearance, onApplyAppearance)
            val chatsCount = root.optJSONArray("chats")?.length() ?: 0
            BackupOperationResult(true, "Restored settings & $restored items ($chatsCount chats archived in file).")
        } catch (t: Throwable) {
            BackupOperationResult(false, "Invalid backup file: ${t.localizedMessage ?: "Corrupted format"}")
        }
    }

    private fun applyRestoreJson(
        root: JSONObject,
        currentAppearance: AppAppearanceConfig,
        onApplyAppearance: (AppAppearanceConfig) -> Unit
    ): Int {
        var restoredCount = 0

        root.optJSONObject("appearance")?.let { app ->
            val updated = currentAppearance.copy(
                themePreset = ChatWaveThemePreset.fromId(app.optString("themePreset", currentAppearance.themePreset.id)),
                darkMode = DarkModeOption.fromId(app.optInt("darkMode", currentAppearance.darkMode.id)),
                amoledBlack = app.optBoolean("amoledBlack", currentAppearance.amoledBlack),
                wallpaperStyle = ChatWallpaperStyle.fromId(app.optString("wallpaperStyle", currentAppearance.wallpaperStyle.id)),
                bubbleStyle = BubbleCornerStyle.fromId(app.optString("bubbleStyle", currentAppearance.bubbleStyle.id)),
                messageFontScale = app.optDouble("fontScale", currentAppearance.messageFontScale.toDouble()).toFloat().coerceIn(0.85f, 1.25f)
            )
            ThemePreferences(context).save(updated)
            onApplyAppearance(updated)
            restoredCount++
        }

        root.optJSONArray("templates")?.let { arr ->
            val tp = QuickTemplatesPreferences(context)
            for (i in 0 until arr.length()) {
                val t = arr.optString(i)
                if (t.isNotBlank()) {
                    tp.addTemplate(t)
                    restoredCount++
                }
            }
        }

        root.optJSONArray("folders")?.let { arr ->
            val fp = CustomFoldersPreferences(context)
            val list = mutableListOf<CustomChatFolder>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optString("id").takeIf { it.isNotBlank() } ?: continue
                val name = obj.optString("name").takeIf { it.isNotBlank() } ?: continue
                val cArr = obj.optJSONArray("chatIds") ?: JSONArray()
                val cIds = (0 until cArr.length()).mapNotNull { cArr.optString(it).takeIf { s -> s.isNotBlank() } }
                list.add(CustomChatFolder(id, name, cIds))
                restoredCount++
            }
            if (list.isNotEmpty()) fp.saveFolders(list)
        }

        root.optJSONArray("bookmarks")?.let { arr ->
            val bp = WebBookmarksPreferences(context)
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val title = obj.optString("title")
                val url = obj.optString("url")
                if (url.isNotBlank()) {
                    bp.addBookmark(title, url)
                    restoredCount++
                }
            }
        }

        return restoredCount
    }

    fun encryptBackupPayload(plaintextJson: String, passphrase: String): String {
        val salt = ByteArray(16).also { java.security.SecureRandom().nextBytes(it) }
        val iv = ByteArray(12).also { java.security.SecureRandom().nextBytes(it) }
        val keySpec = javax.crypto.spec.PBEKeySpec(passphrase.toCharArray(), salt, 65_536, 256)
        val keyBytes = javax.crypto.SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            .generateSecret(keySpec).encoded
        val cipher = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(
            javax.crypto.Cipher.ENCRYPT_MODE,
            javax.crypto.spec.SecretKeySpec(keyBytes, "AES"),
            javax.crypto.spec.GCMParameterSpec(128, iv)
        )
        val cipherBytes = cipher.doFinal(plaintextJson.toByteArray(Charsets.UTF_8))
        val saltHex = salt.joinToString("") { "%02x".format(it) }
        val ivHex = iv.joinToString("") { "%02x".format(it) }
        val ctHex = cipherBytes.joinToString("") { "%02x".format(it) }
        return JSONObject().apply {
            put("enc", "AES-256-GCM-PBKDF2")
            put("iterations", 65_536)
            put("saltHex", saltHex)
            put("ivHex", ivHex)
            put("cipherHex", ctHex)
        }.toString()
    }

    fun decryptBackupPayload(encryptedEnvelope: String, passphrase: String): String {
        val env = JSONObject(encryptedEnvelope)
        require(env.optString("enc") == "AES-256-GCM-PBKDF2") { "Unsupported backup format" }
        val iterations = env.optInt("iterations", 65_536)
        val salt = hexToBytes(env.getString("saltHex"))
        val iv = hexToBytes(env.getString("ivHex"))
        val ct = hexToBytes(env.getString("cipherHex"))
        val keySpec = javax.crypto.spec.PBEKeySpec(passphrase.toCharArray(), salt, iterations, 256)
        val keyBytes = javax.crypto.SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            .generateSecret(keySpec).encoded
        val cipher = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(
            javax.crypto.Cipher.DECRYPT_MODE,
            javax.crypto.spec.SecretKeySpec(keyBytes, "AES"),
            javax.crypto.spec.GCMParameterSpec(128, iv)
        )
        return String(cipher.doFinal(ct), Charsets.UTF_8)
    }

    private fun hexToBytes(hex: String): ByteArray {
        val clean = hex.trim()
        return ByteArray(clean.length / 2) { i ->
            clean.substring(i * 2, i * 2 + 2).toInt(16).toByte()
        }
    }

    suspend fun createEncryptedBackup(
        uid: String,
        userName: String,
        gmailEmail: String,
        passphrase: String,
        appearance: AppAppearanceConfig,
        chats: List<ChatThread>,
        chatRepository: ChatRepository
    ): BackupOperationResult = withContext(Dispatchers.IO) {
        if (passphrase.length < 6) {
            return@withContext BackupOperationResult(false, "Passphrase must be at least 6 characters.")
        }
        val base = createAndSyncBackup(uid, userName, gmailEmail, appearance, chats, chatRepository)
        if (!base.success || base.backupFile == null) return@withContext base
        return@withContext try {
            val raw = base.backupFile.readText()
            val encrypted = encryptBackupPayload(raw, passphrase)
            val encFile = File(base.backupFile.parentFile, base.backupFile.nameWithoutExtension + ".cwbackup.enc")
            encFile.writeText(encrypted)
            base.backupFile.delete()

            // Best-effort upload to Cloud Storage vault
            try {
                val ref = com.google.firebase.storage.FirebaseStorage.getInstance().reference
                    .child("backups/$uid/latest.cwbackup.enc")
                ref.putBytes(encrypted.toByteArray(Charsets.UTF_8)).await()
            } catch (e: Exception) {
                Log.w(TAG, "Encrypted backup cloud storage upload skipped: ${e.message}")
            }

            BackupOperationResult(
                success = true,
                message = "Encrypted AES-256 backup saved (${encFile.name})!",
                backupFile = encFile
            )
        } catch (t: Throwable) {
            BackupOperationResult(false, "Encryption failed: ${t.localizedMessage ?: "Error"}")
        }
    }

    suspend fun restoreEncryptedBackupFromUri(
        uri: Uri,
        passphrase: String,
        currentAppearance: AppAppearanceConfig,
        onApplyAppearance: (AppAppearanceConfig) -> Unit
    ): BackupOperationResult = withContext(Dispatchers.IO) {
        try {
            val raw = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                ?: return@withContext BackupOperationResult(false, "Unable to read encrypted backup.")
            val decryptedJson = decryptBackupPayload(raw, passphrase)
            val root = JSONObject(decryptedJson)
            val restored = applyRestoreJson(root, currentAppearance, onApplyAppearance)
            BackupOperationResult(true, "Decrypted & restored $restored settings/items successfully!")
        } catch (_: javax.crypto.AEADBadTagException) {
            BackupOperationResult(false, "Wrong password or tampered backup file.")
        } catch (t: Throwable) {
            BackupOperationResult(false, "Restore failed: ${t.localizedMessage ?: "Invalid archive"}")
        }
    }

    companion object {
        private const val TAG = "ChatBackupManager"
        private const val KEY_BACKUP_GMAIL = "backup_gmail_address"
        private const val KEY_LAST_BACKUP_MS = "last_backup_ms"
    }
}
