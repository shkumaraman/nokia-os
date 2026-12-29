package com.example.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.NightlightRound
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.FileItemEntity
import com.example.engine.S40Settings
import com.example.model.S40Screen
import com.example.model.S40Wallpaper
import com.example.ui.S40ListRow
import com.example.ui.ensureVisibleGridItem
import com.example.ui.ensureVisibleItem
import com.example.ui.theme.S40Mono
import com.example.viewmodel.MediaUiState
import com.example.viewmodel.S40ViewModel
import java.util.Locale
import kotlin.math.abs
import kotlin.math.sin

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed as gridItemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.Coffee
import androidx.compose.material.icons.filled.Flip
import androidx.compose.material.icons.filled.InsertDriveFile
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.RotateLeft
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.SdStorage
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.VerticalAlignCenter
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import com.example.engine.EditorTextPosition
import com.example.engine.EditorTool
import com.example.engine.ImageEditState
import com.example.engine.FileStorageEngine
import com.example.engine.JarIconExtractor
import com.example.engine.S40SystemActions
import com.example.viewmodel.FileSortMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date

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

/**
 * Modern visual Photo & Video Gallery (3-column real thumbnail grid controlled via D-pad).
 */
@Composable
fun GalleryHomeScreen(
    files: List<FileItemEntity>,
    settings: S40Settings,
    selectedIndex: Int,
    onSelect: (Int) -> Unit = {},
    onOpenFile: (FileItemEntity) -> Unit = {}
) {
    val mediaItems = remember(files) {
        files.filter { it.folder == "Images" || it.folder == "Videos" || it.folder == "Graphics" }
    }
    val safeIdx = if (mediaItems.isEmpty()) 0 else selectedIndex.coerceIn(0, mediaItems.lastIndex)
    val gridState = rememberLazyGridState()
    LaunchedEffect(safeIdx, mediaItems.size) {
        if (mediaItems.isNotEmpty()) gridState.ensureVisibleGridItem(safeIdx, columns = 3)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(settings.theme.screenBg)
    ) {
        // Minimal modern Gallery title strip (no heavy legacy header bar)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(34.dp)
                .padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Gallery",
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = settings.theme.textPrimary
            )
            Text(
                text = "${mediaItems.size}",
                fontFamily = S40Mono,
                fontSize = 11.sp,
                color = settings.theme.textSecondary
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(0.7.dp)
                .background(settings.theme.dividerColor)
        )

        if (mediaItems.isEmpty()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(58.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(settings.theme.accent.copy(alpha = 0.12f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.PhotoLibrary,
                            contentDescription = null,
                            tint = settings.theme.accent,
                            modifier = Modifier.size(30.dp)
                        )
                    }
                    Text(
                        text = "No photos",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = settings.theme.textPrimary
                    )
                }
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                state = gridState,
                contentPadding = PaddingValues(3.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
                horizontalArrangement = Arrangement.spacedBy(3.dp),
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                gridItemsIndexed(mediaItems) { idx, item ->
                    val isSel = idx == safeIdx
                    val isVideo = item.folder == "Videos" || item.mimeType.startsWith("video/")
                    val thumb = if (!isVideo) rememberRealThumbnail(item.resourceKey, 240) else null
                    Box(
                        modifier = Modifier
                            .aspectRatio(1f)
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color(0xFF151921))
                            .border(
                                width = if (isSel) 2.5.dp else 0.dp,
                                color = if (isSel) settings.theme.accent else Color.Transparent,
                                shape = RoundedCornerShape(6.dp)
                            )
                            .clickable {
                                onSelect(idx)
                                onOpenFile(item)
                            }
                    ) {
                        when {
                            thumb != null -> Image(
                                bitmap = thumb,
                                contentDescription = item.name,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                            !isVideo && item.resourceKey.isNotEmpty() &&
                                item.resourceKey != "camera_vga_black" &&
                                !FileStorageEngine.isRealFilePath(item.resourceKey) -> {
                                val wall = S40Wallpaper.fromId(item.resourceKey)
                                Image(
                                    painter = painterResource(id = wall.drawableRes),
                                    contentDescription = item.name,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                            else -> Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(
                                        Brush.verticalGradient(
                                            listOf(Color(0xFF1F2633), Color(0xFF0E1117))
                                        )
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = if (isVideo) Icons.Filled.Videocam else Icons.Filled.Image,
                                    contentDescription = null,
                                    tint = Color.White.copy(alpha = 0.55f),
                                    modifier = Modifier.size(26.dp)
                                )
                            }
                        }

                        if (isVideo) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(4.dp)
                                    .size(20.dp)
                                    .clip(CircleShape)
                                    .background(Color.Black.copy(alpha = 0.65f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.PlayArrow,
                                    contentDescription = "Video",
                                    tint = Color.White,
                                    modifier = Modifier.size(13.dp)
                                )
                            }
                        }
                        if (isSel) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(settings.theme.accent.copy(alpha = 0.14f))
                            )
                        }
                    }
                }
            }

            // Focused item slim footer bar
            val cur = mediaItems[safeIdx]
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(settings.theme.screenBg)
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = cur.name,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    color = settings.theme.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = FileStorageEngine.formatSize(cur.sizeKb),
                    fontFamily = S40Mono,
                    fontSize = 10.sp,
                    color = settings.theme.textSecondary
                )
            }
        }
    }
}

/**
 * Dedicated Real File Manager root (`Phone memory` folders backed by real app-private storage).
 */
@Composable
fun FileManagerHomeScreen(
    files: List<FileItemEntity>,
    settings: S40Settings,
    selectedIndex: Int,
    onSelect: (Int) -> Unit = {},
    onOpenFolder: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val folders = remember {
        listOf(
            Triple("Images", "Images", Icons.Filled.Image),
            Triple("Videos", "Videos", Icons.Filled.Videocam),
            Triple("Music", "Music files", Icons.Filled.MusicNote),
            Triple("Recordings", "Recordings", Icons.Filled.Mic),
            Triple("Apps", "Apps & .jar", Icons.Filled.Archive),
            Triple("Others", "Others", Icons.Filled.Folder)
        )
    }
    val safeIdx = selectedIndex.coerceIn(0, folders.lastIndex)
    val listState = rememberLazyListState()
    LaunchedEffect(safeIdx) { listState.ensureVisibleItem(safeIdx) }

    val usedKb = remember(files) {
        val diskBytes = FileStorageEngine.totalUsedBytes(context)
        val fromDisk = (diskBytes / 1024L).toInt()
        if (fromDisk > 0) fromDisk else files.sumOf { it.sizeKb }
    }
    val deviceStats = remember { S40SystemActions.readDeviceStorageStats() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(settings.theme.screenBg)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(settings.theme.accent.copy(alpha = 0.08f))
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.SdStorage,
                        contentDescription = null,
                        tint = settings.theme.accent,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = "Phone memory",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = settings.theme.textPrimary
                    )
                }
                Text(
                    text = if (deviceStats.freeBytes > 0L) {
                        "${S40SystemActions.formatBytes(deviceStats.freeBytes)} free"
                    } else {
                        "${FileStorageEngine.formatSize(usedKb)} used"
                    },
                    fontFamily = S40Mono,
                    fontSize = 10.sp,
                    color = settings.theme.textSecondary
                )
            }
            if (deviceStats.totalBytes > 0L) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(settings.theme.dividerColor.copy(alpha = 0.7f))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(deviceStats.usedFraction.coerceAtLeast(0.03f))
                            .clip(RoundedCornerShape(2.dp))
                            .background(settings.theme.accent)
                    )
                }
            }
        }
        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            itemsIndexed(folders) { idx, (key, label, icon) ->
                val count = files.count { it.folder == key }
                val isSel = idx == safeIdx
                S40ListRow(
                    title = label,
                    trailing = "$count",
                    selected = isSel,
                    theme = settings.theme,
                    fontScale = settings.fontScale,
                    onClick = {
                        onSelect(idx)
                        onOpenFolder(key)
                    },
                    leading = {
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(
                                    if (isSel) Color.White.copy(alpha = 0.22f)
                                    else settings.theme.accent.copy(alpha = 0.14f)
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = icon,
                                contentDescription = null,
                                tint = if (isSel) Color.White else settings.theme.accent,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                )
            }
        }
    }
}

@Composable
fun FileManagerFolderScreen(
    folder: String,
    files: List<FileItemEntity>,
    settings: S40Settings,
    selectedIndex: Int,
    sortMode: FileSortMode = FileSortMode.DATE,
    searchQuery: String = "",
    onSelect: (Int) -> Unit = {},
    onOpenFile: (FileItemEntity) -> Unit = {}
) {
    val list = remember(files, folder, sortMode, searchQuery) {
        val filtered = files.filter { f ->
            f.folder == folder &&
                (searchQuery.isBlank() || f.name.contains(searchQuery, ignoreCase = true))
        }
        when (sortMode) {
            FileSortMode.NAME -> filtered.sortedBy { it.name.lowercase(Locale.US) }
            FileSortMode.SIZE -> filtered.sortedByDescending { it.sizeKb }
            FileSortMode.DATE -> filtered.sortedByDescending { it.createdAt }
        }
    }
    val safeIdx = if (list.isEmpty()) 0 else selectedIndex.coerceIn(0, list.lastIndex)
    val listState = rememberLazyListState()
    LaunchedEffect(safeIdx, list.size) {
        if (list.isNotEmpty()) listState.ensureVisibleItem(safeIdx)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(settings.theme.screenBg)
    ) {
        // Classic Nokia sort & filter status strip
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(settings.theme.dividerColor.copy(alpha = 0.35f))
                .padding(horizontal = 12.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (searchQuery.isNotBlank()) "Filter: \"$searchQuery\"" else "${list.size} items",
                fontSize = 10.sp,
                fontWeight = FontWeight.Medium,
                color = settings.theme.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = "Sort: ${sortMode.label}",
                fontFamily = S40Mono,
                fontSize = 9.5.sp,
                color = settings.theme.accent
            )
        }
        if (list.isEmpty()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(20.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = if (folder == "Apps") Icons.Filled.Coffee else Icons.Filled.Folder,
                        contentDescription = null,
                        tint = settings.theme.textSecondary.copy(alpha = 0.45f),
                        modifier = Modifier.size(36.dp)
                    )
                    Text(
                        text = if (searchQuery.isNotBlank()) "No matching files" else "Empty",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = settings.theme.textPrimary
                    )
                }
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                itemsIndexed(list) { idx, f ->
                    val isSel = idx == safeIdx
                    val isJar = f.name.endsWith(".jar", ignoreCase = true)
                    val isJad = f.name.endsWith(".jad", ignoreCase = true)
                    val isJava = isJar || isJad
                    val isImg = f.folder == "Images" || f.folder == "Graphics" || f.mimeType.startsWith("image/")
                    val jarIcon = if (isJar) rememberJarIcon(f.resourceKey) else null
                    val imgThumb = if (isImg) rememberRealThumbnail(f.resourceKey, 96) else null
                    val dateStr = remember(f.createdAt) {
                        SimpleDateFormat("dd MMM", Locale.US).format(Date(f.createdAt))
                    }
                    S40ListRow(
                        title = f.name,
                        subtitle = "${FileStorageEngine.formatSize(f.sizeKb)} • $dateStr",
                        trailing = when {
                            isJar -> "JAR"
                            isJad -> "JAD"
                            else -> ""
                        },
                        selected = isSel,
                        theme = settings.theme,
                        fontScale = settings.fontScale,
                        onClick = {
                            onSelect(idx)
                            onOpenFile(f)
                        },
                        leading = {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(
                                        when {
                                            jarIcon != null || imgThumb != null -> Color.Black.copy(alpha = 0.08f)
                                            isSel -> Color.White.copy(alpha = 0.22f)
                                            isJava -> Color(0xFFD97706).copy(alpha = 0.16f)
                                            f.folder == "Music" -> Color(0xFF8B5CF6).copy(alpha = 0.15f)
                                            f.folder == "Videos" -> Color(0xFFEC4899).copy(alpha = 0.15f)
                                            f.folder == "Recordings" -> Color(0xFFEF4444).copy(alpha = 0.15f)
                                            else -> settings.theme.accent.copy(alpha = 0.14f)
                                        }
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                when {
                                    jarIcon != null -> Image(
                                        bitmap = jarIcon,
                                        contentDescription = f.name,
                                        contentScale = ContentScale.Fit,
                                        modifier = Modifier.fillMaxSize().padding(2.dp).clip(RoundedCornerShape(6.dp))
                                    )
                                    imgThumb != null -> Image(
                                        bitmap = imgThumb,
                                        contentDescription = f.name,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                    else -> Icon(
                                        imageVector = when {
                                            isJava -> Icons.Filled.Coffee
                                            isImg -> Icons.Filled.Image
                                            f.folder == "Videos" -> Icons.Filled.Videocam
                                            f.folder == "Music" -> Icons.Filled.MusicNote
                                            f.folder == "Recordings" -> Icons.Filled.Mic
                                            else -> Icons.Filled.InsertDriveFile
                                        },
                                        contentDescription = null,
                                        tint = when {
                                            isSel -> Color.White
                                            isJava -> Color(0xFFD97706)
                                            f.folder == "Music" -> Color(0xFF7C3AED)
                                            f.folder == "Videos" -> Color(0xFFDB2777)
                                            f.folder == "Recordings" -> Color(0xFFDC2626)
                                            else -> settings.theme.accent
                                        },
                                        modifier = Modifier.size(19.dp)
                                    )
                                }
                            }
                        }
                    )
                }
            }
        }
    }
}

@Composable
fun GalleryFolderScreen(
    folder: String,
    files: List<FileItemEntity>,
    settings: S40Settings,
    selectedIndex: Int,
    sortMode: FileSortMode = FileSortMode.DATE,
    searchQuery: String = "",
    onSelect: (Int) -> Unit = {},
    onOpenFile: (FileItemEntity) -> Unit = {}
) {
    FileManagerFolderScreen(
        folder = folder,
        files = files,
        settings = settings,
        selectedIndex = selectedIndex,
        sortMode = sortMode,
        searchQuery = searchQuery,
        onSelect = onSelect,
        onOpenFile = onOpenFile
    )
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
                                color = Color(0xFF90CAF9),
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
                                    .size(44.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Color(0xFFD97706).copy(alpha = 0.16f)),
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
                                    Icon(
                                        imageVector = Icons.Filled.Coffee,
                                        contentDescription = "Java app",
                                        tint = Color(0xFFD97706),
                                        modifier = Modifier.size(24.dp)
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
        if (editState.overlayText.isNotBlank()) add("TXT")
    }
    val statusBadge = if (editState.isSaving) "Saving..." else badgeParts.joinToString(" • ").ifEmpty { "Original" }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF06070A))
    ) {
        // Slim top status strip
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xFF10141C))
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
                color = if (editState.hasChanges) Color(0xFF69F0AE) else Color(0xFF90CAF9)
            )
        }

        // Live preview canvas (outer Box flips in screen space, inner Image rotates — matches Matrix order!)
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .clipToBounds()
                .background(Color(0xFF050608))
                .padding(8.dp),
            contentAlignment = Alignment.Center
        ) {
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
                        rotationZ = editState.rotationDeg.toFloat()
                    }
                when {
                    realBmp != null -> Image(
                        bitmap = realBmp,
                        contentDescription = file.name,
                        contentScale = ContentScale.Fit,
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
                    EditorTool.ROTATE_LEFT -> Icons.Filled.RotateLeft
                    EditorTool.ROTATE_RIGHT -> Icons.Filled.RotateRight
                    EditorTool.ROTATE_180 -> Icons.Filled.Sync
                    EditorTool.FLIP_H -> Icons.Filled.Flip
                    EditorTool.FLIP_V -> Icons.Filled.SwapVert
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
                        color = Color(0xFF90CAF9),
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
fun MediaHomeScreen(
    settings: S40Settings,
    selectedIndex: Int,
    onSelect: (Int) -> Unit = {},
    onNavigate: (S40Screen) -> Unit = {}
) {
    val items = listOf(
        Triple("Camera", "", Icons.Filled.CameraAlt) to S40Screen.CameraApp,
        Triple("Video recorder", "", Icons.Filled.Videocam) to S40Screen.VideoRecorder,
        Triple("Music player", "", Icons.Filled.MusicNote) to S40Screen.MusicPlayer,
        Triple("Equalizer", "", Icons.Filled.AudioFile) to S40Screen.EqualizerSettings,
        Triple("FM Radio", "", Icons.Filled.Radio) to S40Screen.FmRadio,
        Triple("Voice recorder", "", Icons.Filled.Mic) to S40Screen.VoiceRecorder
    )
    val safeIdx = selectedIndex.coerceIn(0, items.lastIndex)
    val listState = rememberLazyListState()
    LaunchedEffect(safeIdx) { listState.ensureVisibleItem(safeIdx) }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize().background(settings.theme.screenBg)
    ) {
        itemsIndexed(items) { idx, (meta, targetScreen) ->
            val isSel = idx == safeIdx
            S40ListRow(
                title = meta.first,
                subtitle = meta.second,
                selected = isSel,
                theme = settings.theme,
                fontScale = settings.fontScale,
                onClick = {
                    onSelect(idx)
                    onNavigate(targetScreen)
                },
                leading = {
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (isSel) Color.White.copy(alpha = 0.22f) else settings.theme.accent.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(meta.third, contentDescription = null, tint = if (isSel) Color.White else settings.theme.accent, modifier = Modifier.size(18.dp))
                    }
                }
            )
        }
    }
}

@Composable
fun MusicPlayerScreen(
    media: MediaUiState,
    musicFiles: List<FileItemEntity>,
    settings: S40Settings
) {
    val curTrack = musicFiles.getOrNull(media.trackIdx)?.name ?: "No tracks in Music"
    val inf = rememberInfiniteTransition(label = "eq")
    val phase by inf.animateFloat(0f, 6.28f, infiniteRepeatable(tween(1200, easing = LinearEasing), RepeatMode.Restart), label = "phase")

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Color(0xFF141822), Color(0xFF0A0D14))))
            .padding(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Text("Music player • ${media.equalizerPreset}", fontSize = 11.5.sp, color = settings.theme.accent)
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(92.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(Color.Black.copy(alpha = 0.6f))
                .padding(6.dp)
        ) {
            val bars = 14
            val w = size.width / bars
            for (i in 0 until bars) {
                val amp = if (media.isPlaying) (0.25f + 0.7f * abs(sin(phase + i * 0.55f))) else 0.12f
                val h = size.height * amp
                drawRect(
                    color = Color(0xFF42A5F5),
                    topLeft = Offset(i * w + 2f, size.height - h),
                    size = Size(w - 4f, h)
                )
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(curTrack, fontSize = 13.5.sp, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                text = if (musicFiles.isEmpty()) "Synth preview ready" else "Track ${media.trackIdx + 1}/${musicFiles.size}",
                fontSize = 11.sp,
                color = Color.LightGray
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(18.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.SkipPrevious, contentDescription = "Previous", tint = Color.White.copy(alpha = 0.8f), modifier = Modifier.size(24.dp))
            Box(
                modifier = Modifier.size(40.dp).clip(CircleShape).background(settings.theme.accent),
                contentAlignment = Alignment.Center
            ) {
                Icon(if (media.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow, contentDescription = "Play/Pause", tint = Color.White)
            }
            Icon(Icons.Filled.SkipNext, contentDescription = "Next", tint = Color.White.copy(alpha = 0.8f), modifier = Modifier.size(24.dp))
        }
        Text(
            text = "Rpt: ${if (media.repeatOn) "ON" else "OFF"} • Shf: ${if (media.shuffleOn) "ON" else "OFF"}",
            fontSize = 11.sp,
            color = Color.LightGray
        )
    }
}

@Composable
fun FmRadioScreen(
    media: MediaUiState,
    settings: S40Settings
) {
    val bandFraction = ((media.fmFrequency - 87.5f) / (108.0f - 87.5f)).coerceIn(0f, 1f)
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Color(0xFF0E2220), Color(0xFF071110))))
            .padding(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("FM Radio", fontSize = 11.5.sp, color = Color(0xFF80CBC4))
            Text(
                text = if (media.fmLoudspeaker) "Speaker" else "Headset",
                fontSize = 11.sp,
                fontFamily = S40Mono,
                color = Color(0xFFB2DFDB)
            )
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("${media.fmFrequency} MHz", fontFamily = S40Mono, fontWeight = FontWeight.Bold, fontSize = 27.sp, color = Color.White)
            Spacer(Modifier.height(8.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(Color.White.copy(alpha = 0.14f))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(bandFraction.coerceAtLeast(0.04f))
                        .clip(RoundedCornerShape(3.dp))
                        .background(if (media.fmPlaying) Color(0xFF69F0AE) else Color(0xFF4DB6AC))
                )
            }
            Spacer(Modifier.height(4.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("87.5", fontSize = 10.5.sp, fontFamily = S40Mono, color = Color.Gray)
                Text("98.0", fontSize = 10.5.sp, fontFamily = S40Mono, color = Color.Gray)
                Text("108.0", fontSize = 10.5.sp, fontFamily = S40Mono, color = Color.Gray)
            }
        }
        Text(
            text = if (media.fmPlaying) "● Playing (◄► Tune • 1–5 Ch)" else "Stopped (OK Play • ◄► Tune)",
            fontSize = 11.sp,
            color = if (media.fmPlaying) Color(0xFF69F0AE) else Color.LightGray,
            textAlign = TextAlign.Center
        )
        Text("Presets: ${media.fmPresets.joinToString(" • ")}", fontSize = 10.5.sp, color = Color.LightGray, textAlign = TextAlign.Center)
    }
}

@Composable
fun CameraViewfinderScreen(
    isVideo: Boolean,
    media: MediaUiState,
    showGrid: Boolean = false
) {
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
            .background(
                Brush.radialGradient(
                    colors = if (media.cameraNightMode) listOf(Color(0xFF101A14), Color(0xFF020403))
                    else listOf(Color(0xFF0F1216), Color(0xFF020304))
                )
            )
    ) {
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
                        else "VIDEO • QCIF"
                    } else {
                        val sizeShort = media.cameraSize.substringBefore(" ")
                        "$sizeShort • ${media.cameraQuality}"
                    },
                    fontFamily = S40Mono,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (media.videoRecording) Color(0xFFFF5252) else Color.White
                )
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
                    Icon(Icons.Filled.NightlightRound, contentDescription = "Night mode", tint = Color(0xFF90CAF9), modifier = Modifier.size(14.dp))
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
                            .background(Color(0xFF42A5F5))
                    )
                }
                Text(
                    text = String.format(Locale.US, "%.1f×", media.cameraZoom),
                    fontFamily = S40Mono,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFF90CAF9)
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
                text = if (isVideo) "QCIF" else "WB: ${media.cameraWhiteBalance}",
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
fun VoiceRecorderScreen(
    media: MediaUiState,
    settings: S40Settings
) {
    Column(
        modifier = Modifier.fillMaxSize().background(settings.theme.screenBg).padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            Icons.Filled.Mic,
            contentDescription = null,
            tint = if (media.recordingVoice) Color(0xFFD32F2F) else settings.theme.accent,
            modifier = Modifier.size(44.dp)
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = if (media.recordingVoice) "Recording..." else "Voice recorder",
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            color = settings.theme.textPrimary
        )
        Text(
            text = S40ViewModel.formatDuration(media.recordingSeconds),
            fontFamily = S40Mono,
            fontSize = 24.sp,
            color = settings.theme.textPrimary
        )
    }
}
