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
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.fragment.app.FragmentActivity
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
        com.example.util.CrashGuard.install(this)
        enableEdgeToEdge()

        configureAppCheck(this, intent)
        ChatNotificationHelper.ensureChannels(this)
        handleNotificationIntent(intent)

        val chatRepository = ChatRepository(this)
        val themePreferences = ThemePreferences(this)
        val initialAppearance = themePreferences.load()

        setContent {
            var appearanceConfig by remember { mutableStateOf(initialAppearance) }

            CompositionLocalProvider(
                LocalIsInPipMode provides isInPipMode,
                LocalPipTrigger provides { triggerPipMode() },
                LocalSetPipEligible provides { eligible ->
                    isPipEligible = eligible
                    updatePipParams(eligible)
                }
            ) {
                MyApplicationTheme(appearanceConfig = appearanceConfig) {
                    Surface(
                        modifier = Modifier.fillMaxSize(),
                        color = MaterialTheme.colorScheme.background
                    ) {
                        var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }

                        if (currentUser == null) {
                            AuthScreen(onSignInSuccess = {
                                currentUser = Firebase.auth.currentUser
                            })
                        } else {
                            val user = currentUser!!
                            key(user.uid) {
                                MainAppScreen(
                                    user = user,
                                    chatRepository = chatRepository,
                                    appearanceConfig = appearanceConfig,
                                    onUpdateAppearance = { updated ->
                                        appearanceConfig = updated
                                        themePreferences.save(updated)
                                    },
                                    deepLinkChat = pendingChatTarget,
                                    onConsumeDeepLinkChat = { pendingChatTarget = null },
                                    deepLinkCallId = pendingCallId,
                                    onConsumeDeepLinkCall = { pendingCallId = null },
                                    onSignOut = {
                                        Firebase.auth.signOut()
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
}
