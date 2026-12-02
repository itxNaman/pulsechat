package com.example.ui.chat

import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Paint
import android.graphics.Path as AndroidPath
import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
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

private data class DrawnStroke(
    val points: List<Offset>,
    val color: Color,
    val widthPx: Float
)

private val DRAWING_PALETTE = listOf(
    Color(0xFF14181F), // Ink Black
    Color(0xFF0E7C66), // Pulse Emerald
    Color(0xFF2563EB), // Cobalt Blue
    Color(0xFFDC2626), // Crimson
    Color(0xFFF59E0B), // Amber
    Color(0xFF7C3AED), // Violet
    Color(0xFFEC4899), // Rose Pink
    Color(0xFFFCFBF7)  // Eraser (Paper)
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
    var activePoints by remember { mutableStateOf<List<Offset>>(emptyList()) }
    var selectedColor by remember { mutableStateOf(DRAWING_PALETTE.first()) }
    var selectedWidthPx by remember { mutableFloatStateOf(10f) }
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
                    .padding(14.dp)
            ) {
                // Header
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
                                text = "Freehand Sketch",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Sending to $recipientLabel",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = {
                                if (strokes.isNotEmpty()) strokes.removeAt(strokes.lastIndex)
                            },
                            enabled = strokes.isNotEmpty() && isExporting == 0,
                            modifier = Modifier.testTag("drawing_undo_button")
                        ) {
                            Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = "Undo Stroke")
                        }
                        IconButton(
                            onClick = {
                                strokes.clear()
                                activePoints = emptyList()
                            },
                            enabled = strokes.isNotEmpty() && isExporting == 0,
                            modifier = Modifier.testTag("drawing_clear_button")
                        ) {
                            Icon(Icons.Default.DeleteSweep, contentDescription = "Clear Canvas")
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                // Interactive Freehand Canvas
                val paperBg = Color(0xFFFCFBF7)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(22.dp))
                        .background(paperBg)
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(22.dp))
                        .onSizeChanged { canvasSize = it }
                ) {
                    Canvas(
                        modifier = Modifier
                            .fillMaxSize()
                            .pointerInput(selectedColor, selectedWidthPx) {
                                detectDragGestures(
                                    onDragStart = { start ->
                                        activePoints = listOf(start, start + Offset(0.5f, 0.5f))
                                    },
                                    onDrag = { change, _ ->
                                        change.consume()
                                        val pt = change.position
                                        activePoints = activePoints + pt
                                    },
                                    onDragEnd = {
                                        if (activePoints.isNotEmpty()) {
                                            strokes.add(
                                                DrawnStroke(
                                                    points = activePoints,
                                                    color = selectedColor,
                                                    widthPx = selectedWidthPx
                                                )
                                            )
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
                        val allStrokes = if (activePoints.isNotEmpty()) {
                            strokes + DrawnStroke(activePoints, selectedColor, selectedWidthPx)
                        } else {
                            strokes
                        }

                        allStrokes.forEach { stroke ->
                            if (stroke.points.isNotEmpty()) {
                                val path = Path().apply {
                                    moveTo(stroke.points.first().x, stroke.points.first().y)
                                    for (i in 1 until stroke.points.size) {
                                        val prev = stroke.points[i - 1]
                                        val curr = stroke.points[i]
                                        quadraticTo(
                                            prev.x,
                                            prev.y,
                                            (prev.x + curr.x) / 2f,
                                            (prev.y + curr.y) / 2f
                                        )
                                    }
                                }
                                drawPath(
                                    path = path,
                                    color = stroke.color,
                                    style = Stroke(
                                        width = stroke.widthPx,
                                        cap = StrokeCap.Round,
                                        join = StrokeJoin.Round
                                    )
                                )
                            }
                        }
                    }

                    if (strokes.isEmpty() && activePoints.isEmpty()) {
                        Text(
                            text = "Draw freely with your finger...",
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color(0xFF9CA3AF),
                            modifier = Modifier.align(Alignment.Center)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Colors & Stroke Weights
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        DRAWING_PALETTE.forEachIndexed { idx, color ->
                            val isSelected = selectedColor == color
                            Box(
                                modifier = Modifier
                                    .size(30.dp)
                                    .clip(CircleShape)
                                    .background(color)
                                    .border(
                                        width = if (isSelected) 3.dp else 1.dp,
                                        color = if (isSelected) MaterialTheme.colorScheme.primary else Color.LightGray,
                                        shape = CircleShape
                                    )
                                    .clickable { selectedColor = color }
                                    .testTag("drawing_color_$idx")
                            )
                        }
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        listOf(5f to 8, 10f to 13, 18f to 18).forEach { (strokeW, dotDp) ->
                            val active = selectedWidthPx == strokeW
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (active) MaterialTheme.colorScheme.primaryContainer
                                        else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                                    )
                                    .clickable { selectedWidthPx = strokeW },
                                contentAlignment = Alignment.Center
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(dotDp.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.onSurface)
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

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
                            val srcW = canvasSize.width.coerceAtLeast(1)
                            val srcH = canvasSize.height.coerceAtLeast(1)
                            scope.launch {
                                val outW = 860
                                val outH = ((outW.toFloat() * srcH) / srcW).toInt().coerceIn(480, 1280)
                                val scaleX = outW.toFloat() / srcW.toFloat()
                                val scaleY = outH.toFloat() / srcH.toFloat()

                                val bmp = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
                                val androidCanvas = AndroidCanvas(bmp)
                                androidCanvas.drawColor(paperBg.toArgb())

                                val paint = Paint().apply {
                                    isAntiAlias = true
                                    style = Paint.Style.STROKE
                                    strokeCap = Paint.Cap.ROUND
                                    strokeJoin = Paint.Join.ROUND
                                }

                                snapshotStrokes.forEach { st ->
                                    if (st.points.isNotEmpty()) {
                                        paint.color = st.color.toArgb()
                                        paint.strokeWidth = st.widthPx * ((scaleX + scaleY) / 2f)
                                        val p = AndroidPath()
                                        p.moveTo(st.points.first().x * scaleX, st.points.first().y * scaleY)
                                        for (i in 1 until st.points.size) {
                                            val prev = st.points[i - 1]
                                            val curr = st.points[i]
                                            p.quadTo(
                                                prev.x * scaleX,
                                                prev.y * scaleY,
                                                ((prev.x + curr.x) / 2f) * scaleX,
                                                ((prev.y + curr.y) / 2f) * scaleY
                                            )
                                        }
                                        androidCanvas.drawPath(p, paint)
                                    }
                                }

                                val compressed = MediaUtils.compressBitmapToDataUri(bmp, maxDimension = 960)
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
