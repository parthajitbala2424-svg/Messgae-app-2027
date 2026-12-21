package com.example.ui.main

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.util.Log
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import com.example.BuildConfig
import com.example.MainActivity
import com.example.R
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.AutoAwesomeMotion
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.data.AppLockPreferences
import com.example.data.AppUpdatePreferences
import com.example.data.ChatDraftPreferences
import com.example.data.ChatRepository
import com.example.data.CustomFoldersPreferences
import com.example.data.NotificationSoundPreferences
import com.example.data.OfflineMessageQueueManager
import com.example.data.PinVerifyResult
import com.example.data.QueuedOfflineMessage
import com.example.data.QuickTemplatesPreferences
import com.example.data.ScheduledMessagesPreferences
import com.example.data.WebBookmarksPreferences
import com.example.data.local.ChatCacheRepository
import com.example.model.BroadcastChannel
import com.example.model.CallSession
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
import com.example.service.ChatBackgroundService
import com.example.service.MessageSyncWorker
import com.example.ui.call.CallOverlayDialog
import com.example.ui.channels.ChannelsScreen
import com.example.ui.chat.ChatListScreen
import com.example.ui.chat.ChatRoomScreen
import com.example.ui.chat.WifiDirectChatDialog
import com.example.ui.components.AiCommandCenterSheet
import com.example.ui.components.AmbientAuroraBackdrop
import com.example.ui.components.AppLockOverlay
import com.example.ui.components.AppUpdateSheet
import com.example.ui.components.CrossAppBridgeSheet
import com.example.ui.components.DynamicInAppNotificationBanner
import com.example.ui.components.ExternalChannel
import com.example.ui.components.InAppNotificationBannerData
import com.example.ui.components.InAppWebBrowserDialog
import com.example.ui.components.NotificationSoundStudioSheet
import com.example.ui.components.QrScannerDialog
import com.example.ui.components.WebLinkToolsSheet
import com.example.ui.contacts.ContactsScreen
import com.example.ui.meeting.MeetingRoomDialog
import com.example.ui.meeting.NewMeetingSheet
import com.example.ui.profile.ProfileScreen
import com.example.ui.status.StatusScreen
import com.example.ui.theme.AppAppearanceConfig
import com.example.ui.theme.ThemeStudioSheet
import com.example.util.AppUpdateChecker
import com.example.util.ChatNotificationHelper
import com.example.util.E2eeCryptoHelper
import com.example.util.InAppUpdateDownloader
import com.example.util.LocalAppStrings
import com.example.util.LocationTrackerHelper
import com.example.util.SocialBridge
import com.example.util.SoundEffectsEngine
import com.example.util.UpdateCheckResult
import com.example.widget.ChatWaveWidgetProvider
import com.example.widget.WidgetSnapshotPrefs
import com.example.util.stringsForCode
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.messaging.FirebaseMessaging
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import java.util.UUID

sealed class Screen {
    object MainNav : Screen()
    data class Room(val chatId: String, val title: String) : Screen()
}

private data class OmniBridgeState(
    val channel: ExternalChannel = ExternalChannel.WHATSAPP,
    val message: String = "",
    val phone: String = "",
    val instagram: String = ""
)

@Composable
fun MainAppScreen(
    user: FirebaseUser,
    chatRepository: ChatRepository,
    appearanceConfig: AppAppearanceConfig,
    onUpdateAppearance: (AppAppearanceConfig) -> Unit,
    deepLinkChat: Pair<String, String>? = null,
    onConsumeDeepLinkChat: () -> Unit = {},
    deepLinkCallId: String? = null,
    onConsumeDeepLinkCall: () -> Unit = {},
    onScreenSecurityChanged: (Boolean) -> Unit = {},
    onSignOut: () -> Unit
) {
    var currentScreen by remember { mutableStateOf<Screen>(Screen.MainNav) }
    var selectedTab by remember { mutableStateOf(0) }
    var showThemeStudio by remember { mutableStateOf(false) }
    var showNotificationStudio by remember { mutableStateOf(false) }
    var showUpdateSheet by remember { mutableStateOf(false) }
    var omniBridgeState by remember { mutableStateOf<OmniBridgeState?>(null) }
    var activeBrowserUrl by remember { mutableStateOf<String?>(null) }
    var showWebLinkTools by remember { mutableStateOf(false) }
    var showAiStudio by remember { mutableStateOf(false) }
    var showQrScanner by remember { mutableStateOf(false) }

    var chats by remember { mutableStateOf<List<ChatThread>>(emptyList()) }
    var allUsers by remember { mutableStateOf<List<UserProfile>>(emptyList()) }
    var statuses by remember { mutableStateOf<List<StatusStory>>(emptyList()) }
    var messages by remember { mutableStateOf<List<ChatMessage>>(emptyList()) }
    var activeChatThread by remember { mutableStateOf<ChatThread?>(null) }
    var userProfile by remember { mutableStateOf<UserProfile?>(null) }
    var recentCalls by remember { mutableStateOf<List<CallSession>>(emptyList()) }
    var activeMeetings by remember { mutableStateOf<List<MeetingSession>>(emptyList()) }

    var activeCallId by remember { mutableStateOf<String?>(null) }
    var activeCallSession by remember { mutableStateOf<CallSession?>(null) }
    var activeIceCandidates by remember { mutableStateOf<List<IceCandidateData>>(emptyList()) }
    var callStrokes by remember { mutableStateOf<List<SketchStroke>>(emptyList()) }
    var floatingBanner by remember { mutableStateOf<InAppNotificationBannerData?>(null) }

    var showNewMeetingSheet by remember { mutableStateOf(false) }
    var activeMeetingId by remember { mutableStateOf<String?>(null) }
    var activeMeetingSession by remember { mutableStateOf<MeetingSession?>(null) }
    var inMeetingMessages by remember { mutableStateOf<List<MeetingChatMessage>>(emptyList()) }
    var meetingStrokes by remember { mutableStateOf<List<SketchStroke>>(emptyList()) }

    var channels by remember { mutableStateOf<List<BroadcastChannel>>(emptyList()) }
    var communities by remember { mutableStateOf<List<CommunityHub>>(emptyList()) }
    var showWifiDirectDialog by remember { mutableStateOf(false) }
    var selectedChannel by remember { mutableStateOf<BroadcastChannel?>(null) }
    var channelPosts by remember { mutableStateOf<List<ChannelPost>>(emptyList()) }
    var activeLiveLocMsg by remember { mutableStateOf<Triple<String, String, Long>?>(null) }

    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val snackbarHostState = remember { SnackbarHostState() }

    val appLockPrefs = remember { AppLockPreferences(context) }
    var isAppLockEnabled by remember { mutableStateOf(appLockPrefs.isLockEnabled()) }
    var isBiometricEnabled by remember { mutableStateOf(appLockPrefs.isBiometricEnabled()) }
    var autoLockTimeoutSec by remember { mutableIntStateOf(appLockPrefs.getAutoLockTimeoutSec()) }
    var hasDecoyPin by remember { mutableStateOf(appLockPrefs.hasDecoyPin()) }
    var isDecoyMode by remember { mutableStateOf(false) }
    var lockedChatIds by remember { mutableStateOf(appLockPrefs.getLockedChatIds()) }
    var appLanguage by remember { mutableStateOf(appLockPrefs.getAppLanguage()) }
    var isScreenSecurityEnabled by remember { mutableStateOf(appLockPrefs.isScreenSecurityEnabled()) }
    var isIncognitoPreviewEnabled by remember { mutableStateOf(appLockPrefs.isIncognitoPreviewEnabled()) }
    var isFocusModeEnabled by remember { mutableStateOf(appLockPrefs.isFocusModeEnabled()) }
    var isAppUnlocked by remember { mutableStateOf(!appLockPrefs.isLockEnabled()) }
    var lastBackgroundMs by remember { mutableLongStateOf(0L) }
    var pendingUnlockChat by remember { mutableStateOf<Pair<String, String>?>(null) }

    val toggleIncognitoPreview: () -> Unit = {
        val next = !isIncognitoPreviewEnabled
        isIncognitoPreviewEnabled = next
        appLockPrefs.setIncognitoPreviewEnabled(next)
        scope.launch {
            snackbarHostState.showSnackbar(
                if (next) "Incognito previews ON (snippets hidden)" else "Incognito previews OFF"
            )
        }
    }
    val toggleFocusMode: () -> Unit = {
        val next = !isFocusModeEnabled
        isFocusModeEnabled = next
        appLockPrefs.setFocusModeEnabled(next)
        scope.launch {
            snackbarHostState.showSnackbar(
                if (next) "Focus Mode ON (Chimes & floating alerts silenced)" else "Focus Mode OFF"
            )
        }
    }
    val updateScreenSecurity: (Boolean) -> Unit = { enabled ->
        isScreenSecurityEnabled = enabled
        appLockPrefs.setScreenSecurityEnabled(enabled)
        onScreenSecurityChanged(enabled)
        scope.launch {
            snackbarHostState.showSnackbar(
                if (enabled) "Screen Shield ON (Screenshots blocked)" else "Screen Shield OFF"
            )
        }
    }

    val cacheRepo = remember { ChatCacheRepository(context) }
    var deviceSessions by remember { mutableStateOf<List<DeviceSession>>(emptyList()) }
    val desktopWebServer = remember(context, chatRepository) { com.example.util.DesktopWebServer(context, chatRepository) }
    val desktopWebState by desktopWebServer.state.collectAsState()
    DisposableEffect(desktopWebServer) {
        onDispose { desktopWebServer.stop() }
    }
    @SuppressLint("HardwareIds")
    val currentDeviceId = remember {
        val sp = context.getSharedPreferences("chatwave_device_meta", Context.MODE_PRIVATE)
        val existing = sp.getString("device_id", null)
        if (!existing.isNullOrBlank()) {
            existing
        } else {
            val androidId = try {
                Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID)
            } catch (_: Exception) { null }
            val resolved = androidId?.takeIf { it.isNotBlank() } ?: UUID.randomUUID().toString()
            sp.edit().putString("device_id", resolved).apply()
            resolved
        }
    }

    val quickTemplatesPrefs = remember { QuickTemplatesPreferences(context) }
    var quickTemplates by remember { mutableStateOf(quickTemplatesPrefs.loadTemplates()) }
    val customFoldersPrefs = remember { CustomFoldersPreferences(context) }
    var customFolders by remember { mutableStateOf(customFoldersPrefs.loadFolders()) }
    val scheduledPrefs = remember { ScheduledMessagesPreferences(context) }
    var scheduledMessages by remember { mutableStateOf(scheduledPrefs.loadAll()) }
    val webBookmarksPrefs = remember { WebBookmarksPreferences(context) }
    var webBookmarks by remember { mutableStateOf(webBookmarksPrefs.loadBookmarks()) }
    val notifPrefs = remember { NotificationSoundPreferences(context) }
    var notifConfig by remember { mutableStateOf(notifPrefs.load()) }
    val updatePrefs = remember { AppUpdatePreferences(context) }
    var updateSettings by remember { mutableStateOf(updatePrefs.load()) }
    var latestUpdateResult by remember { mutableStateOf<UpdateCheckResult?>(null) }
    var isCheckingUpdates by remember { mutableStateOf(false) }
    val draftPrefs = remember { ChatDraftPreferences(context) }
    var draftsMap by remember { mutableStateOf(draftPrefs.loadAllDrafts()) }

    val currentUserId = user.uid
    val currentUserName = userProfile?.name?.ifBlank { user.displayName ?: "User" } ?: (user.displayName ?: "User")
    val readReceiptsEnabled = userProfile?.showReadReceipts ?: true
    val onlineVisibilityEnabled = userProfile?.showOnlineStatus ?: true
    val blockedUserIds = userProfile?.blockedUserIds.orEmpty()

    val notifPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { }

    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !ChatNotificationHelper.hasNotificationPermission(context)
        ) {
            notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        OfflineMessageQueueManager.scheduleFlushWorker(context)
    }

    val performUpdateCheck: suspend () -> Unit = {
        val repo = updateSettings.githubRepo
        if (repo.isNotBlank()) {
            isCheckingUpdates = true
            val res = AppUpdateChecker.checkForUpdates(repo)
            latestUpdateResult = res
            isCheckingUpdates = false
            if (res is UpdateCheckResult.UpdateAvailable && res.release.versionCode > updateSettings.dismissedVersionCode) {
                ChatNotificationHelper.showAppUpdateNotification(
                    context = context,
                    versionName = res.release.versionName,
                    releaseNotes = res.release.releaseNotes,
                    downloadUrl = res.release.apkDownloadUrl
                )
            }
        }
    }

    LaunchedEffect(updateSettings.autoCheckEnabled, updateSettings.githubRepo) {
        if (updateSettings.autoCheckEnabled && updateSettings.githubRepo.isNotBlank()) {
            performUpdateCheck()
        }
    }

    val openChatWithLockCheck: (String, String) -> Unit = { chatId, title ->
        ChatNotificationHelper.cancelChatNotification(context, chatId)
        if (chatId in lockedChatIds && isAppLockEnabled) {
            pendingUnlockChat = chatId to title
        } else {
            currentScreen = Screen.Room(chatId, title)
        }
    }

    LaunchedEffect(deepLinkChat) {
        if (deepLinkChat != null) {
            openChatWithLockCheck(deepLinkChat.first, deepLinkChat.second)
            onConsumeDeepLinkChat()
        }
    }

    LaunchedEffect(deepLinkCallId) {
        if (!deepLinkCallId.isNullOrBlank()) {
            activeCallId = deepLinkCallId
            onConsumeDeepLinkCall()
        }
    }

    LaunchedEffect(notifConfig.backgroundAlertsEnabled, currentUserId) {
        ChatBackgroundService.syncState(
            context = context,
            enabled = notifConfig.backgroundAlertsEnabled,
            isSignedIn = currentUserId.isNotBlank()
        )
    }

    LaunchedEffect(user.uid) {
        try {
            val myPubKey = E2eeCryptoHelper.getOrCreatePublicKeyBase64(context, user.uid)
            var profile = chatRepository.getUser(user.uid)
            if (profile == null) {
                val phoneStr = user.phoneNumber.orEmpty()
                val defaultName = when {
                    !user.displayName.isNullOrBlank() -> user.displayName!!
                    phoneStr.isNotBlank() -> "User ${phoneStr.takeLast(4)}"
                    else -> "User"
                }
                val defaultHandle = when {
                    !user.email.isNullOrBlank() -> user.email!!.substringBefore("@").lowercase()
                    phoneStr.isNotBlank() -> "u_${phoneStr.filter(Char::isDigit).takeLast(6)}"
                    else -> "user_${user.uid.take(5)}"
                }
                profile = UserProfile(
                    uid = user.uid,
                    name = defaultName,
                    email = user.email ?: "",
                    username = defaultHandle,
                    phoneNumber = phoneStr,
                    instagramHandle = "",
                    photoUrl = user.photoUrl?.toString() ?: "",
                    online = true,
                    showReadReceipts = true,
                    showOnlineStatus = true,
                    e2eePublicKey = myPubKey
                )
                try {
                    chatRepository.saveOrUpdateUser(profile)
                } catch (e: Exception) {
                    Log.w("MainAppScreen", "Initial user save skipped: ${e.message}")
                }
            } else {
                val verifiedPhone = user.phoneNumber.orEmpty()
                if (profile.phoneNumber.isBlank() && verifiedPhone.isNotBlank()) {
                    profile = profile.copy(phoneNumber = verifiedPhone)
                    try {
                        chatRepository.saveOrUpdateUser(profile)
                    } catch (_: Exception) {}
                }
                if (profile.e2eePublicKey != myPubKey) {
                    profile = profile.copy(e2eePublicKey = myPubKey)
                    try {
                        chatRepository.ensureUserE2eeKey(user.uid, myPubKey)
                    } catch (_: Exception) {}
                }
                try {
                    chatRepository.updatePresence(user.uid, profile.showOnlineStatus)
                } catch (_: Exception) {}
            }
            userProfile = profile
            try {
                chatRepository.registerDeviceSession(
                    uid = user.uid,
                    deviceId = currentDeviceId,
                    deviceName = "${Build.MANUFACTURER} ${Build.MODEL}".trim(),
                    appVersion = BuildConfig.VERSION_NAME
                )
            } catch (_: Exception) {}
            try {
                FirebaseMessaging.getInstance().token.addOnSuccessListener { token ->
                    if (!token.isNullOrBlank()) {
                        scope.launch { chatRepository.updateFcmToken(user.uid, token) }
                    }
                }
            } catch (_: Exception) {}
        } catch (t: Throwable) {
            Log.e("MainAppScreen", "Profile init caught exception: ${t.message}", t)
            if (userProfile == null) {
                userProfile = UserProfile(
                    uid = user.uid,
                    name = user.displayName?.takeIf { it.isNotBlank() }
                        ?: user.phoneNumber?.takeIf { it.isNotBlank() }?.let { "User ${it.takeLast(4)}" }
                        ?: "User",
                    email = user.email ?: "",
                    phoneNumber = user.phoneNumber ?: "",
                    photoUrl = user.photoUrl?.toString() ?: ""
                )
            }
        }
    }

    LaunchedEffect(currentUserId) {
        chatRepository.observeDeviceSessions(currentUserId).collectLatest { deviceSessions = it }
    }

    DisposableEffect(lifecycleOwner, currentUserId, onlineVisibilityEnabled, isAppLockEnabled, autoLockTimeoutSec) {
        val observer = LifecycleEventObserver { _, event ->
            scope.launch {
                when (event) {
                    Lifecycle.Event.ON_RESUME -> {
                        ChatBackgroundService.isAppInForeground = true
                        if (isAppLockEnabled && autoLockTimeoutSec >= 0 && lastBackgroundMs > 0L) {
                            val elapsedMs = System.currentTimeMillis() - lastBackgroundMs
                            if (elapsedMs >= autoLockTimeoutSec * 1000L) {
                                isAppUnlocked = false
                            }
                        }
                        chatRepository.updatePresence(currentUserId, onlineVisibilityEnabled)
                    }
                    Lifecycle.Event.ON_PAUSE -> {
                        ChatBackgroundService.isAppInForeground = false
                        lastBackgroundMs = System.currentTimeMillis()
                        if (notifConfig.backgroundAlertsEnabled && currentUserId.isNotBlank()) {
                            MessageSyncWorker.enqueueFastCheck(context, delaySec = 25L)
                        }
                        chatRepository.updatePresence(currentUserId, false)
                    }
                    else -> Unit
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            ChatBackgroundService.isAppInForeground = false
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    // Observe chats (Room offline-first pre-load + cache sync) & trigger custom chimes + dynamic floating banners
    val seenChatTimestamps = remember { mutableMapOf<String, Long>() }
    LaunchedEffect(currentUserId) {
        val cached = cacheRepo.getCachedChats(currentUserId)
        if (cached.isNotEmpty() && chats.isEmpty()) {
            chats = cached
        }
        var initialSyncDone = false
        chatRepository.observeChats(currentUserId).collectLatest { latestChats ->
            chats = latestChats
            launch { cacheRepo.cacheChats(currentUserId, latestChats) }
            WidgetSnapshotPrefs.saveSnapshot(context, currentUserId, currentUserName, latestChats)
            ChatWaveWidgetProvider.refreshAll(context)
            if (!initialSyncDone) {
                val seed = mutableMapOf<String, Long>()
                latestChats.forEach { c ->
                    val ts = c.updatedAt?.toDate()?.time ?: 0L
                    seenChatTimestamps[c.id] = ts
                    seed[c.id] = ts
                }
                com.example.util.NotificationSyncStore.seedInitialTimes(context, seed)
                initialSyncDone = true
                return@collectLatest
            }

            val openRoomId = (currentScreen as? Screen.Room)?.chatId
            for (chat in latestChats) {
                val updatedMs = chat.updatedAt?.toDate()?.time ?: 0L
                val prevMs = seenChatTimestamps[chat.id] ?: 0L
                val unread = chat.unreadCounts[currentUserId] ?: 0
                val isMuted = currentUserId in chat.mutedBy
                val fromOther = chat.lastSenderId.isNotBlank() && chat.lastSenderId != currentUserId

                if (chat.id == openRoomId && unread > 0) {
                    ChatNotificationHelper.cancelChatNotification(context, chat.id)
                }

                if (!isFocusModeEnabled && updatedMs > prevMs && unread > 0 && !isMuted && fromOther && chat.id != openRoomId) {
                    if (notifConfig.sendReceiveSfxEnabled) {
                        SoundEffectsEngine.playNotificationChime(
                            context = context,
                            preset = notifConfig.soundPreset,
                            vibrate = notifConfig.vibrationEnabled
                        )
                    }
                    if (notifConfig.inAppBannerEnabled) {
                        val title = when {
                            chat.aiChat -> "ChatWave AI"
                            chat.savedVault -> "Saved Vault"
                            chat.group -> chat.groupName.ifBlank { "Group Chat" }
                            else -> chat.participantNames.entries.firstOrNull { it.key != currentUserId }?.value ?: "New Message"
                        }
                        val otherUid = chat.participants.firstOrNull { it != currentUserId }
                        val livePhoto = otherUid?.let { uid -> allUsers.firstOrNull { it.uid == uid }?.photoUrl?.takeIf { it.isNotBlank() } }
                        val photo = if (!chat.group && !chat.aiChat && otherUid != null) (livePhoto ?: chat.participantPhotos[otherUid] ?: "") else ""
                        val bannerPreview = when {
                            !notifConfig.showMessagePreviewInNotif -> "New message received"
                            isIncognitoPreviewEnabled && !chat.aiChat -> stringsForCode(appLanguage).hiddenPreviewLabel
                            else -> chat.lastMessage
                        }
                        floatingBanner = InAppNotificationBannerData(
                            chatId = chat.id,
                            chatTitle = title,
                            preview = bannerPreview,
                            senderPhoto = photo
                        )
                    }
                }
                if (updatedMs > prevMs) {
                    com.example.util.NotificationSyncStore.setLastChatTime(context, chat.id, updatedMs)
                }
                seenChatTimestamps[chat.id] = updatedMs
            }
        }
    }

    var isBannerReplyExpanded by remember { mutableStateOf(false) }
    LaunchedEffect(floatingBanner, isBannerReplyExpanded) {
        if (floatingBanner != null && !isBannerReplyExpanded) {
            delay(4800)
            floatingBanner = null
        }
    }

    LaunchedEffect(currentUserId) {
        chatRepository.observeAllUsers(currentUserId).collectLatest { allUsers = it }
    }

    LaunchedEffect(currentUserId) {
        chatRepository.observeStatuses().collectLatest { statuses = it }
    }

    LaunchedEffect(currentUserId) {
        chatRepository.observeRecentCalls(currentUserId).collectLatest { recentCalls = it }
    }

    LaunchedEffect(currentUserId) {
        chatRepository.observeActiveMeetings().collectLatest { activeMeetings = it }
    }

    LaunchedEffect(currentUserId) {
        chatRepository.observeChannels().collectLatest { channels = it }
    }

    LaunchedEffect(currentUserId) {
        chatRepository.observeCommunities().collectLatest { communities = it }
    }

    val resolvedSelectedChannel = remember(channels, selectedChannel?.id) {
        selectedChannel?.let { sel -> channels.firstOrNull { it.id == sel.id } ?: sel }
    }

    LaunchedEffect(selectedChannel?.id) {
        val chId = selectedChannel?.id
        if (chId != null) {
            chatRepository.observeChannelPosts(chId).collectLatest { channelPosts = it }
        } else {
            channelPosts = emptyList()
        }
    }

    // Scheduled Messages Queue Dispatcher
    LaunchedEffect(currentUserId, scheduledMessages) {
        while (scheduledMessages.isNotEmpty()) {
            val now = System.currentTimeMillis()
            val due = scheduledMessages.filter { it.deliverAtMs <= now }
            if (due.isNotEmpty()) {
                due.forEach { item ->
                    try {
                        chatRepository.sendMessage(
                            chatId = item.chatId,
                            senderId = currentUserId,
                            senderName = currentUserName,
                            text = item.text,
                            fileData = "",
                            fileName = "",
                            fileType = "text",
                            fileSize = 0L,
                            audioDurationSec = 0,
                            replyTo = null,
                            forwarded = false,
                            spoiler = item.spoiler,
                            silent = item.silent
                        )
                        if (!item.silent) SoundEffectsEngine.playMessageSent(notifConfig.sendReceiveSfxEnabled)
                        scheduledMessages = scheduledPrefs.remove(item.id)
                    } catch (_: Exception) {}
                }
            }
            delay(8_000)
        }
    }

    // Foreground Live GPS Location Periodic Updater
    LaunchedEffect(activeLiveLocMsg) {
        val active = activeLiveLocMsg ?: return@LaunchedEffect
        val (cId, mId, untilMs) = active
        while (System.currentTimeMillis() < untilMs && activeLiveLocMsg == active) {
            delay(20_000)
            if (System.currentTimeMillis() >= untilMs) break
            val loc = LocationTrackerHelper.getCurrentLocation(context)
            if (loc != null) {
                try {
                    chatRepository.updateLiveLocationMessage(cId, mId, loc.latitude, loc.longitude, loc.label)
                } catch (_: Exception) {}
            }
        }
        if (activeLiveLocMsg == active) activeLiveLocMsg = null
    }

    // Observe Incoming Voice/Video Calls
    LaunchedEffect(currentUserId) {
        chatRepository.observeIncomingCalls(currentUserId).collectLatest { incoming ->
            val ringing = incoming.firstOrNull()
            if (ringing != null && activeCallId == null) {
                activeCallId = ringing.id
                activeCallSession = ringing
                SoundEffectsEngine.startRingtone(
                    context = context,
                    preset = notifConfig.ringtonePreset,
                    vibrate = notifConfig.vibrationEnabled
                )
            }
        }
    }

    // Observe currently active CallSession + WebRTC ICE candidates + live sketch strokes
    LaunchedEffect(activeCallId) {
        val cid = activeCallId ?: run {
            activeIceCandidates = emptyList()
            callStrokes = emptyList()
            return@LaunchedEffect
        }
        launch {
            chatRepository.observeCallSession(cid).collectLatest { session ->
                if (session != null) {
                    activeCallSession = session
                    if (session.status == "active") {
                        val peerName = if (session.callerId == currentUserId) session.calleeName else session.callerName
                        ChatNotificationHelper.showOngoingCallNotification(context, session.id, peerName, session.callType)
                    } else if (session.status != "ringing") {
                        SoundEffectsEngine.stopRingtone()
                        ChatNotificationHelper.cancelCallNotification(context, session.id)
                    }
                }
            }
        }
        launch {
            chatRepository.observeIceCandidates(cid).collectLatest { candidates ->
                activeIceCandidates = candidates
            }
        }
        launch {
            chatRepository.observeCallStrokes(cid).collectLatest { strokes ->
                callStrokes = strokes
            }
        }
    }

    // Observe active Meeting session, in-meeting messages, and sketch strokes
    LaunchedEffect(activeMeetingId) {
        val mid = activeMeetingId
        if (!mid.isNullOrBlank()) {
            launch {
                chatRepository.observeMeeting(mid).collectLatest { m ->
                    activeMeetingSession = m
                    if (m == null || m.status == "ended") {
                        activeMeetingId = null
                        activeMeetingSession = null
                    }
                }
            }
            launch {
                chatRepository.observeMeetingMessages(mid).collectLatest { msgs ->
                    inMeetingMessages = msgs
                }
            }
            launch {
                chatRepository.observeMeetingStrokes(mid).collectLatest { strokes ->
                    meetingStrokes = strokes
                }
            }
        } else {
            activeMeetingSession = null
            inMeetingMessages = emptyList()
            meetingStrokes = emptyList()
        }
    }

    val activeRoom = currentScreen as? Screen.Room
    LaunchedEffect(activeRoom?.chatId) {
        if (activeRoom != null) {
            val cachedMsgs = cacheRepo.getCachedMessages(activeRoom.chatId)
            if (cachedMsgs.isNotEmpty()) {
                messages = cachedMsgs
            }
            launch {
                chatRepository.observeChat(activeRoom.chatId).collectLatest { activeChatThread = it }
            }
            launch {
                chatRepository.observeMessages(activeRoom.chatId).collectLatest { list ->
                    messages = list
                    launch { cacheRepo.cacheMessages(activeRoom.chatId, list) }
                }
            }
        } else {
            activeChatThread = null
            messages = emptyList()
        }
    }

    // Non-cancelling Seen/Unseen read receipt sync whenever messages or receipt toggle changes
    LaunchedEffect(activeRoom?.chatId, messages, activeChatThread?.unreadCounts?.get(currentUserId), readReceiptsEnabled) {
        val roomId = activeRoom?.chatId ?: return@LaunchedEffect
        val unreadCount = activeChatThread?.unreadCounts?.get(currentUserId) ?: 0
        val hasUnreadMsg = messages.any {
            it.senderId != currentUserId &&
                it.senderId != "chatwave_ai" &&
                currentUserId !in it.readBy
        }
        val missingLastRead = activeChatThread != null &&
            activeChatThread?.lastSenderId != currentUserId &&
            activeChatThread?.aiChat != true &&
            currentUserId !in (activeChatThread?.lastMessageReadBy ?: emptyList())

        if (unreadCount > 0 || (readReceiptsEnabled && (hasUnreadMsg || missingLastRead))) {
            chatRepository.markChatAsRead(
                chatId = roomId,
                userId = currentUserId,
                messages = messages,
                sendReadReceipt = readReceiptsEnabled
            )
        }
    }

    val fallbackProfile = userProfile ?: UserProfile(
        uid = currentUserId,
        name = currentUserName,
        email = user.email ?: "",
        username = user.email?.substringBefore("@") ?: "user",
        photoUrl = user.photoUrl?.toString() ?: "",
        showReadReceipts = readReceiptsEnabled,
        showOnlineStatus = onlineVisibilityEnabled
    )

    val handleOpenSavedVault: () -> Unit = {
        if (isDecoyMode) {
            scope.launch { snackbarHostState.showSnackbar("Saved Vault is hidden in Decoy mode.") }
        } else {
            scope.launch {
                try {
                    val vaultId = chatRepository.getOrCreateSavedVault(fallbackProfile)
                    openChatWithLockCheck(vaultId, "Saved Vault")
                } catch (e: Exception) {
                    snackbarHostState.showSnackbar("Could not open Saved Vault: ${e.localizedMessage}")
                }
            }
        }
    }

    val handleCreateMeeting: (String) -> Unit = { title ->
        scope.launch {
            try {
                val mid = chatRepository.createMeeting(fallbackProfile, title)
                activeMeetingId = mid
                snackbarHostState.showSnackbar("Meeting created! Tap share to invite others.")
            } catch (e: Exception) {
                snackbarHostState.showSnackbar("Could not create meeting: ${e.localizedMessage}")
            }
        }
    }

    val handleJoinMeeting: (String) -> Unit = { code ->
        scope.launch {
            try {
                val m = chatRepository.joinMeeting(code, fallbackProfile)
                if (m != null) {
                    activeMeetingId = m.id
                    activeMeetingSession = m
                } else {
                    snackbarHostState.showSnackbar("Meeting not found or already ended.")
                }
            } catch (e: Exception) {
                snackbarHostState.showSnackbar("Failed to join meeting: ${e.localizedMessage}")
            }
        }
    }

    val toggleReadReceiptsQuick: (Boolean) -> Unit = { enabled ->
        val updated = fallbackProfile.copy(showReadReceipts = enabled)
        userProfile = updated
        scope.launch {
            try {
                chatRepository.saveOrUpdateUser(updated)
                snackbarHostState.showSnackbar(
                    if (enabled) "Read Receipts ON (Seen ticks enabled)"
                    else "Stealth Unseen Mode ON (Your Seen ticks hidden)"
                )
            } catch (e: Exception) {
                snackbarHostState.showSnackbar("Could not update privacy setting: ${e.localizedMessage}")
            }
        }
    }

    val initiateCall: suspend (UserProfile, String, String?) -> Unit = { peer, callType, existingChatId ->
        try {
            if (peer.uid.isBlank() || peer.uid == currentUserId || peer.uid == "chatwave_ai") {
                snackbarHostState.showSnackbar("Calls are available for ChatWave user contacts.")
            } else if (peer.uid in blockedUserIds) {
                snackbarHostState.showSnackbar("Unblock ${peer.name.ifBlank { "this contact" }} first to call.")
            } else {
                val resolvedChatId = existingChatId ?: chatRepository.getOrCreateChat(fallbackProfile, peer)
                val created = chatRepository.startCallSession(
                    caller = fallbackProfile,
                    callee = peer,
                    chatId = resolvedChatId,
                    callType = callType
                )
                activeCallSession = created
                activeCallId = created.id
                SoundEffectsEngine.vibrateTap(context)
            }
        } catch (e: Exception) {
            snackbarHostState.showSnackbar("Call failed: ${e.localizedMessage ?: "Network error"}")
        }
    }

    val pinChatShortcut: (String, String) -> Unit = { targetChatId, targetTitle ->
        if (ShortcutManagerCompat.isRequestPinShortcutSupported(context)) {
            val shortcutIntent = Intent(context, MainActivity::class.java).apply {
                action = Intent.ACTION_VIEW
                putExtra(ChatNotificationHelper.EXTRA_CHAT_ID, targetChatId)
                putExtra(ChatNotificationHelper.EXTRA_CHAT_TITLE, targetTitle)
            }
            val shortcut = ShortcutInfoCompat.Builder(context, "chat_${targetChatId.take(24)}")
                .setShortLabel(targetTitle.take(24).ifBlank { "ChatWave" })
                .setLongLabel("Chat with $targetTitle")
                .setIcon(IconCompat.createWithResource(context, R.mipmap.ic_launcher))
                .setIntent(shortcutIntent)
                .build()
            ShortcutManagerCompat.requestPinShortcut(context, shortcut, null)
            scope.launch { snackbarHostState.showSnackbar("Shortcut pin requested for $targetTitle") }
        } else {
            scope.launch { snackbarHostState.showSnackbar("Launcher does not support pinned shortcuts.") }
        }
    }

    val availableUpdate = (latestUpdateResult as? UpdateCheckResult.UpdateAvailable)?.release
    val localizedStrings = remember(appLanguage) { stringsForCode(appLanguage) }

    CompositionLocalProvider(LocalAppStrings provides localizedStrings) {
    val strings = LocalAppStrings.current
    Box(modifier = Modifier.fillMaxSize()) {
        AnimatedContent(
            targetState = currentScreen,
            contentKey = { it is Screen.Room },
            transitionSpec = {
                if (targetState is Screen.Room && initialState is Screen.MainNav) {
                    (slideInHorizontally(tween(240)) { it / 3 } + fadeIn(tween(220))) togetherWith
                        (slideOutHorizontally(tween(220)) { -it / 5 } + fadeOut(tween(180)))
                } else if (targetState is Screen.MainNav && initialState is Screen.Room) {
                    (slideInHorizontally(tween(220)) { -it / 5 } + fadeIn(tween(200))) togetherWith
                        (slideOutHorizontally(tween(240)) { it / 3 } + fadeOut(tween(180)))
                } else {
                    fadeIn(tween(180)) togetherWith fadeOut(tween(180))
                }
            },
            label = "main_screen_nav"
        ) { screen ->
        when (screen) {
            is Screen.Room -> {
                val otherUid = activeChatThread?.participants?.firstOrNull { it != currentUserId }
                val isOtherOnline = otherUid != null && allUsers.any { it.uid == otherUid && it.online }

                ChatRoomScreen(
                    chatId = screen.chatId,
                    chatTitle = screen.title,
                    chatThread = activeChatThread,
                    allChats = chats,
                    allUsers = allUsers,
                    currentUserId = currentUserId,
                    currentUserName = currentUserName,
                    isOtherOnline = isOtherOnline,
                    messages = messages,
                    quickTemplates = quickTemplates,
                    onAddQuickTemplate = { phrase -> quickTemplates = quickTemplatesPrefs.addTemplate(phrase) },
                    onRemoveQuickTemplate = { phrase -> quickTemplates = quickTemplatesPrefs.removeTemplate(phrase) },
                    onSendMessage = { text, fileData, fileName, fileType, fileSize, duration, replyTo, forwarded, spoiler, silent, viewOnce, topicTag ->
                        if (!silent) {
                            SoundEffectsEngine.playMessageSent(notifConfig.sendReceiveSfxEnabled)
                        }
                        try {
                            chatRepository.sendMessage(
                                chatId = screen.chatId,
                                senderId = currentUserId,
                                senderName = currentUserName,
                                text = text,
                                fileData = fileData,
                                fileName = fileName,
                                fileType = fileType,
                                fileSize = fileSize,
                                audioDurationSec = duration,
                                replyTo = replyTo,
                                forwarded = forwarded,
                                spoiler = spoiler,
                                silent = silent,
                                viewOnce = viewOnce,
                                topicTag = topicTag
                            )
                        } catch (e: kotlinx.coroutines.CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            if (activeChatThread?.aiChat != true) {
                                OfflineMessageQueueManager.enqueue(
                                    context,
                                    QueuedOfflineMessage(
                                        chatId = screen.chatId,
                                        senderId = currentUserId,
                                        senderName = currentUserName,
                                        text = text,
                                        fileData = if (fileData.length <= 200_000) fileData else "",
                                        fileName = fileName,
                                        fileType = fileType,
                                        fileSize = fileSize,
                                        audioDurationSec = duration,
                                        spoiler = spoiler,
                                        silent = silent,
                                        viewOnce = viewOnce,
                                        topicTag = topicTag
                                    )
                                )
                                scope.launch {
                                    snackbarHostState.showSnackbar("Offline — message queued to auto-send")
                                }
                                ""
                            } else {
                                throw e
                            }
                        }
                    },
                    onMarkViewOnceOpened = { msgId ->
                        chatRepository.markViewOnceOpened(screen.chatId, msgId)
                    },
                    onSendP2pFileOffer = { fName, fSize, mime, offerSdp, cands ->
                        SoundEffectsEngine.playMessageSent(notifConfig.sendReceiveSfxEnabled)
                        chatRepository.sendP2pFileOfferMessage(
                            chatId = screen.chatId,
                            senderId = currentUserId,
                            senderName = currentUserName,
                            fileName = fName,
                            fileSize = fSize,
                            mimeType = mime,
                            offerSdp = offerSdp,
                            senderCandidates = cands
                        )
                    },
                    onPublishP2pAnswer = { msgId, signals ->
                        chatRepository.publishP2pAnswerSignals(
                            chatId = screen.chatId,
                            messageId = msgId,
                            receiverId = currentUserId,
                            signals = signals
                        )
                    },
                    onSendPoll = { question, options ->
                        SoundEffectsEngine.playMessageSent(notifConfig.sendReceiveSfxEnabled)
                        chatRepository.sendPollMessage(screen.chatId, currentUserId, currentUserName, question, options)
                    },
                    onVotePoll = { msgId, optIdx ->
                        chatRepository.voteInPoll(screen.chatId, msgId, currentUserId, optIdx)
                    },
                    onTypingChanged = { typing -> chatRepository.setTypingStatus(screen.chatId, currentUserId, typing) },
                    onToggleReaction = { msgId, emoji, current -> chatRepository.toggleReaction(screen.chatId, msgId, currentUserId, emoji, current) },
                    onToggleStarMessage = { msgId, starred -> chatRepository.toggleStarMessage(screen.chatId, msgId, currentUserId, starred) },
                    onPinMessage = { msgId, preview -> chatRepository.pinMessageInChat(screen.chatId, msgId, preview) },
                    onUnpinMessage = { chatRepository.unpinMessageInChat(screen.chatId) },
                    onToggleMuteChat = { muted -> chatRepository.toggleMuteChat(screen.chatId, currentUserId, muted) },
                    onSetDisappearTimer = { secs -> chatRepository.setDisappearingTimer(screen.chatId, secs) },
                    onAddGroupMember = { member -> chatRepository.addMemberToGroup(screen.chatId, member) },
                    onRenameGroup = { newName -> chatRepository.renameGroupChat(screen.chatId, newName) },
                    onAddGroupTopic = { topic -> chatRepository.addGroupTopic(screen.chatId, topic) },
                    onEditMessage = { msgId, newText -> chatRepository.editMessage(screen.chatId, msgId, newText) },
                    onDeleteMessage = { msgId -> chatRepository.deleteMessage(screen.chatId, msgId) },
                    onForwardMessage = { targetChatId, orig ->
                        chatRepository.sendMessage(
                            chatId = targetChatId,
                            senderId = currentUserId,
                            senderName = currentUserName,
                            text = orig.text,
                            fileData = orig.fileData,
                            fileName = orig.fileName,
                            fileType = orig.fileType,
                            fileSize = orig.fileSize,
                            audioDurationSec = orig.audioDurationSec,
                            replyTo = null,
                            forwarded = true
                        )
                    },
                    onTranslateMessage = { txt -> chatRepository.translateMessageWithAi(txt) },
                    onTranslateToLanguage = { txt, lang -> chatRepository.translateToLanguageWithAi(txt, lang) },
                    onRewriteTone = { draft, tone -> chatRepository.rewriteMessageToneWithAi(draft, tone) },
                    onSummarizeChat = { msgs -> chatRepository.summarizeChatWithAi(msgs) },
                    onGenerateSmartReplies = { txt -> chatRepository.generateSmartReplies(txt) },
                    onGenerateAiImage = { prompt -> chatRepository.generateAiImageWithGemini(prompt) },
                    onAskCopilot = { q -> chatRepository.askCopilotWithAi(q) },
                    readReceiptsEnabled = readReceiptsEnabled,
                    onToggleReadReceipts = toggleReadReceiptsQuick,
                    onOpenThemeStudio = { showThemeStudio = true },
                    onOpenNotificationStudio = { showNotificationStudio = true },
                    onOpenSocialBridge = { ch, msg, ph, ig ->
                        omniBridgeState = OmniBridgeState(ch, msg, ph, ig)
                    },
                    onStartCall = { peer, callType -> initiateCall(peer, callType, screen.chatId) },
                    onOpenUrl = { url -> activeBrowserUrl = url },
                    onOpenWebLinks = { showWebLinkTools = true },
                    onAnalyzeWebLink = { url, title, desc -> chatRepository.analyzeWebLinkWithAi(url, title, desc) },
                    scheduledMessages = scheduledMessages.filter { it.chatId == screen.chatId },
                    onScheduleMessage = { text, deliverAtMs, spoiler, silent ->
                        scheduledMessages = scheduledPrefs.enqueue(
                            chatId = screen.chatId,
                            chatTitle = screen.title,
                            text = text,
                            deliverAtMs = deliverAtMs,
                            spoiler = spoiler,
                            silent = silent
                        )
                    },
                    onCancelScheduled = { schedId ->
                        scheduledMessages = scheduledPrefs.remove(schedId)
                    },
                    onSendNowScheduled = { item ->
                        scope.launch {
                            chatRepository.sendMessage(
                                chatId = item.chatId,
                                senderId = currentUserId,
                                senderName = currentUserName,
                                text = item.text,
                                fileData = "",
                                fileName = "",
                                fileType = "text",
                                fileSize = 0L,
                                audioDurationSec = 0,
                                replyTo = null,
                                forwarded = false,
                                spoiler = item.spoiler,
                                silent = item.silent
                            )
                            scheduledMessages = scheduledPrefs.remove(item.id)
                        }
                    },
                    onSendTaskList = { title, items ->
                        SoundEffectsEngine.playMessageSent(notifConfig.sendReceiveSfxEnabled)
                        chatRepository.sendTaskChecklistMessage(screen.chatId, currentUserId, currentUserName, title, items)
                    },
                    onToggleTaskItem = { msgId, itemId, currentlyDone ->
                        chatRepository.toggleTaskItemCompletion(screen.chatId, msgId, itemId, currentUserId, currentlyDone)
                    },
                    onShareLocation = { lat, lng, label, liveMinutes ->
                        SoundEffectsEngine.playMessageSent(notifConfig.sendReceiveSfxEnabled)
                        val msgId = chatRepository.sendLocationMessage(
                            chatId = screen.chatId,
                            senderId = currentUserId,
                            senderName = currentUserName,
                            latitude = lat,
                            longitude = lng,
                            label = label,
                            liveDurationMinutes = liveMinutes
                        )
                        if (liveMinutes > 0) {
                            activeLiveLocMsg = Triple(
                                screen.chatId,
                                msgId,
                                System.currentTimeMillis() + liveMinutes * 60_000L
                            )
                        }
                    },
                    onStopLiveLocation = { msgId ->
                        chatRepository.stopLiveLocationMessage(screen.chatId, msgId)
                        if (activeLiveLocMsg?.second == msgId) activeLiveLocMsg = null
                    },
                    onTranscribeAudio = { base64Audio ->
                        chatRepository.transcribeAudioMessageWithAi(base64Audio)
                    },
                    onPinToHomeScreen = {
                        pinChatShortcut(screen.chatId, screen.title)
                    },
                    initialDraft = draftsMap[screen.chatId].orEmpty(),
                    onDraftChanged = { draftText ->
                        draftPrefs.saveDraft(screen.chatId, draftText)
                        val updated = draftsMap.toMutableMap()
                        if (draftText.isBlank()) updated.remove(screen.chatId) else updated[screen.chatId] = draftText
                        draftsMap = updated
                    },
                    blockedUserIds = blockedUserIds,
                    onToggleBlockUser = { targetUid, currentlyBlocked ->
                        chatRepository.toggleBlockUser(currentUserId, targetUid, currentlyBlocked)
                        val nextBlocked = if (currentlyBlocked) {
                            blockedUserIds - targetUid
                        } else {
                            (blockedUserIds + targetUid).distinct()
                        }
                        userProfile = fallbackProfile.copy(blockedUserIds = nextBlocked)
                        snackbarHostState.showSnackbar(if (currentlyBlocked) "User unblocked" else "User blocked")
                    },
                    onLeaveGroup = {
                        chatRepository.leaveGroupChat(screen.chatId, currentUserId, currentUserName)
                        currentScreen = Screen.MainNav
                        snackbarHostState.showSnackbar("Left group chat")
                    },
                    currentUserCatalog = fallbackProfile.catalogItems,
                    onSendSplitBill = { title, totalAmount, currency, shares ->
                        SoundEffectsEngine.playMessageSent(notifConfig.sendReceiveSfxEnabled)
                        chatRepository.sendSplitBillMessage(
                            chatId = screen.chatId,
                            senderId = currentUserId,
                            senderName = currentUserName,
                            title = title,
                            totalAmount = totalAmount,
                            currency = currency,
                            participantShares = shares
                        )
                    },
                    onMarkSplitPaid = { msgId ->
                        chatRepository.markSplitPaid(screen.chatId, msgId, currentUserId)
                    },
                    onSendOrderCard = { title, price, note, imageBase64 ->
                        SoundEffectsEngine.playMessageSent(notifConfig.sendReceiveSfxEnabled)
                        chatRepository.sendOrderCardMessage(
                            chatId = screen.chatId,
                            senderId = currentUserId,
                            senderName = currentUserName,
                            productTitle = title,
                            priceLabel = price,
                            note = note,
                            productImageBase64 = imageBase64
                        )
                    },
                    onUpdateOrderStatus = { msgId, nextStatus ->
                        chatRepository.updateOrderStatus(screen.chatId, msgId, nextStatus)
                    },
                    onUpdateAdminSettings = { adminOnly, slowModeSec, requireApproval ->
                        chatRepository.updateGroupAdminSettings(screen.chatId, adminOnly, slowModeSec, requireApproval)
                    },
                    onToggleCoAdmin = { targetUid, makeCoAdmin ->
                        chatRepository.toggleCoAdmin(screen.chatId, targetUid, makeCoAdmin)
                    },
                    onApprovePendingMember = { pendingUser ->
                        chatRepository.approvePendingMember(screen.chatId, pendingUser)
                    },
                    onRejectPendingMember = { pendingUid ->
                        chatRepository.rejectPendingMember(screen.chatId, pendingUid)
                    },
                    onSetChatLabel = { label ->
                        chatRepository.setChatLabel(screen.chatId, label)
                    },
                    onUploadMediaToStorage = { uri, extHint ->
                        chatRepository.uploadMediaToStorage(screen.chatId, uri, extHint)
                    },
                    onSendCloudMedia = { mediaUrl, blurHash, fileName, fileType, fileSize, replyTo, silent, topicTag ->
                        if (!silent) SoundEffectsEngine.playMessageSent(notifConfig.sendReceiveSfxEnabled)
                        chatRepository.sendMessage(
                            chatId = screen.chatId,
                            senderId = currentUserId,
                            senderName = currentUserName,
                            text = "",
                            fileData = "",
                            fileName = fileName,
                            fileType = fileType,
                            fileSize = fileSize,
                            replyTo = replyTo,
                            silent = silent,
                            topicTag = topicTag,
                            mediaUrl = mediaUrl,
                            blurHash = blurHash
                        )
                    },
                    onBack = { currentScreen = Screen.MainNav },
                    compressImage = { uri -> chatRepository.compressImageToBase64(context, uri) },
                    readAttachment = { uri -> chatRepository.readFileWithMetadata(context, uri) },
                    saveToDownloads = { b64, name, mime -> chatRepository.saveBase64ToDownloads(context, b64, name, mime) }
                )
            }
            is Screen.MainNav -> {
                val totalUnread = remember(chats, currentUserId) {
                    chats.filter { currentUserId !in it.archivedBy }.sumOf { it.unreadCounts[currentUserId] ?: 0 }
                }

                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                    val useNavRail = maxWidth >= 600.dp

                    val tabContent: @Composable (Modifier) -> Unit = { contentMod ->
                        Box(modifier = contentMod) {
                            AnimatedContent(
                                targetState = selectedTab,
                                transitionSpec = {
                                    fadeIn(tween(190)) togetherWith fadeOut(tween(150))
                                },
                                label = "main_tab_nav"
                            ) { activeTab ->
                            when (activeTab) {
                                0 -> ChatListScreen(
                                    currentUserId = currentUserId,
                                    chats = chats,
                                    allUsers = allUsers,
                                    statuses = statuses,
                                    readReceiptsEnabled = readReceiptsEnabled,
                                    onChatClick = { chat, title -> openChatWithLockCheck(chat.id, title) },
                                    onStartAiChat = {
                                        scope.launch {
                                            val aiChatId = chatRepository.getOrCreateAiChat(fallbackProfile)
                                            currentScreen = Screen.Room(aiChatId, "ChatWave AI")
                                        }
                                    },
                                    onSearchUser = { q -> chatRepository.searchUsers(q, currentUserId) },
                                    onStartDirectChat = { other ->
                                        val chatId = chatRepository.getOrCreateChat(fallbackProfile, other)
                                        openChatWithLockCheck(chatId, other.name.ifBlank { other.username })
                                    },
                                    onCreateGroupChat = { groupName, members ->
                                        val chatId = chatRepository.createGroupChat(fallbackProfile, groupName, members)
                                        currentScreen = Screen.Room(chatId, groupName)
                                    },
                                    onTogglePinChat = { chatId, pinned -> chatRepository.togglePinChat(chatId, currentUserId, pinned) },
                                    onToggleMuteChat = { chatId, muted -> chatRepository.toggleMuteChat(chatId, currentUserId, muted) },
                                    onToggleArchiveChat = { chatId, archived -> chatRepository.toggleArchiveChat(chatId, currentUserId, archived) },
                                    onMarkChatUnread = { chatId -> chatRepository.markChatAsUnread(chatId, currentUserId) },
                                    onMarkChatRead = { chatId -> chatRepository.markChatAsRead(chatId, currentUserId, emptyList(), sendReadReceipt = readReceiptsEnabled) },
                                    onStartCall = { peer, callType -> initiateCall(peer, callType, null) },
                                    onOpenStatusTab = { selectedTab = 2 },
                                    onOpenThemeStudio = { showThemeStudio = true },
                                    onOpenNotificationStudio = { showNotificationStudio = true },
                                    onOpenSocialBridge = { ch -> omniBridgeState = OmniBridgeState(channel = ch) },
                                    onOpenWebLinks = { showWebLinkTools = true },
                                    availableUpdate = availableUpdate,
                                    onOpenUpdateSheet = { showUpdateSheet = true },
                                    onDownloadUpdate = { url, versionName ->
                                        if (InAppUpdateDownloader.isApkDownloaded(context, versionName)) {
                                            InAppUpdateDownloader.installApk(context, InAppUpdateDownloader.getApkFile(context, versionName))
                                        } else {
                                            InAppUpdateDownloader.startDownload(context, url, versionName)
                                            showUpdateSheet = true
                                        }
                                    },
                                    onToggleReadReceipts = { toggleReadReceiptsQuick(!readReceiptsEnabled) },
                                    onOpenMeetings = { showNewMeetingSheet = true },
                                    onOpenAiStudio = { showAiStudio = true },
                                    onOpenSavedVault = handleOpenSavedVault,
                                    customFolders = customFolders,
                                    onSaveCustomFolder = { id, name, ids ->
                                        customFolders = customFoldersPrefs.upsertFolder(id, name, ids)
                                    },
                                    onDeleteCustomFolder = { id ->
                                        customFolders = customFoldersPrefs.deleteFolder(id)
                                    },
                                    onOpenChannels = { selectedTab = 1 },
                                    onOpenQrScanner = { showQrScanner = true },
                                    onPinChatShortcut = { chat, title -> pinChatShortcut(chat.id, title) },
                                    lockedChatIds = lockedChatIds,
                                    isDecoyMode = isDecoyMode,
                                    onToggleChatLock = { chatId ->
                                        if (!isAppLockEnabled) {
                                            scope.launch { snackbarHostState.showSnackbar("Set a 4-digit PIN in Profile -> Privacy Lock first!") }
                                        } else {
                                            val updated = appLockPrefs.toggleChatLock(chatId)
                                            lockedChatIds = updated
                                            val msg = if (chatId in updated) "Chat locked with PIN / Biometrics" else "Chat unlocked"
                                            scope.launch { snackbarHostState.showSnackbar(msg) }
                                        }
                                    },
                                    draftsMap = draftsMap,
                                    incognitoPreviewEnabled = isIncognitoPreviewEnabled,
                                    onToggleIncognitoPreview = toggleIncognitoPreview,
                                    isFocusModeEnabled = isFocusModeEnabled,
                                    onToggleFocusMode = toggleFocusMode,
                                    onGenerateUnreadBriefing = {
                                        val unreadLines = chats.filter {
                                            currentUserId !in it.archivedBy && (it.unreadCounts[currentUserId] ?: 0) > 0
                                        }.map { c ->
                                            val title = when {
                                                c.aiChat -> "ChatWave AI"
                                                c.savedVault -> "Saved Vault"
                                                c.group -> c.groupName.ifBlank { "Group Chat" }
                                                else -> c.participantNames.entries.firstOrNull { it.key != currentUserId }?.value ?: "Chat"
                                            }
                                            val cnt = c.unreadCounts[currentUserId] ?: 0
                                            val snippet = if (isIncognitoPreviewEnabled && !c.aiChat) "(private message)" else c.lastMessage.take(120)
                                            "$title ($cnt unread): $snippet"
                                        }
                                        chatRepository.summarizeUnreadBriefingWithAi(
                                            unreadSummaryLines = unreadLines,
                                            preferBengali = appLanguage == "bn"
                                        )
                                    },
                                    onMarkAllRead = {
                                        val unreadChats = chats.filter {
                                            currentUserId !in it.archivedBy && (it.unreadCounts[currentUserId] ?: 0) > 0
                                        }
                                        unreadChats.forEach { c ->
                                            chatRepository.markChatAsRead(c.id, currentUserId, emptyList(), sendReadReceipt = readReceiptsEnabled)
                                        }
                                    }
                                )
                                1 -> ChannelsScreen(
                                    currentUser = fallbackProfile,
                                    channels = channels,
                                    selectedChannel = resolvedSelectedChannel,
                                    channelPosts = channelPosts,
                                    onSelectChannel = { selectedChannel = it },
                                    onCreateChannel = { name, handle, desc, cat ->
                                        val createdId = chatRepository.createChannel(fallbackProfile, name, handle, desc, cat)
                                        createdId
                                    },
                                    onToggleSubscribe = { chId, sub ->
                                        chatRepository.toggleSubscribeChannel(chId, currentUserId, sub)
                                    },
                                    onPublishPost = { chId, txt, img, q, opts ->
                                        chatRepository.publishChannelPost(chId, fallbackProfile, txt, img, q, opts)
                                    },
                                    onToggleReaction = { chId, postId, emoji, curr ->
                                        chatRepository.toggleChannelPostReaction(chId, postId, currentUserId, emoji, curr)
                                    },
                                    onVotePoll = { chId, postId, optIdx ->
                                        chatRepository.voteChannelPostPoll(chId, postId, currentUserId, optIdx)
                                    },
                                    onMarkPostViewed = { chId, postId ->
                                        chatRepository.markChannelPostViewed(chId, postId, currentUserId)
                                    },
                                    onGenerateAiDraft = { chName, topic ->
                                        chatRepository.generateChannelDraftWithAi(chName, topic)
                                    },
                                    compressImage = { uri -> chatRepository.compressImageToBase64(context, uri) },
                                    communities = communities,
                                    userGroups = chats.filter { it.group },
                                    onCreateCommunity = { name, desc ->
                                        chatRepository.createCommunity(fallbackProfile, name, desc)
                                    },
                                    onJoinCommunity = { commId ->
                                        chatRepository.joinCommunity(commId, currentUserId)
                                    },
                                    onLinkChatToCommunity = { commId, chatId ->
                                        chatRepository.linkChatToCommunity(commId, chatId)
                                    },
                                    onPostCommunityAnnouncement = { commId, text ->
                                        chatRepository.postCommunityAnnouncement(commId, text)
                                    }
                                )
                                2 -> StatusScreen(
                                    currentUser = fallbackProfile,
                                    allUsers = allUsers,
                                    statuses = statuses,
                                    onPostStatus = { text, img, colorHex ->
                                        chatRepository.postStatusStory(fallbackProfile, text, img, colorHex)
                                    },
                                    onPostVoiceStatus = { caption, audioB64, durSec, bgHex ->
                                        chatRepository.postStatusStory(fallbackProfile, caption, "", bgHex, audioB64, durSec)
                                    },
                                    onMarkViewed = { statusId -> chatRepository.markStatusViewed(statusId, currentUserId) },
                                    onDeleteStatus = { statusId -> chatRepository.deleteStatusStory(statusId) },
                                    onReplyToStory = { targetUserId, targetUserName, storySummary, replyText ->
                                        val targetProfile = allUsers.firstOrNull { it.uid == targetUserId }
                                            ?: UserProfile(uid = targetUserId, name = targetUserName)
                                        val dmChatId = chatRepository.getOrCreateChat(fallbackProfile, targetProfile)
                                        chatRepository.sendMessage(
                                            chatId = dmChatId,
                                            senderId = currentUserId,
                                            senderName = currentUserName,
                                            text = "💬 Story Reply (\"$storySummary\"): $replyText",
                                            fileData = "",
                                            fileName = "",
                                            fileType = "text",
                                            fileSize = 0L,
                                            audioDurationSec = 0,
                                            replyTo = null,
                                            forwarded = false
                                        )
                                        if (!isFocusModeEnabled) {
                                            SoundEffectsEngine.playMessageSent(notifConfig.sendReceiveSfxEnabled)
                                        }
                                    },
                                    compressImage = { uri -> chatRepository.compressImageToBase64(context, uri) }
                                )
                                3 -> ContactsScreen(
                                    allUsers = allUsers,
                                    currentUserId = currentUserId,
                                    recentCalls = recentCalls,
                                    activeMeetings = activeMeetings,
                                    onSearchUser = { q -> chatRepository.searchUsers(q, currentUserId) },
                                    onStartChat = { other ->
                                        val chatId = chatRepository.getOrCreateChat(fallbackProfile, other)
                                        currentScreen = Screen.Room(chatId, other.name.ifBlank { other.username })
                                    },
                                    onStartCall = { peer, callType -> initiateCall(peer, callType, null) },
                                    onOpenSocialBridge = { ch, ph, ig ->
                                        omniBridgeState = OmniBridgeState(channel = ch, phone = ph, instagram = ig)
                                    },
                                    onOpenMeetings = { showNewMeetingSheet = true },
                                    onJoinMeeting = handleJoinMeeting,
                                    onOpenQrScanner = { showQrScanner = true },
                                    onOpenWifiDirect = { showWifiDirectDialog = true }
                                )
                                else -> ProfileScreen(
                                    user = user,
                                    currentUserProfile = userProfile,
                                    appearanceConfig = appearanceConfig,
                                    notifSettings = notifConfig,
                                    onUpdateAppearance = onUpdateAppearance,
                                    onOpenThemeStudio = { showThemeStudio = true },
                                    onOpenNotificationStudio = { showNotificationStudio = true },
                                    onOpenWebLinks = { showWebLinkTools = true },
                                    hasUpdateAvailable = availableUpdate != null,
                                    onOpenUpdateSheet = { showUpdateSheet = true },
                                    isAppLockEnabled = isAppLockEnabled,
                                    isBiometricEnabled = isBiometricEnabled,
                                    autoLockTimeoutSec = autoLockTimeoutSec,
                                    hasDecoyPin = hasDecoyPin,
                                    onEnableAppLock = { pin, decoyPin, useBio, timeoutSec ->
                                        appLockPrefs.enablePin(pin, useBio, decoyPin)
                                        appLockPrefs.setAutoLockTimeoutSec(timeoutSec)
                                        isAppLockEnabled = true
                                        isBiometricEnabled = useBio
                                        autoLockTimeoutSec = timeoutSec
                                        hasDecoyPin = appLockPrefs.hasDecoyPin()
                                        isDecoyMode = false
                                        isAppUnlocked = true
                                        scope.launch {
                                            snackbarHostState.showSnackbar(
                                                if (useBio) "PIN & Biometric Lock enabled!" else "Privacy PIN Lock enabled!"
                                            )
                                        }
                                    },
                                    onDisableAppLock = {
                                        appLockPrefs.disableLock()
                                        isAppLockEnabled = false
                                        isBiometricEnabled = false
                                        hasDecoyPin = false
                                        isDecoyMode = false
                                        isAppUnlocked = true
                                        scope.launch { snackbarHostState.showSnackbar("Privacy Lock disabled.") }
                                    },
                                    onLockNow = {
                                        if (isAppLockEnabled) {
                                            currentScreen = Screen.MainNav
                                            isAppUnlocked = false
                                        }
                                    },
                                    isScreenSecurityEnabled = isScreenSecurityEnabled,
                                    onToggleScreenSecurity = updateScreenSecurity,
                                    isIncognitoPreviewEnabled = isIncognitoPreviewEnabled,
                                    onToggleIncognitoPreview = toggleIncognitoPreview,
                                    isFocusModeEnabled = isFocusModeEnabled,
                                    onToggleFocusMode = toggleFocusMode,
                                    appLanguage = appLanguage,
                                    onChangeLanguage = { lang ->
                                        appLockPrefs.setAppLanguage(lang)
                                        appLanguage = lang
                                    },
                                    deviceSessions = deviceSessions,
                                    currentDeviceId = currentDeviceId,
                                    onRevokeSession = { sessionId ->
                                        scope.launch {
                                            try {
                                                chatRepository.revokeDeviceSession(currentUserId, sessionId)
                                                snackbarHostState.showSnackbar("Device session revoked")
                                            } catch (e: Exception) {
                                                snackbarHostState.showSnackbar("Could not revoke session: ${e.localizedMessage}")
                                            }
                                        }
                                    },
                                    onLinkWebByCode = { rawCode ->
                                        val res = chatRepository.approveWebSessionByCode(
                                            rawCode = rawCode,
                                            ownerUid = currentUserId,
                                            ownerName = currentUserName
                                        )
                                        res.onSuccess { browser ->
                                            snackbarHostState.showSnackbar("Linked $browser! Opening chats on desktop...")
                                        }
                                        res
                                    },
                                    desktopWebState = desktopWebState,
                                    onStartDesktopWeb = {
                                        val st = desktopWebServer.start(
                                            uid = currentUserId,
                                            displayName = currentUserName,
                                            getCurrentChats = { chats }
                                        )
                                        scope.launch {
                                            if (st.isRunning) {
                                                snackbarHostState.showSnackbar("Live Web Bridge ON: ${st.url} (PIN ${st.pinCode})")
                                            } else if (st.error != null) {
                                                snackbarHostState.showSnackbar(st.error)
                                            }
                                        }
                                    },
                                    onStopDesktopWeb = {
                                        desktopWebServer.stop()
                                        scope.launch { snackbarHostState.showSnackbar("Live Web Bridge stopped") }
                                    },
                                    onOpenQrScanner = { showQrScanner = true },
                                    onOpenSavedVault = handleOpenSavedVault,
                                    onOpenWifiDirect = { showWifiDirectDialog = true },
                                    chatsForBackup = chats,
                                    chatRepository = chatRepository,
                                    compressAvatar = { uri -> chatRepository.compressAvatarToBase64(context, uri) },
                                    onUpdateProfile = { newName, newUsername, newPhone, newInstagram, newBio, newPhotoUrl, online, receipts, showOnline ->
                                        val updated = fallbackProfile.copy(
                                            name = newName.trim().ifBlank { fallbackProfile.name },
                                            username = newUsername.lowercase().removePrefix("@").trim(),
                                            phoneNumber = newPhone.trim(),
                                            instagramHandle = newInstagram.lowercase().removePrefix("@").trim(),
                                            status = newBio.trim(),
                                            photoUrl = newPhotoUrl,
                                            online = online,
                                            showReadReceipts = receipts,
                                            showOnlineStatus = showOnline
                                        )
                                        chatRepository.saveOrUpdateUser(updated)
                                        userProfile = updated
                                    },
                                    onUpdateExtendedProfile = { updated ->
                                        chatRepository.saveOrUpdateUser(updated)
                                        userProfile = updated
                                    },
                                    onSignOut = {
                                        scope.launch {
                                            ChatBackgroundService.syncState(context, enabled = false, isSignedIn = false)
                                            chatRepository.updatePresence(currentUserId, false)
                                            cacheRepo.clearAllCache()
                                            WidgetSnapshotPrefs.saveSnapshot(context, currentUserId, "", emptyList())
                                            ChatWaveWidgetProvider.refreshAll(context)
                                            onSignOut()
                                        }
                                    }
                                )
                            }
                            }
                        }
                    }

                    if (useNavRail) {
                        Row(modifier = Modifier.fillMaxSize()) {
                            NavigationRail(
                                modifier = Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Vertical + WindowInsetsSides.Start))
                            ) {
                                Spacer(modifier = Modifier.height(12.dp))
                                NavigationRailItem(
                                    selected = selectedTab == 0,
                                    onClick = { selectedTab = 0 },
                                    icon = {
                                        BadgedBox(
                                            badge = {
                                                if (totalUnread > 0) {
                                                    Badge { Text(if (totalUnread > 99) "99+" else "$totalUnread") }
                                                }
                                            }
                                        ) {
                                            Icon(Icons.AutoMirrored.Filled.Chat, contentDescription = strings.tabChats)
                                        }
                                    },
                                    label = { Text(strings.tabChats) }
                                )
                                NavigationRailItem(
                                    selected = selectedTab == 1,
                                    onClick = { selectedTab = 1 },
                                    icon = { Icon(Icons.Default.Campaign, contentDescription = strings.tabChannels) },
                                    label = { Text(strings.tabChannels) }
                                )
                                NavigationRailItem(
                                    selected = selectedTab == 2,
                                    onClick = { selectedTab = 2 },
                                    icon = { Icon(Icons.Default.AutoAwesomeMotion, contentDescription = strings.tabStatus) },
                                    label = { Text(strings.tabStatus) }
                                )
                                NavigationRailItem(
                                    selected = selectedTab == 3,
                                    onClick = { selectedTab = 3 },
                                    icon = { Icon(Icons.Default.Contacts, contentDescription = strings.tabPeople) },
                                    label = { Text(strings.tabPeople) }
                                )
                                NavigationRailItem(
                                    selected = selectedTab == 4,
                                    onClick = { selectedTab = 4 },
                                    icon = { Icon(Icons.Default.Person, contentDescription = strings.tabProfile) },
                                    label = { Text(strings.tabProfile) }
                                )
                            }
                            tabContent(Modifier.weight(1f).fillMaxHeight().navigationBarsPadding())
                        }
                    } else {
                        AmbientAuroraBackdrop(modifier = Modifier.fillMaxSize()) {
                            tabContent(Modifier.fillMaxSize().padding(bottom = 78.dp))

                            // Flagship Floating Liquid-Glass Capsule Dock
                            val dockIsDark = com.example.ui.theme.LocalChatWaveColors.current.isDark
                            Surface(
                                shape = RoundedCornerShape(30.dp),
                                color = if (dockIsDark) {
                                    MaterialTheme.colorScheme.surface.copy(alpha = 0.88f)
                                } else {
                                    Color.White.copy(alpha = 0.92f)
                                },
                                tonalElevation = 12.dp,
                                shadowElevation = 22.dp,
                                border = BorderStroke(
                                    1.2.dp,
                                    Brush.linearGradient(
                                        listOf(
                                            Color.White.copy(alpha = if (dockIsDark) 0.24f else 0.95f),
                                            MaterialTheme.colorScheme.primary.copy(alpha = 0.42f),
                                            MaterialTheme.colorScheme.secondary.copy(alpha = 0.40f)
                                        )
                                    )
                                ),
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .navigationBarsPadding()
                                    .padding(horizontal = 12.dp, vertical = 10.dp)
                                    .fillMaxWidth()
                                    .widthIn(max = 520.dp)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 6.dp, vertical = 6.dp),
                                    horizontalArrangement = Arrangement.SpaceEvenly,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    DockNavItem(
                                        label = strings.tabChats,
                                        icon = Icons.AutoMirrored.Filled.Chat,
                                        selected = selectedTab == 0,
                                        badgeCount = totalUnread,
                                        onClick = { selectedTab = 0 },
                                        modifier = Modifier.weight(1f)
                                    )
                                    DockNavItem(
                                        label = strings.tabChannels,
                                        icon = Icons.Default.Campaign,
                                        selected = selectedTab == 1,
                                        onClick = { selectedTab = 1 },
                                        modifier = Modifier.weight(1f)
                                    )
                                    DockNavItem(
                                        label = strings.tabStatus,
                                        icon = Icons.Default.AutoAwesomeMotion,
                                        selected = selectedTab == 2,
                                        onClick = { selectedTab = 2 },
                                        modifier = Modifier.weight(1f)
                                    )
                                    DockNavItem(
                                        label = strings.tabPeople,
                                        icon = Icons.Default.Contacts,
                                        selected = selectedTab == 3,
                                        onClick = { selectedTab = 3 },
                                        modifier = Modifier.weight(1f)
                                    )
                                    DockNavItem(
                                        label = strings.tabProfile,
                                        icon = Icons.Default.Person,
                                        selected = selectedTab == 4,
                                        onClick = { selectedTab = 4 },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        }

        // Dynamic Floating In-App Alert Banner (supports direct inline reply!)
        DynamicInAppNotificationBanner(
            banner = floatingBanner,
            onOpenChat = { banner ->
                isBannerReplyExpanded = false
                floatingBanner = null
                openChatWithLockCheck(banner.chatId, banner.chatTitle)
            },
            onDismiss = {
                isBannerReplyExpanded = false
                floatingBanner = null
            },
            onQuickReply = { banner, replyText ->
                isBannerReplyExpanded = false
                floatingBanner = null
                scope.launch {
                    try {
                        chatRepository.sendMessage(
                            chatId = banner.chatId,
                            senderId = currentUserId,
                            senderName = currentUserName,
                            text = replyText
                        )
                        chatRepository.markChatAsRead(banner.chatId, currentUserId, emptyList(), false)
                        com.example.util.NotificationSyncStore.setLastChatTime(context, banner.chatId, System.currentTimeMillis())
                        ChatNotificationHelper.cancelChatNotification(context, banner.chatId)
                        SoundEffectsEngine.playMessageSent(notifConfig.sendReceiveSfxEnabled)
                        snackbarHostState.showSnackbar("Replied to ${banner.chatTitle}")
                    } catch (e: Exception) {
                        snackbarHostState.showSnackbar("Reply failed: ${e.localizedMessage ?: "Network error"}")
                    }
                }
            },
            onReplyModeChanged = { expanded -> isBannerReplyExpanded = expanded },
            modifier = Modifier.align(Alignment.TopCenter)
        )

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 86.dp)
        )
    }

    // Active Voice / Video Call Screen Overlay
    activeCallSession?.let { call ->
        CallOverlayDialog(
            callSession = call,
            currentUserId = currentUserId,
            remoteIceCandidates = activeIceCandidates,
            onSendOffer = { sdp -> chatRepository.saveCallOffer(call.id, sdp) },
            onSendAnswer = { sdp -> chatRepository.saveCallAnswer(call.id, sdp) },
            onSendIceCandidate = { cand -> chatRepository.addIceCandidate(call.id, call.callerId == currentUserId, cand) },
            onUpdateSnapshot = { snapshot -> chatRepository.updateCallSnapshot(call.id, call.callerId == currentUserId, snapshot) },
            onSendReaction = { emoji -> chatRepository.sendInCallReaction(call.id, currentUserId, emoji) },
            onAccept = {
                SoundEffectsEngine.stopRingtone()
                ChatNotificationHelper.cancelCallNotification(context, call.id)
                chatRepository.updateCallStatus(call.id, "active")
            },
            onDecline = {
                SoundEffectsEngine.stopRingtone()
                ChatNotificationHelper.cancelCallNotification(context, call.id)
                chatRepository.updateCallStatus(call.id, "declined", 0L)
                chatRepository.logCallHistoryMessage(
                    chatId = call.chatId,
                    senderId = call.callerId,
                    senderName = call.callerName,
                    callType = call.callType,
                    status = "declined",
                    durationSec = 0L
                )
            },
            onEndCall = { durationSec ->
                SoundEffectsEngine.stopRingtone()
                ChatNotificationHelper.cancelCallNotification(context, call.id)
                val finalStatus = if (durationSec > 0L) "ended" else "missed"
                chatRepository.updateCallStatus(call.id, finalStatus, durationSec)
                if (call.callerId == currentUserId || durationSec > 0L) {
                    chatRepository.logCallHistoryMessage(
                        chatId = call.chatId,
                        senderId = currentUserId,
                        senderName = currentUserName,
                        callType = call.callType,
                        status = finalStatus,
                        durationSec = durationSec
                    )
                }
            },
            onToggleMediaState = { isCaller, micMuted, videoOn ->
                chatRepository.updateCallMediaState(call.id, isCaller, micMuted, videoOn)
            },
            strokes = callStrokes,
            onAddStroke = { colorArgb, strokeWidth, points ->
                chatRepository.addCallStroke(call.id, currentUserId, colorArgb, strokeWidth, points)
            },
            onClearStrokes = {
                chatRepository.clearCallStrokes(call.id, callStrokes.map { it.id })
            },
            onToggleRaiseHand = { currentlyRaised ->
                chatRepository.toggleCallRaiseHand(call.id, currentUserId, currentlyRaised)
            },
            onGenerateAiNotes = { title, durationSec, participants, notes ->
                chatRepository.generateCallMeetingNotesWithAi(title, durationSec, participants, notes)
            },
            onSendNotesTasksToChat = { targetChatId, title, items, fullText ->
                if (targetChatId.isNotBlank()) {
                    if (items.isNotEmpty()) {
                        chatRepository.sendTaskChecklistMessage(targetChatId, currentUserId, currentUserName, title, items)
                    } else if (fullText.isNotBlank()) {
                        chatRepository.sendMessage(
                            chatId = targetChatId,
                            senderId = currentUserId,
                            senderName = currentUserName,
                            text = fullText,
                            fileData = "",
                            fileName = "",
                            fileType = "text",
                            fileSize = 0L,
                            audioDurationSec = 0,
                            replyTo = null,
                            forwarded = false
                        )
                    }
                    snackbarHostState.showSnackbar("Call AI notes & tasks shared to chat!")
                }
            },
            onDismiss = {
                SoundEffectsEngine.stopRingtone()
                activeCallSession = null
                activeCallId = null
                activeIceCandidates = emptyList()
                callStrokes = emptyList()
            }
        )
    }

    if (showUpdateSheet) {
        AppUpdateSheet(
            settings = updateSettings,
            latestResult = latestUpdateResult,
            isChecking = isCheckingUpdates,
            onUpdateSettings = { updated ->
                val repoChanged = updated.githubRepo != updateSettings.githubRepo
                updatePrefs.saveRepo(updated.githubRepo)
                updatePrefs.setAutoCheck(updated.autoCheckEnabled)
                updateSettings = updated
                if (repoChanged && updated.githubRepo.isBlank()) {
                    latestUpdateResult = UpdateCheckResult.RepoNotConfigured
                }
            },
            onCheckNow = { performUpdateCheck() },
            onDismiss = { showUpdateSheet = false }
        )
    }

    if (showThemeStudio) {
        ThemeStudioSheet(
            config = appearanceConfig,
            onConfigChange = onUpdateAppearance,
            onDismiss = { showThemeStudio = false }
        )
    }

    if (showNotificationStudio) {
        NotificationSoundStudioSheet(
            config = notifConfig,
            onUpdateConfig = { updated ->
                notifConfig = updated
                notifPrefs.save(updated)
            },
            onDismiss = { showNotificationStudio = false }
        )
    }

    omniBridgeState?.let { state ->
        CrossAppBridgeSheet(
            initialChannel = state.channel,
            initialMessage = state.message,
            initialPhone = state.phone,
            initialInstagram = state.instagram,
            allUsers = allUsers,
            onGenerateDraft = { ch, topic -> chatRepository.generateSocialMessageDraft(ch, topic) },
            onDismiss = { omniBridgeState = null }
        )
    }

    if (showWebLinkTools) {
        val activeRoomScreen = currentScreen as? Screen.Room
        WebLinkToolsSheet(
            bookmarks = webBookmarks,
            showSendToChatOption = activeRoomScreen != null,
            onAddBookmark = { title, url ->
                webBookmarks = webBookmarksPrefs.addBookmark(title, url)
            },
            onRemoveBookmark = { url ->
                webBookmarks = webBookmarksPrefs.removeBookmark(url)
            },
            onOpenUrlInBrowser = { url ->
                showWebLinkTools = false
                activeBrowserUrl = url
            },
            onSendLinkToChat = if (activeRoomScreen != null) {
                { formattedText ->
                    SoundEffectsEngine.playMessageSent(notifConfig.sendReceiveSfxEnabled)
                    chatRepository.sendMessage(
                        chatId = activeRoomScreen.chatId,
                        senderId = currentUserId,
                        senderName = currentUserName,
                        text = formattedText,
                        fileData = "",
                        fileName = "",
                        fileType = "text",
                        fileSize = 0L,
                        audioDurationSec = 0,
                        replyTo = null,
                        forwarded = false
                    )
                }
            } else null,
            onShareExternal = { url ->
                SocialBridge.shareTextEverywhere(context, url, "Share Web Link")
            },
            onDismiss = { showWebLinkTools = false }
        )
    }

    activeBrowserUrl?.let { browserUrl ->
        InAppWebBrowserDialog(
            initialUrl = browserUrl,
            onBookmarkUrl = { title, url ->
                webBookmarks = webBookmarksPrefs.addBookmark(title, url)
            },
            onShareToExternalChannel = { url ->
                activeBrowserUrl = null
                omniBridgeState = OmniBridgeState(ExternalChannel.WHATSAPP, url, "", "")
            },
            onAnalyzeWithAi = { url, title, desc ->
                chatRepository.analyzeWebLinkWithAi(url, title, desc)
            },
            onDismiss = { activeBrowserUrl = null }
        )
    }

    if (showNewMeetingSheet) {
        NewMeetingSheet(
            onDismiss = { showNewMeetingSheet = false },
            onCreateInstantMeeting = handleCreateMeeting,
            onJoinMeetingCode = handleJoinMeeting
        )
    }

    activeMeetingSession?.let { meeting ->
        MeetingRoomDialog(
            meeting = meeting,
            currentUserId = currentUserId,
            currentUserName = currentUserName,
            currentUserPhoto = fallbackProfile.photoUrl,
            inMeetingMessages = inMeetingMessages,
            onToggleMedia = { micMuted, videoOff ->
                chatRepository.updateMeetingMedia(meeting.id, currentUserId, micMuted, videoOff)
            },
            onUpdateSnapshot = { snapshotBase64 ->
                chatRepository.updateMeetingSnapshot(meeting.id, currentUserId, snapshotBase64)
            },
            onSendMessage = { text ->
                chatRepository.sendMeetingMessage(meeting.id, currentUserId, currentUserName, text)
            },
            onGenerateAiRecap = { title, participants, msgs ->
                chatRepository.generateMeetingRecapWithAi(title, participants, msgs)
            },
            onSendReaction = { emoji ->
                chatRepository.sendMeetingReaction(meeting.id, currentUserName, emoji)
            },
            onSetScreenSharing = { active ->
                chatRepository.setMeetingScreenSharing(meeting.id, if (active) currentUserId else "")
            },
            strokes = meetingStrokes,
            onAddStroke = { colorArgb, strokeWidth, points ->
                chatRepository.addMeetingStroke(meeting.id, currentUserId, colorArgb, strokeWidth, points)
            },
            onClearStrokes = {
                chatRepository.clearMeetingStrokes(meeting.id, meetingStrokes.map { it.id })
            },
            onToggleRaiseHand = { currentlyRaised ->
                chatRepository.toggleMeetingRaiseHand(meeting.id, currentUserId, currentlyRaised)
            },
            onLeaveMeeting = {
                chatRepository.leaveMeeting(meeting.id, currentUserId, meeting.hostId == currentUserId)
                activeMeetingId = null
                activeMeetingSession = null
            },
            onEndMeeting = {
                chatRepository.endMeeting(meeting.id)
                activeMeetingId = null
                activeMeetingSession = null
            },
            onGenerateBilingualNotes = { title, durationSec, participants, notes ->
                chatRepository.generateCallMeetingNotesWithAi(title, durationSec, participants, notes)
            },
            onDismiss = {
                activeMeetingId = null
                activeMeetingSession = null
            }
        )
    }

    if (showAiStudio) {
        AiCommandCenterSheet(
            onTranslateToLanguage = { text, lang -> chatRepository.translateToLanguageWithAi(text, lang) },
            onRewriteTone = { draft, tone -> chatRepository.rewriteMessageToneWithAi(draft, tone) },
            onGenerateAiImage = { prompt -> chatRepository.generateAiImageWithGemini(prompt) },
            onAskCopilot = { question -> chatRepository.askCopilotWithAi(question) },
            onSaveImage = { b64, fname -> chatRepository.saveBase64ToDownloads(context, b64, fname, "image/jpeg") },
            onOpenAiChat = {
                showAiStudio = false
                scope.launch {
                    val aiId = chatRepository.getOrCreateAiChat(fallbackProfile)
                    currentScreen = Screen.Room(aiId, "ChatWave AI")
                }
            },
            onShareResult = { txt ->
                SocialBridge.shareTextEverywhere(context, txt, "Share AI Result")
            },
            onDismiss = { showAiStudio = false }
        )
    }

    var pendingWebPairing by remember { mutableStateOf<com.example.util.WebPairingHelper.WebPairingPayload?>(null) }
    var isApprovingWebPairing by remember { mutableStateOf(false) }

    pendingWebPairing?.let { pairing ->
        AlertDialog(
            onDismissRequest = { if (!isApprovingWebPairing) pendingWebPairing = null },
            icon = { Icon(Icons.Default.Computer, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
            title = { Text("Link Desktop Browser?") },
            text = {
                Text(
                    "Allow ${pairing.browserName} to access your ChatWave chats and send messages?\n\nSession: ${pairing.sessionId.take(12)}..."
                )
            },
            confirmButton = {
                Button(
                    enabled = !isApprovingWebPairing,
                    onClick = {
                        scope.launch {
                            isApprovingWebPairing = true
                            val res = chatRepository.approveWebSession(
                                sessionId = pairing.sessionId,
                                pairKey = pairing.pairKey,
                                ownerUid = currentUserId,
                                ownerName = currentUserName,
                                browserName = pairing.browserName
                            )
                            isApprovingWebPairing = false
                            pendingWebPairing = null
                            res.fold(
                                onSuccess = { browser ->
                                    snackbarHostState.showSnackbar("Desktop linked! ($browser)")
                                },
                                onFailure = { err ->
                                    snackbarHostState.showSnackbar(err.localizedMessage ?: "Desktop pairing failed")
                                }
                            )
                        }
                    }
                ) {
                    if (isApprovingWebPairing) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = Color.White)
                    } else {
                        Text("Approve & Link")
                    }
                }
            },
            dismissButton = {
                TextButton(enabled = !isApprovingWebPairing, onClick = { pendingWebPairing = null }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (showQrScanner) {
        QrScannerDialog(
            onQrDetected = { raw ->
                showQrScanner = false
                val webPayload = com.example.util.WebPairingHelper.parsePairingUri(raw)
                when {
                    webPayload != null -> {
                        pendingWebPairing = webPayload
                    }
                    raw.startsWith("http://", ignoreCase = true) || raw.startsWith("https://", ignoreCase = true) -> {
                        activeBrowserUrl = raw
                    }
                    raw.startsWith("chatwave://safety", ignoreCase = true) -> {
                        scope.launch {
                            snackbarHostState.showSnackbar("Safety QR scanned! Open the contact's E2EE shield to confirm.")
                        }
                    }
                    com.example.util.WebPairingHelper.isValidPairCode(raw) -> {
                        scope.launch {
                            val res = chatRepository.approveWebSessionByCode(raw, currentUserId, currentUserName)
                            res.fold(
                                onSuccess = { b -> snackbarHostState.showSnackbar("Linked $b via code!") },
                                onFailure = { e -> snackbarHostState.showSnackbar(e.localizedMessage ?: "Invalid pairing code") }
                            )
                        }
                    }
                    else -> {
                        val handle = raw
                            .substringAfter("chatwave://connect/", raw)
                            .substringAfter("chatwave://user/", raw)
                            .trim()
                            .removePrefix("@")
                            .lowercase()
                        scope.launch {
                            try {
                                val localMatch = allUsers.firstOrNull {
                                    it.username.lowercase() == handle || it.uid == handle
                                }
                                val found = localMatch ?: chatRepository.searchUsers(handle, currentUserId).firstOrNull()
                                if (found != null) {
                                    val chatId = chatRepository.getOrCreateChat(fallbackProfile, found)
                                    currentScreen = Screen.Room(chatId, found.name.ifBlank { found.username })
                                } else {
                                    snackbarHostState.showSnackbar("QR scanned: @$handle (user not found)")
                                }
                            } catch (e: Exception) {
                                snackbarHostState.showSnackbar("QR scan failed: ${e.localizedMessage ?: "Error"}")
                            }
                        }
                    }
                }
            },
            onDismiss = { showQrScanner = false }
        )
    }

    if (showWifiDirectDialog) {
        WifiDirectChatDialog(
            localUserName = currentUserName,
            readAttachment = { uri -> chatRepository.readFileWithMetadata(context, uri) },
            onDismiss = { showWifiDirectDialog = false }
        )
    }

    if (isAppLockEnabled && !isAppUnlocked) {
        AppLockOverlay(
            biometricEnabled = isBiometricEnabled,
            onVerifyPin = { input -> appLockPrefs.verifyPinMode(input) },
            onUnlocked = { decoy ->
                isDecoyMode = decoy
                if (decoy && currentScreen is Screen.Room) {
                    currentScreen = Screen.MainNav
                }
                isAppUnlocked = true
            }
        )
    } else if (pendingUnlockChat != null) {
        BackHandler { pendingUnlockChat = null }
        val (lockedId, lockedTitle) = pendingUnlockChat!!
        Box(modifier = Modifier.fillMaxSize()) {
            AppLockOverlay(
                biometricEnabled = isBiometricEnabled,
                onVerifyPin = { input ->
                    if (appLockPrefs.verifyPin(input)) PinVerifyResult.PRIMARY else PinVerifyResult.NONE
                },
                onUnlocked = { decoy ->
                    if (!decoy) {
                        pendingUnlockChat = null
                        currentScreen = Screen.Room(lockedId, lockedTitle)
                    }
                }
            )
            TextButton(
                onClick = { pendingUnlockChat = null },
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .statusBarsPadding()
                    .padding(16.dp)
            ) {
                Text("Cancel", color = Color.White, fontWeight = FontWeight.SemiBold)
            }
        }
    }
    } // CompositionLocalProvider(LocalAppStrings)
}

@Composable
private fun DockNavItem(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    badgeCount: Int = 0
) {
    val haptics = LocalHapticFeedback.current
    val chatColors = com.example.ui.theme.LocalChatWaveColors.current
    val contentTint by animateColorAsState(
        targetValue = if (selected) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
        animationSpec = tween(220),
        label = "dock_tint"
    )
    val iconScale by animateFloatAsState(
        targetValue = if (selected) 1.08f else 1.0f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "dock_scale"
    )

    val activeBrush = if (selected) {
        Brush.linearGradient(
            listOf(chatColors.heroGradientStart, chatColors.heroGradientEnd)
        )
    } else {
        Brush.linearGradient(listOf(Color.Transparent, Color.Transparent))
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = modifier
            .heightIn(min = 52.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(activeBrush)
            .clickable {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            }
            .padding(vertical = 6.dp, horizontal = 2.dp)
    ) {
        BadgedBox(
            badge = {
                if (badgeCount > 0) {
                    Badge(
                        containerColor = if (selected) Color.White else MaterialTheme.colorScheme.error,
                        contentColor = if (selected) chatColors.heroGradientStart else Color.White
                    ) {
                        Text(
                            text = if (badgeCount > 99) "99+" else "$badgeCount",
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    }
                }
            }
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = contentTint,
                modifier = Modifier
                    .size(21.dp)
                    .scale(iconScale)
            )
        }
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = label,
            fontSize = 10.sp,
            fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.Medium,
            color = contentTint,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Clip
        )
    }
}
