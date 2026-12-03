package com.example.ui.chat

import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Paint
import android.graphics.Path as AndroidPath
import android.graphics.RectF
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.TrendingFlat
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.BlurOn
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CropSquare
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Highlight
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.util.MediaUtils
import kotlinx.coroutines.launch
import java.util.Random
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

enum class DrawingTool(val label: String, val icon: ImageVector, val isShape: Boolean = false) {
    PEN("Pen", Icons.Default.Edit),
    GLOW("Neon", Icons.Default.AutoFixHigh),
    HIGHLIGHTER("Marker", Icons.Default.Highlight),
    AIRBRUSH("Spray", Icons.Default.BlurOn),
    LINE("Line", Icons.Default.Remove, isShape = true),
    ARROW("Arrow", Icons.AutoMirrored.Filled.TrendingFlat, isShape = true),
    RECTANGLE("Rect", Icons.Default.CropSquare, isShape = true),
    CIRCLE("Oval", Icons.Default.RadioButtonUnchecked, isShape = true),
    ERASER("Eraser", Icons.Default.Brush)
}

enum class DrawingBackdrop(val label: String, val backgroundColor: Color, val patternColor: Color, val isDark: Boolean) {
    PAPER("Paper", Color(0xFFFCFBF7), Color.Transparent, isDark = false),
    OBSIDIAN("Dark", Color(0xFF0E141B), Color.Transparent, isDark = true),
    GRID("Grid", Color(0xFFF6F9FC), Color(0xFFCBD5E1), isDark = false),
    DOTS("Dots", Color(0xFFFAF6EE), Color(0xFFC4B5A0), isDark = false)
}

private data class DrawnStroke(
    val tool: DrawingTool,
    val points: List<Offset>,
    val color: Color,
    val widthPx: Float,
    val alpha: Float,
    val seed: Long
)

private val ADVANCED_DRAWING_PALETTE = listOf(
    Color(0xFF14181F), // Ink Black
    Color(0xFFF8FAFC), // Chalk White
    Color(0xFF00E5A3), // Aurora Mint
    Color(0xFF0E7C66), // Pulse Emerald
    Color(0xFF38BDF8), // Sky Cyan
    Color(0xFF2563EB), // Cobalt Blue
    Color(0xFF8B5CF6), // Neon Violet
    Color(0xFFEC4899), // Rose Pink
    Color(0xFFEF4444), // Crimson Red
    Color(0xFFF59E0B)  // Amber Gold
)

@Composable
fun DrawingPadDialog(
    recipientLabel: String,
    onDismiss: () -> Unit,
    onSendDrawing: (dataUri: String, byteCount: Long, caption: String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val strokes = remember { mutableStateListOf<DrawnStroke>() }
    val redoStack = remember { mutableStateListOf<DrawnStroke>() }
    var activePoints by remember { mutableStateOf<List<Offset>>(emptyList()) }
    var activeSeed by remember { mutableStateOf(System.nanoTime()) }

    var selectedTool by remember { mutableStateOf(DrawingTool.PEN) }
    var selectedBackdrop by remember { mutableStateOf(DrawingBackdrop.PAPER) }
    var selectedColor by remember { mutableStateOf(ADVANCED_DRAWING_PALETTE.first()) }
    var selectedWidthPx by remember { mutableFloatStateOf(10f) }
    var selectedOpacity by remember { mutableFloatStateOf(1f) }
    var canvasSize by remember { mutableStateOf(IntSize(800, 900)) }
    var caption by remember { mutableStateOf("") }
    var isExporting by remember { mutableIntStateOf(0) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .systemBarsPadding(),
            color = MaterialTheme.colorScheme.background
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 14.dp, vertical = 10.dp)
            ) {
                // Header: Close, Title, Undo, Redo, Clear
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier.testTag("drawing_close_button")
                        ) {
                            Icon(Icons.Default.Close, contentDescription = "Close Drawing Pad")
                        }
                        Column {
                            Text(
                                text = "Studio Canvas",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "To $recipientLabel · ${selectedTool.label}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = {
                                if (strokes.isNotEmpty()) {
                                    val removed = strokes.removeAt(strokes.lastIndex)
                                    redoStack.add(removed)
                                }
                            },
                            enabled = strokes.isNotEmpty() && isExporting == 0,
                            modifier = Modifier.testTag("drawing_undo_button")
                        ) {
                            Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = "Undo")
                        }
                        IconButton(
                            onClick = {
                                if (redoStack.isNotEmpty()) {
                                    val restored = redoStack.removeAt(redoStack.lastIndex)
                                    strokes.add(restored)
                                }
                            },
                            enabled = redoStack.isNotEmpty() && isExporting == 0,
                            modifier = Modifier.testTag("drawing_redo_button")
                        ) {
                            Icon(Icons.AutoMirrored.Filled.Redo, contentDescription = "Redo")
                        }
                        IconButton(
                            onClick = {
                                strokes.clear()
                                redoStack.clear()
                                activePoints = emptyList()
                            },
                            enabled = (strokes.isNotEmpty() || redoStack.isNotEmpty()) && isExporting == 0,
                            modifier = Modifier.testTag("drawing_clear_button")
                        ) {
                            Icon(Icons.Default.DeleteSweep, contentDescription = "Clear Canvas")
                        }
                    }
                }

                // Backdrop Style Row (Paper / Obsidian / Grid / Dots)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Canvas",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = FontWeight.SemiBold
                    )
                    DrawingBackdrop.entries.forEach { bg ->
                        val active = selectedBackdrop == bg
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (active) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(
                                width = 1.dp,
                                color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(32.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    val wasDark = selectedBackdrop.isDark
                                    selectedBackdrop = bg
                                    if (!wasDark && bg.isDark && selectedColor == Color(0xFF14181F)) {
                                        selectedColor = Color(0xFFF8FAFC)
                                    } else if (wasDark && !bg.isDark && selectedColor == Color(0xFFF8FAFC)) {
                                        selectedColor = Color(0xFF14181F)
                                    }
                                }
                                .testTag("drawing_bg_${bg.name.lowercase()}")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = bg.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                    color = if (active) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                // Interactive Studio Canvas
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(22.dp))
                        .background(selectedBackdrop.backgroundColor)
                        .border(
                            width = 1.dp,
                            color = if (selectedBackdrop.isDark) Color.White.copy(alpha = 0.14f) else MaterialTheme.colorScheme.outlineVariant,
                            shape = RoundedCornerShape(22.dp)
                        )
                        .onSizeChanged { canvasSize = it }
                ) {
                    Canvas(
                        modifier = Modifier
                            .fillMaxSize()
                            .pointerInput(selectedTool, selectedColor, selectedWidthPx, selectedOpacity, selectedBackdrop) {
                                detectDragGestures(
                                    onDragStart = { start ->
                                        activeSeed = System.nanoTime()
                                        activePoints = listOf(start, start + Offset(0.5f, 0.5f))
                                    },
                                    onDrag = { change, _ ->
                                        change.consume()
                                        val pt = change.position
                                        activePoints = if (selectedTool.isShape && activePoints.isNotEmpty()) {
                                            listOf(activePoints.first(), pt)
                                        } else {
                                            activePoints + pt
                                        }
                                    },
                                    onDragEnd = {
                                        if (activePoints.isNotEmpty()) {
                                            val resolvedColor = if (selectedTool == DrawingTool.ERASER) {
                                                selectedBackdrop.backgroundColor
                                            } else {
                                                selectedColor
                                            }
                                            strokes.add(
                                                DrawnStroke(
                                                    tool = selectedTool,
                                                    points = activePoints,
                                                    color = resolvedColor,
                                                    widthPx = selectedWidthPx,
                                                    alpha = selectedOpacity,
                                                    seed = activeSeed
                                                )
                                            )
                                            redoStack.clear()
                                            activePoints = emptyList()
                                        }
                                    },
                                    onDragCancel = {
                                        activePoints = emptyList()
                                    }
                                )
                            }
                            .testTag("drawing_canvas")
                    ) {
                        drawBackdropPattern(selectedBackdrop, scale = 1f)

                        val allStrokes = if (activePoints.isNotEmpty()) {
                            val activeColor = if (selectedTool == DrawingTool.ERASER) {
                                selectedBackdrop.backgroundColor
                            } else {
                                selectedColor
                            }
                            strokes + DrawnStroke(
                                tool = selectedTool,
                                points = activePoints,
                                color = activeColor,
                                widthPx = selectedWidthPx,
                                alpha = selectedOpacity,
                                seed = activeSeed
                            )
                        } else {
                            strokes
                        }

                        allStrokes.forEach { stroke ->
                            drawStrokeOnComposeCanvas(stroke, eraserColor = selectedBackdrop.backgroundColor)
                        }
                    }

                    if (strokes.isEmpty() && activePoints.isEmpty()) {
                        Text(
                            text = "Sketch with ${selectedTool.label}...",
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (selectedBackdrop.isDark) Color.White.copy(alpha = 0.42f) else Color(0xFF9CA3AF),
                            modifier = Modifier.align(Alignment.Center)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                // Tool Strip (Pen, Neon, Marker, Spray, Line, Arrow, Rect, Oval, Eraser)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    DrawingTool.entries.forEach { tool ->
                        val active = selectedTool == tool
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier
                                .height(38.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { selectedTool = tool }
                                .testTag("drawing_tool_${tool.name.lowercase()}")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(
                                    imageVector = tool.icon,
                                    contentDescription = tool.label,
                                    tint = if (active) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = tool.label,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                    color = if (active) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                // Color Palette Row
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ADVANCED_DRAWING_PALETTE.forEachIndexed { idx, color ->
                        val isSelected = selectedColor == color && selectedTool != DrawingTool.ERASER
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(color)
                                .border(
                                    width = if (isSelected) 3.dp else 1.dp,
                                    color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                                    shape = CircleShape
                                )
                                .clickable {
                                    selectedColor = color
                                    if (selectedTool == DrawingTool.ERASER) {
                                        selectedTool = DrawingTool.PEN
                                    }
                                }
                                .testTag("drawing_color_$idx")
                        )
                    }
                }

                // Stroke Size & Opacity Controls
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Size ${selectedWidthPx.toInt()}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.width(46.dp)
                    )
                    Slider(
                        value = selectedWidthPx,
                        onValueChange = { selectedWidthPx = it },
                        valueRange = 4f..36f,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("drawing_width_slider")
                    )
                    Text(
                        text = "${(selectedOpacity * 100).toInt()}%",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.width(34.dp)
                    )
                    Slider(
                        value = selectedOpacity,
                        onValueChange = { selectedOpacity = it },
                        valueRange = 0.2f..1f,
                        modifier = Modifier
                            .weight(0.8f)
                            .testTag("drawing_opacity_slider")
                    )
                }

                // Caption & Send Button
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = caption,
                        onValueChange = { if (it.length <= 120) caption = it },
                        placeholder = { Text("Add a caption...") },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("drawing_caption_input")
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        enabled = strokes.isNotEmpty() && isExporting == 0,
                        onClick = {
                            if (strokes.isEmpty()) return@Button
                            isExporting = 1
                            val snapshotStrokes = strokes.toList()
                            val backdropSnapshot = selectedBackdrop
                            val srcW = canvasSize.width.coerceAtLeast(1)
                            val srcH = canvasSize.height.coerceAtLeast(1)
                            scope.launch {
                                val outW = 920
                                val outH = ((outW.toFloat() * srcH) / srcW).toInt().coerceIn(480, 1380)
                                val scaleX = outW.toFloat() / srcW.toFloat()
                                val scaleY = outH.toFloat() / srcH.toFloat()
                                val avgScale = (scaleX + scaleY) / 2f

                                val bmp = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
                                val androidCanvas = AndroidCanvas(bmp)
                                androidCanvas.drawColor(backdropSnapshot.backgroundColor.toArgb())
                                drawBackdropPatternOnAndroidCanvas(
                                    canvas = androidCanvas,
                                    backdrop = backdropSnapshot,
                                    width = outW.toFloat(),
                                    height = outH.toFloat(),
                                    scale = avgScale
                                )

                                snapshotStrokes.forEach { st ->
                                    drawStrokeOnAndroidCanvas(
                                        canvas = androidCanvas,
                                        stroke = st,
                                        eraserColor = backdropSnapshot.backgroundColor,
                                        scaleX = scaleX,
                                        scaleY = scaleY,
                                        avgScale = avgScale
                                    )
                                }

                                val compressed = MediaUtils.compressBitmapToDataUri(bmp, maxDimension = 1024)
                                bmp.recycle()
                                isExporting = 0
                                if (compressed.isSuccess) {
                                    val (dataUri, bytes) = compressed.getOrThrow()
                                    onSendDrawing(dataUri, bytes, caption.trim())
                                } else {
                                    Toast.makeText(
                                        context,
                                        compressed.exceptionOrNull()?.message ?: "Could not render drawing.",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                            }
                        },
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .height(52.dp)
                            .testTag("drawing_send_button")
                    ) {
                        if (isExporting == 1) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = Color.White)
                        } else {
                            Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Send", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }
}

private fun DrawScope.drawBackdropPattern(backdrop: DrawingBackdrop, scale: Float) {
    when (backdrop) {
        DrawingBackdrop.GRID -> {
            val step = 48f * scale
            var x = step
            while (x < size.width) {
                drawLine(backdrop.patternColor.copy(alpha = 0.55f), Offset(x, 0f), Offset(x, size.height), strokeWidth = 1.2f)
                x += step
            }
            var y = step
            while (y < size.height) {
                drawLine(backdrop.patternColor.copy(alpha = 0.55f), Offset(0f, y), Offset(size.width, y), strokeWidth = 1.2f)
                y += step
            }
        }
        DrawingBackdrop.DOTS -> {
            val step = 42f * scale
            var y = step
            while (y < size.height) {
                var x = step
                while (x < size.width) {
                    drawCircle(backdrop.patternColor.copy(alpha = 0.72f), radius = 2.4f * scale, center = Offset(x, y))
                    x += step
                }
                y += step
            }
        }
        else -> Unit
    }
}

private fun drawBackdropPatternOnAndroidCanvas(
    canvas: AndroidCanvas,
    backdrop: DrawingBackdrop,
    width: Float,
    height: Float,
    scale: Float
) {
    val paint = Paint().apply { isAntiAlias = true }
    when (backdrop) {
        DrawingBackdrop.GRID -> {
            paint.color = backdrop.patternColor.copy(alpha = 0.55f).toArgb()
            paint.strokeWidth = 1.2f * scale
            val step = 48f * scale
            var x = step
            while (x < width) {
                canvas.drawLine(x, 0f, x, height, paint)
                x += step
            }
            var y = step
            while (y < height) {
                canvas.drawLine(0f, y, width, y, paint)
                y += step
            }
        }
        DrawingBackdrop.DOTS -> {
            paint.color = backdrop.patternColor.copy(alpha = 0.72f).toArgb()
            paint.style = Paint.Style.FILL
            val step = 42f * scale
            var y = step
            while (y < height) {
                var x = step
                while (x < width) {
                    canvas.drawCircle(x, y, 2.4f * scale, paint)
                    x += step
                }
                y += step
            }
        }
        else -> Unit
    }
}

private fun buildSmoothPath(points: List<Offset>): Path = Path().apply {
    moveTo(points.first().x, points.first().y)
    for (i in 1 until points.size) {
        val prev = points[i - 1]
        val curr = points[i]
        quadraticTo(prev.x, prev.y, (prev.x + curr.x) / 2f, (prev.y + curr.y) / 2f)
    }
}

private fun DrawScope.drawStrokeOnComposeCanvas(stroke: DrawnStroke, eraserColor: Color) {
    if (stroke.points.isEmpty()) return
    val baseColor = if (stroke.tool == DrawingTool.ERASER) eraserColor else stroke.color
    val effectiveAlpha = when (stroke.tool) {
        DrawingTool.HIGHLIGHTER -> min(stroke.alpha, 0.36f)
        DrawingTool.ERASER -> 1f
        else -> stroke.alpha
    }

    when (stroke.tool) {
        DrawingTool.PEN, DrawingTool.ERASER -> {
            drawPath(
                path = buildSmoothPath(stroke.points),
                color = baseColor.copy(alpha = effectiveAlpha),
                style = Stroke(width = stroke.widthPx, cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
        }
        DrawingTool.HIGHLIGHTER -> {
            drawPath(
                path = buildSmoothPath(stroke.points),
                color = baseColor.copy(alpha = effectiveAlpha),
                style = Stroke(width = stroke.widthPx * 2.1f, cap = StrokeCap.Square, join = StrokeJoin.Bevel)
            )
        }
        DrawingTool.GLOW -> {
            val smooth = buildSmoothPath(stroke.points)
            drawPath(
                path = smooth,
                color = baseColor.copy(alpha = 0.20f * effectiveAlpha),
                style = Stroke(width = stroke.widthPx * 2.8f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
            drawPath(
                path = smooth,
                color = baseColor.copy(alpha = 0.45f * effectiveAlpha),
                style = Stroke(width = stroke.widthPx * 1.7f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
            drawPath(
                path = smooth,
                color = Color.White.copy(alpha = 0.88f * effectiveAlpha),
                style = Stroke(width = max(2.5f, stroke.widthPx * 0.55f), cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
        }
        DrawingTool.AIRBRUSH -> {
            val rnd = Random(stroke.seed)
            val spread = stroke.widthPx * 1.8f
            val dotRadius = max(1.4f, stroke.widthPx * 0.14f)
            stroke.points.forEach { pt ->
                repeat(10) {
                    val angle = rnd.nextFloat() * (2f * PI.toFloat())
                    val r = rnd.nextFloat() * spread
                    val dx = pt.x + cos(angle) * r
                    val dy = pt.y + sin(angle) * r
                    drawCircle(
                        color = baseColor.copy(alpha = 0.26f * effectiveAlpha),
                        radius = dotRadius,
                        center = Offset(dx, dy)
                    )
                }
            }
        }
        DrawingTool.LINE -> {
            val start = stroke.points.first()
            val end = stroke.points.last()
            drawLine(
                color = baseColor.copy(alpha = effectiveAlpha),
                start = start,
                end = end,
                strokeWidth = stroke.widthPx,
                cap = StrokeCap.Round
            )
        }
        DrawingTool.ARROW -> {
            val start = stroke.points.first()
            val end = stroke.points.last()
            drawLine(
                color = baseColor.copy(alpha = effectiveAlpha),
                start = start,
                end = end,
                strokeWidth = stroke.widthPx,
                cap = StrokeCap.Round
            )
            val angle = atan2((end.y - start.y).toDouble(), (end.x - start.x).toDouble())
            val headLen = max(24f, stroke.widthPx * 2.8f)
            val barbAngle = Math.toRadians(28.0)
            val p1 = Offset(
                end.x - (headLen * cos(angle - barbAngle)).toFloat(),
                end.y - (headLen * sin(angle - barbAngle)).toFloat()
            )
            val p2 = Offset(
                end.x - (headLen * cos(angle + barbAngle)).toFloat(),
                end.y - (headLen * sin(angle + barbAngle)).toFloat()
            )
            drawLine(baseColor.copy(alpha = effectiveAlpha), end, p1, strokeWidth = stroke.widthPx, cap = StrokeCap.Round)
            drawLine(baseColor.copy(alpha = effectiveAlpha), end, p2, strokeWidth = stroke.widthPx, cap = StrokeCap.Round)
        }
        DrawingTool.RECTANGLE -> {
            val start = stroke.points.first()
            val end = stroke.points.last()
            val left = min(start.x, end.x)
            val top = min(start.y, end.y)
            val w = max(2f, kotlin.math.abs(end.x - start.x))
            val h = max(2f, kotlin.math.abs(end.y - start.y))
            drawRoundRect(
                color = baseColor.copy(alpha = effectiveAlpha),
                topLeft = Offset(left, top),
                size = Size(w, h),
                cornerRadius = CornerRadius(14f, 14f),
                style = Stroke(width = stroke.widthPx, join = StrokeJoin.Round)
            )
        }
        DrawingTool.CIRCLE -> {
            val start = stroke.points.first()
            val end = stroke.points.last()
            val left = min(start.x, end.x)
            val top = min(start.y, end.y)
            val w = max(2f, kotlin.math.abs(end.x - start.x))
            val h = max(2f, kotlin.math.abs(end.y - start.y))
            drawOval(
                color = baseColor.copy(alpha = effectiveAlpha),
                topLeft = Offset(left, top),
                size = Size(w, h),
                style = Stroke(width = stroke.widthPx)
            )
        }
    }
}

private fun drawStrokeOnAndroidCanvas(
    canvas: AndroidCanvas,
    stroke: DrawnStroke,
    eraserColor: Color,
    scaleX: Float,
    scaleY: Float,
    avgScale: Float
) {
    if (stroke.points.isEmpty()) return
    val baseColor = if (stroke.tool == DrawingTool.ERASER) eraserColor else stroke.color
    val effectiveAlpha = when (stroke.tool) {
        DrawingTool.HIGHLIGHTER -> min(stroke.alpha, 0.36f)
        DrawingTool.ERASER -> 1f
        else -> stroke.alpha
    }
    val paint = Paint().apply {
        isAntiAlias = true
        style = Paint.Style.STROKE
        strokeCap = if (stroke.tool == DrawingTool.HIGHLIGHTER) Paint.Cap.SQUARE else Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        color = baseColor.copy(alpha = effectiveAlpha).toArgb()
        strokeWidth = stroke.widthPx * avgScale
    }

    fun buildAndroidPath(): AndroidPath = AndroidPath().apply {
        moveTo(stroke.points.first().x * scaleX, stroke.points.first().y * scaleY)
        for (i in 1 until stroke.points.size) {
            val prev = stroke.points[i - 1]
            val curr = stroke.points[i]
            quadTo(
                prev.x * scaleX,
                prev.y * scaleY,
                ((prev.x + curr.x) / 2f) * scaleX,
                ((prev.y + curr.y) / 2f) * scaleY
            )
        }
    }

    when (stroke.tool) {
        DrawingTool.PEN, DrawingTool.ERASER -> {
            canvas.drawPath(buildAndroidPath(), paint)
        }
        DrawingTool.HIGHLIGHTER -> {
            paint.strokeWidth = stroke.widthPx * 2.1f * avgScale
            canvas.drawPath(buildAndroidPath(), paint)
        }
        DrawingTool.GLOW -> {
            val p = buildAndroidPath()
            val glowPaint = Paint(paint).apply {
                color = baseColor.copy(alpha = 0.65f * effectiveAlpha).toArgb()
                strokeWidth = stroke.widthPx * 2.2f * avgScale
                maskFilter = BlurMaskFilter(max(4f, stroke.widthPx * 1.1f * avgScale), BlurMaskFilter.Blur.NORMAL)
            }
            canvas.drawPath(p, glowPaint)
            val corePaint = Paint(paint).apply {
                color = Color.White.copy(alpha = 0.90f * effectiveAlpha).toArgb()
                strokeWidth = max(2.5f, stroke.widthPx * 0.55f * avgScale)
            }
            canvas.drawPath(p, corePaint)
        }
        DrawingTool.AIRBRUSH -> {
            val rnd = Random(stroke.seed)
            val spread = stroke.widthPx * 1.8f * avgScale
            val dotRadius = max(1.4f, stroke.widthPx * 0.14f * avgScale)
            val sprayPaint = Paint().apply {
                isAntiAlias = true
                style = Paint.Style.FILL
                color = baseColor.copy(alpha = 0.26f * effectiveAlpha).toArgb()
            }
            stroke.points.forEach { pt ->
                val cx = pt.x * scaleX
                val cy = pt.y * scaleY
                repeat(10) {
                    val angle = rnd.nextFloat() * (2f * PI.toFloat())
                    val r = rnd.nextFloat() * spread
                    canvas.drawCircle(cx + cos(angle) * r, cy + sin(angle) * r, dotRadius, sprayPaint)
                }
            }
        }
        DrawingTool.LINE -> {
            val start = stroke.points.first()
            val end = stroke.points.last()
            canvas.drawLine(start.x * scaleX, start.y * scaleY, end.x * scaleX, end.y * scaleY, paint)
        }
        DrawingTool.ARROW -> {
            val sx = stroke.points.first().x * scaleX
            val sy = stroke.points.first().y * scaleY
            val ex = stroke.points.last().x * scaleX
            val ey = stroke.points.last().y * scaleY
            canvas.drawLine(sx, sy, ex, ey, paint)
            val angle = atan2((ey - sy).toDouble(), (ex - sx).toDouble())
            val headLen = max(24f, stroke.widthPx * 2.8f) * avgScale
            val barbAngle = Math.toRadians(28.0)
            canvas.drawLine(
                ex, ey,
                ex - (headLen * cos(angle - barbAngle)).toFloat(),
                ey - (headLen * sin(angle - barbAngle)).toFloat(),
                paint
            )
            canvas.drawLine(
                ex, ey,
                ex - (headLen * cos(angle + barbAngle)).toFloat(),
                ey - (headLen * sin(angle + barbAngle)).toFloat(),
                paint
            )
        }
        DrawingTool.RECTANGLE -> {
            val s = stroke.points.first()
            val e = stroke.points.last()
            val rect = RectF(
                min(s.x, e.x) * scaleX,
                min(s.y, e.y) * scaleY,
                max(s.x, e.x) * scaleX,
                max(s.y, e.y) * scaleY
            )
            canvas.drawRoundRect(rect, 14f * avgScale, 14f * avgScale, paint)
        }
        DrawingTool.CIRCLE -> {
            val s = stroke.points.first()
            val e = stroke.points.last()
            val rect = RectF(
                min(s.x, e.x) * scaleX,
                min(s.y, e.y) * scaleY,
                max(s.x, e.x) * scaleX,
                max(s.y, e.y) * scaleY
            )
            canvas.drawOval(rect, paint)
        }
    }
}
