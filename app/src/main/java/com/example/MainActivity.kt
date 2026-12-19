package com.example

import android.app.PictureInPictureParams
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.util.Rational
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.fragment.app.FragmentActivity
import com.example.data.AppLockPreferences
import com.example.data.ChatRepository
import com.example.data.ThemePreferences
import com.example.ui.auth.AuthScreen
import com.example.ui.main.MainAppScreen
import com.example.ui.theme.MyApplicationTheme
import com.example.util.ChatNotificationHelper
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory
import com.google.firebase.appcheck.recaptcha.RecaptchaAppCheckProviderFactory
import com.google.firebase.auth.auth
import kotlinx.coroutines.launch

private const val TAG = "AppCheckInit"
private const val DEBUG_TOKEN_EXTRA = "FIREBASE_APPCHECK_DEBUG_TOKEN"
private const val DEBUG_STORE_PREFIX = "com.google.firebase.appcheck.debug.store."
private const val DEBUG_SECRET_KEY = "com.google.firebase.appcheck.debug.DEBUG_SECRET"
private const val RECAPTCHA_SITE_KEY_RES = "recaptcha_site_key"

val LocalIsInPipMode = compositionLocalOf { false }
val LocalPipTrigger = compositionLocalOf<() -> Unit> { {} }
val LocalSetPipEligible = compositionLocalOf<(Boolean) -> Unit> { {} }

fun configureAppCheck(context: Context, intent: Intent?) {
    try {
        if (FirebaseApp.getApps(context).isEmpty()) {
            FirebaseApp.initializeApp(context)
        }

        if (BuildConfig.DEBUG) {
            val debugToken = intent?.getStringExtra(DEBUG_TOKEN_EXTRA)
            if (!debugToken.isNullOrEmpty()) {
                val persistenceKey = FirebaseApp.getInstance().persistenceKey
                val prefs = context.getSharedPreferences(
                    "$DEBUG_STORE_PREFIX$persistenceKey",
                    Context.MODE_PRIVATE
                )
                prefs.edit()
                    .putString(DEBUG_SECRET_KEY, debugToken)
                    .commit()
                Log.d(TAG, "App Check debug secret configured successfully.")
            } else {
                Log.w(TAG, "No debug token found in Intent extra.")
            }

            FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                DebugAppCheckProviderFactory.getInstance()
            )
            Log.d(TAG, "DebugAppCheckProviderFactory installed.")
        } else {
            val resId = context.resources.getIdentifier(RECAPTCHA_SITE_KEY_RES, "string", context.packageName)
            if (resId != 0) {
                val siteKey = context.getString(resId)
                if (siteKey.isNotBlank()) {
                    FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                        RecaptchaAppCheckProviderFactory.getInstance(siteKey)
                    )
                    Log.d(TAG, "RecaptchaAppCheckProviderFactory installed.")
                } else {
                    Log.e(TAG, "recaptcha_site_key resource string is blank.")
                }
            } else {
                Log.e(TAG, "recaptcha_site_key string resource not found in package.")
            }
        }
    } catch (e: Exception) {
        Log.e(TAG, "Failed to initialize Firebase App Check", e)
    }
}

class MainActivity : FragmentActivity() {
    private var pendingChatTarget by mutableStateOf<Pair<String, String>?>(null)
    private var pendingCallId by mutableStateOf<String?>(null)
    private var isInPipMode by mutableStateOf(false)
    private var isPipEligible by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        try {
            com.example.util.CrashGuard.install(this)
        } catch (_: Throwable) {}

        try {
            if (FirebaseApp.getApps(this).isEmpty()) {
                FirebaseApp.initializeApp(this)
            }
        } catch (e: Throwable) {
            Log.e("MainActivity", "FirebaseApp init failure", e)
        }

        try {
            enableEdgeToEdge()
        } catch (_: Throwable) {}

        try {
            configureAppCheck(this, intent)
        } catch (_: Throwable) {}

        try {
            ChatNotificationHelper.ensureChannels(this)
        } catch (_: Throwable) {}

        try {
            handleNotificationIntent(intent)
        } catch (_: Throwable) {}

        val chatRepository = ChatRepository(this)
        val themePreferences = ThemePreferences(this)
        val appLockPrefs = AppLockPreferences(this)
        try {
            applyScreenSecurity(appLockPrefs.isScreenSecurityEnabled())
        } catch (_: Throwable) {}
        val initialAppearance = try {
            themePreferences.load()
        } catch (_: Throwable) {
            com.example.ui.theme.AppAppearanceConfig()
        }

        setContent {
            var isRecoveryMode by remember {
                mutableStateOf(intent?.getBooleanExtra("is_crash_recovery", false) == true)
            }

            LaunchedEffect(isRecoveryMode) {
                if (!isRecoveryMode) {
                    com.example.util.CrashGuard.clearLastCrashReport(this@MainActivity)
                }
            }

            var appearanceConfig by remember { mutableStateOf(initialAppearance) }

            MyApplicationTheme(appearanceConfig = appearanceConfig) {
                if (isRecoveryMode) {
                    com.example.ui.components.SafeRecoveryScreen(
                        crashReason = intent?.getStringExtra("crash_reason"),
                        onRecovered = {
                            isRecoveryMode = false
                        }
                    )
                } else {
                    CompositionLocalProvider(
                        LocalIsInPipMode provides isInPipMode,
                        LocalPipTrigger provides { triggerPipMode() },
                        LocalSetPipEligible provides { eligible ->
                            isPipEligible = eligible
                            updatePipParams(eligible)
                        }
                    ) {
                        Surface(
                            modifier = Modifier.fillMaxSize(),
                            color = MaterialTheme.colorScheme.background
                        ) {
                            val authScope = rememberCoroutineScope()
                            var currentUser by remember {
                                mutableStateOf(
                                    try { Firebase.auth.currentUser } catch (_: Throwable) { null }
                                )
                            }

                            DisposableEffect(Unit) {
                                val authInstance = try { Firebase.auth } catch (_: Throwable) { null }
                                val listener = com.google.firebase.auth.FirebaseAuth.AuthStateListener { auth ->
                                    currentUser = auth.currentUser
                                }
                                authInstance?.addAuthStateListener(listener)
                                onDispose {
                                    authInstance?.removeAuthStateListener(listener)
                                }
                            }

                            val activeUser = currentUser
                            if (activeUser == null) {
                                AuthScreen(onSignInSuccess = {
                                    currentUser = try { Firebase.auth.currentUser } catch (_: Throwable) { null }
                                })
                            } else {
                                LaunchedEffect(activeUser.uid) {
                                    try {
                                        com.example.data.PersonalProductivityPrefs.recordActivity(this@MainActivity)
                                    } catch (_: Throwable) {}
                                }
                                key(activeUser.uid) {
                                    MainAppScreen(
                                        user = activeUser,
                                        chatRepository = chatRepository,
                                        appearanceConfig = appearanceConfig,
                                        onUpdateAppearance = { updated ->
                                            appearanceConfig = updated
                                            try { themePreferences.save(updated) } catch (_: Throwable) {}
                                        },
                                        deepLinkChat = pendingChatTarget,
                                        onConsumeDeepLinkChat = { pendingChatTarget = null },
                                        deepLinkCallId = pendingCallId,
                                        onConsumeDeepLinkCall = { pendingCallId = null },
                                        onScreenSecurityChanged = { enabled -> applyScreenSecurity(enabled) },
                                        onSignOut = {
                                            authScope.launch {
                                                try {
                                                    val cm = androidx.credentials.CredentialManager.create(this@MainActivity)
                                                    cm.clearCredentialState(androidx.credentials.ClearCredentialStateRequest())
                                                } catch (_: Throwable) {}
                                            }
                                            try { Firebase.auth.signOut() } catch (_: Throwable) {}
                                            currentUser = null
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private fun buildPipParams(autoEnter: Boolean): PictureInPictureParams? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return null
        if (!packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)) return null
        val builder = PictureInPictureParams.Builder()
            .setAspectRatio(Rational(9, 16))
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            builder.setAutoEnterEnabled(autoEnter)
            builder.setSeamlessResizeEnabled(true)
        }
        return builder.build()
    }

    private fun updatePipParams(eligible: Boolean) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            try {
                buildPipParams(eligible)?.let { setPictureInPictureParams(it) }
            } catch (_: Exception) {}
        }
    }

    fun triggerPipMode() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && isPipEligible) {
            try {
                buildPipParams(true)?.let { enterPictureInPictureMode(it) }
            } catch (e: Exception) {
                Log.w("MainActivityPiP", "Unable to enter PiP: ${e.message}")
            }
        }
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (Build.VERSION.SDK_INT in Build.VERSION_CODES.O until Build.VERSION_CODES.S && isPipEligible) {
            triggerPipMode()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        isInPipMode = isInPictureInPictureMode
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleNotificationIntent(intent)
    }

    private fun handleNotificationIntent(intent: Intent?) {
        val callId = intent?.getStringExtra(ChatNotificationHelper.EXTRA_CALL_ID)
        if (!callId.isNullOrBlank()) {
            pendingCallId = callId
        }
        val chatId = intent?.getStringExtra(ChatNotificationHelper.EXTRA_CHAT_ID)
        val chatTitle = intent?.getStringExtra(ChatNotificationHelper.EXTRA_CHAT_TITLE)
        if (!chatId.isNullOrBlank()) {
            pendingChatTarget = chatId to (chatTitle ?: "Chat")
        }
    }

    private fun applyScreenSecurity(enabled: Boolean) {
        try {
            if (enabled) {
                window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
            } else {
                window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            }
        } catch (_: Throwable) {}
    }
}
