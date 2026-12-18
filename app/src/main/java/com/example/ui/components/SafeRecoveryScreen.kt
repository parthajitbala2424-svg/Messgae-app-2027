package com.example.ui.components

import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.ChatCacheRepository
import com.example.util.CrashGuard
import kotlinx.coroutines.launch

@Composable
fun SafeRecoveryScreen(
    crashReason: String? = null,
    onRecovered: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var showDetails by remember { mutableStateOf(false) }
    var isResetting by remember { mutableStateOf(false) }

    val report = remember(context) { CrashGuard.getLastCrashReport(context) }
    val displayReason = crashReason ?: report?.lines()?.find { it.startsWith("Error:") }?.removePrefix("Error:")?.trim()
        ?: "Unexpected system error caught & isolated"

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .systemBarsPadding()
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 440.dp)
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Surface(
                shape = CircleShape,
                color = Color(0xFF10B981).copy(alpha = 0.16f),
                border = BorderStroke(1.5.dp, Color(0xFF10B981).copy(alpha = 0.45f)),
                modifier = Modifier.size(76.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.Security,
                        contentDescription = "Safe Recovery Shield",
                        tint = Color(0xFF10B981),
                        modifier = Modifier.size(38.dp)
                    )
                }
            }

            Text(
                text = "ChatWave সুরক্ষিত রিকভারি মোড",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )

            Text(
                text = "পূর্ববর্তী সেশনে একটি ত্রুটি ধরা পড়েছিল। আপনার ডেটা সুরক্ষিত রাখতে ChatWave ক্র্যাশ রিকভারি সক্রিয় করা হয়েছে যাতে অ্যাপ বন্ধ না হয়ে মসৃণভাবে চলে।",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )

            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text(
                        text = "শনাক্তকৃত সমস্যা:",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = displayReason,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            Button(
                onClick = {
                    scope.launch {
                        isResetting = true
                        try {
                            ChatCacheRepository(context).clearAllCache()
                        } catch (_: Throwable) {}
                        CrashGuard.clearLastCrashReport(context)
                        isResetting = false
                        onRecovered()
                    }
                },
                enabled = !isResetting,
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 50.dp)
            ) {
                if (isResetting) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                } else {
                    Icon(Icons.Default.CleaningServices, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("ক্যাশ পরিষ্কার করে অ্যাপ খুলুন (Clean & Open)", fontWeight = FontWeight.Bold)
                }
            }

            OutlinedButton(
                onClick = {
                    CrashGuard.clearLastCrashReport(context)
                    onRecovered()
                },
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 50.dp)
            ) {
                Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("সরাসরি প্রবেশ করুন (Continue Directly)")
            }

            if (!report.isNullOrBlank()) {
                TextButton(onClick = { showDetails = !showDetails }) {
                    Text(if (showDetails) "ত্রুটির লগ লুকান" else "বিস্তারিত লগ দেখুন (Crash Logs)")
                }
                if (showDetails) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = Color.Black.copy(alpha = 0.88f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 240.dp)
                    ) {
                        Text(
                            text = report,
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                            color = Color(0xFF6EE7B7),
                            modifier = Modifier
                                .padding(12.dp)
                                .verticalScroll(rememberScrollState())
                        )
                    }
                }
            }
        }
    }
}
