package com.example.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.ui.theme.LocalChatWaveColors
import com.example.util.BitmapSafeUtils
import com.example.util.LocalAppStrings
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiCommandCenterSheet(
    onTranslateToLanguage: suspend (text: String, targetLang: String) -> String,
    onRewriteTone: suspend (draft: String, tone: String) -> String,
    onGenerateAiImage: suspend (prompt: String) -> String? = { null },
    onAskCopilot: suspend (question: String) -> String = { "" },
    onSaveImage: suspend (base64: String, fileName: String) -> Boolean = { _, _ -> false },
    onOpenAiChat: () -> Unit,
    onShareResult: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val chatColors = LocalChatWaveColors.current
    val strings = LocalAppStrings.current

    // 0 = Translator, 1 = Smart Writer, 2 = AI Art, 3 = Ask AI
    var selectedMode by remember { mutableIntStateOf(0) }
    var inputText by remember { mutableStateOf("") }
    var targetLanguage by remember { mutableStateOf("Bengali") }
    var selectedTone by remember { mutableStateOf("Professional") }
    var selectedArtStyle by remember { mutableStateOf("Cyberpunk") }
    var outputText by remember { mutableStateOf("") }
    var generatedImageBase64 by remember { mutableStateOf<String?>(null) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var isProcessing by remember { mutableStateOf(false) }

    val languages = listOf("Bengali", "English", "Hindi", "Arabic", "Spanish", "Japanese")
    val tones = listOf("Professional", "Friendly", "Respectful", "Short & Crisp", "Fun")
    val artStyles = listOf("Cyberpunk", "Anime", "Minimal 3D", "Watercolor", "Sticker")
    val copilotPrompts = listOf(
        "Summarize idea" to "Explain the key takeaways and action plan for: ",
        "Write Python code" to "Write clean Python code with comments to ",
        "Explain simply" to "Explain this concept in very simple terms: ",
        "Plan my day" to "Create a realistic hourly schedule for today focusing on "
    )

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        dragHandle = { BottomSheetDefaults.DragHandle() }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Gradient Header Card
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(
                        Brush.linearGradient(listOf(chatColors.heroGradientStart, chatColors.heroGradientEnd))
                    )
                    .padding(16.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.22f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = Color.White, modifier = Modifier.size(26.dp))
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = strings.aiSuperStudioTitle,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color.White
                        )
                        Text(
                            text = "Translate • Rewrite • AI Art • Copilot",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.88f)
                        )
                    }
                    FilledTonalButton(
                        onClick = {
                            onDismiss()
                            onOpenAiChat()
                        },
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = Color.White,
                            contentColor = chatColors.heroGradientStart
                        ),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text("Full Chat", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                    }
                }
            }

            // 4-Mode Scrollable Tabs
            SecondaryScrollableTabRow(
                selectedTabIndex = selectedMode,
                edgePadding = 4.dp,
                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                modifier = Modifier.clip(RoundedCornerShape(16.dp))
            ) {
                val tabs = listOf(
                    Triple(0, "Translate", Icons.Default.Translate),
                    Triple(1, "Rewrite", Icons.Default.AutoFixHigh),
                    Triple(2, "AI Art", Icons.Default.Palette),
                    Triple(3, "Ask AI", Icons.Default.Psychology)
                )
                tabs.forEach { (idx, title, icon) ->
                    Tab(
                        selected = selectedMode == idx,
                        onClick = {
                            selectedMode = idx
                            statusMessage = null
                        },
                        modifier = Modifier.testTag("ai_studio_tab_$idx"),
                        text = { Text(title, fontWeight = FontWeight.SemiBold, maxLines = 1) },
                        icon = { Icon(icon, contentDescription = title, modifier = Modifier.size(18.dp)) }
                    )
                }
            }

            OutlinedTextField(
                value = inputText,
                onValueChange = { inputText = it },
                label = {
                    Text(
                        when (selectedMode) {
                            0 -> "Enter text in any language..."
                            1 -> "Write rough draft or idea..."
                            2 -> "Describe the artwork or sticker you want..."
                            else -> "Ask Copilot anything (code, summary, advice)..."
                        }
                    )
                },
                minLines = 3,
                maxLines = 5,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("ai_studio_input")
            )

            when (selectedMode) {
                0 -> {
                    Text("Target Language", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(languages) { lang ->
                            FilterChip(
                                selected = targetLanguage == lang,
                                onClick = { targetLanguage = lang },
                                label = { Text(lang) }
                            )
                        }
                    }
                }
                1 -> {
                    Text("Writing Style / Tone", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(tones) { tone ->
                            FilterChip(
                                selected = selectedTone == tone,
                                onClick = { selectedTone = tone },
                                label = { Text(tone) }
                            )
                        }
                    }
                }
                2 -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Visual Art Style", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                        TextButton(
                            enabled = inputText.isNotBlank() && !isProcessing,
                            onClick = {
                                scope.launch {
                                    isProcessing = true
                                    try {
                                        val expanded = onAskCopilot("Rewrite this short image idea into a vivid 1-sentence art generation prompt (lighting, mood, detail). Return ONLY the prompt: ${inputText.trim()}")
                                        if (expanded.isNotBlank() && !expanded.startsWith("AI unavailable")) {
                                            inputText = expanded
                                        }
                                    } finally {
                                        isProcessing = false
                                    }
                                }
                            },
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Icon(Icons.Default.AutoFixHigh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Enhance Prompt", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                        }
                    }
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(artStyles) { style ->
                            FilterChip(
                                selected = selectedArtStyle == style,
                                onClick = { selectedArtStyle = style },
                                label = { Text(style) }
                            )
                        }
                    }
                }
                else -> {
                    Text("Quick Copilot Starters", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(copilotPrompts) { (chipLabel, template) ->
                            AssistChip(
                                onClick = { inputText = template },
                                label = { Text(chipLabel) },
                                leadingIcon = {
                                    Icon(Icons.Default.Bolt, contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
                                }
                            )
                        }
                    }
                }
            }

            Button(
                onClick = {
                    if (inputText.isNotBlank() && !isProcessing) {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        scope.launch {
                            isProcessing = true
                            statusMessage = null
                            try {
                                when (selectedMode) {
                                    0 -> {
                                        generatedImageBase64 = null
                                        outputText = onTranslateToLanguage(inputText.trim(), targetLanguage)
                                    }
                                    1 -> {
                                        generatedImageBase64 = null
                                        outputText = onRewriteTone(inputText.trim(), selectedTone)
                                    }
                                    2 -> {
                                        outputText = ""
                                        val styledPrompt = "${inputText.trim()}, in $selectedArtStyle art style, high detail, crisp vibrant composition"
                                        val img = onGenerateAiImage(styledPrompt)
                                        generatedImageBase64 = img
                                        if (img.isNullOrBlank()) {
                                            statusMessage = "Could not generate image. Try a simpler prompt."
                                        }
                                    }
                                    else -> {
                                        generatedImageBase64 = null
                                        outputText = onAskCopilot(inputText.trim())
                                    }
                                }
                            } catch (e: Exception) {
                                statusMessage = "AI error: ${e.localizedMessage ?: "Please try again"}"
                            } finally {
                                isProcessing = false
                            }
                        }
                    }
                },
                enabled = inputText.isNotBlank() && !isProcessing,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("ai_studio_run_button"),
                shape = RoundedCornerShape(14.dp)
            ) {
                if (isProcessing) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(if (selectedMode == 2) "Painting AI Art..." else "Generating with AI...")
                } else {
                    val ctaIcon = when (selectedMode) {
                        0 -> Icons.Default.Translate
                        1 -> Icons.Default.AutoFixHigh
                        2 -> Icons.Default.Palette
                        else -> Icons.Default.AutoAwesome
                    }
                    val ctaLabel = when (selectedMode) {
                        0 -> "Translate to $targetLanguage"
                        1 -> "Polish Message"
                        2 -> "Generate $selectedArtStyle Art"
                        else -> "Ask Copilot"
                    }
                    Icon(ctaIcon, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(ctaLabel, fontWeight = FontWeight.Bold)
                }
            }

            if (!statusMessage.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = statusMessage!!,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            val imgB64 = generatedImageBase64
            if (selectedMode == 2 && !imgB64.isNullOrBlank()) {
                val decodedBmp = BitmapSafeUtils.rememberBase64ImageBitmap(imgB64, maxDim = 1024)
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (decodedBmp != null) {
                            Image(
                                bitmap = decodedBmp,
                                contentDescription = "AI Generated Art",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(240.dp)
                                    .clip(RoundedCornerShape(14.dp))
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilledTonalButton(
                                onClick = {
                                    scope.launch {
                                        val ok = onSaveImage(imgB64, "ChatWave_AI_${System.currentTimeMillis()}.jpg")
                                        Toast.makeText(
                                            context,
                                            if (ok) "Saved to Downloads/ChatWave" else "Could not save image",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    }
                                },
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                            ) {
                                Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Save Art", fontWeight = FontWeight.SemiBold)
                            }
                            Button(
                                onClick = {
                                    onDismiss()
                                    onOpenAiChat()
                                },
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                            ) {
                                Icon(Icons.Default.Chat, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Open AI Chat", fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }

            if (selectedMode != 2 && outputText.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = when (selectedMode) {
                                0 -> "$targetLanguage Result"
                                1 -> "Polished Message"
                                else -> "Copilot Answer"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = outputText,
                            style = MaterialTheme.typography.bodyLarge
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TextButton(
                                onClick = {
                                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    cm.setPrimaryClip(ClipData.newPlainText("AI Result", outputText))
                                    Toast.makeText(context, "Copied to clipboard", Toast.LENGTH_SHORT).show()
                                },
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Copy")
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            FilledTonalButton(
                                onClick = { onShareResult(outputText) },
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Icon(Icons.Default.Send, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Share")
                            }
                        }
                    }
                }
            }
        }
    }
}
