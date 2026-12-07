package ru.quasaris.characternexus.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.produceState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import ru.quasaris.characternexus.ui.outerShadow
import ru.quasaris.characternexus.ui.theme.LocalAppThemeMode
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import coil3.request.crossfade
import ru.quasaris.characternexus.backend.ImageManager
import ru.quasaris.characternexus.backend.getNextLevelThreshold
import ru.quasaris.characternexus.backend.getPreviousLevelThreshold
import ru.quasaris.characternexus.model.*
import ru.quasaris.characternexus.platformFileSystem
import ru.quasaris.characternexus.ui.util.FolderColors
import androidx.compose.foundation.isSystemInDarkTheme

@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
fun CharacterCard(
    character: CharacterSummary,
    isSelected: Boolean,
    modifier: Modifier = Modifier,
    useOldAvatarStyle: Boolean = false,
    folderColorArgb: Int? = null,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val isDark = isSystemInDarkTheme()

    val adaptedFolderColor = remember(folderColorArgb, isDark) {
        FolderColors.getThemeAdaptedColor(folderColorArgb, isDark)
    }

    val imageBytes by produceState<ByteArray?>(initialValue = null, character.imageData, character.uuid) {
        value = kotlinx.coroutines.withContext(ru.quasaris.characternexus.ioDispatcher) {
            val imageData = character.imageData ?: ""
            if (imageData.isNotEmpty() && imageData.length < 100) {
                val thumb = ImageManager.getThumbnailFile(imageData, character.uuid)
                val targetPath = if (platformFileSystem.exists(thumb)) thumb else {
                    val portrait = ImageManager.getPortraitFile(imageData, character.uuid)
                    if (platformFileSystem.exists(portrait)) portrait else null
                }
                if (targetPath != null) {
                    try {
                        platformFileSystem.read(targetPath) { readByteArray() }
                    } catch (_: Exception) { null }
                } else null
            } else null
        }
    }

    val imageExists = imageBytes != null

    val themeMode = LocalAppThemeMode.current
    val isBlack = themeMode == AppThemeMode.OFF
    val isWhite = themeMode == AppThemeMode.WHITE

    val cardColor = when {
        isBlack -> Color.Black
        isWhite -> Color.White
        isSelected -> colorScheme.primaryContainer
        else -> adaptedFolderColor?.let { FolderColors.getCardContainerColor(it, isDark) } ?: colorScheme.surfaceContainerLow
    }
    
    val progressBarColor = when {
        isBlack -> Color.White.copy(alpha = 0.2f)
        isWhite -> Color.Black.copy(alpha = 0.2f)
        else -> adaptedFolderColor?.let { FolderColors.getProgressBarColor(it, isDark) } ?: colorScheme.primary.copy(alpha = 0.2f)
    }

    val levelStr = character.level.filter { it.isDigit() }.ifEmpty { "1" }
    val expStr = character.experience.filter { it.isDigit() }.ifEmpty { "0" }
    
    val exp = expStr.toLongOrNull() ?: 0L
    val prevThreshold = getPreviousLevelThreshold(levelStr).toLongOrNull() ?: 0L
    val nextThreshold = getNextLevelThreshold(levelStr).toLongOrNull() ?: 300L

    val progress = if (nextThreshold > prevThreshold) {
        ((exp - prevThreshold).toFloat() / (nextThreshold - prevThreshold).toFloat()).coerceIn(0f, 1f)
    } else 1f

    val currentHp = character.currentHp.toIntOrNull() ?: 0
    val maxHp = character.maxHp.toIntOrNull() ?: 1
    val tempHp = character.tempHp.toIntOrNull() ?: 0

    val baseHpColor = if (maxHp > 0 && currentHp.toFloat() / maxHp.toFloat() > 0.5f) {
        Color(0xFF4CAF50) // Green
    } else {
        Color(0xFFF44336) // Red
    }
    
    val hpColor = when {
        isBlack -> Color.White
        isWhite -> Color.Black
        else -> lerp(baseHpColor, colorScheme.onSurfaceVariant, 0.5f)
    }

    Card(
        modifier = modifier.fillMaxWidth()
            .outerShadow(RoundedCornerShape(16.dp), blur = if (isSelected) 4.dp else 2.dp),
        shape = RoundedCornerShape(16.dp),
        border = when {
            isBlack -> BorderStroke(1.dp, Color.White.copy(alpha = 0.4f))
            isWhite -> BorderStroke(1.dp, Color.Black.copy(alpha = 0.3f))
            isSelected -> BorderStroke(2.dp, colorScheme.primary)
            else -> null
        },
        colors = CardDefaults.cardColors(
            containerColor = cardColor
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .drawBehind {
                    val startPointPx = if (useOldAvatarStyle) 0f else {
                        val avatarSizeDp = 90.dp
                        val avatarOffsetDp = (-18).dp
                        (avatarOffsetDp + avatarSizeDp / 2).toPx()
                    }
                    drawRect(
                        color = progressBarColor,
                        topLeft = androidx.compose.ui.geometry.Offset(startPointPx, 0f),
                        size = Size((size.width - startPointPx) * progress, size.height)
                    )
                }
                .combinedClickable(
                    onClick = onClick,
                    onLongClick = onLongClick
                )
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(80.dp)
                    .padding(if (useOldAvatarStyle) 12.dp else 0.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (useOldAvatarStyle) {
                    Box(
                        modifier = Modifier
                            .requiredSize(60.dp)
                            .clip(CircleShape)
                            .background(colorScheme.surface),
                        contentAlignment = Alignment.Center
                    ) {
                        if (imageExists) {
                            AsyncImage(
                                model = ImageRequest.Builder(LocalPlatformContext.current)
                                    .data(imageBytes)
                                    .memoryCacheKey("${character.uuid}_${character.imageData}")
                                    .crossfade(true)
                                    .build(),
                                contentDescription = "Иконка",
                                modifier = Modifier.fillMaxSize(),
                                contentScale = ContentScale.Crop
                            )
                        } else {
                            Icon(
                                Icons.Default.Person,
                                null,
                                modifier = Modifier.size(28.dp),
                                tint = colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = character.name.ifEmpty { "Без имени" },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = colorScheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        FlowRow(
                            verticalArrangement = Arrangement.Center,
                            horizontalArrangement = Arrangement.Start
                        ) {
                            Text(
                                text = "Уровень ${character.level}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = colorScheme.onSurfaceVariant
                            )
                            
                            character.characterClass.split(" • ").forEach { part ->
                                if (part.isNotBlank()) {
                                    Text(
                                        text = " • $part",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = colorScheme.onSurfaceVariant
                                    )
                                }
                            }

                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = " • $currentHp/$maxHp",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = hpColor
                                )
                                if (tempHp > 0) {
                                    Text(
                                        text = " (+$tempHp)",
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isBlack) Color.White else if (isWhite) Color.Black else Color(0xFF64B5F6)
                                    )
                                }
                            }
                        }
                    }
                } else {
                    val avatarSize = 90.dp
                    val avatarOffset = (-18).dp
                    val amplifiedSize = 90.dp
                    val imageOffset = 7.dp

                    Box(
                        modifier = Modifier
                            .requiredSize(avatarSize)
                            .offset(x = avatarOffset)
                            .clip(CircleShape)
                            .background(colorScheme.surface),
                        contentAlignment = Alignment.Center
                    ) {
                        if (imageExists) {
                            AsyncImage(
                                model = ImageRequest.Builder(LocalPlatformContext.current)
                                    .data(imageBytes)
                                    .memoryCacheKey("${character.uuid}_${character.imageData}")
                                    .crossfade(true)
                                    .build(),
                                contentDescription = "Иконка",
                                modifier = Modifier
                                    .requiredSize(amplifiedSize)
                                    .offset(x = imageOffset),
                                contentScale = ContentScale.Crop
                            )
                        } else {
                            Icon(
                                Icons.Default.Person,
                                null,
                                modifier = Modifier.size(40.dp),
                                tint = colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(vertical = 4.dp)
                            .padding(end = 12.dp)
                            .offset(x = (-8).dp),
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text(
                            text = character.name.ifEmpty { "Без имени" },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = colorScheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        FlowRow(
                            verticalArrangement = Arrangement.Center,
                            horizontalArrangement = Arrangement.Start
                        ) {
                            Text(
                                text = "Уровень ${character.level}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = colorScheme.onSurfaceVariant
                            )

                            character.characterClass.split(" • ").forEach { part ->
                                if (part.isNotBlank()) {
                                    Text(
                                        text = " • $part",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = colorScheme.onSurfaceVariant
                                    )
                                }
                            }

                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = " • $currentHp/$maxHp",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = hpColor
                                )
                                if (tempHp > 0) {
                                    Text(
                                        text = " (+$tempHp)",
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isBlack) Color.White else if (isWhite) Color.Black else Color(0xFF64B5F6)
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
