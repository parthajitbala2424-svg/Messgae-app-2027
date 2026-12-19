package com.example.ui.chat

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.LocalChatWaveColors
import kotlin.math.sin

sealed class TextSegment {
    data class RichText(val text: String) : TextSegment()
    data class CodeBlock(val language: String, val code: String) : TextSegment()
}

private val CODE_BLOCK_REGEX = Regex("```([a-zA-Z0-9_+#.-]*)\\s*\\n?([\\s\\S]*?)```")
private val INLINE_TOKEN_REGEX = Regex(
    "(\\*\\*[^*\\n]+\\*\\*)|(\\*[^*\\n]+\\*)|(~~[^~\\n]+~~)|(`[^`\\n]+`)|(https?://[^\\s<>()]+)|(@[A-Za-z0-9_]{2,32})|(#[A-Za-z0-9_]{2,32})"
)

fun parseMessageSegments(input: String): List<TextSegment> {
    if (input.isEmpty()) return emptyList()
    if (!input.contains("```")) return listOf(TextSegment.RichText(input))

    val result = mutableListOf<TextSegment>()
    var cursor = 0
    for (match in CODE_BLOCK_REGEX.findAll(input)) {
        if (match.range.first > cursor) {
            val before = input.substring(cursor, match.range.first).trimEnd('\n')
            if (before.isNotBlank()) result.add(TextSegment.RichText(before))
        }
        val lang = match.groupValues[1].trim().ifBlank { "code" }
        val code = match.groupValues[2].trim('\n', '\r')
        if (code.isNotEmpty()) {
            result.add(TextSegment.CodeBlock(language = lang, code = code))
        }
        cursor = match.range.last + 1
    }
    if (cursor < input.length) {
        val tail = input.substring(cursor).trimStart('\n')
        if (tail.isNotBlank()) result.add(TextSegment.RichText(tail))
    }
    return result.ifEmpty { listOf(TextSegment.RichText(input)) }
}

fun buildFormattedAnnotatedString(
    text: String,
    primaryColor: Color,
    linkColor: Color,
    codeBgColor: Color,
    codeTextColor: Color,
    onUrlClick: ((String) -> Unit)? = null
): AnnotatedString {
    return buildAnnotatedString {
        var cursor = 0
        for (match in INLINE_TOKEN_REGEX.findAll(text)) {
            if (match.range.first > cursor) {
                append(text.substring(cursor, match.range.first))
            }
            val token = match.value
            when {
                token.startsWith("**") && token.endsWith("**") && token.length > 4 -> {
                    pushStyle(SpanStyle(fontWeight = FontWeight.Bold))
                    append(token.substring(2, token.length - 2))
                    pop()
                }
                token.startsWith("*") && token.endsWith("*") && token.length > 2 -> {
                    pushStyle(SpanStyle(fontStyle = FontStyle.Italic))
                    append(token.substring(1, token.length - 1))
                    pop()
                }
                token.startsWith("~~") && token.endsWith("~~") && token.length > 4 -> {
                    pushStyle(SpanStyle(textDecoration = TextDecoration.LineThrough))
                    append(token.substring(2, token.length - 2))
                    pop()
                }
                token.startsWith("`") && token.endsWith("`") && token.length > 2 -> {
                    pushStyle(
                        SpanStyle(
                            fontFamily = FontFamily.Monospace,
                            background = codeBgColor,
                            color = codeTextColor,
                            fontWeight = FontWeight.Medium
                        )
                    )
                    append(" ${token.substring(1, token.length - 1)} ")
                    pop()
                }
                token.startsWith("http://", ignoreCase = true) || token.startsWith("https://", ignoreCase = true) -> {
                    val urlStyle = SpanStyle(
                        color = linkColor,
                        textDecoration = TextDecoration.Underline,
                        fontWeight = FontWeight.Medium
                    )
                    if (onUrlClick != null) {
                        withLink(
                            LinkAnnotation.Clickable(
                                tag = "URL",
                                styles = TextLinkStyles(style = urlStyle),
                                linkInteractionListener = { onUrlClick(token) }
                            )
                        ) {
                            append(token)
                        }
                    } else {
                        pushStyle(urlStyle)
                        append(token)
                        pop()
                    }
                }
                token.startsWith("@") || token.startsWith("#") -> {
                    pushStyle(SpanStyle(color = primaryColor, fontWeight = FontWeight.SemiBold))
                    append(token)
                    pop()
                }
                else -> append(token)
            }
            cursor = match.range.last + 1
        }
        if (cursor < text.length) {
            append(text.substring(cursor))
        }
    }
}

@Composable
fun FormattedChatMessageContent(
    text: String,
    fontSizeSp: Float,
    lineHeightSp: Float,
    onUrlClick: ((String) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val primaryColor = MaterialTheme.colorScheme.primary
    val codeBg = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.85f)
    val codeFg = MaterialTheme.colorScheme.onSurface
    val linkColor = Color(0xFF0284C7)

    val segments = remember(text) { parseMessageSegments(text) }

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        segments.forEach { segment ->
            when (segment) {
                is TextSegment.RichText -> {
                    val annotated = remember(segment.text, primaryColor, codeBg, codeFg, onUrlClick) {
                        buildFormattedAnnotatedString(
                            text = segment.text,
                            primaryColor = primaryColor,
                            linkColor = linkColor,
                            codeBgColor = codeBg,
                            codeTextColor = codeFg,
                            onUrlClick = onUrlClick
                        )
                    }
                    Text(
                        text = annotated,
                        fontSize = fontSizeSp.sp,
                        lineHeight = lineHeightSp.sp,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                is TextSegment.CodeBlock -> {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = Color(0xFF0F172A),
                        border = BorderStroke(1.dp, Color(0xFF334155)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(Color(0xFF1E293B))
                                    .padding(horizontal = 10.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        Icons.Default.Code,
                                        contentDescription = null,
                                        tint = Color(0xFF38BDF8),
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = segment.language.lowercase(),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color(0xFF94A3B8),
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                TextButton(
                                    onClick = {
                                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                        cm.setPrimaryClip(ClipData.newPlainText("Code Snippet", segment.code))
                                        Toast.makeText(context, "Code copied", Toast.LENGTH_SHORT).show()
                                    },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) {
                                    Icon(
                                        Icons.Default.ContentCopy,
                                        contentDescription = "Copy Code",
                                        tint = Color(0xFF38BDF8),
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = "Copy",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color(0xFF38BDF8),
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                            Text(
                                text = segment.code,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 12.5.sp,
                                lineHeight = 17.5.sp,
                                color = Color(0xFFE2E8F0),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState())
                                    .padding(10.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun AnimatedTypingIndicatorBubble(
    typingLabel: String,
    modifier: Modifier = Modifier
) {
    val chatColors = LocalChatWaveColors.current
    val transition = rememberInfiniteTransition(label = "typing_dots")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * Math.PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1050, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "typing_phase"
    )

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.Start
    ) {
        Surface(
            shape = RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp, bottomEnd = 18.dp, bottomStart = 4.dp),
            color = chatColors.incomingBubble,
            tonalElevation = 2.dp
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    repeat(3) { idx ->
                        val wave = ((sin((phase - idx * 1.1f).toDouble()) + 1.0) * 0.5).toFloat()
                        Box(
                            modifier = Modifier
                                .offset(y = (-4f * wave).dp)
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.45f + 0.55f * wave))
                        )
                    }
                }
                Text(
                    text = typingLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = FontWeight.Medium
                )
            }
        }
    }
}
