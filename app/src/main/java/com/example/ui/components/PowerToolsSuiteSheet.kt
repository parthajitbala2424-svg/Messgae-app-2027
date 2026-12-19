package com.example.ui.components

import android.os.Build
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.OfflineMessageQueueManager
import com.example.data.PersonalNoteItem
import com.example.data.PersonalProductivityPrefs
import com.example.data.local.ChatCacheRepository
import com.example.model.ChatMessage
import com.example.util.*
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PowerToolsSuiteSheet(
    initialTab: Int = 0,
    onDismiss: () -> Unit,
    onFeedback: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val tabs = listOf(
        "Calc", "Text & QR", "Security", "Notes", "Templates",
        "Finance & Age", "Health & Tax", "Expense", "Habits", "Timer & World", "Device"
    )
    var selectedTab by remember { mutableIntStateOf(initialTab.coerceIn(0, tabs.lastIndex)) }

    val tts = remember { VoiceTtsReader(context) }
    DisposableEffect(Unit) { onDispose { tts.shutdown() } }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 640.dp)
                .padding(horizontal = 18.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Default.AutoAwesomeMosaic, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Column {
                    Text("ChatWave Power Tools Hub", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text("23 Pro Utilities • Offline-ready & fast", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                tabs.forEachIndexed { idx, label ->
                    FilterChip(
                        selected = selectedTab == idx,
                        onClick = { selectedTab = idx },
                        label = { Text(label, maxLines = 1) }
                    )
                }
            }

            Column(
                modifier = Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                when (selectedTab) {
                    0 -> CalcAndConverterTab(onCopy = { DeveloperInfo.copyToClipboard(context, "Result", it) })
                    1 -> TextAndQrTab(
                        onCopy = { DeveloperInfo.copyToClipboard(context, "Text", it) },
                        onSpeak = { txt, bn -> tts.speak(txt, bn) },
                        onStopSpeak = { tts.stop() },
                        onFeedback = onFeedback
                    )
                    2 -> SecurityAndContrastTab(onCopy = { DeveloperInfo.copyToClipboard(context, "Password", it) })
                    3 -> NotesAndRemindersTab(onFeedback = onFeedback)
                    4 -> TemplatesAndSosTab(
                        onCopy = { DeveloperInfo.copyToClipboard(context, "Template", it) },
                        onShare = { SocialBridge.shareTextEverywhere(context, it, "Share Message") },
                        onFeedback = onFeedback
                    )
                    5 -> FinanceAndAgeTab()
                    6 -> HealthAndTaxTab(onFeedback = onFeedback)
                    7 -> ExpenseLedgerTab(onFeedback = onFeedback)
                    8 -> HabitTrackerTab(onFeedback = onFeedback)
                    9 -> TimerAndWorldClockTab(onFeedback = onFeedback)
                    else -> SearchAndDeviceTab(
                        onFeedback = onFeedback,
                        onSearchOffline = { q ->
                            val repo = ChatCacheRepository(context)
                            repo.searchMessagesOffline(q)
                        },
                        onCleanCache = {
                            scope.launch {
                                val deleted = try {
                                    context.cacheDir.listFiles()?.sumOf { f ->
                                        if (f.name == "backups") 0L
                                        else if (f.deleteRecursively()) 1L else 0L
                                    } ?: 0L
                                } catch (_: Throwable) { 0L }
                                onFeedback("Cleaned $deleted temporary cache entries!")
                            }
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun CalcAndConverterTab(onCopy: (String) -> Unit) {
    var expr by remember { mutableStateOf("1250*3+150") }
    val evaluated = remember(expr) { SafeCalculator.evaluate(expr)?.let { SafeCalculator.formatResult(it) } }
    val calcVal = evaluated ?: "Invalid expression"

    Text("1. Quick Calculator", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
    OutlinedTextField(
        value = expr,
        onValueChange = { expr = it },
        label = { Text("Expression (e.g. (500+250)/3)") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth()
    )
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
        Text(
            "Result: $calcVal",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.ExtraBold,
            color = if (evaluated != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
        )
        TextButton(enabled = evaluated != null, onClick = { if (evaluated != null) onCopy(evaluated) }) { Text("Copy") }
    }

    HorizontalDivider()
    var cat by remember { mutableStateOf(UnitConverter.Category.CURRENCY_INR_USD) }
    var reverse by remember { mutableStateOf(false) }
    var rawVal by remember { mutableStateOf("1000") }
    val numeric = rawVal.toDoubleOrNull() ?: 0.0
    val converted = remember(cat, numeric, reverse) {
        SafeCalculator.formatResult(UnitConverter.convert(cat, numeric, reverse))
    }
    val (fromLabel, toLabel) = UnitConverter.unitLabels(cat, reverse)

    Text("2. Unit & Currency Converter", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        UnitConverter.Category.entries.forEach { c ->
            FilterChip(selected = cat == c, onClick = { cat = c }, label = { Text(c.label) })
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
            value = rawVal,
            onValueChange = { rawVal = it },
            label = { Text(fromLabel) },
            singleLine = true,
            modifier = Modifier.weight(1f)
        )
        IconButton(onClick = { reverse = !reverse }) {
            Icon(Icons.Default.SwapHoriz, contentDescription = "Swap units")
        }
    }
    Text("= $converted $toLabel", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
}

@Composable
private fun TextAndQrTab(
    onCopy: (String) -> Unit,
    onSpeak: (String, Boolean) -> Unit,
    onStopSpeak: () -> Unit,
    onFeedback: (String) -> Unit
) {
    val context = LocalContext.current
    var input by remember { mutableStateOf("ChatWave Pro") }
    val styles = remember(input) {
        listOf(
            "Bold" to FancyTextFormatter.boldMarkdown(input),
            "Italic" to FancyTextFormatter.italicMarkdown(input),
            "Mono Unicode" to FancyTextFormatter.monospaceUnicode(input),
            "Strikethrough" to FancyTextFormatter.strikeUnicode(input),
            "Box Banner" to FancyTextFormatter.bannerBox(input)
        )
    }

    Text("3. Text Formatter & Fancy Fonts", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
    OutlinedTextField(
        value = input,
        onValueChange = { input = it },
        label = { Text("Enter text to format, speak, or encode QR") },
        modifier = Modifier.fillMaxWidth()
    )
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilledTonalButton(onClick = { onSpeak(input, false) }) {
            Icon(Icons.Default.VolumeUp, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(4.dp)); Text("Read (EN)")
        }
        FilledTonalButton(onClick = { onSpeak(input, true) }) {
            Icon(Icons.Default.RecordVoiceOver, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(4.dp)); Text("পড়ুন (BN)")
        }
        TextButton(onClick = onStopSpeak) { Text("Stop") }
    }
    styles.forEach { (label, formatted) ->
        Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f), modifier = Modifier.fillMaxWidth()) {
            Row(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                    Text(formatted, style = MaterialTheme.typography.bodyMedium)
                }
                IconButton(onClick = { onCopy(formatted) }) {
                    Icon(Icons.Default.ContentCopy, contentDescription = "Copy $label", modifier = Modifier.size(18.dp))
                }
            }
        }
    }

    HorizontalDivider()
    Text("4. Instant QR Card Generator", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
    val qrPayload = input.ifBlank { "ChatWave" }
    val qrBmp = remember(qrPayload) { DeterministicQrMatrix.renderCardBitmap(qrPayload, 360) }
    Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Image(bitmap = qrBmp.asImageBitmap(), contentDescription = "Generated QR Card", modifier = Modifier.size(164.dp).clip(RoundedCornerShape(12.dp)))
        FilledTonalButton(
            onClick = {
                val ok = DeterministicQrMatrix.shareQrBitmap(context, qrPayload, qrBmp)
                if (!ok) onFeedback("Could not share QR card")
            },
            modifier = Modifier.height(48.dp)
        ) {
            Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Share QR Image")
        }
    }
}

@Composable
private fun SecurityAndContrastTab(onCopy: (String) -> Unit) {
    var length by remember { mutableFloatStateOf(14f) }
    var symbols by remember { mutableStateOf(true) }
    var digitsOnly by remember { mutableStateOf(false) }
    var generated by remember { mutableStateOf(PasswordGenerator.generate(14, true, false)) }
    val (strengthText, strengthFrac) = remember(generated) { PasswordGenerator.strengthLabel(generated) }

    Text("5. Password & Strong PIN Generator", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
    Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f), modifier = Modifier.fillMaxWidth()) {
        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(generated, modifier = Modifier.weight(1f), fontWeight = FontWeight.Bold)
            IconButton(onClick = { onCopy(generated) }) { Icon(Icons.Default.ContentCopy, contentDescription = "Copy") }
        }
    }
    LinearProgressIndicator(progress = { strengthFrac }, modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(4.dp)))
    Text("Strength: $strengthText (${length.toInt()} chars)", style = MaterialTheme.typography.labelSmall)
    Slider(value = length, onValueChange = { length = it }, valueRange = 4f..28f)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(selected = symbols && !digitsOnly, onClick = { digitsOnly = false; symbols = !symbols }, label = { Text("Symbols") })
        FilterChip(selected = digitsOnly, onClick = { digitsOnly = !digitsOnly }, label = { Text("PIN Only") })
        Button(onClick = { generated = PasswordGenerator.generate(length.toInt(), symbols, digitsOnly) }) { Text("Generate") }
    }

    HorizontalDivider()
    Text("6. WCAG Color Contrast Checker", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
    var fgHex by remember { mutableStateOf("#FFFFFF") }
    var bgHex by remember { mutableStateOf("#008069") }
    val fg = WcagContrastChecker.parseHexColor(fgHex) ?: android.graphics.Color.WHITE
    val bg = WcagContrastChecker.parseHexColor(bgHex) ?: android.graphics.Color.parseColor("#008069")
    val ratio = WcagContrastChecker.contrastRatio(fg, bg)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(value = fgHex, onValueChange = { fgHex = it }, label = { Text("Text Hex") }, singleLine = true, modifier = Modifier.weight(1f))
        OutlinedTextField(value = bgHex, onValueChange = { bgHex = it }, label = { Text("BG Hex") }, singleLine = true, modifier = Modifier.weight(1f))
    }
    Box(
        modifier = Modifier.fillMaxWidth().height(48.dp).clip(RoundedCornerShape(10.dp)).background(Color(bg)),
        contentAlignment = Alignment.Center
    ) {
        Text("Sample • ${"%.2f".format(ratio)}:1 • ${WcagContrastChecker.ratingLabel(ratio)}", color = Color(fg), fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun NotesAndRemindersTab(onFeedback: (String) -> Unit) {
    val context = LocalContext.current
    var notes by remember { mutableStateOf(PersonalProductivityPrefs.loadNotes(context)) }
    var noteInput by remember { mutableStateOf("") }
    var reminders by remember { mutableStateOf(PersonalProductivityPrefs.loadReminders(context)) }
    var remTitle by remember { mutableStateOf("") }
    var remMinutes by remember { mutableStateOf("15") }

    Text("7. Personal Notes & Checklist Vault", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(value = noteInput, onValueChange = { noteInput = it }, label = { Text("Add quick note...") }, singleLine = true, modifier = Modifier.weight(1f))
        IconButton(onClick = {
            if (noteInput.isNotBlank()) {
                val updated = listOf(PersonalNoteItem(UUID.randomUUID().toString(), noteInput.trim())) + notes
                notes = updated
                PersonalProductivityPrefs.saveNotes(context, updated)
                noteInput = ""
            }
        }) { Icon(Icons.Default.AddCircle, contentDescription = "Add Note", tint = MaterialTheme.colorScheme.primary) }
    }
    notes.take(8).forEach { n ->
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Checkbox(checked = n.done, onCheckedChange = { checked ->
                val updated = notes.map { if (it.id == n.id) it.copy(done = checked) else it }
                notes = updated; PersonalProductivityPrefs.saveNotes(context, updated)
            })
            Text(n.text, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            IconButton(onClick = {
                val updated = notes.filterNot { it.id == n.id }
                notes = updated; PersonalProductivityPrefs.saveNotes(context, updated)
            }) { Icon(Icons.Default.DeleteOutline, contentDescription = "Delete note", modifier = Modifier.size(18.dp)) }
        }
    }

    HorizontalDivider()
    Text("8. Smart Reminder Alarm (WorkManager)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(value = remTitle, onValueChange = { remTitle = it }, label = { Text("Remind me to...") }, singleLine = true, modifier = Modifier.weight(1.4f))
        OutlinedTextField(value = remMinutes, onValueChange = { remMinutes = it.filter(Char::isDigit) }, label = { Text("Min") }, singleLine = true, modifier = Modifier.weight(0.6f))
    }
    Button(onClick = {
        val cleanTitle = remTitle.trim()
        val mins = remMinutes.toIntOrNull()
        if (cleanTitle.isEmpty()) {
            onFeedback("Please enter what to remind you about!")
            return@Button
        }
        if (mins == null || mins <= 0) {
            onFeedback("Enter valid minutes (> 0)")
            return@Button
        }
        PersonalProductivityPrefs.addAndScheduleReminder(context, cleanTitle, mins)
        reminders = PersonalProductivityPrefs.loadReminders(context)
        remTitle = ""
        onFeedback("Reminder scheduled in $mins min!")
    }, modifier = Modifier.fillMaxWidth().height(48.dp)) {
        Icon(Icons.Default.AlarmAdd, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(6.dp)); Text("Schedule Reminder")
    }
    val fmt = remember { SimpleDateFormat("hh:mm a", Locale.getDefault()) }
    reminders.take(5).forEach { r ->
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Text("⏰ ${r.title} (${fmt.format(Date(r.triggerAtMs))})", modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
            IconButton(onClick = {
                PersonalProductivityPrefs.removeReminder(context, r.id)
                reminders = PersonalProductivityPrefs.loadReminders(context)
            }) { Icon(Icons.Default.Close, contentDescription = "Remove reminder", modifier = Modifier.size(16.dp)) }
        }
    }
}

@Composable
private fun TemplatesAndSosTab(
    onCopy: (String) -> Unit,
    onShare: (String) -> Unit,
    onFeedback: (String) -> Unit
) {
    val context = LocalContext.current
    val initialSos = remember { PersonalProductivityPrefs.loadSos(context) }
    var sosPhone by remember { mutableStateOf(initialSos.first) }
    var sosMsg by remember { mutableStateOf(initialSos.second) }

    Text("9. Bilingual Message Templates", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
    PersonalProductivityPrefs.builtInTemplates.forEach { (title, body) ->
        Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f), modifier = Modifier.fillMaxWidth()) {
            Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                    Text(body, style = MaterialTheme.typography.bodySmall)
                }
                IconButton(onClick = { onCopy(body) }) { Icon(Icons.Default.ContentCopy, contentDescription = "Copy", modifier = Modifier.size(18.dp)) }
                IconButton(onClick = { onShare(body) }) { Icon(Icons.Default.Share, contentDescription = "Share", modifier = Modifier.size(18.dp)) }
            }
        }
    }

    HorizontalDivider()
    Text("10. Emergency SOS Quick Card", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
    OutlinedTextField(
        value = sosPhone,
        onValueChange = { sosPhone = it },
        label = { Text("Emergency Contact") },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
        modifier = Modifier.fillMaxWidth()
    )
    OutlinedTextField(value = sosMsg, onValueChange = { sosMsg = it }, label = { Text("SOS Message") }, modifier = Modifier.fillMaxWidth())
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(
            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
            onClick = {
                if (sosPhone.isBlank()) {
                    onFeedback("Enter an emergency phone number first")
                    return@Button
                }
                PersonalProductivityPrefs.saveSos(context, sosPhone, sosMsg)
                try {
                    val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:${sosPhone.trim()}")).apply { putExtra("sms_body", sosMsg) }
                    context.startActivity(intent)
                } catch (_: Throwable) { onShare(sosMsg) }
            },
            modifier = Modifier.weight(1f).height(48.dp)
        ) {
            Icon(Icons.Default.Warning, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp)); Text("Send SOS")
        }
        OutlinedButton(
            onClick = {
                PersonalProductivityPrefs.saveSos(context, sosPhone, sosMsg)
                onFeedback("SOS contact & message saved!")
            },
            modifier = Modifier.height(48.dp)
        ) { Text("Save") }
        OutlinedButton(onClick = { onShare(sosMsg) }, modifier = Modifier.height(48.dp)) { Text("Share") }
    }
}

@Composable
private fun SearchAndDeviceTab(
    onFeedback: (String) -> Unit,
    onSearchOffline: suspend (String) -> List<ChatMessage>,
    onCleanCache: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<ChatMessage>>(emptyList()) }
    val streak = remember { PersonalProductivityPrefs.getStreak(context) }
    val dbBytes = remember { ChatCacheRepository(context).getDatabaseSizeBytes() }
    val pendingQueue = remember { OfflineMessageQueueManager.getAllPending(context).size }
    val stickerCount = remember { CustomStickerStore.loadAll(context).size }
    val rt = Runtime.getRuntime()
    val usedMb = ((rt.totalMemory() - rt.freeMemory()) / (1024 * 1024)).coerceAtLeast(1)

    Text("11. Offline Full-Text Message Search", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(value = query, onValueChange = { query = it }, label = { Text("Search cached messages...") }, singleLine = true, modifier = Modifier.weight(1f))
        Button(onClick = {
            scope.launch {
                results = onSearchOffline(query)
                if (results.isEmpty()) onFeedback("No cached matches found for '$query'")
            }
        }, modifier = Modifier.height(48.dp)) { Text("Find") }
    }
    results.take(5).forEach { m ->
        Text("• ${m.senderName}: ${m.text.take(80)}", style = MaterialTheme.typography.bodySmall)
    }

    HorizontalDivider()
    val focusDone = remember { PersonalProductivityPrefs.getFocusSessions(context) }
    Text("12. Activity Streak & Performance Inspector", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
    Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f), modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("🔥 Daily Streak: ${streak.currentStreak} day(s)  •  Best: ${streak.bestStreak}", fontWeight = FontWeight.Bold)
            Text("🎯 Focus Sessions: $focusDone  •  Custom Stickers: $stickerCount", style = MaterialTheme.typography.bodySmall)
            Text("RAM Used: ${usedMb} MB  •  Offline DB: ${dbBytes / 1024} KB  •  Queue: $pendingQueue", style = MaterialTheme.typography.bodySmall)
        }
    }
    Button(onClick = onCleanCache, modifier = Modifier.fillMaxWidth().height(48.dp)) {
        Icon(Icons.Default.CleaningServices, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(6.dp)); Text("Optimize & Clean Temp Cache")
    }
}

@Composable
private fun FinanceAndAgeTab() {
    var principalStr by remember { mutableStateOf("50000") }
    var rateStr by remember { mutableStateOf("10.5") }
    var monthsStr by remember { mutableStateOf("12") }
    val emi = LifestyleCalculators.calculateEmi(
        principalStr.toDoubleOrNull() ?: 0.0,
        rateStr.toDoubleOrNull() ?: 0.0,
        monthsStr.toIntOrNull() ?: 0
    )

    Text("13. Loan / EMI Calculator", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(value = principalStr, onValueChange = { principalStr = it }, label = { Text("Amount (₹)") }, singleLine = true, modifier = Modifier.weight(1.2f))
        OutlinedTextField(value = rateStr, onValueChange = { rateStr = it }, label = { Text("Rate %") }, singleLine = true, modifier = Modifier.weight(0.8f))
        OutlinedTextField(value = monthsStr, onValueChange = { monthsStr = it }, label = { Text("Months") }, singleLine = true, modifier = Modifier.weight(0.8f))
    }
    if (emi != null) {
        Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f), modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(10.dp)) {
                Text("Monthly EMI: ₹${"%.2f".format(emi.monthlyEmi)}", fontWeight = FontWeight.ExtraBold, color = MaterialTheme.colorScheme.primary)
                Text("Interest: ₹${"%.0f".format(emi.totalInterest)} • Total: ₹${"%.0f".format(emi.totalPayment)}", style = MaterialTheme.typography.bodySmall)
            }
        }
    }

    HorizontalDivider()
    var priceStr by remember { mutableStateOf("1999") }
    var discStr by remember { mutableStateOf("25") }
    val (finalPrice, savedAmt) = LifestyleCalculators.calculateDiscount(
        priceStr.toDoubleOrNull() ?: 0.0,
        discStr.toDoubleOrNull() ?: 0.0
    )
    Text("14. Shopping Discount Calculator", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(value = priceStr, onValueChange = { priceStr = it }, label = { Text("Price (₹)") }, singleLine = true, modifier = Modifier.weight(1f))
        OutlinedTextField(value = discStr, onValueChange = { discStr = it }, label = { Text("Off %") }, singleLine = true, modifier = Modifier.weight(1f))
    }
    Text("Final: ₹${"%.2f".format(finalPrice)} (Save ₹${"%.2f".format(savedAmt)})", fontWeight = FontWeight.Bold, color = Color(0xFF10B981))

    HorizontalDivider()
    var byStr by remember { mutableStateOf("1998") }
    var bmStr by remember { mutableStateOf("6") }
    var bdStr by remember { mutableStateOf("15") }
    val age = LifestyleCalculators.calculateAge(
        byStr.toIntOrNull() ?: 0,
        bmStr.toIntOrNull() ?: 0,
        bdStr.toIntOrNull() ?: 0
    )
    Text("15. Age & Next Birthday Calculator", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(value = byStr, onValueChange = { byStr = it.filter(Char::isDigit).take(4) }, label = { Text("Year") }, singleLine = true, modifier = Modifier.weight(1.2f))
        OutlinedTextField(value = bmStr, onValueChange = { bmStr = it.filter(Char::isDigit).take(2) }, label = { Text("Month") }, singleLine = true, modifier = Modifier.weight(0.9f))
        OutlinedTextField(value = bdStr, onValueChange = { bdStr = it.filter(Char::isDigit).take(2) }, label = { Text("Day") }, singleLine = true, modifier = Modifier.weight(0.9f))
    }
    if (age != null) {
        Text("Age: ${age.years}y ${age.months}m ${age.days}d • Next Birthday in ${age.daysUntilBirthday} days 🎂", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun TimerAndWorldClockTab(onFeedback: (String) -> Unit) {
    val context = LocalContext.current

    // Drift-free Stopwatch using SystemClock.elapsedRealtime()
    var elapsedMs by remember { mutableLongStateOf(0L) }
    var baseStartMs by remember { mutableLongStateOf(0L) }
    var running by remember { mutableStateOf(false) }
    var laps by remember { mutableStateOf<List<String>>(emptyList()) }

    // #23 Pomodoro / Focus Countdown Timer
    var presetSec by remember { mutableIntStateOf(25 * 60) }
    var remainingSec by remember { mutableIntStateOf(25 * 60) }
    var focusEndMs by remember { mutableLongStateOf(0L) }
    var focusRunning by remember { mutableStateOf(false) }
    var focusCompletedCount by remember { mutableIntStateOf(PersonalProductivityPrefs.getFocusSessions(context)) }

    var tickNowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }

    LaunchedEffect(running) {
        if (running) {
            baseStartMs = SystemClock.elapsedRealtime() - elapsedMs
            while (running) {
                elapsedMs = SystemClock.elapsedRealtime() - baseStartMs
                kotlinx.coroutines.delay(80L)
            }
        }
    }
    LaunchedEffect(focusRunning) {
        if (focusRunning) {
            focusEndMs = SystemClock.elapsedRealtime() + remainingSec * 1000L
            while (focusRunning) {
                val left = ((focusEndMs - SystemClock.elapsedRealtime()) / 1000L).toInt().coerceAtLeast(0)
                remainingSec = left
                if (left <= 0) {
                    focusRunning = false
                    focusCompletedCount = PersonalProductivityPrefs.incrementFocusSessions(context)
                    onFeedback("Focus session complete! Great job!")
                    try {
                        @Suppress("DEPRECATION")
                        val vib = context.getSystemService(android.content.Context.VIBRATOR_SERVICE) as? Vibrator
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                            vib?.vibrate(VibrationEffect.createOneShot(400L, VibrationEffect.DEFAULT_AMPLITUDE))
                        } else {
                            @Suppress("DEPRECATION")
                            vib?.vibrate(400L)
                        }
                    } catch (_: Throwable) {}
                    break
                }
                kotlinx.coroutines.delay(250L)
            }
        }
    }
    LaunchedEffect(Unit) {
        while (true) {
            tickNowMs = System.currentTimeMillis()
            kotlinx.coroutines.delay(1000L)
        }
    }

    Text("16. Drift-Free Stopwatch", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
    Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f), modifier = Modifier.fillMaxWidth()) {
        Box(modifier = Modifier.padding(16.dp), contentAlignment = Alignment.Center) {
            Text(
                text = LifestyleCalculators.formatStopwatch(elapsedMs),
                style = MaterialTheme.typography.headlineLarge,
                fontWeight = FontWeight.ExtraBold,
                color = MaterialTheme.colorScheme.primary
            )
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = { running = !running }, modifier = Modifier.weight(1f).height(48.dp)) {
            Text(if (running) "Pause" else "Start", fontWeight = FontWeight.Bold)
        }
        FilledTonalButton(
            onClick = { if (elapsedMs > 0) laps = listOf(LifestyleCalculators.formatStopwatch(elapsedMs)) + laps.take(4) },
            modifier = Modifier.height(48.dp)
        ) { Text("Lap") }
        OutlinedButton(onClick = { running = false; elapsedMs = 0L; laps = emptyList() }, modifier = Modifier.height(48.dp)) {
            Text("Reset")
        }
    }
    if (laps.isNotEmpty()) {
        Text("Laps: ${laps.joinToString("  •  ")}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }

    HorizontalDivider()
    Text("23. Pomodoro Focus Countdown ($focusCompletedCount completed)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf(1 to "1m", 5 to "5m", 15 to "15m", 25 to "25m", 45 to "45m").forEach { (mins, label) ->
            FilterChip(
                selected = presetSec == mins * 60,
                onClick = {
                    focusRunning = false
                    presetSec = mins * 60
                    remainingSec = presetSec
                },
                label = { Text(label) }
            )
        }
    }
    Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f), modifier = Modifier.fillMaxWidth()) {
        Box(modifier = Modifier.padding(14.dp), contentAlignment = Alignment.Center) {
            Text(
                text = LifestyleCalculators.formatCountdown(remainingSec),
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.ExtraBold,
                color = MaterialTheme.colorScheme.secondary
            )
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = { focusRunning = !focusRunning }, modifier = Modifier.weight(1f).height(48.dp)) {
            Text(if (focusRunning) "Pause Focus" else "Start Focus", fontWeight = FontWeight.Bold)
        }
        OutlinedButton(
            onClick = { focusRunning = false; remainingSec = presetSec },
            modifier = Modifier.height(48.dp)
        ) { Text("Reset") }
    }

    HorizontalDivider()
    Text("17. Live World Clock", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
    LifestyleCalculators.worldClocks.forEach { (label, tzId) ->
        Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f), modifier = Modifier.fillMaxWidth()) {
            Row(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(label, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodySmall)
                Text(LifestyleCalculators.formatWorldTime(tzId, tickNowMs), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
            }
        }
    }
}
