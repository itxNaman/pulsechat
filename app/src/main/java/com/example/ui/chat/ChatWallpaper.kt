package com.example.ui.chat

import android.graphics.BitmapFactory
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Wallpaper
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.prefs.ChatWallpaper
import com.example.ui.theme.CircadianAmbientLayer
import com.example.ui.theme.LocalAmbientUiSettings
import java.io.File

@Composable
fun ChatWallpaperBackdrop(
    wallpaper: ChatWallpaper,
    customWallpaperPath: String,
    isDarkTheme: Boolean,
    modifier: Modifier = Modifier
) {
    val customBitmap = remember(wallpaper, customWallpaperPath) {
        if (wallpaper == ChatWallpaper.CUSTOM_PHOTO && customWallpaperPath.isNotBlank()) {
            val file = File(customWallpaperPath)
            if (file.exists()) {
                runCatching { BitmapFactory.decodeFile(file.absolutePath) }.getOrNull()
            } else null
        } else {
            null
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        when {
            wallpaper == ChatWallpaper.CUSTOM_PHOTO && customBitmap != null -> {
                Image(
                    bitmap = customBitmap.asImageBitmap(),
                    contentDescription = "Chat background wallpaper",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            if (isDarkTheme) Color.Black.copy(alpha = 0.48f)
                            else Color.White.copy(alpha = 0.34f)
                        )
                )
            }

            wallpaper == ChatWallpaper.AURORA_MINT -> {
                val colors = if (isDarkTheme) {
                    listOf(Color(0xFF061614), Color(0xFF0A2422), Color(0xFF09131F))
                } else {
                    listOf(Color(0xFFE7FAF2), Color(0xFFE5F4FE), Color(0xFFF3F8FB))
                }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Brush.verticalGradient(colors))
                )
                Canvas(modifier = Modifier.fillMaxSize()) {
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                if (isDarkTheme) Color(0x3310E3A2) else Color(0x2800B37E),
                                Color.Transparent
                            ),
                            center = Offset(size.width * 0.85f, size.height * 0.18f),
                            radius = size.minDimension * 0.65f
                        )
                    )
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                if (isDarkTheme) Color(0x2B38BDF8) else Color(0x220284C7),
                                Color.Transparent
                            ),
                            center = Offset(size.width * 0.15f, size.height * 0.82f),
                            radius = size.minDimension * 0.7f
                        )
                    )
                }
            }

            wallpaper == ChatWallpaper.MIDNIGHT_COSMOS -> {
                val colors = if (isDarkTheme) {
                    listOf(Color(0xFF060916), Color(0xFF101631), Color(0xFF1A1230))
                } else {
                    listOf(Color(0xFFECEEFE), Color(0xFFE5EBFC), Color(0xFFF4ECFB))
                }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Brush.linearGradient(colors))
                )
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val starColor = if (isDarkTheme) Color.White.copy(alpha = 0.14f) else Color(0xFF4F46E5).copy(alpha = 0.10f)
                    val coords = listOf(
                        0.14f to 0.12f, 0.78f to 0.09f, 0.36f to 0.28f,
                        0.88f to 0.38f, 0.22f to 0.54f, 0.64f to 0.66f,
                        0.12f to 0.82f, 0.82f to 0.86f, 0.48f to 0.91f
                    )
                    coords.forEachIndexed { idx, (fx, fy) ->
                        drawCircle(
                            color = starColor,
                            radius = if (idx % 2 == 0) 3.5f else 2f,
                            center = Offset(size.width * fx, size.height * fy)
                        )
                    }
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                if (isDarkTheme) Color(0x2B818CF8) else Color(0x206366F1),
                                Color.Transparent
                            ),
                            center = Offset(size.width * 0.5f, size.height * 0.45f),
                            radius = size.minDimension * 0.72f
                        )
                    )
                }
            }

            wallpaper == ChatWallpaper.WARM_SAND -> {
                val colors = if (isDarkTheme) {
                    listOf(Color(0xFF17120E), Color(0xFF211A14), Color(0xFF141110))
                } else {
                    listOf(Color(0xFFFCF7F0), Color(0xFFF6ECE0), Color(0xFFFAF3EB))
                }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Brush.verticalGradient(colors))
                )
                Canvas(modifier = Modifier.fillMaxSize()) {
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                if (isDarkTheme) Color(0x2AF59E0B) else Color(0x22D97706),
                                Color.Transparent
                            ),
                            center = Offset(size.width * 0.75f, size.height * 0.25f),
                            radius = size.minDimension * 0.6f
                        )
                    )
                }
            }

            wallpaper == ChatWallpaper.BOTANICAL_GRID -> {
                val bg = if (isDarkTheme) Color(0xFF0A1116) else Color(0xFFF2F7F5)
                val lineColor = if (isDarkTheme) Color.White.copy(alpha = 0.045f) else Color(0xFF0F766E).copy(alpha = 0.06f)
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(bg)
                )
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val step = 76f
                    var x = 0f
                    while (x <= size.width) {
                        drawLine(
                            color = lineColor,
                            start = Offset(x, 0f),
                            end = Offset(x, size.height),
                            strokeWidth = 1f
                        )
                        x += step
                    }
                    var y = 0f
                    while (y <= size.height) {
                        drawLine(
                            color = lineColor,
                            start = Offset(0f, y),
                            end = Offset(size.width, y),
                            strokeWidth = 1f
                        )
                        y += step
                    }
                    drawCircle(
                        color = lineColor,
                        radius = size.minDimension * 0.36f,
                        center = Offset(size.width * 0.5f, size.height * 0.45f),
                        style = Stroke(width = 1.5f)
                    )
                }
            }

            else -> {
                val ambientUi = LocalAmbientUiSettings.current
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.background)
                ) {
                    CircadianAmbientLayer(
                        mood = ambientUi.circadianMood,
                        intensity = 0.9f,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatWallpaperPickerSheet(
    selectedWallpaper: ChatWallpaper,
    customWallpaperPath: String,
    isDarkTheme: Boolean,
    onSelectPreset: (ChatWallpaper) -> Unit,
    onPickCustomPhoto: () -> Unit,
    onResetDefault: () -> Unit,
    onDismiss: () -> Unit
) {
    val presetChoices = remember {
        listOf(
            ChatWallpaper.DEFAULT,
            ChatWallpaper.AURORA_MINT,
            ChatWallpaper.MIDNIGHT_COSMOS,
            ChatWallpaper.WARM_SAND,
            ChatWallpaper.BOTANICAL_GRID
        )
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
                .testTag("chat_wallpaper_sheet"),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.Wallpaper,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Chat Wallpaper",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Ambient backdrop for all conversations",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(vertical = 4.dp)
            ) {
                items(presetChoices, key = { it.key }) { preset ->
                    val isSelected = selectedWallpaper == preset
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .width(84.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .clickable { onSelectPreset(preset) }
                            .testTag("wallpaper_card_${preset.key}")
                    ) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            border = BorderStroke(
                                width = if (isSelected) 2.5.dp else 1.dp,
                                color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(106.dp)
                        ) {
                            Box {
                                ChatWallpaperBackdrop(
                                    wallpaper = preset,
                                    customWallpaperPath = customWallpaperPath,
                                    isDarkTheme = isDarkTheme,
                                    modifier = Modifier.fillMaxSize()
                                )
                                if (isSelected) {
                                    Surface(
                                        shape = CircleShape,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .padding(6.dp)
                                            .size(22.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = Icons.Default.Check,
                                                contentDescription = "Selected",
                                                tint = MaterialTheme.colorScheme.onPrimary,
                                                modifier = Modifier.size(14.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = preset.label,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onResetDefault,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("wallpaper_reset_button")
                ) {
                    Icon(Icons.Default.RestartAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Reset")
                }
                Button(
                    onClick = onPickCustomPhoto,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1.5f)
                        .height(48.dp)
                        .testTag("wallpaper_pick_photo_button")
                ) {
                    Icon(Icons.Default.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Choose Photo")
                }
            }
        }
    }
}
