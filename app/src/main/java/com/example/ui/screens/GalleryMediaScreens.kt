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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import com.example.model.S40ThemePreset
import com.example.model.S40Wallpaper
import com.example.ui.S40ListRow
import com.example.ui.ensureVisibleGridItem
import com.example.ui.ensureVisibleItem
import com.example.ui.theme.S40Mono
import com.example.viewmodel.MediaUiState
import com.example.viewmodel.S40ViewModel
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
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
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.Flip
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.automirrored.filled.RotateLeft
import androidx.compose.material.icons.automirrored.filled.RotateRight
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
import com.example.engine.DeviceStorageVolume
import com.example.engine.EditorTextPosition
import com.example.engine.EditorTool
import com.example.engine.FileBrowserEntry
import com.example.engine.ImageEditState
import com.example.engine.FileStorageEngine
import com.example.engine.JarIconExtractor
import com.example.engine.S40SystemActions
import com.example.nativeos.NokiaNativeBridge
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
        files.filter {
            it.folder == "Images" || it.folder == "Videos" || it.folder == "Graphics" ||
                FileStorageEngine.isVideoFile(it.name, it.mimeType, it.folder) ||
                it.mimeType.startsWith("image/")
        }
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
                    val isVideo = FileStorageEngine.isVideoFile(item.name, item.mimeType, item.folder)
                    val thumb = if (isVideo) {
                        rememberRealVideoThumbnail(item.resourceKey, 240)
                    } else {
                        rememberRealThumbnail(item.resourceKey, 240)
                    }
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

/**
 * Dedicated Real File Manager root (`Phone memory` + OS-detected removable SD card selectable at top,
 * plus direct folders including user-created custom folders on disk).
 */
@Composable
fun FileManagerHomeScreen(
    files: List<FileItemEntity>,
    settings: S40Settings,
    selectedIndex: Int,
    activeStorage: String = "Phone",
    storageRevision: Int = 0,
    fileClipboard: NokiaNativeBridge.FileClipboardState = NokiaNativeBridge.FileClipboardState(),
    onSelectStorage: (String) -> Unit = {},
    onSelect: (Int) -> Unit = {},
    onOpenFolder: (String, String) -> Unit = { _, _ -> }
) {
    val context = LocalContext.current
    LaunchedEffect(storageRevision) {
        withContext(Dispatchers.IO) {
            FileStorageEngine.syncNativeStorageRoots(context)
        }
    }
    val sdCard = remember(storageRevision) { S40SystemActions.readRemovableSdCard(context) }
    val effectiveStorage = if (activeStorage == "MemoryCard" && sdCard != null) "MemoryCard" else "Phone"
    val rows = remember(effectiveStorage, sdCard, storageRevision) {
        buildFileManagerHomeRows(context, effectiveStorage, sdCard)
    }
    val safeIdx = selectedIndex.coerceIn(0, (rows.size - 1).coerceAtLeast(0))
    val listState = rememberLazyListState()
    LaunchedEffect(safeIdx, rows.size) { listState.ensureVisibleItem(safeIdx) }

    val usedKb = remember(files, effectiveStorage, storageRevision) {
        val diskBytes = FileStorageEngine.totalUsedBytes(context, effectiveStorage)
        val fromDisk = (diskBytes / 1024L).toInt()
        if (fromDisk > 0) fromDisk else files.filter { it.storage == effectiveStorage || (effectiveStorage == "Phone" && it.storage.isBlank()) }.sumOf { it.sizeKb }
    }
    val deviceStats = remember(storageRevision) { S40SystemActions.readDeviceStorageStats() }
    val shownTotal = if (effectiveStorage == "MemoryCard" && sdCard != null) sdCard.totalBytes else deviceStats.totalBytes
    val shownFree = if (effectiveStorage == "MemoryCard" && sdCard != null) sdCard.freeBytes else deviceStats.freeBytes
    val shownFrac = if (effectiveStorage == "MemoryCard" && sdCard != null) sdCard.usedFraction else deviceStats.usedFraction

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(settings.theme.screenBg)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(settings.theme.accent.copy(alpha = 0.08f))
                .padding(horizontal = 10.dp, vertical = 5.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (sdCard != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf("Phone" to "Phone", "MemoryCard" to sdCard.label).forEach { (id, label) ->
                        val active = effectiveStorage == id
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(6.dp))
                                .background(if (active) settings.theme.accent else settings.theme.dividerColor.copy(alpha = 0.35f))
                                .testTag("file_storage_tab_${id.lowercase(Locale.US)}")
                                .clickable { onSelectStorage(id) }
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = label,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (active) Color.White else settings.theme.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
            if (shownTotal > 0L) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(settings.theme.dividerColor.copy(alpha = 0.7f))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(shownFrac.coerceAtLeast(0.03f))
                            .clip(RoundedCornerShape(2.dp))
                            .background(settings.theme.accent)
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (effectiveStorage == "MemoryCard" && sdCard != null) "${sdCard.label} folders" else "Storage & folders",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = settings.theme.textSecondary
                )
                Text(
                    text = if (shownFree > 0L) "${S40SystemActions.formatBytes(shownFree)} free" else "${FileStorageEngine.formatSize(usedKb)} used",
                    fontFamily = S40Mono,
                    fontSize = 9.5.sp,
                    color = settings.theme.textSecondary
                )
            }
        }
        if (fileClipboard.hasItem) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(settings.theme.accent.copy(alpha = 0.14f))
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = if (fileClipboard.op == NokiaNativeBridge.FileClipboardOp.MOVE) Icons.Filled.ContentCut else Icons.Filled.ContentCopy,
                    contentDescription = null,
                    tint = settings.theme.accent,
                    modifier = Modifier.size(13.dp)
                )
                Text(
                    text = "${if (fileClipboard.op == NokiaNativeBridge.FileClipboardOp.MOVE) "Move" else "Copy"}: ${fileClipboard.displayName} (Options > Paste)",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Medium,
                    color = settings.theme.accent,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            itemsIndexed(rows) { idx, row ->
                val isSel = idx == safeIdx
                when (row) {
                    is FileManagerHomeRow.StorageDrive -> {
                        val freeLabel = if (row.storageId == "MemoryCard" && sdCard != null) {
                            "${S40SystemActions.formatBytes(sdCard.freeBytes)} free"
                        } else if (deviceStats.freeBytes > 0L) {
                            "${S40SystemActions.formatBytes(deviceStats.freeBytes)} free"
                        } else {
                            "${FileStorageEngine.formatSize(usedKb)} used"
                        }
                        val rootCount = remember(files, row.storageId, storageRevision) {
                            FileStorageEngine.countItemsInFolder(context, "", row.storageId, files)
                        }
                        S40ListRow(
                            title = row.label,
                            subtitle = "$freeLabel • Open root /",
                            trailing = "$rootCount",
                            selected = isSel,
                            theme = settings.theme,
                            fontScale = settings.fontScale,
                            modifier = Modifier.testTag("file_drive_${row.storageId.lowercase(Locale.US)}"),
                            onClick = {
                                onSelect(idx)
                                onSelectStorage(row.storageId)
                                onOpenFolder("", row.storageId)
                            },
                            leading = {
                                Box(
                                    modifier = Modifier
                                        .size(32.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(
                                            if (isSel) Color.White.copy(alpha = 0.24f)
                                            else Color(0xFF0D9488).copy(alpha = 0.16f)
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = if (row.isRemovable) Icons.Filled.SdStorage else Icons.Filled.PhoneAndroid,
                                        contentDescription = row.label,
                                        tint = if (isSel) Color.White else Color(0xFF0D9488),
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        )
                    }
                    is FileManagerHomeRow.FolderRow -> {
                        val count = remember(files, row.folderKey, effectiveStorage, storageRevision) {
                            FileStorageEngine.countItemsInFolder(context, row.folderKey, effectiveStorage, files)
                        }
                        val icon = when (row.folderKey) {
                            "Images" -> Icons.Filled.Image
                            "Videos" -> Icons.Filled.Videocam
                            "Music" -> Icons.Filled.MusicNote
                            "Recordings" -> Icons.Filled.Mic
                            "Apps" -> Icons.Filled.Archive
                            else -> Icons.Filled.Folder
                        }
                        S40ListRow(
                            title = row.label,
                            subtitle = if (row.isCustom) "User folder" else null,
                            trailing = "$count",
                            selected = isSel,
                            theme = settings.theme,
                            fontScale = settings.fontScale,
                            modifier = Modifier.testTag("file_folder_${row.folderKey.lowercase(Locale.US)}"),
                            onClick = {
                                onSelect(idx)
                                onOpenFolder(row.folderKey, effectiveStorage)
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
    storage: String = "Phone",
    storageRevision: Int = 0,
    includeDirectories: Boolean = true,
    fileClipboard: NokiaNativeBridge.FileClipboardState = NokiaNativeBridge.FileClipboardState(),
    onSyncDirectory: (String, String) -> Unit = { _, _ -> },
    onSelect: (Int) -> Unit = {},
    onOpenDirectory: (String, String) -> Unit = { _, _ -> },
    onOpenFile: (FileItemEntity) -> Unit = {}
) {
    val context = LocalContext.current
    LaunchedEffect(folder, storage, storageRevision) {
        onSyncDirectory(folder, storage)
    }

    val entries = remember(files, folder, sortMode, searchQuery, storage, storageRevision, includeDirectories) {
        FileStorageEngine.listDirectoryEntries(
            context = context,
            relPath = folder,
            storage = storage,
            dbFiles = files,
            sortMode = sortMode,
            searchQuery = searchQuery,
            includeDirectories = includeDirectories
        )
    }
    val safeIdx = if (entries.isEmpty()) 0 else selectedIndex.coerceIn(0, entries.lastIndex)
    val listState = rememberLazyListState()
    LaunchedEffect(safeIdx, entries.size) {
        if (entries.isNotEmpty()) listState.ensureVisibleItem(safeIdx)
    }

    val normPath = remember(folder) { FileStorageEngine.sanitizeFolderPath(folder) }
    val rootPrefix = if (storage == "MemoryCard") "SD" else "Phone"
    val breadcrumb = if (normPath.isEmpty()) "$rootPrefix /" else "$rootPrefix / $normPath"

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(settings.theme.screenBg)
    ) {
        // Real filesystem path & sort strip
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(settings.theme.dividerColor.copy(alpha = 0.35f))
                .padding(horizontal = 10.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (searchQuery.isNotBlank()) "Filter: \"$searchQuery\" (${entries.size})" else "$breadcrumb (${entries.size})",
                fontFamily = S40Mono,
                fontSize = 9.5.sp,
                fontWeight = FontWeight.Medium,
                color = settings.theme.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = "Sort: ${sortMode.label}",
                fontFamily = S40Mono,
                fontSize = 9.5.sp,
                color = settings.theme.accent
            )
        }
        if (fileClipboard.hasItem) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(settings.theme.accent.copy(alpha = 0.14f))
                    .padding(horizontal = 10.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Icon(
                    imageVector = if (fileClipboard.op == NokiaNativeBridge.FileClipboardOp.MOVE) Icons.Filled.ContentCut else Icons.Filled.ContentCopy,
                    contentDescription = null,
                    tint = settings.theme.accent,
                    modifier = Modifier.size(12.dp)
                )
                Text(
                    text = "${if (fileClipboard.op == NokiaNativeBridge.FileClipboardOp.MOVE) "Cut" else "Copy"}: ${fileClipboard.displayName} • Options > Paste",
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = settings.theme.accent,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (entries.isEmpty()) {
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
                        imageVector = if (normPath == "Apps") Icons.Filled.Coffee else Icons.Filled.Folder,
                        contentDescription = null,
                        tint = settings.theme.textSecondary.copy(alpha = 0.45f),
                        modifier = Modifier.size(36.dp)
                    )
                    Text(
                        text = if (searchQuery.isNotBlank()) "No matching files" else "Empty folder",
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
                itemsIndexed(entries) { idx, entry ->
                    val isSel = idx == safeIdx
                    when (entry) {
                        is FileBrowserEntry.Directory -> {
                            val dirIcon = when (entry.relPath) {
                                "Images" -> Icons.Filled.Image
                                "Videos" -> Icons.Filled.Videocam
                                "Music" -> Icons.Filled.MusicNote
                                "Recordings" -> Icons.Filled.Mic
                                "Apps" -> Icons.Filled.Archive
                                else -> Icons.Filled.Folder
                            }
                            S40ListRow(
                                title = entry.name,
                                subtitle = "${entry.childCount} items",
                                trailing = "",
                                selected = isSel,
                                theme = settings.theme,
                                fontScale = settings.fontScale,
                                modifier = Modifier.testTag("file_dir_${entry.name.lowercase(Locale.US)}"),
                                onClick = {
                                    onSelect(idx)
                                    onOpenDirectory(entry.relPath, entry.storage)
                                },
                                leading = {
                                    Box(
                                        modifier = Modifier
                                            .size(34.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(
                                                if (isSel) Color.White.copy(alpha = 0.22f)
                                                else Color(0xFFF59E0B).copy(alpha = 0.16f)
                                            ),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = dirIcon,
                                            contentDescription = entry.name,
                                            tint = if (isSel) Color.White else Color(0xFFD97706),
                                            modifier = Modifier.size(19.dp)
                                        )
                                    }
                                }
                            )
                        }
                        is FileBrowserEntry.FileItem -> {
                            val f = entry.entity
                            val isJar = f.name.endsWith(".jar", ignoreCase = true)
                            val isJad = f.name.endsWith(".jad", ignoreCase = true)
                            val isJava = isJar || isJad
                            val isImg = f.folder == "Images" || f.folder == "Graphics" || f.mimeType.startsWith("image/")
                            val isVideo = FileStorageEngine.isVideoFile(f.name, f.mimeType, f.folder)
                            val isAudio = FileStorageEngine.isAudioFile(f.name, f.mimeType, f.folder)
                            val jarIcon = if (isJar) rememberJarIcon(f.resourceKey) else null
                            val imgThumb = when {
                                isVideo -> rememberRealVideoThumbnail(f.resourceKey, 96)
                                isImg -> rememberRealThumbnail(f.resourceKey, 96)
                                else -> null
                            }
                            val dateStr = remember(f.createdAt) {
                                SimpleDateFormat("dd MMM", Locale.US).format(Date(f.createdAt))
                            }
                            S40ListRow(
                                title = f.name,
                                subtitle = "${FileStorageEngine.formatSize(f.sizeKb)} • $dateStr",
                                trailing = "",
                                selected = isSel,
                                theme = settings.theme,
                                fontScale = settings.fontScale,
                                modifier = Modifier.testTag("file_item_${f.name.lowercase(Locale.US)}"),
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
                                                    isAudio && f.folder == "Recordings" -> Color(0xFFEF4444).copy(alpha = 0.15f)
                                                    isAudio -> Color(0xFF8B5CF6).copy(alpha = 0.15f)
                                                    isVideo -> Color(0xFFEC4899).copy(alpha = 0.15f)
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
                                                    isVideo -> Icons.Filled.Videocam
                                                    isAudio && f.folder == "Recordings" -> Icons.Filled.Mic
                                                    isAudio -> Icons.Filled.MusicNote
                                                    else -> Icons.AutoMirrored.Filled.InsertDriveFile
                                                },
                                                contentDescription = null,
                                                tint = when {
                                                    isSel -> Color.White
                                                    isJava -> Color(0xFFD97706)
                                                    isAudio && f.folder == "Recordings" -> Color(0xFFDC2626)
                                                    isAudio -> Color(0xFF7C3AED)
                                                    isVideo -> Color(0xFFDB2777)
                                                    else -> settings.theme.accent
                                                },
                                                modifier = Modifier.size(19.dp)
                                            )
                                        }
                                        if (isVideo && imgThumb != null) {
                                            Box(
                                                modifier = Modifier
                                                    .align(Alignment.BottomEnd)
                                                    .padding(2.dp)
                                                    .size(13.dp)
                                                    .clip(CircleShape)
                                                    .background(Color.Black.copy(alpha = 0.72f)),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Filled.PlayArrow,
                                                    contentDescription = "Play video",
                                                    tint = Color.White,
                                                    modifier = Modifier.size(9.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            )
                        }
                    }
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
        storage = "All",
        includeDirectories = false,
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
                    EditorTool.ROTATE_LEFT -> Icons.AutoMirrored.Filled.RotateLeft
                    EditorTool.ROTATE_RIGHT -> Icons.AutoMirrored.Filled.RotateRight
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
        Triple("Live Radio", "", Icons.Filled.Radio) to S40Screen.FmRadio,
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
    settings: S40Settings,
    onPrev: () -> Unit = {},
    onTogglePlay: () -> Unit = {},
    onNext: () -> Unit = {}
) {
    val activeFile = remember(musicFiles, media.trackIdx, media.activeMusicFileId) {
        musicFiles.firstOrNull { it.id == media.activeMusicFileId }
            ?: musicFiles.getOrNull(media.trackIdx.coerceIn(0, (musicFiles.size - 1).coerceAtLeast(0)))
    }
    val curTrack = when {
        activeFile != null -> activeFile.name
        media.currentTrackName.isNotBlank() -> media.currentTrackName
        else -> "No audio files"
    }
    val hasTrack = activeFile != null || media.currentTrackName.isNotBlank()
    val trackIdxLabel = if (musicFiles.isNotEmpty() && activeFile != null) {
        val idx = musicFiles.indexOfFirst { it.id == activeFile.id }.coerceAtLeast(0)
        "Track ${idx + 1}/${musicFiles.size}"
    } else "Music Player"
    val fileExt = activeFile?.name?.substringAfterLast('.', "")?.uppercase()?.takeIf { it.isNotBlank() && it.length <= 5 }
    val fileMeta = buildList {
        if (fileExt != null) add(fileExt)
        if (activeFile != null && activeFile.sizeKb > 0) add(FileStorageEngine.formatSize(activeFile.sizeKb))
    }.joinToString(" • ")
    val progressFraction = if (media.musicDurationMs > 0) {
        (media.musicPositionMs.toFloat() / media.musicDurationMs.toFloat()).coerceIn(0f, 1f)
    } else 0f

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Color(0xFF141822), Color(0xFF0A0D14))))
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .testTag("music_player_screen"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = trackIdxLabel,
                fontSize = 10.5.sp,
                color = settings.theme.accent
            )
            Text(
                text = if (settings.isSilent) "SILENT" else "Vol ${media.musicVolumePercent}%",
                fontFamily = S40Mono,
                fontSize = 10.5.sp,
                color = if (settings.isSilent) Color(0xFFFFAB91) else Color.White.copy(alpha = 0.85f)
            )
        }

        // Real status & audio disc emblem (no simulated equalizer bars)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(82.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(Color.Black.copy(alpha = 0.45f))
                .border(
                    width = 1.dp,
                    color = if (media.isPlaying) settings.theme.accent.copy(alpha = 0.5f) else Color.White.copy(alpha = 0.1f),
                    shape = RoundedCornerShape(10.dp)
                ),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(
                            if (media.isPlaying) settings.theme.accent.copy(alpha = 0.22f)
                            else Color.White.copy(alpha = 0.08f)
                        )
                        .border(
                            width = 1.5.dp,
                            color = if (media.isPlaying) settings.theme.accent else Color.White.copy(alpha = 0.22f),
                            shape = CircleShape
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.MusicNote,
                        contentDescription = null,
                        tint = if (media.isPlaying) settings.theme.accent else Color.LightGray,
                        modifier = Modifier.size(22.dp)
                    )
                }
                if (fileMeta.isNotBlank()) {
                    Text(
                        text = fileMeta,
                        fontFamily = S40Mono,
                        fontSize = 9.5.sp,
                        color = Color.White.copy(alpha = 0.72f)
                    )
                }
            }
        }

        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                text = curTrack,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            when {
                !media.musicError.isNullOrBlank() -> Text(
                    text = media.musicError,
                    fontSize = 10.5.sp,
                    color = Color(0xFFFF8A80),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center
                )
                !hasTrack -> Text(
                    text = "No audio files found",
                    fontSize = 10.5.sp,
                    color = Color.LightGray
                )
                else -> {
                    val stateTag = when {
                        media.isPlaying -> "Playing"
                        media.musicPaused -> "Paused"
                        else -> "Stopped"
                    }
                    Text(
                        text = stateTag,
                        fontSize = 10.5.sp,
                        color = if (media.isPlaying) Color(0xFF80F5FF) else Color.LightGray
                    )
                }
            }
        }

        // Real seek progress bar & elapsed/duration timestamps
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(Color.White.copy(alpha = 0.2f))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(if (hasTrack && media.musicDurationMs > 0) progressFraction else 0f)
                        .clip(RoundedCornerShape(2.dp))
                        .background(settings.theme.accent)
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = S40ViewModel.formatDuration(media.musicPositionMs / 1000),
                    fontFamily = S40Mono,
                    fontSize = 10.sp,
                    color = Color.White.copy(alpha = 0.85f)
                )
                Text(
                    text = "◄► Track • Hold ±5s  ▲▼ Vol",
                    fontFamily = S40Mono,
                    fontSize = 8.sp,
                    color = Color.White.copy(alpha = 0.55f)
                )
                Text(
                    text = S40ViewModel.formatDuration(media.musicDurationMs / 1000),
                    fontFamily = S40Mono,
                    fontSize = 10.sp,
                    color = Color.LightGray
                )
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onPrev)
                    .testTag("music_prev_button"),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Filled.SkipPrevious, contentDescription = "Previous track", tint = Color.White.copy(alpha = 0.85f), modifier = Modifier.size(22.dp))
            }
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onTogglePlay)
                    .testTag("music_play_pause_button"),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(settings.theme.accent),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(if (media.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow, contentDescription = if (media.isPlaying) "Pause" else "Play", tint = Color.White)
                }
            }
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onNext)
                    .testTag("music_next_button"),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Filled.SkipNext, contentDescription = "Next track", tint = Color.White.copy(alpha = 0.85f), modifier = Modifier.size(22.dp))
            }
        }
        Text(
            text = "Rpt: ${if (media.repeatOn) "ON" else "OFF"} • Shf: ${if (media.shuffleOn) "ON" else "OFF"}",
            fontSize = 10.5.sp,
            color = Color.LightGray
        )
    }
}

@Composable
fun FmRadioScreen(
    media: MediaUiState,
    settings: S40Settings,
    onEnsureLoaded: () -> Unit = {}
) {
    LaunchedEffect(Unit) {
        onEnsureLoaded()
    }
    val stations = media.radioStations
    val safeIdx = if (stations.isEmpty()) 0 else media.radioStationIndex.coerceIn(0, stations.lastIndex)
    val station = stations.getOrNull(safeIdx)
    val fraction = if (stations.isEmpty()) 0f else ((safeIdx + 1).toFloat() / stations.size.toFloat()).coerceIn(0.04f, 1f)
    val regionLabel = if (media.radioRegion.equals("IN", ignoreCase = true)) "India" else "World"
    val isSavedPreset = station != null && media.radioPresets.any { it.streamUrl.equals(station.streamUrl, ignoreCase = true) }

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
            Text("Live Radio • $regionLabel", fontSize = 11.sp, color = Color(0xFF80CBC4))
            Text(
                text = "HTTPS",
                fontSize = 10.sp,
                fontFamily = S40Mono,
                color = Color(0xFFB2DFDB)
            )
        }

        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            when {
                media.radioLoadingStations && station == null -> {
                    Text(
                        text = "Loading stations…",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Radio Browser API",
                        fontSize = 10.5.sp,
                        color = Color(0xFFB2DFDB)
                    )
                }
                station != null -> {
                    Text(
                        text = if (isSavedPreset) "★ ${station.name}" else station.name,
                        fontWeight = FontWeight.Bold,
                        fontSize = 17.sp,
                        color = Color.White,
                        textAlign = TextAlign.Center,
                        maxLines = 2
                    )
                    Spacer(Modifier.height(4.dp))
                    val metaParts = buildList {
                        if (station.country.isNotBlank()) add(station.country)
                        if (station.codec.isNotBlank()) add(station.codec)
                        if (station.bitrateKbps > 0) add("${station.bitrateKbps} kbps")
                    }
                    Text(
                        text = metaParts.joinToString(" • ").ifBlank { "Live audio stream" },
                        fontFamily = S40Mono,
                        fontSize = 10.5.sp,
                        color = Color(0xFFB2DFDB),
                        maxLines = 1
                    )
                }
                else -> {
                    Text(
                        text = media.radioError ?: "No stations loaded",
                        fontSize = 13.sp,
                        color = Color(0xFFFFAB91),
                        textAlign = TextAlign.Center,
                        maxLines = 3
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Options → Refresh stations",
                        fontSize = 10.5.sp,
                        color = Color.LightGray
                    )
                }
            }

            Spacer(Modifier.height(10.dp))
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
                        .fillMaxWidth(if (stations.isEmpty()) 0.04f else fraction)
                        .clip(RoundedCornerShape(3.dp))
                        .background(
                            when {
                                media.fmPlaying && !media.fmBuffering -> Color(0xFF69F0AE)
                                media.fmBuffering -> Color(0xFFFFD54F)
                                else -> Color(0xFF4DB6AC)
                            }
                        )
                )
            }
            Spacer(Modifier.height(4.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(
                    text = if (stations.isEmpty()) "0 / 0" else "${safeIdx + 1} / ${stations.size}",
                    fontSize = 10.sp,
                    fontFamily = S40Mono,
                    color = Color.Gray
                )
                Text(
                    text = if (media.fmLoudspeaker) "Speaker" else "Headset",
                    fontSize = 10.sp,
                    fontFamily = S40Mono,
                    color = Color.Gray
                )
            }
        }

        val statusText = when {
            media.fmBuffering -> "◌ Buffering live stream…"
            media.fmPlaying -> "● LIVE  (◄► Next • 1–5 Saved)"
            !media.radioError.isNullOrBlank() -> "✕ ${media.radioError}"
            else -> "■ Stopped  (OK Play • ◄► Station)"
        }
        val statusColor = when {
            media.fmBuffering -> Color(0xFFFFD54F)
            media.fmPlaying -> Color(0xFF69F0AE)
            !media.radioError.isNullOrBlank() -> Color(0xFFFF8A80)
            else -> Color.LightGray
        }
        Text(
            text = statusText,
            fontSize = 11.sp,
            color = statusColor,
            textAlign = TextAlign.Center,
            maxLines = 2
        )

        val presetText = if (media.radioPresets.isEmpty()) {
            "Saved: None (Options → Save preset)"
        } else {
            "Saved (${media.radioPresets.size}): " + media.radioPresets.take(3).mapIndexed { i, p -> "${i + 1}.${p.name.take(10)}" }.joinToString(" • ")
        }
        Text(
            text = presetText,
            fontSize = 10.sp,
            color = Color.LightGray,
            textAlign = TextAlign.Center,
            maxLines = 1
        )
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
    onRequestCameraPermission: () -> Unit = {},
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
                contentDescription = "Camera permission required",
                tint = theme.highlightTop,
                modifier = Modifier.size(40.dp)
            )
            Spacer(Modifier.height(10.dp))
            Text(
                text = "Camera permission needed",
                color = Color.White,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "Allow camera access to use the viewfinder.",
                color = Color.White.copy(alpha = 0.72f),
                fontSize = 11.5.sp,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(14.dp))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(theme.accent)
                    .clickable { onRequestCameraPermission() }
                    .padding(horizontal = 18.dp, vertical = 10.dp)
                    .testTag("grant_camera_permission_btn"),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Allow camera",
                    color = Color.White,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold
                )
            }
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
            .clickable { onLaunchCapture() }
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
