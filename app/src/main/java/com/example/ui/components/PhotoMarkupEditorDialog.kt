package com.example.ui.components

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas as ComposeCanvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.BlurOn
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Create
import androidx.compose.material.icons.filled.LooksOne
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material.icons.filled.Title
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.util.BitmapSafeUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private enum class EditorTool { PEN, BLUR, TEXT }

private data class EditorStroke(
    val color: Color,
    val normalizedPoints: List<Offset>,
    val isBlur: Boolean = false
)

private data class EditorTextStamp(
    val text: String,
    val color: Color,
    val normalizedCenter: Offset
)

@Composable
fun PhotoMarkupEditorDialog(
    initialBase64: String,
    initialViewOnce: Boolean = false,
    onSendEdited: (finalBase64: String, caption: String, viewOnce: Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    var baseBitmap by remember(initialBase64) {
        mutableStateOf(BitmapSafeUtils.getCachedBase64Bitmap(initialBase64, maxDim = 1080))
    }
    LaunchedEffect(initialBase64) {
        if (baseBitmap == null) {
            baseBitmap = withContext(Dispatchers.Default) {
                BitmapSafeUtils.decodeBase64Safe(initialBase64, maxDim = 1080)
            }
        }
    }
    var strokes by remember { mutableStateOf<List<EditorStroke>>(emptyList()) }
    var textStamps by remember { mutableStateOf<List<EditorTextStamp>>(emptyList()) }
    var activePoints by remember { mutableStateOf<List<Offset>>(emptyList()) }
    var selectedColor by remember { mutableStateOf(Color(0xFFEF4444)) }
    var selectedTool by remember { mutableStateOf(EditorTool.PEN) }
    var showTextPrompt by remember { mutableStateOf(false) }
    var pendingTextInput by remember { mutableStateOf("") }
    var caption by remember { mutableStateOf("") }
    var isViewOnce by remember(initialViewOnce) { mutableStateOf(initialViewOnce) }
    var canvasSize by remember { mutableStateOf(IntSize(1, 1)) }

    val palette = listOf(
        Color(0xFFEF4444),
        Color(0xFFF59E0B),
        Color(0xFF10B981),
        Color(0xFF3B82F6),
        Color(0xFFFFFFFF),
        Color(0xFF111827)
    )

    fun rotate90() {
        val current = baseBitmap ?: return
        val matrix = Matrix().apply { postRotate(90f) }
        val rotated = Bitmap.createBitmap(current, 0, 0, current.width, current.height, matrix, true)
        baseBitmap = rotated
        strokes = emptyList()
        textStamps = emptyList()
    }

    fun exportFinalBase64(): String {
        val src = baseBitmap ?: return initialBase64
        if (strokes.isEmpty() && textStamps.isEmpty()) {
            return BitmapSafeUtils.compressBitmapToBase64(src, quality = 76, maxBytes = 740_000)
                ?: initialBase64
        }
        val out = src.copy(Bitmap.Config.ARGB_8888, true)
        val androidCanvas = Canvas(out)
        val strokePx = (minOf(out.width, out.height) * 0.01f).coerceIn(5f, 18f)
        val mosaicRadius = (minOf(out.width, out.height) * 0.036f).coerceIn(14f, 44f)
        val blockSize = (mosaicRadius * 0.52f).toInt().coerceIn(8, 26)

        strokes.forEach { stroke ->
            if (stroke.isBlur) {
                // Draw genuine pixelate mosaic blocks sampled from the source image
                val fillPaint = Paint().apply { style = Paint.Style.FILL }
                stroke.normalizedPoints.forEach { pt ->
                    val cx = (pt.x * out.width).toInt().coerceIn(0, out.width - 1)
                    val cy = (pt.y * out.height).toInt().coerceIn(0, out.height - 1)
                    val minX = (cx - mosaicRadius.toInt()).coerceAtLeast(0)
                    val maxX = (cx + mosaicRadius.toInt()).coerceAtMost(out.width - 1)
                    val minY = (cy - mosaicRadius.toInt()).coerceAtLeast(0)
                    val maxY = (cy + mosaicRadius.toInt()).coerceAtMost(out.height - 1)
                    var y = minY
                    while (y < maxY) {
                        var x = minX
                        while (x < maxX) {
                            val sampleX = (x + blockSize / 2).coerceIn(0, src.width - 1)
                            val sampleY = (y + blockSize / 2).coerceIn(0, src.height - 1)
                            fillPaint.color = src.getPixel(sampleX, sampleY)
                            androidCanvas.drawRect(
                                Rect(x, y, (x + blockSize).coerceAtMost(out.width), (y + blockSize).coerceAtMost(out.height)),
                                fillPaint
                            )
                            x += blockSize
                        }
                        y += blockSize
                    }
                }
            } else if (stroke.normalizedPoints.size >= 2) {
                val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = stroke.color.toArgb()
                    style = Paint.Style.STROKE
                    strokeWidth = strokePx
                    strokeCap = Paint.Cap.ROUND
                    strokeJoin = Paint.Join.ROUND
                }
                val path = Path()
                val first = stroke.normalizedPoints.first()
                path.moveTo(first.x * out.width, first.y * out.height)
                for (i in 1 until stroke.normalizedPoints.size) {
                    val pt = stroke.normalizedPoints[i]
                    path.lineTo(pt.x * out.width, pt.y * out.height)
                }
                androidCanvas.drawPath(path, paint)
            }
        }

        val textSizePx = (minOf(out.width, out.height) * 0.055f).coerceIn(28f, 72f)
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = textSizePx
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.argb(175, 10, 14, 24)
            style = Paint.Style.FILL
        }
        textStamps.forEach { stamp ->
            val cx = stamp.normalizedCenter.x * out.width
            val cy = stamp.normalizedCenter.y * out.height
            val tw = textPaint.measureText(stamp.text)
            val pad = textSizePx * 0.35f
            val box = RectF(cx - tw / 2f - pad, cy - textSizePx - pad * 0.3f, cx + tw / 2f + pad, cy + pad * 0.6f)
            androidCanvas.drawRoundRect(box, 18f, 18f, bgPaint)
            textPaint.color = stamp.color.toArgb()
            androidCanvas.drawText(stamp.text, cx, cy, textPaint)
        }

        val encoded = BitmapSafeUtils.compressBitmapToBase64(out, quality = 76, maxBytes = 740_000)
        if (out !== src) out.recycle()
        return encoded ?: initialBase64
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            color = Color(0xFF090D16),
            modifier = Modifier.fillMaxSize()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .imePadding()
            ) {
                // Top toolbar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "Discard Photo", tint = Color.White)
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            enabled = strokes.isNotEmpty() || textStamps.isNotEmpty(),
                            onClick = {
                                if (strokes.isNotEmpty()) strokes = strokes.dropLast(1)
                                else if (textStamps.isNotEmpty()) textStamps = textStamps.dropLast(1)
                            }
                        ) {
                            Icon(
                                Icons.AutoMirrored.Filled.Undo,
                                contentDescription = "Undo Edit",
                                tint = if (strokes.isNotEmpty() || textStamps.isNotEmpty()) Color.White else Color.White.copy(alpha = 0.35f)
                            )
                        }
                        IconButton(onClick = { rotate90() }) {
                            Icon(Icons.Default.RotateRight, contentDescription = "Rotate 90 Degrees", tint = Color.White)
                        }
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = if (isViewOnce) Color(0xFFF43F5E) else Color.White.copy(alpha = 0.14f),
                            modifier = Modifier
                                .heightIn(min = 40.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .clickable { isViewOnce = !isViewOnce }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(Icons.Default.LooksOne, contentDescription = "View-Once", tint = Color.White, modifier = Modifier.size(16.dp))
                                Text(
                                    text = if (isViewOnce) "View-Once ON" else "View-Once",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }

                // Image + Draw Surface
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    val bmp = baseBitmap
                    if (bmp != null) {
                        Box(
                            modifier = Modifier
                                .aspectRatio(bmp.width.toFloat() / bmp.height.coerceAtLeast(1).toFloat())
                                .fillMaxSize()
                                .clip(RoundedCornerShape(14.dp))
                                .onSizeChanged { canvasSize = it }
                                .pointerInput(selectedColor, selectedTool) {
                                    detectDragGestures(
                                        onDragStart = { offset ->
                                            if (selectedTool == EditorTool.TEXT) return@detectDragGestures
                                            val w = canvasSize.width.coerceAtLeast(1).toFloat()
                                            val h = canvasSize.height.coerceAtLeast(1).toFloat()
                                            activePoints = listOf(
                                                Offset((offset.x / w).coerceIn(0f, 1f), (offset.y / h).coerceIn(0f, 1f))
                                            )
                                        },
                                        onDrag = { change, _ ->
                                            if (selectedTool == EditorTool.TEXT) return@detectDragGestures
                                            change.consume()
                                            val w = canvasSize.width.coerceAtLeast(1).toFloat()
                                            val h = canvasSize.height.coerceAtLeast(1).toFloat()
                                            activePoints = activePoints + Offset(
                                                (change.position.x / w).coerceIn(0f, 1f),
                                                (change.position.y / h).coerceIn(0f, 1f)
                                            )
                                        },
                                        onDragEnd = {
                                            if (selectedTool != EditorTool.TEXT && activePoints.size >= 2) {
                                                strokes = strokes + EditorStroke(
                                                    color = selectedColor,
                                                    normalizedPoints = activePoints,
                                                    isBlur = selectedTool == EditorTool.BLUR
                                                )
                                            }
                                            activePoints = emptyList()
                                        },
                                        onDragCancel = { activePoints = emptyList() }
                                    )
                                }
                        ) {
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = "Photo to edit",
                                contentScale = ContentScale.FillBounds,
                                modifier = Modifier.fillMaxSize()
                            )
                            ComposeCanvas(modifier = Modifier.fillMaxSize()) {
                                fun drawNormalized(points: List<Offset>, color: Color, isBlur: Boolean) {
                                    if (isBlur) {
                                        val tile = (size.minDimension * 0.032f).coerceIn(14f, 34f)
                                        points.forEachIndexed { idx, pt ->
                                            val cx = pt.x * size.width
                                            val cy = pt.y * size.height
                                            val shade = if (idx % 2 == 0) Color(0xCC94A3B8) else Color(0xCC475569)
                                            drawRect(
                                                color = shade,
                                                topLeft = Offset(cx - tile * 0.7f, cy - tile * 0.7f),
                                                size = Size(tile * 1.4f, tile * 1.4f)
                                            )
                                        }
                                        return
                                    }
                                    if (points.size < 2) return
                                    val path = androidx.compose.ui.graphics.Path().apply {
                                        moveTo(points.first().x * size.width, points.first().y * size.height)
                                        for (i in 1 until points.size) {
                                            lineTo(points[i].x * size.width, points[i].y * size.height)
                                        }
                                    }
                                    drawPath(
                                        path = path,
                                        color = color,
                                        style = androidx.compose.ui.graphics.drawscope.Stroke(
                                            width = 9f,
                                            cap = StrokeCap.Round,
                                            join = StrokeJoin.Round
                                        )
                                    )
                                }
                                strokes.forEach { drawNormalized(it.normalizedPoints, it.color, it.isBlur) }
                                drawNormalized(activePoints, selectedColor, selectedTool == EditorTool.BLUR)
                            }
                            textStamps.forEach { stamp ->
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = Color(0xAA0A0E18),
                                    modifier = Modifier
                                        .align(Alignment.Center)
                                        .offset(
                                            x = ((stamp.normalizedCenter.x - 0.5f) * (canvasSize.width / 3f)).dp,
                                            y = ((stamp.normalizedCenter.y - 0.5f) * (canvasSize.height / 3f)).dp
                                        )
                                ) {
                                    Text(
                                        text = stamp.text,
                                        color = stamp.color,
                                        fontWeight = FontWeight.ExtraBold,
                                        style = MaterialTheme.typography.titleMedium,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }
                    } else {
                        Text("Unable to load photo", color = Color.White)
                    }
                }

                // Tool Switcher + Color Picker Bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilterChip(
                        selected = selectedTool == EditorTool.PEN,
                        onClick = { selectedTool = EditorTool.PEN },
                        leadingIcon = { Icon(Icons.Default.Create, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        label = { Text("Pen", style = MaterialTheme.typography.labelSmall) }
                    )
                    FilterChip(
                        selected = selectedTool == EditorTool.BLUR,
                        onClick = { selectedTool = EditorTool.BLUR },
                        leadingIcon = { Icon(Icons.Default.BlurOn, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        label = { Text("Privacy Blur", style = MaterialTheme.typography.labelSmall) },
                        modifier = Modifier.testTag("photo_editor_blur_tool")
                    )
                    FilterChip(
                        selected = selectedTool == EditorTool.TEXT,
                        onClick = {
                            selectedTool = EditorTool.TEXT
                            showTextPrompt = true
                        },
                        leadingIcon = { Icon(Icons.Default.Title, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        label = { Text("Text", style = MaterialTheme.typography.labelSmall) }
                    )
                }

                if (selectedTool != EditorTool.BLUR) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            palette.forEach { col ->
                                val isSel = col == selectedColor
                                Box(
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .size(if (isSel) 30.dp else 24.dp)
                                        .clip(CircleShape)
                                        .background(col)
                                        .border(
                                            BorderStroke(if (isSel) 2.5.dp else 1.dp, Color.White),
                                            CircleShape
                                        )
                                        .clickable { selectedColor = col }
                                )
                            }
                        }
                    }
                }

                if (showTextPrompt) {
                    AlertDialog(
                        onDismissRequest = { showTextPrompt = false },
                        title = { Text("Add Text Stamp") },
                        text = {
                            OutlinedTextField(
                                value = pendingTextInput,
                                onValueChange = { pendingTextInput = it },
                                label = { Text("Label text") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        },
                        confirmButton = {
                            Button(
                                onClick = {
                                    val txt = pendingTextInput.trim()
                                    if (txt.isNotBlank()) {
                                        val offsetStep = (textStamps.size % 4) * 0.08f
                                        textStamps = textStamps + EditorTextStamp(
                                            text = txt,
                                            color = selectedColor,
                                            normalizedCenter = Offset(0.5f, (0.45f + offsetStep).coerceAtMost(0.8f))
                                        )
                                    }
                                    pendingTextInput = ""
                                    showTextPrompt = false
                                    selectedTool = EditorTool.PEN
                                }
                            ) {
                                Text("Add")
                            }
                        },
                        dismissButton = {
                            TextButton(onClick = { showTextPrompt = false }) { Text("Cancel") }
                        }
                    )
                }

                // Caption + Send Bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = caption,
                        onValueChange = { caption = it },
                        placeholder = { Text("Add a caption...", color = Color.White.copy(alpha = 0.6f)) },
                        singleLine = true,
                        shape = RoundedCornerShape(24.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White,
                            focusedContainerColor = Color.White.copy(alpha = 0.1f),
                            unfocusedContainerColor = Color.White.copy(alpha = 0.1f),
                            focusedBorderColor = Color.White.copy(alpha = 0.45f),
                            unfocusedBorderColor = Color.White.copy(alpha = 0.25f)
                        ),
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = {
                            val finalB64 = exportFinalBase64()
                            onSendEdited(finalB64, caption.trim(), isViewOnce)
                        },
                        colors = IconButtonDefaults.iconButtonColors(containerColor = MaterialTheme.colorScheme.primary),
                        modifier = Modifier
                            .size(50.dp)
                            .testTag("send_edited_photo_button")
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.Send,
                            contentDescription = "Send Edited Photo",
                            tint = MaterialTheme.colorScheme.onPrimary
                        )
                    }
                }
            }
        }
    }
}
