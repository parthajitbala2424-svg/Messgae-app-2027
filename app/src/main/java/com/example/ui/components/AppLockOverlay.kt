package com.example.ui.components

import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.example.data.AppLockPreferences
import com.example.data.PinVerifyResult
import com.example.ui.auth.findActivity
import com.example.ui.theme.LocalChatWaveColors
import com.example.util.SoundEffectsEngine

@Composable
fun AppLockOverlay(
    biometricEnabled: Boolean = false,
    onVerifyPin: (String) -> PinVerifyResult,
    onUnlocked: (isDecoy: Boolean) -> Unit
) {
    val context = LocalContext.current
    val chatColors = LocalChatWaveColors.current
    var enteredPin by remember { mutableStateOf("") }
    var errorText by remember { mutableStateOf<String?>(null) }

    val hostFragmentActivity = remember(context) { context.findActivity() as? FragmentActivity }
    val canUseBio = remember(context, biometricEnabled, hostFragmentActivity) {
        biometricEnabled && hostFragmentActivity != null && AppLockPreferences.isBiometricAvailable(context)
    }

    fun launchBiometricPrompt() {
        val activity = hostFragmentActivity ?: return
        if (activity.isFinishing || activity.isDestroyed) return
        val executor = ContextCompat.getMainExecutor(activity)
        try {
            val prompt = BiometricPrompt(
                activity,
                executor,
                object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                        super.onAuthenticationSucceeded(result)
                        SoundEffectsEngine.vibrateTap(context)
                        onUnlocked(false)
                    }

                    override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                        super.onAuthenticationError(errorCode, errString)
                        if (errorCode != BiometricPrompt.ERROR_NEGATIVE_BUTTON &&
                            errorCode != BiometricPrompt.ERROR_USER_CANCELED
                        ) {
                            errorText = errString.toString()
                        }
                    }
                }
            )
            val info = BiometricPrompt.PromptInfo.Builder()
                .setTitle("Unlock ChatWave")
                .setSubtitle("Use your fingerprint or face to open chats & vault")
                .setNegativeButtonText("Use 4-Digit PIN")
                .setAllowedAuthenticators(
                    BiometricManager.Authenticators.BIOMETRIC_STRONG or
                        BiometricManager.Authenticators.BIOMETRIC_WEAK
                )
                .build()
            prompt.authenticate(info)
        } catch (t: Throwable) {
            errorText = t.localizedMessage ?: "Biometric prompt unavailable"
        }
    }

    LaunchedEffect(canUseBio) {
        if (canUseBio) {
            launchBiometricPrompt()
        }
    }

    fun appendDigit(digit: String) {
        if (enteredPin.length >= 4) return
        SoundEffectsEngine.vibrateTap(context)
        val next = enteredPin + digit
        enteredPin = next
        errorText = null
        if (next.length == 4) {
            when (onVerifyPin(next)) {
                PinVerifyResult.PRIMARY -> {
                    enteredPin = ""
                    onUnlocked(false)
                }
                PinVerifyResult.DECOY -> {
                    enteredPin = ""
                    onUnlocked(true)
                }
                PinVerifyResult.NONE -> {
                    errorText = "Incorrect PIN. Try again."
                    enteredPin = ""
                }
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .clickable(enabled = false) {}
            .background(
                Brush.verticalGradient(
                    listOf(
                        Color(0xFF07131D),
                        chatColors.heroGradientStart.copy(alpha = 0.72f),
                        Color(0xFF04090F)
                    )
                )
            )
            .statusBarsPadding()
            .navigationBarsPadding(),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 360.dp)
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            Surface(
                shape = CircleShape,
                color = Color.White.copy(alpha = 0.14f),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.25f)),
                modifier = Modifier.size(72.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.Lock, contentDescription = "App Locked", tint = Color.White, modifier = Modifier.size(34.dp))
                }
            }

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = "ChatWave Privacy Lock",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = errorText ?: "Enter your 4-digit security PIN",
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (errorText != null) Color(0xFFFCA5A5) else Color.White.copy(alpha = 0.8f)
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                repeat(4) { idx ->
                    val filled = idx < enteredPin.length
                    Box(
                        modifier = Modifier
                            .size(18.dp)
                            .clip(CircleShape)
                            .background(if (filled) Color(0xFF34D399) else Color.White.copy(alpha = 0.24f))
                    )
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            val rows = listOf(
                listOf("1", "2", "3"),
                listOf("4", "5", "6"),
                listOf("7", "8", "9"),
                listOf(if (canUseBio) "BIO" else "", "0", "DEL")
            )

            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                rows.forEach { row ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        row.forEach { key ->
                            when (key) {
                                "" -> Spacer(modifier = Modifier.size(70.dp))
                                "BIO" -> {
                                    Surface(
                                        shape = CircleShape,
                                        color = Color(0xFF10B981).copy(alpha = 0.28f),
                                        border = BorderStroke(1.dp, Color(0xFF34D399).copy(alpha = 0.55f)),
                                        modifier = Modifier
                                            .size(70.dp)
                                            .clip(CircleShape)
                                            .clickable { launchBiometricPrompt() }
                                            .testTag("biometric_unlock_button")
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                Icons.Default.Fingerprint,
                                                contentDescription = "Unlock with Fingerprint or Face",
                                                tint = Color(0xFF34D399),
                                                modifier = Modifier.size(34.dp)
                                            )
                                        }
                                    }
                                }
                                "DEL" -> {
                                    Surface(
                                        shape = CircleShape,
                                        color = Color.White.copy(alpha = 0.12f),
                                        modifier = Modifier
                                            .size(70.dp)
                                            .clip(CircleShape)
                                            .clickable {
                                                if (enteredPin.isNotEmpty()) {
                                                    enteredPin = enteredPin.dropLast(1)
                                                }
                                            }
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                Icons.AutoMirrored.Filled.Backspace,
                                                contentDescription = "Delete",
                                                tint = Color.White
                                            )
                                        }
                                    }
                                }
                                else -> {
                                    Surface(
                                        shape = CircleShape,
                                        color = Color.White.copy(alpha = 0.16f),
                                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.20f)),
                                        modifier = Modifier
                                            .size(70.dp)
                                            .clip(CircleShape)
                                            .clickable { appendDigit(key) }
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Text(
                                                text = key,
                                                fontSize = 24.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = Color.White
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SetupAppLockDialog(
    currentlyEnabled: Boolean,
    biometricEnabled: Boolean = false,
    currentTimeoutSec: Int = 30,
    hasDecoyPin: Boolean = false,
    onEnablePin: (pin: String, decoyPin: String, useBiometric: Boolean, timeoutSec: Int) -> Unit,
    onDisablePin: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val bioHardwareAvailable = remember(context) { AppLockPreferences.isBiometricAvailable(context) }
    var pinInput by remember { mutableStateOf("") }
    var confirmPin by remember { mutableStateOf("") }
    var decoyPinInput by remember { mutableStateOf("") }
    var useBiometric by remember { mutableStateOf(biometricEnabled || bioHardwareAvailable) }
    var timeoutSec by remember { mutableIntStateOf(currentTimeoutSec) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    val timeoutOptions = listOf(
        0 to "Immediate",
        30 to "30s",
        120 to "2m",
        -1 to "Never"
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (currentlyEnabled) "Manage Privacy & Biometric Lock" else "Set Privacy & Biometric Lock") },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "Protect your chats, calls, and Saved Vault with a 4-digit PIN, optional Decoy PIN, auto-relock timer, and biometrics.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = pinInput,
                    onValueChange = { if (it.length <= 4 && it.all(Char::isDigit)) pinInput = it },
                    label = { Text("Primary 4-Digit PIN") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = confirmPin,
                    onValueChange = { if (it.length <= 4 && it.all(Char::isDigit)) confirmPin = it },
                    label = { Text("Confirm Primary PIN") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = decoyPinInput,
                    onValueChange = { if (it.length <= 4 && it.all(Char::isDigit)) decoyPinInput = it },
                    label = {
                        Text(if (hasDecoyPin) "Decoy PIN (4 digits, blank clears)" else "Optional 4-Digit Decoy PIN")
                    },
                    supportingText = {
                        Text("Decoy PIN hides Saved Vault & locked chats on unlock")
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Auto-Relock After Background", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        timeoutOptions.forEach { (sec, label) ->
                            FilterChip(
                                selected = timeoutSec == sec,
                                onClick = { timeoutSec = sec },
                                label = { Text(label, style = MaterialTheme.typography.labelSmall, maxLines = 1) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
                if (bioHardwareAvailable) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Default.Fingerprint, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(modifier = Modifier.width(8.dp))
                            Column {
                                Text("Fingerprint / Face Unlock", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                                Text("Unlock quickly using device biometrics", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        Switch(checked = useBiometric, onCheckedChange = { useBiometric = it })
                    }
                }
                if (errorMsg != null) {
                    Text(errorMsg!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelSmall)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    when {
                        pinInput.length != 4 -> errorMsg = "Primary PIN must be exactly 4 digits."
                        pinInput != confirmPin -> errorMsg = "Primary PINs do not match."
                        decoyPinInput.isNotEmpty() && decoyPinInput.length != 4 -> errorMsg = "Decoy PIN must be 4 digits or left blank."
                        decoyPinInput.isNotEmpty() && decoyPinInput == pinInput -> errorMsg = "Decoy PIN must differ from Primary PIN."
                        else -> {
                            onEnablePin(pinInput, decoyPinInput, bioHardwareAvailable && useBiometric, timeoutSec)
                            onDismiss()
                        }
                    }
                }
            ) {
                Text(if (currentlyEnabled) "Update Lock" else "Enable Lock")
            }
        },
        dismissButton = {
            Row {
                if (currentlyEnabled) {
                    TextButton(onClick = {
                        onDisablePin()
                        onDismiss()
                    }) {
                        Text("Turn Off", color = MaterialTheme.colorScheme.error)
                    }
                }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        }
    )
}
