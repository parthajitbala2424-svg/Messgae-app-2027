package com.example.ui.auth

import android.content.Context
import android.util.Log
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Poll
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.credentials.CredentialManager
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import com.example.R
import com.example.ui.theme.LocalChatWaveColors
import com.example.util.DeveloperInfo
import com.example.util.PhoneAuthHelper
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.FirebaseException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.PhoneAuthCredential
import com.google.firebase.auth.PhoneAuthOptions
import com.google.firebase.auth.PhoneAuthProvider
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.security.SecureRandom
import java.util.concurrent.TimeUnit

fun Context.findActivity(): android.app.Activity? {
    var ctx = this
    while (ctx is android.content.ContextWrapper) {
        if (ctx is android.app.Activity) return ctx
        ctx = ctx.baseContext
    }
    return null
}

@Composable
fun AuthScreen(onSignInSuccess: () -> Unit = {}) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val chatColors = LocalChatWaveColors.current

    var isGoogleLoading by remember { mutableStateOf(false) }
    var isSendingOtp by remember { mutableStateOf(false) }
    var isVerifyingOtp by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    var showPhoneAuth by remember { mutableStateOf(false) }
    var selectedCountry by remember { mutableStateOf(PhoneAuthHelper.supportedCountries.first()) }
    var phoneInput by remember { mutableStateOf("") }
    var normalizedSentPhone by remember { mutableStateOf("") }
    var otpInput by remember { mutableStateOf("") }
    var verificationId by remember { mutableStateOf<String?>(null) }
    var forceResendToken by remember { mutableStateOf<PhoneAuthProvider.ForceResendingToken?>(null) }
    var phoneStatusInfo by remember { mutableStateOf<String?>(null) }
    val latestOnSignInSuccess by rememberUpdatedState(onSignInSuccess)
    var showSetupGuide by remember { mutableStateOf(false) }
    var resendSecondsLeft by remember { mutableIntStateOf(0) }

    // Safe 60-second resend timer
    LaunchedEffect(resendSecondsLeft) {
        if (resendSecondsLeft > 0) {
            delay(1000L)
            resendSecondsLeft -= 1
        }
    }

    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary
    val anyBusy = isGoogleLoading || isSendingOtp || isVerifyingOtp

    fun startGoogleSignIn() {
        if (anyBusy) return
        scope.launch {
            isGoogleLoading = true
            errorMessage = null
            try {
                val activity = context.findActivity()
                if (activity == null) {
                    errorMessage = "অ্যাপ স্ক্রিন পাওয়া যায়নি। অ্যাপটি আবার খুলুন।"
                    return@launch
                }
                val credentialManager = CredentialManager.create(context)
                val webClientId = context.getString(R.string.default_web_client_id)
                val googleIdOption = GetSignInWithGoogleOption.Builder(webClientId)
                    .setNonce(generateNonce())
                    .build()
                val request = GetCredentialRequest.Builder()
                    .addCredentialOption(googleIdOption)
                    .build()
                val result = credentialManager.getCredential(activity, request)
                val googleIdToken = GoogleIdTokenCredential.createFrom(result.credential.data)
                val firebaseCredential = GoogleAuthProvider.getCredential(googleIdToken.idToken, null)
                FirebaseAuth.getInstance().signInWithCredential(firebaseCredential).await()
                onSignInSuccess()
            } catch (_: GetCredentialCancellationException) {
                errorMessage = "Google সাইন-ইন বাতিল করা হয়েছে।"
            } catch (t: Throwable) {
                Log.e("Auth", "Google sign-in failed", t)
                errorMessage = t.localizedMessage ?: "Google সাইন-ইন ব্যর্থ হয়েছে।"
            } finally {
                isGoogleLoading = false
            }
        }
    }

    fun sendOtpCode(isResend: Boolean = false) {
        val activity = context.findActivity()
        if (activity == null) {
            errorMessage = "অ্যাপ স্ক্রিন পাওয়া যায়নি।"
            return
        }
        val e164 = if (isResend && normalizedSentPhone.isNotBlank()) {
            normalizedSentPhone
        } else {
            PhoneAuthHelper.normalizeE164(selectedCountry.code, phoneInput)
        }
        if (!PhoneAuthHelper.isValidE164(e164)) {
            errorMessage = "সঠিক মোবাইল নম্বর দিন (যেমন: ${selectedCountry.code}${selectedCountry.hint})"
            return
        }
        if (isResend) {
            otpInput = ""
        }
        isSendingOtp = true
        errorMessage = null
        phoneStatusInfo = "OTP পাঠানো হচ্ছে $e164 নম্বরে..."
        try {
            val auth = FirebaseAuth.getInstance()
            val callbacks = object : PhoneAuthProvider.OnVerificationStateChangedCallbacks() {
                override fun onVerificationCompleted(credential: PhoneAuthCredential) {
                    scope.launch {
                        isSendingOtp = false
                        isVerifyingOtp = true
                        try {
                            auth.signInWithCredential(credential).await()
                            latestOnSignInSuccess()
                        } catch (t: Throwable) {
                            val code = (t as? FirebaseAuthException)?.errorCode
                            errorMessage = PhoneAuthHelper.mapPhoneAuthError(code, t.localizedMessage)
                        } finally {
                            isVerifyingOtp = false
                        }
                    }
                }

                override fun onVerificationFailed(e: FirebaseException) {
                    Log.e("PhoneAuth", "Verification failed", e)
                    isSendingOtp = false
                    phoneStatusInfo = null
                    val code = (e as? FirebaseAuthException)?.errorCode
                    errorMessage = PhoneAuthHelper.mapPhoneAuthError(code, e.localizedMessage)
                }

                override fun onCodeSent(
                    verId: String,
                    token: PhoneAuthProvider.ForceResendingToken
                ) {
                    isSendingOtp = false
                    verificationId = verId
                    forceResendToken = token
                    normalizedSentPhone = e164
                    resendSecondsLeft = 60
                    phoneStatusInfo = "৬-সংখ্যার OTP পাঠানো হয়েছে $e164 নম্বরে ✅"
                }

                override fun onCodeAutoRetrievalTimeOut(verId: String) {
                    isSendingOtp = false
                    if (verificationId.isNullOrBlank()) {
                        verificationId = verId
                    }
                }
            }

            val builder = PhoneAuthOptions.newBuilder(auth)
                .setPhoneNumber(e164)
                .setTimeout(60L, TimeUnit.SECONDS)
                .setActivity(activity)
                .setCallbacks(callbacks)
            if (isResend && forceResendToken != null) {
                builder.setForceResendingToken(forceResendToken!!)
            }
            PhoneAuthProvider.verifyPhoneNumber(builder.build())
        } catch (t: Throwable) {
            Log.e("PhoneAuth", "verifyPhoneNumber threw synchronously", t)
            isSendingOtp = false
            phoneStatusInfo = null
            val code = (t as? FirebaseAuthException)?.errorCode
            errorMessage = PhoneAuthHelper.mapPhoneAuthError(code, t.localizedMessage)
        }
    }

    fun verifyOtpCode(codeToVerify: String = otpInput) {
        val verId = verificationId ?: return
        val cleanOtp = codeToVerify.filter(Char::isDigit).trim()
        if (cleanOtp.length < 6) {
            errorMessage = "SMS-এ পাওয়া পুরো ৬-সংখ্যার OTP কোডটি লিখুন।"
            return
        }
        if (isVerifyingOtp) return
        scope.launch {
            isVerifyingOtp = true
            errorMessage = null
            try {
                val cred = PhoneAuthProvider.getCredential(verId, cleanOtp)
                FirebaseAuth.getInstance().signInWithCredential(cred).await()
                latestOnSignInSuccess()
            } catch (t: Throwable) {
                Log.e("PhoneAuth", "OTP sign-in failed", t)
                val code = (t as? FirebaseAuthException)?.errorCode
                errorMessage = PhoneAuthHelper.mapPhoneAuthError(code, t.localizedMessage)
            } finally {
                isVerifyingOtp = false
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .drawBehind {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(primary.copy(alpha = 0.30f), Color.Transparent),
                        center = Offset(size.width * 0.14f, size.height * 0.10f),
                        radius = size.maxDimension * 0.72f
                    )
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(secondary.copy(alpha = 0.24f), Color.Transparent),
                        center = Offset(size.width * 0.90f, size.height * 0.88f),
                        radius = size.maxDimension * 0.60f
                    )
                )
            }
            .systemBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 20.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 430.dp)
        ) {
            // Animated Breathing Glow Logo Badge
            val pulseTransition = rememberInfiniteTransition(label = "auth_logo_pulse")
            val haloScale by pulseTransition.animateFloat(
                initialValue = 0.94f,
                targetValue = 1.08f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 2200, easing = FastOutSlowInEasing),
                    repeatMode = RepeatMode.Reverse
                ),
                label = "halo_scale"
            )
            Box(contentAlignment = Alignment.Center) {
                Box(
                    modifier = Modifier
                        .size(110.dp)
                        .scale(haloScale)
                        .clip(CircleShape)
                        .background(
                            Brush.radialGradient(
                                colors = listOf(primary.copy(alpha = 0.28f), Color.Transparent)
                            )
                        )
                )
                Box(
                    modifier = Modifier
                        .size(90.dp)
                        .clip(RoundedCornerShape(28.dp))
                        .background(
                            Brush.linearGradient(listOf(chatColors.heroGradientStart, chatColors.heroGradientEnd))
                        )
                        .border(2.dp, Color.White.copy(alpha = 0.48f), RoundedCornerShape(28.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Chat,
                        contentDescription = "ChatWave Logo",
                        modifier = Modifier.size(46.dp),
                        tint = Color.White
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "ChatWave",
                    style = MaterialTheme.typography.headlineLarge,
                    fontWeight = FontWeight.ExtraBold,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = primary.copy(alpha = 0.16f),
                    border = BorderStroke(1.dp, primary.copy(alpha = 0.35f))
                ) {
                    Text(
                        text = "PRO",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.ExtraBold,
                        color = primary,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "HD কল, স্টোরি, চ্যানেল, AI সহায়তা ও ২৩টি প্রো স্মার্ট টুলস — সব এক অ্যাপে।",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                listOf("⚡ Zero Setup", "🔒 Private", "💻 Web Ready").forEach { badge ->
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = primary.copy(alpha = 0.10f),
                        border = BorderStroke(1.dp, primary.copy(alpha = 0.22f))
                    ) {
                        Text(
                            text = badge,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = primary,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Stylish Feature Highlights Card
            Card(
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f)),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.2f)),
                elevation = CardDefaults.cardElevation(defaultElevation = 4.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(11.dp)
                ) {
                    FeatureRow(Icons.Default.Palette, "Quantum Themes & AMOLED Glass", "কাস্টম বাবল, ওয়ালপেপার ও DP স্টুডিও")
                    FeatureRow(Icons.Default.Poll, "Communities, Business & Split Bill", "ক্যাটালগ, অর্ডার ইনভয়েস PDF ও Wi-Fi চ্যাট")
                    FeatureRow(Icons.Default.AutoAwesome, "Gemini AI + 23 Power Tools", "ক্যালকুলেটর, EMI, BMI, GST, খরচ হিসাব, হ্যাবিট, ফোকাস ও SOS")
                    FeatureRow(Icons.Default.Security, "E2EE Verified & Dual Auth", "Google + Phone OTP লগইন ও ৬০-ডিজিট সেফটি কোড")
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            // Primary Google Sign-In CTA (Zero-Setup Recommended)
            Button(
                onClick = { startGoogleSignIn() },
                enabled = !anyBusy,
                elevation = ButtonDefaults.buttonElevation(defaultElevation = 4.dp, pressedElevation = 1.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .testTag("google_signin_button"),
                shape = RoundedCornerShape(18.dp),
                colors = ButtonDefaults.buttonColors(containerColor = primary)
            ) {
                if (isGoogleLoading) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), color = Color.White, strokeWidth = 2.5.dp)
                    Spacer(modifier = Modifier.width(10.dp))
                    Text("Signing in...", fontWeight = FontWeight.Bold)
                } else {
                    Surface(
                        shape = CircleShape,
                        color = Color.White,
                        modifier = Modifier.size(26.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = "G",
                                color = primary,
                                fontWeight = FontWeight.ExtraBold,
                                style = MaterialTheme.typography.titleSmall
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = "Continue with Google",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp)
            ) {
                HorizontalDivider(modifier = Modifier.weight(1f), color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                Text(
                    text = "OR",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 12.dp)
                )
                HorizontalDivider(modifier = Modifier.weight(1f), color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
            }
            Spacer(modifier = Modifier.height(12.dp))

            OutlinedButton(
                onClick = {
                    showPhoneAuth = !showPhoneAuth
                    errorMessage = null
                },
                enabled = !isGoogleLoading,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("toggle_phone_otp_button"),
                shape = RoundedCornerShape(16.dp)
            ) {
                Icon(Icons.Default.PhoneAndroid, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (showPhoneAuth) "Hide Phone OTP Login" else "Sign in with Phone OTP (+91 / +880)",
                    fontWeight = FontWeight.SemiBold
                )
            }

            AnimatedVisibility(visible = showPhoneAuth) {
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    border = BorderStroke(1.dp, primary.copy(alpha = 0.25f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = "Phone OTP Verification",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )

                        if (verificationId == null) {
                            // Country Code Selector Chips
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                PhoneAuthHelper.supportedCountries.forEach { country ->
                                    FilterChip(
                                        selected = selectedCountry.iso == country.iso,
                                        onClick = { selectedCountry = country },
                                        label = { Text("${country.flag} ${country.code}", style = MaterialTheme.typography.labelMedium) }
                                    )
                                }
                            }

                            OutlinedTextField(
                                value = phoneInput,
                                onValueChange = { phoneInput = it },
                                label = { Text("Mobile number (${selectedCountry.name})") },
                                prefix = { Text("${selectedCountry.code} ", fontWeight = FontWeight.Bold) },
                                placeholder = { Text(selectedCountry.hint) },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                                enabled = !isSendingOtp,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("phone_number_input")
                            )
                            val previewE164 = PhoneAuthHelper.normalizeE164(selectedCountry.code, phoneInput)
                            if (previewE164.isNotBlank()) {
                                Text(
                                    text = if (PhoneAuthHelper.isValidE164(previewE164))
                                        "SMS যাবে: $previewE164 ✓"
                                    else
                                        "সঠিক ফরম্যাট নয়: $previewE164",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (PhoneAuthHelper.isValidE164(previewE164)) Color(0xFF10B981)
                                    else MaterialTheme.colorScheme.error
                                )
                            }

                            Button(
                                onClick = { sendOtpCode(isResend = false) },
                                enabled = !anyBusy && phoneInput.isNotBlank(),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("send_otp_button"),
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                if (isSendingOtp) {
                                    CircularProgressIndicator(modifier = Modifier.size(18.dp), color = Color.White, strokeWidth = 2.dp)
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Sending OTP...", fontWeight = FontWeight.Bold)
                                } else {
                                    Icon(Icons.Default.Sms, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Send OTP Code", fontWeight = FontWeight.Bold)
                                }
                            }
                        } else {
                            // Visual 6-box OTP PIN input with auto-verify on 6th digit
                            Text(
                                text = "Code sent to $normalizedSentPhone",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )

                            OtpSixDigitInput(
                                value = otpInput,
                                enabled = !isVerifyingOtp,
                                onValueChange = { next ->
                                    val clean = next.filter(Char::isDigit).take(6)
                                    otpInput = clean
                                    if (clean.length == 6 && !isVerifyingOtp) {
                                        verifyOtpCode(clean)
                                    }
                                }
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        verificationId = null
                                        otpInput = ""
                                        phoneStatusInfo = null
                                        errorMessage = null
                                        resendSecondsLeft = 0
                                    },
                                    enabled = !isVerifyingOtp,
                                    modifier = Modifier.weight(1f).height(48.dp)
                                ) {
                                    Text("Change")
                                }
                                Button(
                                    onClick = { verifyOtpCode() },
                                    enabled = !isVerifyingOtp && otpInput.length == 6,
                                    modifier = Modifier
                                        .weight(1.4f)
                                        .height(48.dp)
                                        .testTag("verify_otp_button")
                                ) {
                                    if (isVerifyingOtp) {
                                        CircularProgressIndicator(modifier = Modifier.size(18.dp), color = Color.White, strokeWidth = 2.dp)
                                    } else {
                                        Text("Verify & Sign In", fontWeight = FontWeight.Bold)
                                    }
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                TextButton(
                                    enabled = !isVerifyingOtp,
                                    onClick = {
                                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
                                        val clipText = cm?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
                                        val digits = clipText.filter(Char::isDigit).take(6)
                                        if (digits.length == 6) {
                                            otpInput = digits
                                            verifyOtpCode(digits)
                                        } else {
                                            errorMessage = "ক্লিপবোর্ডে ৬-সংখ্যার OTP কোড পাওয়া যায়নি।"
                                        }
                                    }
                                ) {
                                    Text("Paste OTP")
                                }
                                TextButton(
                                    enabled = resendSecondsLeft == 0 && !isSendingOtp && !isVerifyingOtp,
                                    onClick = { sendOtpCode(isResend = true) }
                                ) {
                                    Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        if (resendSecondsLeft > 0) "Resend in ${resendSecondsLeft}s"
                                        else "Resend OTP"
                                    )
                                }
                            }
                        }

                        if (errorMessage != null) {
                            TextButton(
                                onClick = { showSetupGuide = true },
                                modifier = Modifier.align(Alignment.CenterHorizontally)
                            ) {
                                Text("সাহায্য ও কানেকশন তথ্য দেখুন", style = MaterialTheme.typography.labelSmall)
                            }
                        }

                        if (phoneStatusInfo != null) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Icon(Icons.Default.CheckCircle, contentDescription = null, tint = primary, modifier = Modifier.size(16.dp))
                                Text(phoneStatusInfo!!, style = MaterialTheme.typography.bodySmall, color = primary)
                            }
                        }
                    }
                }
            }

            if (errorMessage != null) {
                Spacer(modifier = Modifier.height(14.dp))
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.72f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            Icons.Default.ErrorOutline,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(18.dp).padding(top = 2.dp)
                        )
                        Text(
                            text = errorMessage!!,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            style = MaterialTheme.typography.bodySmall,
                            lineHeight = 18.sp
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(22.dp))
            Text(
                text = "Crafted by ${DeveloperInfo.NAME} • ${DeveloperInfo.PHONE_DISPLAY}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .clickable { DeveloperInfo.dialDeveloper(context) }
                    .wrapContentHeight(Alignment.CenterVertically)
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            )
        }
    }

    if (showSetupGuide) {
        AlertDialog(
            onDismissRequest = { showSetupGuide = false },
            title = { Text("Phone OTP & Desktop Setup") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "রিয়েল SMS OTP ও Desktop QR লগইনের জন্য Firebase Console-এ নিচের তথ্যগুলো সেট করুন:",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text("1. Authentication → Sign-in method → Phone → Enable", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                    Text("2. Project Settings → Your Android app → Add SHA-1:", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                    Text(
                        com.example.util.WebPairingHelper.DEBUG_SHA1_FINGERPRINT,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text("3. Project ID: ${com.example.util.WebPairingHelper.FIREBASE_PROJECT_ID}", style = MaterialTheme.typography.labelSmall)
                    Text("4. Desktop Web URL: ${com.example.util.WebPairingHelper.WEB_COMPANION_URL}", style = MaterialTheme.typography.labelSmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(
                            onClick = {
                                DeveloperInfo.copyToClipboard(context, "SHA-1", com.example.util.WebPairingHelper.DEBUG_SHA1_FINGERPRINT)
                            },
                            modifier = Modifier.weight(1f).height(48.dp)
                        ) { Text("Copy SHA-1") }
                        FilledTonalButton(
                            onClick = {
                                DeveloperInfo.copyToClipboard(context, "Web URL", com.example.util.WebPairingHelper.WEB_COMPANION_URL)
                            },
                            modifier = Modifier.weight(1f).height(48.dp)
                        ) { Text("Copy Web") }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showSetupGuide = false }) { Text("Done") }
            }
        )
    }
}

@Composable
private fun OtpSixDigitInput(
    value: String,
    enabled: Boolean,
    onValueChange: (String) -> Unit
) {
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        enabled = enabled,
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("otp_code_input"),
        decorationBox = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                repeat(6) { idx ->
                    val char = value.getOrNull(idx)?.toString() ?: ""
                    val focused = value.length == idx
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(
                            width = if (focused) 2.dp else 1.dp,
                            color = if (focused) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.outlineVariant
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .height(52.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = char,
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.ExtraBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }
        }
    )
}

@Composable
private fun FeatureRow(icon: ImageVector, title: String, subtitle: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.primaryContainer,
            modifier = Modifier.size(38.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(19.dp))
            }
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column {
            Text(title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private fun generateNonce(): String {
    val sr = SecureRandom()
    val bytes = ByteArray(16)
    sr.nextBytes(bytes)
    return bytes.joinToString("") { "%02x".format(it) }
}
