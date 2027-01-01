package com.example.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.RotateLeft
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Brightness6
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Flip
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.NightlightRound
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.VerticalAlignCenter
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.FileItemEntity
import com.example.engine.DeviceStorageVolume
import com.example.engine.EditorFilter
import com.example.engine.EditorTextPosition
import com.example.engine.EditorTool
import com.example.engine.FileStorageEngine
import com.example.engine.ImageEditState
import com.example.engine.JarIconExtractor
import com.example.engine.MediaMetadataCache
import com.example.engine.NokiaImageEditor
import com.example.engine.S40Settings
import com.example.model.S40ThemePreset
import com.example.model.S40Wallpaper
import com.example.ui.theme.S40Mono
import com.example.viewmodel.MediaUiState
import com.example.viewmodel.S40ViewModel
import java.io.File
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
private fun rememberJarIcon(resourceKey: String): ImageBitmap? {
    val bmp by produceState<ImageBitmap?>(initialValue = null, resourceKey) {
        value = if (FileStorageEngine.isRealFilePath(resourceKey) &&
            resourceKey.endsWith(".jar", ignoreCase = true)
        ) {
            withContext(Dispatchers.IO) {
                JarIconExtractor.getIcon(resourceKey)?.asImageBitmap()
            }
        } else null
    }
    return bmp
}

@Composable
internal fun rememberRealThumbnail(resourceKey: String, reqSize: Int = 260): ImageBitmap? {
    val bmp by produceState<ImageBitmap?>(initialValue = null, resourceKey, reqSize) {
        value = if (FileStorageEngine.isRealFilePath(resourceKey)) {
            withContext(Dispatchers.IO) {
                FileStorageEngine.decodeSampledBitmap(resourceKey, reqSize, reqSize)?.asImageBitmap()
            }
        } else null
    }
    return bmp
}


sealed interface FileManagerHomeRow {
    data class StorageDrive(
        val storageId: String,
        val label: String,
        val isRemovable: Boolean
    ) : FileManagerHomeRow

    data class FolderRow(
        val folderKey: String,
        val label: String,
        val isCustom: Boolean
    ) : FileManagerHomeRow
}

fun buildFileManagerHomeRows(
    context: android.content.Context,
    effectiveStorage: String,
    sdCard: DeviceStorageVolume?
): List<FileManagerHomeRow> {
    val drives = buildList {
        add(FileManagerHomeRow.StorageDrive("Phone", "Phone memory", isRemovable = false))
        if (sdCard != null) {
            add(FileManagerHomeRow.StorageDrive("MemoryCard", sdCard.label, isRemovable = true))
        }
    }
    val customFolders = FileStorageEngine.listCustomFolders(context, effectiveStorage)
    val folderRows = listOf(
        FileManagerHomeRow.FolderRow("Images", "Images", isCustom = false),
        FileManagerHomeRow.FolderRow("Videos", "Videos", isCustom = false),
        FileManagerHomeRow.FolderRow("Music", "Music files", isCustom = false),
        FileManagerHomeRow.FolderRow("Recordings", "Recordings", isCustom = false),
        FileManagerHomeRow.FolderRow("Apps", "Apps & games", isCustom = false),
        FileManagerHomeRow.FolderRow("Others", "Others", isCustom = false)
    ) + customFolders.map { name ->
        FileManagerHomeRow.FolderRow(name, name, isCustom = true)
    }
    return drives + folderRows
}


@Composable
fun FileDetailScreen(
    file: FileItemEntity?,
    settings: S40Settings,
    viewerZoom: Float,
    viewerRotation: Float,
    viewerPanX: Float,
    viewerPanY: Float,
    photoIndexLabel: String
) {
    if (file == null) {
        Box(
            Modifier.fillMaxSize().background(Color.Black),
            contentAlignment = Alignment.Center
        ) {
            Text("File not found", fontSize = 12.sp, color = Color.LightGray)
        }
        return
    }
    val isImage = file.folder == "Images" || file.folder == "Graphics" || file.folder == "Themes" ||
        file.mimeType.startsWith("image/")
    val realBmp = if (isImage) rememberRealThumbnail(file.resourceKey, 1080) else null

    Column(modifier = Modifier.fillMaxSize().background(if (isImage) Color(0xFF06070A) else settings.theme.screenBg)) {
        if (isImage) {
            // Full-bleed Photo Viewer with keypad Zoom (1x-4x), Pan, and Rotate
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .clipToBounds()
                    .background(Color(0xFF050608)),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            scaleX = viewerZoom
                            scaleY = viewerZoom
                            rotationZ = viewerRotation
                            translationX = viewerPanX
                            translationY = viewerPanY
                        },
                    contentAlignment = Alignment.Center
                ) {
                    when {
                        realBmp != null -> Image(
                            bitmap = realBmp,
                            contentDescription = file.name,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize()
                        )
                        file.resourceKey.isNotEmpty() &&
                            file.resourceKey != "camera_vga_black" &&
                            !FileStorageEngine.isRealFilePath(file.resourceKey) -> {
                            val wall = S40Wallpaper.fromId(file.resourceKey)
                            Image(
                                painter = painterResource(id = wall.drawableRes),
                                contentDescription = file.name,
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                        else -> Box(
                            modifier = Modifier
                                .fillMaxWidth(0.9f)
                                .height(220.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(
                                    Brush.radialGradient(listOf(Color(0xFF1A1F29), Color(0xFF080A0E)))
                                )
                                .border(0.8.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(8.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.CameraAlt,
                                    contentDescription = null,
                                    tint = Color.White.copy(alpha = 0.35f),
                                    modifier = Modifier.size(34.dp)
                                )
                                Text(
                                    text = file.name,
                                    fontFamily = S40Mono,
                                    fontSize = 11.sp,
                                    color = Color.White.copy(alpha = 0.85f)
                                )
                            }
                        }
                    }
                }

                // Minimal floating top badges
                Row(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (photoIndexLabel.isNotEmpty()) {
                        Text(
                            text = photoIndexLabel,
                            fontFamily = S40Mono,
                            fontSize = 11.sp,
                            color = Color.White,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(Color.Black.copy(alpha = 0.58f))
                                .padding(horizontal = 7.dp, vertical = 3.dp)
                        )
                    } else Spacer(Modifier.width(1.dp))

                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (viewerRotation != 0f) {
                            Text(
                                text = "${viewerRotation.toInt()}°",
                                fontFamily = S40Mono,
                                fontSize = 11.sp,
                                color = settings.theme.highlightTop,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(Color.Black.copy(alpha = 0.58f))
                                    .padding(horizontal = 6.dp, vertical = 3.dp)
                            )
                        }
                        if (viewerZoom > 1.0f) {
                            Text(
                                text = String.format(Locale.US, "%.1f×", viewerZoom),
                                fontFamily = S40Mono,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF69F0AE),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(Color.Black.copy(alpha = 0.58f))
                                    .padding(horizontal = 7.dp, vertical = 3.dp)
                            )
                        }
                    }
                }
            }

            // Slim bottom caption
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF0C0F14))
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = file.name,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = FileStorageEngine.formatSize(file.sizeKb),
                    fontFamily = S40Mono,
                    fontSize = 11.sp,
                    color = Color.LightGray
                )
            }
        } else {
            // Non-image file viewer (shows real JAR manifest or text content)
            val realFile = remember(file.resourceKey) {
                if (FileStorageEngine.isRealFilePath(file.resourceKey)) File(file.resourceKey.removePrefix("file://")) else null
            }
            val textContent = remember(file) {
                when {
                    file.name.endsWith(".jar", true) && realFile?.exists() == true -> {
                        val info = FileStorageEngine.parseJarFile(realFile)
                        "Name: ${info.name}\nVendor: ${info.vendor}\nVersion: ${info.version}\nProfile: ${info.profile}\nFiles in JAR: ${info.entryCount}\n\n${info.rawManifest}"
                    }
                    realFile?.exists() == true && (file.mimeType.startsWith("text/") || file.name.endsWith(".txt", true) || file.name.endsWith(".jad", true)) -> {
                        try { realFile.readText().take(4000) } catch (_: Exception) { file.contentText }
                    }
                    else -> file.contentText
                }
            }
            val isJava = file.name.endsWith(".jar", true) || file.name.endsWith(".jad", true)
            val jarIcon = if (file.name.endsWith(".jar", true)) rememberJarIcon(file.resourceKey) else null
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (isJava) {
                            Box(
                                modifier = Modifier
                                    .size(46.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Color.White),
                                contentAlignment = Alignment.Center
                            ) {
                                if (jarIcon != null) {
                                    Image(
                                        bitmap = jarIcon,
                                        contentDescription = file.name,
                                        contentScale = ContentScale.Fit,
                                        modifier = Modifier.fillMaxSize().padding(4.dp)
                                    )
                                } else {
                                    com.example.ui.components.JavaCupIcon(
                                        showCardBackground = true,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
                            }
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(file.name, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = settings.theme.textPrimary)
                            Text(
                                "${FileStorageEngine.folderDisplayName(file.folder)} • ${FileStorageEngine.formatSize(file.sizeKb)}",
                                fontSize = 11.sp,
                                fontFamily = S40Mono,
                                color = settings.theme.textSecondary
                            )
                        }
                    }
                }
                if (textContent.isNotEmpty()) {
                    item {
                        Text(
                            textContent,
                            fontSize = 11.5.sp,
                            fontFamily = if (file.name.endsWith(".jar", true)) S40Mono else null,
                            color = settings.theme.textPrimary
                        )
                    }
                }
            }
        }
    }
}

/**
 * Classic Nokia Series 40 Image Editor with live preview for Rotate 90°, Flip H, Flip V,
 * outlined overlay text, text color, text position, and saving an edited JPEG copy.
 */
@Composable
fun ImageEditorScreen(
    file: FileItemEntity?,
    editState: ImageEditState,
    settings: S40Settings,
    onSelectTool: (Int) -> Unit,
    onApplyTool: (Int) -> Unit
) {
    if (file == null) {
        Box(
            Modifier.fillMaxSize().background(Color(0xFF06070A)),
            contentAlignment = Alignment.Center
        ) {
            Text("Image not found", fontSize = 12.sp, color = Color.LightGray)
        }
        return
    }

    val realBmp = rememberRealThumbnail(file.resourceKey, 1080)
    val tools = EditorTool.entries
    val safeToolIdx = editState.activeToolIndex.coerceIn(0, tools.lastIndex)
    val toolRowState = rememberLazyListState()
    LaunchedEffect(safeToolIdx) {
        toolRowState.animateScrollToItem(safeToolIdx)
    }

    val badgeParts = buildList {
        if (editState.rotationDeg != 0) add("${editState.rotationDeg}°")
        if (editState.flipH) add("H")
        if (editState.flipV) add("V")
        if (editState.filter != EditorFilter.NORMAL) add(editState.filter.label)
        if (editState.brightness != 0) {
            val b = if (editState.brightness > 0) "+${editState.brightness}" else "${editState.brightness}"
            add("B:$b")
        }
        if (editState.overlayText.isNotBlank()) add("TXT")
    }
    val statusBadge = if (editState.isSaving) "Saving..." else badgeParts.joinToString(" • ").ifEmpty { "Original" }
    val liveColorFilter = remember(editState.filter, editState.brightness) {
        NokiaImageEditor.colorMatrixArrayFor(editState.filter, editState.brightness)?.let {
            ColorFilter.colorMatrix(ColorMatrix(it))
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF06070A))
    ) {
        // Slim top status strip aligned with active Nokia theme
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(settings.theme.headerBgBottom.copy(alpha = 0.28f))
                .border(0.6.dp, settings.theme.dividerColor.copy(alpha = 0.35f))
                .padding(horizontal = 10.dp, vertical = 5.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = file.name,
                fontSize = 11.5.sp,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = statusBadge,
                fontFamily = S40Mono,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = if (editState.hasChanges) Color(0xFF69F0AE) else settings.theme.highlightTop
            )
        }

        // Live preview canvas (scales dynamically on arbitrary rotation so 90°/270°/±15° never clip!)
        BoxWithConstraints(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .clipToBounds()
                .background(Color(0xFF050608))
                .padding(8.dp),
            contentAlignment = Alignment.Center
        ) {
            val rad = editState.rotationDeg.toDouble() * PI / 180.0
            val absCos = abs(cos(rad)).toFloat()
            val absSin = abs(sin(rad)).toFloat()
            val boxW = maxWidth.value.coerceAtLeast(1f)
            val boxH = maxHeight.value.coerceAtLeast(1f)
            val srcAspect = if (realBmp != null && realBmp.height > 0) {
                realBmp.width.toFloat() / realBmp.height.toFloat()
            } else 1f
            val baseScaleFit = if (boxW / boxH > srcAspect) {
                val h = boxH
                val w = h * srcAspect
                w to h
            } else {
                val w = boxW
                val h = w / srcAspect
                w to h
            }
            val rotW = baseScaleFit.first * absCos + baseScaleFit.second * absSin
            val rotH = baseScaleFit.first * absSin + baseScaleFit.second * absCos
            val fitScale = min(boxW / rotW.coerceAtLeast(1f), boxH / rotH.coerceAtLeast(1f)).coerceAtMost(1f)

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = if (editState.flipH) -1f else 1f
                        scaleY = if (editState.flipV) -1f else 1f
                    },
                contentAlignment = Alignment.Center
            ) {
                val imgModifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = fitScale
                        scaleY = fitScale
                        rotationZ = editState.rotationDeg.toFloat()
                    }
                when {
                    realBmp != null -> Image(
                        bitmap = realBmp,
                        contentDescription = file.name,
                        contentScale = ContentScale.Fit,
                        colorFilter = liveColorFilter,
                        modifier = imgModifier
                    )
                    file.resourceKey.isNotEmpty() &&
                        file.resourceKey != "camera_vga_black" &&
                        !FileStorageEngine.isRealFilePath(file.resourceKey) -> {
                        val wall = S40Wallpaper.fromId(file.resourceKey)
                        Image(
                            painter = painterResource(id = wall.drawableRes),
                            contentDescription = file.name,
                            contentScale = ContentScale.Fit,
                            colorFilter = liveColorFilter,
                            modifier = imgModifier
                        )
                    }
                    else -> Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Image,
                            contentDescription = null,
                            tint = Color.White.copy(alpha = 0.4f),
                            modifier = Modifier.size(34.dp)
                        )
                        Text(
                            text = "Preview unavailable",
                            fontSize = 11.sp,
                            color = Color.LightGray
                        )
                    }
                }
            }

            if (editState.overlayText.isNotBlank()) {
                val textAlignPos = when (editState.textPosition) {
                    EditorTextPosition.TOP -> Alignment.TopCenter
                    EditorTextPosition.CENTER -> Alignment.Center
                    EditorTextPosition.BOTTOM -> Alignment.BottomCenter
                }
                Text(
                    text = editState.overlayText,
                    style = TextStyle(
                        color = Color(editState.textColor.argb),
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                        shadow = Shadow(
                            color = Color(editState.textColor.outlineArgb),
                            offset = Offset(1.5f, 1.5f),
                            blurRadius = 3f
                        )
                    ),
                    modifier = Modifier
                        .align(textAlignPos)
                        .padding(horizontal = 14.dp, vertical = 12.dp)
                )
            }
        }

        // Bottom Nokia-style tool strip with D-pad selection and 48dp touch targets
        LazyRow(
            state = toolRowState,
            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xFF10141C))
        ) {
            itemsIndexed(tools) { idx, tool ->
                val selected = idx == safeToolIdx
                val icon = when (tool) {
                    EditorTool.ROTATE_LEFT -> Icons.AutoMirrored.Filled.RotateLeft
                    EditorTool.ROTATE_RIGHT -> Icons.AutoMirrored.Filled.RotateRight
                    EditorTool.ROTATE_180 -> Icons.Filled.Sync
                    EditorTool.FLIP_H -> Icons.Filled.Flip
                    EditorTool.FLIP_V -> Icons.Filled.SwapVert
                    EditorTool.FILTER -> Icons.Filled.AutoFixHigh
                    EditorTool.BRIGHT -> Icons.Filled.Brightness6
                    EditorTool.TEXT -> Icons.Filled.TextFields
                    EditorTool.COLOR -> Icons.Filled.Palette
                    EditorTool.POS -> Icons.Filled.VerticalAlignCenter
                    EditorTool.SAVE -> Icons.Filled.Save
                }
                Column(
                    modifier = Modifier
                        .defaultMinSize(minWidth = 52.dp, minHeight = 48.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(
                            if (selected) settings.theme.accent.copy(alpha = 0.92f)
                            else Color.White.copy(alpha = 0.08f)
                        )
                        .border(
                            width = if (selected) 1.5.dp else 0.dp,
                            color = if (selected) Color.White else Color.Transparent,
                            shape = RoundedCornerShape(8.dp)
                        )
                        .clickable {
                            onSelectTool(idx)
                            onApplyTool(idx)
                        }
                        .padding(horizontal = 8.dp, vertical = 5.dp)
                        .testTag("editor_tool_${tool.name.lowercase(Locale.US)}"),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = tool.label,
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = tool.shortLabel,
                        fontSize = 9.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        color = Color.White,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

/**
 * Classic Nokia Series 40 Gallery Slideshow with smooth fade transitions,
 * animated slide timer bar, Play/Pause, speed control, and shuffle.
 */
@Composable
fun SlideshowScreen(
    images: List<FileItemEntity>,
    state: com.example.viewmodel.SlideshowState,
    settings: S40Settings,
    onAdvanceNext: () -> Unit,
    onTogglePlay: () -> Unit
) {
    if (images.isEmpty()) {
        Box(
            Modifier.fillMaxSize().background(Color(0xFF050608)),
            contentAlignment = Alignment.Center
        ) {
            Text("No photos for slideshow", fontSize = 12.sp, color = Color.LightGray)
        }
        return
    }

    val safeIdx = state.currentIndex.coerceIn(0, images.lastIndex)
    val currentFile = images[safeIdx]
    val progress = remember { Animatable(0f) }

    LaunchedEffect(state.isPlaying, safeIdx, state.intervalSec, images.size) {
        if (!state.isPlaying || images.size <= 1) {
            progress.snapTo(if (images.size <= 1) 1f else progress.value)
            return@LaunchedEffect
        }
        progress.snapTo(0f)
        progress.animateTo(
            targetValue = 1f,
            animationSpec = tween(
                durationMillis = (state.intervalSec.coerceAtLeast(1) * 1000),
                easing = LinearEasing
            )
        )
        onAdvanceNext()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF050608))
    ) {
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .clipToBounds()
                .clickable(onClick = onTogglePlay)
                .testTag("slideshow_canvas"),
            contentAlignment = Alignment.Center
        ) {
            AnimatedContent(
                targetState = currentFile,
                transitionSpec = {
                    fadeIn(tween(420)) togetherWith fadeOut(tween(420))
                },
                label = "slideshow_fade"
            ) { item ->
                val realBmp = rememberRealThumbnail(item.resourceKey, 1080)
                when {
                    realBmp != null -> Image(
                        bitmap = realBmp,
                        contentDescription = item.name,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize()
                    )
                    item.resourceKey.isNotEmpty() &&
                        item.resourceKey != "camera_vga_black" &&
                        !FileStorageEngine.isRealFilePath(item.resourceKey) -> {
                        val wall = S40Wallpaper.fromId(item.resourceKey)
                        Image(
                            painter = painterResource(id = wall.drawableRes),
                            contentDescription = item.name,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    else -> Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Image,
                            contentDescription = null,
                            tint = Color.White.copy(alpha = 0.4f),
                            modifier = Modifier.size(34.dp)
                        )
                        Text(item.name, fontSize = 11.sp, color = Color.LightGray)
                    }
                }
            }

            // Top floating badges
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${safeIdx + 1}/${images.size}",
                    fontFamily = S40Mono,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color.Black.copy(alpha = 0.62f))
                        .padding(horizontal = 7.dp, vertical = 3.dp)
                )
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    if (state.shuffle) {
                        Text(
                            text = "SHUF",
                            fontFamily = S40Mono,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFFFFD54F),
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(Color.Black.copy(alpha = 0.62f))
                                .padding(horizontal = 6.dp, vertical = 3.dp)
                        )
                    }
                    Text(
                        text = "${state.intervalSec}s",
                        fontFamily = S40Mono,
                        fontSize = 11.sp,
                        color = settings.theme.highlightTop,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color.Black.copy(alpha = 0.62f))
                            .padding(horizontal = 6.dp, vertical = 3.dp)
                    )
                    Text(
                        text = if (state.isPlaying) "PLAY" else "PAUSE",
                        fontFamily = S40Mono,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (state.isPlaying) Color(0xFF69F0AE) else Color(0xFFFFAB91),
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color.Black.copy(alpha = 0.62f))
                            .padding(horizontal = 6.dp, vertical = 3.dp)
                    )
                }
            }
        }

        // Slide timer bar
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(2.5.dp)
                .background(Color.White.copy(alpha = 0.14f))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(progress.value.coerceIn(0f, 1f))
                    .fillMaxHeight()
                    .background(settings.theme.accent)
            )
        }

        // Slim bottom caption
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xFF0C0F14))
                .padding(horizontal = 10.dp, vertical = 5.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = currentFile.name,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Medium,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = FileStorageEngine.formatSize(currentFile.sizeKb),
                fontFamily = S40Mono,
                fontSize = 11.sp,
                color = Color.LightGray
            )
        }
    }
}


@Composable
fun CameraViewfinderScreen(
    isVideo: Boolean,
    media: MediaUiState,
    showGrid: Boolean = false,
    theme: S40ThemePreset = S40ThemePreset.NOKIA_BLUE,
    hasCameraPermission: Boolean = true,
    hasHardwareCamera: Boolean = true,
    useFrontCamera: Boolean = false,
    torchEnabled: Boolean = false,
    captureTrigger: Int = 0,
    videoToggleTrigger: Int = 0,
    onRecordingStateChanged: (Boolean) -> Unit = {},
    onPhotoCaptured: (java.io.File) -> Unit = {},
    onVideoSaved: (java.io.File) -> Unit = {},
    onCameraError: (String) -> Unit = {},
    onLaunchCapture: () -> Unit = {},
    onCameraClosed: () -> Unit = {}
) {
    if (!hasHardwareCamera) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFF0A0E14))
                .padding(20.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "No camera hardware detected on this device",
                color = Color.White.copy(alpha = 0.85f),
                fontSize = 13.sp,
                textAlign = TextAlign.Center
            )
        }
        return
    }
    if (!hasCameraPermission) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFF0A0E14))
                .padding(20.dp)
                .testTag("camera_permission_prompt"),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = Icons.Filled.CameraAlt,
                contentDescription = "Camera permission denied",
                tint = theme.highlightTop,
                modifier = Modifier.size(40.dp)
            )
            Spacer(Modifier.height(10.dp))
            Text(
                text = "Camera permission denied",
                color = Color.White,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = if (isVideo) "Press Record to allow Camera." else "Press Capture to allow Camera.",
                color = Color.White.copy(alpha = 0.72f),
                fontSize = 11.5.sp,
                textAlign = TextAlign.Center
            )
        }
        return
    }

    val flashAlpha = remember { Animatable(0f) }
    LaunchedEffect(media.cameraFlashTick) {
        if (media.cameraFlashTick > 0) {
            flashAlpha.snapTo(0.92f)
            flashAlpha.animateTo(0f, tween(220))
        }
    }

    val effectTint = when (media.cameraFilter) {
        "Greyscale" -> Color(0x44808080)
        "Sepia" -> Color(0x337A4B1E)
        "Negative" -> Color(0x283050FF)
        else -> Color.Transparent
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .clipToBounds()
            .background(Color.Black)
    ) {
        NokiaOsCameraPreview(
            isVideo = isVideo,
            useFrontCamera = useFrontCamera,
            zoomRatio = media.cameraZoom,
            torchEnabled = torchEnabled,
            nightMode = media.cameraNightMode,
            cameraQuality = media.cameraQuality,
            cameraFilter = media.cameraFilter,
            captureTrigger = captureTrigger,
            videoToggleTrigger = videoToggleTrigger,
            onRecordingStateChanged = onRecordingStateChanged,
            onPhotoCaptured = onPhotoCaptured,
            onVideoSaved = onVideoSaved,
            onCameraError = onCameraError,
            onCameraClosed = onCameraClosed,
            modifier = Modifier.fillMaxSize()
        )
        // Subtle color-effect tint
        if (effectTint != Color.Transparent) {
            Box(Modifier.fillMaxSize().background(effectTint))
        }

        // Authentic Nokia 112 VGA viewfinder frame brackets + center crosshair
        Canvas(modifier = Modifier.fillMaxSize()) {
            val padX = 24f
            val padTop = 58f
            val padBot = 58f
            val w = size.width - padX * 2f
            val h = size.height - padTop - padBot
            val corner = 24f
            val stroke = 2.4f
            val frameCol = if (media.videoRecording) Color(0xFFFF5252) else Color.White.copy(alpha = 0.65f)

            // Top-left bracket
            drawLine(frameCol, Offset(padX, padTop), Offset(padX + corner, padTop), stroke, StrokeCap.Round)
            drawLine(frameCol, Offset(padX, padTop), Offset(padX, padTop + corner), stroke, StrokeCap.Round)
            // Top-right bracket
            drawLine(frameCol, Offset(padX + w, padTop), Offset(padX + w - corner, padTop), stroke, StrokeCap.Round)
            drawLine(frameCol, Offset(padX + w, padTop), Offset(padX + w, padTop + corner), stroke, StrokeCap.Round)
            // Bottom-left bracket
            drawLine(frameCol, Offset(padX, padTop + h), Offset(padX + corner, padTop + h), stroke, StrokeCap.Round)
            drawLine(frameCol, Offset(padX, padTop + h), Offset(padX, padTop + h - corner), stroke, StrokeCap.Round)
            // Bottom-right bracket
            drawLine(frameCol, Offset(padX + w, padTop + h), Offset(padX + w - corner, padTop + h), stroke, StrokeCap.Round)
            drawLine(frameCol, Offset(padX + w, padTop + h), Offset(padX + w, padTop + h - corner), stroke, StrokeCap.Round)

            // Optional classic Nokia 3x3 rule-of-thirds viewfinder grid
            if (showGrid && !isVideo) {
                val shadowCol = Color.Black.copy(alpha = 0.35f)
                val gridCol = Color.White.copy(alpha = 0.55f)
                val x1 = padX + w / 3f
                val x2 = padX + w * 2f / 3f
                val y1 = padTop + h / 3f
                val y2 = padTop + h * 2f / 3f
                listOf(x1, x2).forEach { gx ->
                    drawLine(shadowCol, Offset(gx, padTop), Offset(gx, padTop + h), 2.4f)
                    drawLine(gridCol, Offset(gx, padTop), Offset(gx, padTop + h), 1.0f)
                }
                listOf(y1, y2).forEach { gy ->
                    drawLine(shadowCol, Offset(padX, gy), Offset(padX + w, gy), 2.4f)
                    drawLine(gridCol, Offset(padX, gy), Offset(padX + w, gy), 1.0f)
                }
            }

            // Center crosshair scaled subtly with zoom
            val c = Offset(size.width / 2f, padTop + h / 2f)
            val arm = 14f + (media.cameraZoom - 1f) * 4f
            drawLine(Color.White.copy(alpha = 0.55f), Offset(c.x - arm, c.y), Offset(c.x + arm, c.y), 1.6f)
            drawLine(Color.White.copy(alpha = 0.55f), Offset(c.x, c.y - arm), Offset(c.x, c.y + arm), 1.6f)
        }

        // Top camera status badges (VGA, quality, effect, night mode, self-timer)
        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .background(Color.Black.copy(alpha = 0.55f))
                .padding(horizontal = 10.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = if (isVideo) {
                        if (media.videoRecording) "● REC ${S40ViewModel.formatDuration(media.videoSeconds)}"
                        else "VIDEO • MP4"
                    } else {
                        val sizeShort = media.cameraSize.substringBefore(" ")
                        "$sizeShort • ${media.cameraQuality}"
                    },
                    fontFamily = S40Mono,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (media.videoRecording) Color(0xFFFF5252) else Color.White
                )
                if (useFrontCamera) {
                    Text(
                        text = "FRONT",
                        fontFamily = S40Mono,
                        fontSize = 8.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF80CBC4)
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                if (!isVideo && media.cameraFilter != "Normal") {
                    Text(
                        text = media.cameraFilter.take(4).uppercase(),
                        fontFamily = S40Mono,
                        fontSize = 9.sp,
                        color = Color(0xFFFFD54F)
                    )
                }
                if (media.cameraNightMode) {
                    Icon(Icons.Filled.NightlightRound, contentDescription = "Night mode", tint = theme.highlightTop, modifier = Modifier.size(14.dp))
                }
                if (!isVideo && media.cameraTimerSec > 0) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        Icon(Icons.Filled.Timer, contentDescription = "Timer", tint = Color(0xFF69F0AE), modifier = Modifier.size(13.dp))
                        Text("${media.cameraTimerSec}s", fontFamily = S40Mono, fontSize = 9.sp, color = Color(0xFF69F0AE))
                    }
                }
            }
        }

        // Right-side vertical 4x digital zoom gauge (authentic Nokia 112)
        if (!isVideo) {
            Column(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text("4×", fontFamily = S40Mono, fontSize = 8.5.sp, color = Color.White.copy(alpha = 0.7f))
                Box(
                    modifier = Modifier
                        .width(6.dp)
                        .height(92.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(Color.White.copy(alpha = 0.22f))
                ) {
                    val frac = ((media.cameraZoom - 1f) / 3f).coerceIn(0f, 1f)
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .fillMaxHeight(frac.coerceAtLeast(0.08f))
                            .clip(RoundedCornerShape(3.dp))
                            .background(theme.accent)
                    )
                }
                Text(
                    text = String.format(Locale.US, "%.1f×", media.cameraZoom),
                    fontFamily = S40Mono,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    color = theme.highlightTop
                )
            }
        }

        // Self-timer countdown overlay
        if (media.cameraCountdown > 0) {
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(72.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.72f))
                    .border(2.dp, Color(0xFF69F0AE), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "${media.cameraCountdown}",
                    fontFamily = S40Mono,
                    fontSize = 32.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
            }
        } else {
            Text(
                text = if (isVideo) "MP4" else "WB: ${media.cameraWhiteBalance}",
                fontSize = 9.5.sp,
                color = Color.White.copy(alpha = 0.45f),
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 14.dp)
            )
        }

        // Shutter flash overlay
        if (flashAlpha.value > 0.01f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.White.copy(alpha = flashAlpha.value))
            )
        }
    }
}

@Composable
fun GalleryGridScreen(
    items: List<FileItemEntity>,
    selectedIndex: Int,
    settings: S40Settings,
    onSelectIndex: (Int) -> Unit,
    onActivateIndex: (Int) -> Unit
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val gridState = rememberLazyGridState()
    val safeIdx = if (items.isEmpty()) 0 else selectedIndex.coerceIn(0, items.lastIndex)

    LaunchedEffect(safeIdx, items.size) {
        if (items.isNotEmpty()) {
            val vis = gridState.layoutInfo.visibleItemsInfo
            val fullyVis = vis.any { it.index == safeIdx }
            if (!fullyVis) {
                gridState.animateScrollToItem(safeIdx)
            }
        }
    }

    if (items.isEmpty()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(settings.theme.screenBg)
                .padding(16.dp)
                .testTag("gallery_grid_empty"),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Image,
                    contentDescription = "No photos or videos",
                    tint = settings.theme.textSecondary,
                    modifier = Modifier.size(36.dp)
                )
                Text(
                    text = "No photos or videos",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = settings.theme.textSecondary,
                    textAlign = TextAlign.Center
                )
            }
        }
        return
    }

    LazyVerticalGrid(
        columns = GridCells.Fixed(3),
        state = gridState,
        contentPadding = PaddingValues(6.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier
            .fillMaxSize()
            .background(settings.theme.screenBg)
            .testTag("gallery_grid")
    ) {
        itemsIndexed(items, key = { idx, item -> "${item.id}_$idx" }) { idx, item ->
            val isSelected = idx == safeIdx
            val isVideo = FileStorageEngine.isVideoFile(item.name, item.mimeType, item.folder)
            val thumbBmp by produceState<ImageBitmap?>(
                initialValue = MediaMetadataCache.peekBitmap(
                    if (isVideo) "vid:${item.resourceKey}" else "img:${item.resourceKey}"
                )?.asImageBitmap(),
                item.id,
                item.resourceKey,
                isVideo
            ) {
                if (item.resourceKey.isNotEmpty() && item.resourceKey != "camera_vga_black") {
                    value = if (isVideo) {
                        MediaMetadataCache.getOrLoadVideoInfo(context, item.resourceKey).second?.asImageBitmap()
                    } else {
                        MediaMetadataCache.getOrLoadImageThumbnail(context, item.resourceKey)?.asImageBitmap()
                    }
                }
            }
            val shape = RoundedCornerShape(10.dp)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .minimumInteractiveComponentSize()
                    .clip(shape)
                    .background(if (isSelected) settings.theme.accent.copy(alpha = 0.14f) else settings.theme.headerBgBottom.copy(alpha = 0.08f))
                    .border(
                        width = if (isSelected) 2.5.dp else 1.dp,
                        color = if (isSelected) settings.theme.accent else settings.theme.dividerColor.copy(alpha = 0.45f),
                        shape = shape
                    )
                    .clickable {
                        if (isSelected) {
                            onActivateIndex(idx)
                        } else {
                            onSelectIndex(idx)
                        }
                    }
                    .testTag("gallery_grid_item_$idx"),
                contentAlignment = Alignment.Center
            ) {
                val presetWp = if (!isVideo && !FileStorageEngine.isRealFilePath(item.resourceKey) && item.resourceKey.startsWith("wp:")) {
                    S40Wallpaper.fromId(item.resourceKey)
                } else null
                when {
                    thumbBmp != null -> {
                        Image(
                            bitmap = thumbBmp!!,
                            contentDescription = item.name,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    presetWp != null -> {
                        Image(
                            painter = painterResource(id = presetWp.drawableRes),
                            contentDescription = item.name,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    else -> {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                            modifier = Modifier.padding(4.dp)
                        ) {
                            Icon(
                                imageVector = if (isVideo) Icons.Filled.PlayArrow else Icons.Filled.Image,
                                contentDescription = item.name,
                                tint = settings.theme.accent,
                                modifier = Modifier.size(22.dp)
                            )
                            Text(
                                text = item.name.substringBeforeLast('.'),
                                fontSize = 9.sp,
                                color = settings.theme.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
                if (isVideo) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .size(26.dp)
                            .clip(CircleShape)
                            .background(Color(0xA80F172A)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.PlayArrow,
                            contentDescription = "Video",
                            tint = Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
                if (isSelected) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .background(Color(0x9E0F172A))
                            .padding(horizontal = 4.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = item.name,
                            fontSize = 8.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }
    }
}


