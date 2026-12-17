package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.example.model.SketchStroke
import java.util.Locale

@Composable
fun CallSketchboardOverlay(
    strokes: List<SketchStroke>,
    onStrokeCompleted: (colorArgb: Long, strokeWidth: Float, points: List<String>) -> Unit,
    onClearAll: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = remember {
        listOf(
            0xFFFFFFFF,
            0xFF34D399,
            0xFFFBBF24,
            0xFFF43F5E,
            0xFF38BDF8,
            0xFFA855F7
        )
    }
    var selectedColor by remember { mutableLongStateOf(0xFF34D399) }
    var canvasSize by remember { mutableStateOf(IntSize(1, 1)) }
    val activeNormalizedPoints = remember { mutableStateListOf<String>() }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.56f))
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .onSizeChanged { canvasSize = it }
                .pointerInput(selectedColor) {
                    detectDragGestures(
                        onDragStart = { offset ->
                            activeNormalizedPoints.clear()
                            val nx = (offset.x / canvasSize.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                            val ny = (offset.y / canvasSize.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                            activeNormalizedPoints.add(String.format(Locale.US, "%.4f,%.4f", nx, ny))
                        },
                        onDrag = { change, _ ->
                            change.consume()
                            val nx = (change.position.x / canvasSize.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                            val ny = (change.position.y / canvasSize.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                            activeNormalizedPoints.add(String.format(Locale.US, "%.4f,%.4f", nx, ny))
                        },
                        onDragEnd = {
                            if (activeNormalizedPoints.size >= 2) {
                                onStrokeCompleted(selectedColor, 7f, activeNormalizedPoints.toList())
                            }
                            activeNormalizedPoints.clear()
                        },
                        onDragCancel = {
                            activeNormalizedPoints.clear()
                        }
                    )
                }
        ) {
            fun drawPointStrings(rawPoints: List<String>, color: Color, width: Float) {
                val offsets = rawPoints.mapNotNull { entry ->
                    val parts = entry.split(",")
                    if (parts.size == 2) {
                        val x = parts[0].toFloatOrNull()
                        val y = parts[1].toFloatOrNull()
                        if (x != null && y != null) Offset(x * size.width, y * size.height) else null
                    } else null
                }
                if (offsets.size < 2) return
                val path = Path().apply {
                    moveTo(offsets.first().x, offsets.first().y)
                    for (i in 1 until offsets.size) {
                        lineTo(offsets[i].x, offsets[i].y)
                    }
                }
                drawPath(
                    path = path,
                    color = color,
                    style = Stroke(width = width, cap = StrokeCap.Round, join = StrokeJoin.Round)
                )
            }

            strokes.forEach { stroke ->
                drawPointStrings(stroke.points, Color(stroke.colorArgb.toInt()), stroke.strokeWidth)
            }
            if (activeNormalizedPoints.size >= 2) {
                drawPointStrings(activeNormalizedPoints, Color(selectedColor.toInt()), 7f)
            }
        }

        // Top Floating Sketchboard Toolbar
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = Color(0xFF0F172A).copy(alpha = 0.88f),
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.2f)),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 12.dp, start = 12.dp, end = 12.dp)
        ) {
            Row(
                modifier = Modifier
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    "Sketch",
                    color = Color.White,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(end = 4.dp)
                )
                palette.forEach { colorLong ->
                    val isSelected = selectedColor == colorLong
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .clickable { selectedColor = colorLong },
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .clip(CircleShape)
                                .background(Color(colorLong.toInt()))
                                .border(
                                    width = if (isSelected) 2.5.dp else 1.dp,
                                    color = if (isSelected) Color.White else Color.White.copy(alpha = 0.35f),
                                    shape = CircleShape
                                )
                        )
                    }
                }
                IconButton(onClick = onClearAll) {
                    Icon(Icons.Default.DeleteSweep, contentDescription = "Clear Sketchboard", tint = Color(0xFFFCA5A5))
                }
                IconButton(onClick = onClose) {
                    Icon(Icons.Default.Close, contentDescription = "Close Sketchboard", tint = Color.White)
                }
            }
        }
    }
}
