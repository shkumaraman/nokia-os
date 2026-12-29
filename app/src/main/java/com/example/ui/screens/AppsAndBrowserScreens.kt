package com.example.ui.screens

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed as gridItemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddCircleOutline
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Coffee
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.data.BookmarkEntity
import com.example.data.J2meAppEntity
import com.example.data.PermissionLogEntity
import com.example.data.PermissionRecordEntity
import com.example.engine.FileStorageEngine
import com.example.engine.J2meCanvasSnapshot
import com.example.engine.J2meRuntime
import com.example.engine.JarIconExtractor
import com.example.engine.PermissionDecision
import com.example.engine.PermissionManager
import com.example.engine.S40Settings
import com.example.engine.SandboxPermission
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.example.model.S40Key
import com.example.model.S40Screen
import com.example.ui.S40ListRow
import com.example.ui.ensureVisibleGridItem
import com.example.ui.ensureVisibleItem
import com.example.ui.theme.S40Mono
import java.util.Locale
import kotlin.math.roundToInt
import androidx.compose.foundation.clickable

/**
 * Direct unified Apps list: all installed Java games and apps appear together here.
 * Real app/game packages are installed from Files -> Apps & games.
 */
@Composable
fun ApplicationsHomeScreen(
    settings: S40Settings,
    apps: List<J2meAppEntity>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    onLaunchApp: (J2meAppEntity) -> Unit,
    onNavigate: (S40Screen) -> Unit
) {
    AppCategoryScreen(
        category = "All",
        apps = apps,
        settings = settings,
        selectedIndex = selectedIndex,
        onSelect = onSelect,
        onLaunch = onLaunchApp
    )
}

@Composable
fun AppCategoryScreen(
    category: String,
    apps: List<J2meAppEntity>,
    settings: S40Settings,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    onLaunch: (J2meAppEntity) -> Unit
) {
    val safeIdx = if (apps.isEmpty()) 0 else selectedIndex.coerceIn(0, apps.lastIndex)
    val gridState = rememberLazyGridState()
    LaunchedEffect(safeIdx, apps.size) {
        if (apps.isNotEmpty()) gridState.ensureVisibleGridItem(safeIdx, columns = 3)
    }
    if (apps.isEmpty()) {
        Box(Modifier.fillMaxSize().background(settings.theme.screenBg), contentAlignment = Alignment.Center) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Apps,
                    contentDescription = null,
                    tint = settings.theme.textSecondary.copy(alpha = 0.45f),
                    modifier = Modifier.size(38.dp)
                )
                Text(
                    text = "No apps installed",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = settings.theme.textPrimary
                )
            }
        }
    } else {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .background(settings.theme.screenBg)
        ) {
            val edgePad = 6.dp
            val gap = 6.dp
            // Size each tile so strictly 3 rows x 3 columns (9 apps) fill the LCD viewport; extra apps scroll vertically
            val tileHeight = ((maxHeight - edgePad * 2 - gap * 2) / 3f + 0.5.dp).coerceAtLeast(62.dp)
            val iconBoxSize = (tileHeight * 0.46f).coerceIn(28.dp, 46.dp)
            val iconSize = (iconBoxSize * 0.6f).coerceIn(18.dp, 28.dp)
            val labelSize = ((tileHeight.value * 0.145f).coerceIn(9.5f, 12f) * settings.fontScale).sp

            LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                state = gridState,
                contentPadding = PaddingValues(edgePad),
                verticalArrangement = Arrangement.spacedBy(gap),
                horizontalArrangement = Arrangement.spacedBy(gap),
                modifier = Modifier.fillMaxSize()
            ) {
                gridItemsIndexed(apps, key = { _, app -> app.id }) { idx, app ->
                    val jarIcon by produceState<ImageBitmap?>(initialValue = null, app.midletClass) {
                        value = if (!app.isBuiltIn && FileStorageEngine.isRealFilePath(app.midletClass)) {
                            withContext(Dispatchers.IO) { JarIconExtractor.getIcon(app.midletClass)?.asImageBitmap() }
                        } else null
                    }
                    val isSel = idx == safeIdx
                    val isGame = app.category == "Games"
                    val isCustomJar = !app.isBuiltIn
                    val accentColor = when {
                        isGame -> Color(0xFF6366F1)
                        isCustomJar -> Color(0xFFD97706)
                        else -> settings.theme.accent
                    }
                    val cardBrush = if (isSel) {
                        Brush.verticalGradient(listOf(settings.theme.highlightTop, settings.theme.highlightBottom))
                    } else {
                        Brush.verticalGradient(
                            listOf(
                                settings.theme.dividerColor.copy(alpha = 0.30f),
                                settings.theme.dividerColor.copy(alpha = 0.14f)
                            )
                        )
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(tileHeight)
                            .clip(RoundedCornerShape(10.dp))
                            .background(cardBrush)
                            .border(
                                width = if (isSel) 1.5.dp else 1.dp,
                                color = if (isSel) settings.theme.highlightText.copy(alpha = 0.85f)
                                else settings.theme.dividerColor.copy(alpha = 0.7f),
                                shape = RoundedCornerShape(10.dp)
                            )
                            .clickable {
                                onSelect(idx)
                                onLaunch(app)
                            }
                            .testTag("app_tile_${app.id}")
                            .padding(horizontal = 4.dp, vertical = 5.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .size(iconBoxSize)
                                .clip(RoundedCornerShape(9.dp))
                                .background(
                                    if (jarIcon != null) Color.Transparent
                                    else if (isSel) Color.White.copy(alpha = 0.22f)
                                    else accentColor.copy(alpha = 0.16f)
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            if (jarIcon != null) {
                                Image(
                                    bitmap = jarIcon!!,
                                    contentDescription = app.name,
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(8.dp))
                                )
                            } else {
                                Icon(
                                    imageVector = when {
                                        isGame -> Icons.Filled.SportsEsports
                                        isCustomJar -> Icons.Filled.Coffee
                                        else -> Icons.Filled.Apps
                                    },
                                    contentDescription = app.name,
                                    tint = if (isSel) settings.theme.highlightText else accentColor,
                                    modifier = Modifier.size(iconSize)
                                )
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = app.name,
                            fontSize = labelSize,
                            lineHeight = (labelSize.value + 1.5f).sp,
                            fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium,
                            color = if (isSel) settings.theme.highlightText else settings.theme.textPrimary,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun J2meRunnerScreen(
    snapshot: J2meCanvasSnapshot,
    settings: S40Settings,
    vmFrameBitmap: Bitmap? = null,
    vmUiState: com.example.j2me.MidletUiSnapshot? = null,
    onKey: (S40Key) -> Unit
) {
    val density = LocalDensity.current
    val vp = snapshot.viewport
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF060B10))
    ) {
        if (snapshot.midletClass == "NativeDisplayMidlet") {
            Row(modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("C++17 / C11 HAL", fontFamily = S40Mono, fontSize = 10.5.sp, fontWeight = FontWeight.Bold, color = Color(0xFF81D4FA))
                Text("${vp.logicalW}×${vp.logicalH} • ${vp.scalePercent}%", fontFamily = S40Mono, fontSize = 10.5.sp, color = Color(0xFFA7F3D0))
            }
        }
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .background(Color(0xFF060B10)),
            contentAlignment = Alignment.Center
        ) {
            val boxW = maxWidth
            val boxH = maxHeight
            val targetAspect = vp.logicalW.coerceAtLeast(1).toFloat() / vp.logicalH.coerceAtLeast(1).toFloat()
            val containerAspect = if (boxH.value > 0f) boxW.value / boxH.value else 0.8f
            val vpModifier = when (vp.mode) {
                com.example.sdk.NokiaScaleMode.ADAPTIVE, com.example.sdk.NokiaScaleMode.STRETCH -> Modifier.fillMaxSize()
                com.example.sdk.NokiaScaleMode.INTEGER -> {
                    val physW = with(density) { boxW.toPx() }.toInt().coerceAtLeast(1)
                    val physH = with(density) { boxH.toPx() }.toInt().coerceAtLeast(1)
                    val mult = minOf(physW / vp.logicalW.coerceAtLeast(1), physH / vp.logicalH.coerceAtLeast(1)).coerceAtLeast(1)
                    val wDp = with(density) { (vp.logicalW * mult).toFloat().toDp() }
                    val hDp = with(density) { (vp.logicalH * mult).toFloat().toDp() }
                    Modifier.width(wDp.coerceAtMost(boxW)).height(hDp.coerceAtMost(boxH))
                }
                com.example.sdk.NokiaScaleMode.ASPECT_FIT -> {
                    if (containerAspect > targetAspect) {
                        Modifier.height(boxH).width((boxH.value * targetAspect).dp)
                    } else {
                        Modifier.width(boxW).height((boxW.value / targetAspect).dp)
                    }
                }
            }

            Box(
                modifier = vpModifier
                    .then(if (vmFrameBitmap == null) Modifier.border(2.dp, Color(0xFF1C331C)) else Modifier)
                    .background(Color(0xFF9EBC8F))
            ) {
                if (snapshot.midletClass == "NativeDisplayMidlet") {
                    val bmpW = with(density) { boxW.toPx() }.toInt().coerceIn(128, 640)
                    val bmpH = with(density) { boxH.toPx() }.toInt().coerceIn(160, 800)
                    val bmp = remember(bmpW, bmpH) { Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888) }
                    val rendered = remember(bmp, snapshot.nativeTick, vp) {
                        com.example.nativeos.NokiaNativeBridge.renderNativeFrame(
                            bitmap = bmp,
                            targetW = vp.logicalW,
                            targetH = vp.logicalH,
                            mode = vp.mode,
                            tick = snapshot.nativeTick
                        )
                    }
                    if (rendered) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val frameTrigger = snapshot.nativeTick
                            if (frameTrigger >= 0) {
                                drawImage(
                                    image = bmp.asImageBitmap(),
                                    dstSize = IntSize(size.width.toInt().coerceAtLeast(1), size.height.toInt().coerceAtLeast(1))
                                )
                            }
                        }
                    } else {
                        Box(Modifier.fillMaxSize().background(Color(0xFF0F2334)), contentAlignment = Alignment.Center) {
                            Text("Native C++ HAL Standby", fontFamily = S40Mono, fontSize = 11.sp, color = Color(0xFF81D4FA))
                        }
                    }
                } else if (vmFrameBitmap != null) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val seq = vmUiState?.frameSeq ?: 0L
                        if (seq >= 0L) {
                            drawImage(
                                image = vmFrameBitmap.asImageBitmap(),
                                dstSize = IntSize(size.width.toInt().coerceAtLeast(1), size.height.toInt().coerceAtLeast(1)),
                                filterQuality = androidx.compose.ui.graphics.FilterQuality.None
                            )
                        }
                    }
                } else {
                    Column(
                        modifier = Modifier.fillMaxSize().background(Color(0xFF0E1B2A)).padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        snapshot.infoLines.forEach { line ->
                            Text("> $line", fontFamily = S40Mono, fontSize = 11.5.sp, color = Color(0xFF81D4FA))
                        }
                        if (vmUiState?.errorText != null) {
                            Text(vmUiState.errorText, fontFamily = S40Mono, fontSize = 10.5.sp, color = Color(0xFFFF8A80))
                        }
                    }
                }
            }
        }
    }
}

/**
 * Keypad-only Java package installer: browse packages with D-pad Up/Down, press Select/OK to install.
 */
@Composable
fun J2meInstallerScreen(
    settings: S40Settings,
    packageFiles: List<com.example.data.FileItemEntity> = emptyList(),
    selectedIndex: Int = 0,
    onInstallFile: (com.example.data.FileItemEntity) -> Unit = {},
    onOpenFilesApps: () -> Unit = {},
    onPickFile: () -> Unit = {},
    onInstall: (String, String, String, String) -> Unit
) {
    if (packageFiles.isNotEmpty()) {
        val safeIdx = selectedIndex.coerceIn(0, packageFiles.lastIndex)
        val listState = rememberLazyListState()
        LaunchedEffect(safeIdx, packageFiles.size) { listState.ensureVisibleItem(safeIdx) }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(settings.theme.screenBg)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(settings.theme.dividerColor.copy(alpha = 0.35f))
                    .padding(horizontal = 12.dp, vertical = 5.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Saved packages in Files",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    color = settings.theme.textSecondary
                )
                Text(
                    text = "${packageFiles.size}",
                    fontFamily = S40Mono,
                    fontSize = 11.sp,
                    color = settings.theme.accent
                )
            }
            LazyColumn(state = listState, modifier = Modifier.weight(1f)) {
                itemsIndexed(packageFiles, key = { _, f -> f.id }) { idx, f ->
                    val isSel = idx == safeIdx
                    val isJar = f.name.endsWith(".jar", ignoreCase = true)
                    val jarIcon by produceState<ImageBitmap?>(initialValue = null, f.resourceKey) {
                        value = if (isJar && FileStorageEngine.isRealFilePath(f.resourceKey)) {
                            withContext(Dispatchers.IO) { JarIconExtractor.getIcon(f.resourceKey)?.asImageBitmap() }
                        } else null
                    }
                    S40ListRow(
                        title = f.name,
                        subtitle = "${FileStorageEngine.folderDisplayName(f.folder)} • ${FileStorageEngine.formatSize(f.sizeKb)}",
                        trailing = if (isJar) "JAR" else "JAD",
                        selected = isSel,
                        theme = settings.theme,
                        fontScale = settings.fontScale,
                        onClick = { onInstallFile(f) },
                        leading = {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(
                                        if (jarIcon != null) Color.Black.copy(alpha = 0.08f)
                                        else if (isSel) Color.White.copy(alpha = 0.22f)
                                        else Color(0xFFD97706).copy(alpha = 0.16f)
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                if (jarIcon != null) {
                                    Image(
                                        bitmap = jarIcon!!,
                                        contentDescription = f.name,
                                        contentScale = ContentScale.Fit,
                                        modifier = Modifier.fillMaxSize().padding(2.dp).clip(RoundedCornerShape(6.dp))
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Filled.Coffee,
                                        contentDescription = f.name,
                                        tint = if (isSel) Color.White else Color(0xFFD97706),
                                        modifier = Modifier.size(19.dp)
                                    )
                                }
                            }
                        }
                    )
                }
            }
        }
        return
    }
    val actions = listOf(
        Triple("Open Files → Apps & games", "Select any package to install", onOpenFilesApps)
    )
    val safeActionIdx = selectedIndex.coerceIn(0, actions.lastIndex)
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(settings.theme.screenBg)
            .padding(vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(Modifier.height(10.dp))
        Box(
            modifier = Modifier
                .size(52.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(Color(0xFFD97706).copy(alpha = 0.16f))
                .border(1.dp, Color(0xFFD97706).copy(alpha = 0.35f), RoundedCornerShape(14.dp)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Filled.Coffee,
                contentDescription = "App installer",
                tint = Color(0xFFD97706),
                modifier = Modifier.size(28.dp)
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = "No packages in Files",
            fontSize = 13.5.sp,
            fontWeight = FontWeight.Bold,
            color = settings.theme.textPrimary
        )
        Text(
            text = "Add an app or game package, then open it",
            fontSize = 10.5.sp,
            color = settings.theme.textSecondary
        )
        Spacer(Modifier.height(14.dp))
        actions.forEachIndexed { idx, (title, subtitle, action) ->
            S40ListRow(
                title = title,
                subtitle = subtitle,
                selected = idx == safeActionIdx,
                theme = settings.theme,
                fontScale = settings.fontScale,
                onClick = action
            )
        }
    }
}

@Composable
fun PermissionManagerScreen(
    apps: List<J2meAppEntity>,
    settings: S40Settings,
    selectedIndex: Int,
    records: List<PermissionRecordEntity> = emptyList(),
    onSelect: (Int) -> Unit,
    onOpenAppPerms: (String) -> Unit,
    onOpenHistory: () -> Unit,
    onResetAll: () -> Unit
) {
    val safeIdx = if (apps.isEmpty()) 0 else selectedIndex.coerceIn(0, apps.lastIndex)
    val listState = rememberLazyListState()
    LaunchedEffect(safeIdx, apps.size) {
        if (apps.isNotEmpty()) listState.ensureVisibleItem(safeIdx)
    }
    Column(modifier = Modifier.fillMaxSize().background(settings.theme.screenBg)) {
        if (apps.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text("No apps installed", fontSize = 13.sp, color = settings.theme.textSecondary)
            }
        } else {
            LazyColumn(state = listState, modifier = Modifier.weight(1f).padding(vertical = 4.dp)) {
                itemsIndexed(apps) { idx, app ->
                    val declared = PermissionManager.declaredPermissionsFromManifest(app.jadMeta)
                    val allowed = declared.count { p ->
                        val dec = PermissionDecision.fromId(records.find { it.appId == app.id && it.permission == p.id }?.decision ?: "ASK_EVERY_TIME")
                        dec == PermissionDecision.WHILE_USING || dec == PermissionDecision.ONLY_THIS_TIME
                    }
                    val denied = declared.count { p ->
                        val dec = PermissionDecision.fromId(records.find { it.appId == app.id && it.permission == p.id }?.decision ?: "ASK_EVERY_TIME")
                        dec == PermissionDecision.DONT_ALLOW
                    }
                    val badge = when {
                        declared.isEmpty() -> "No perms"
                        denied > 0 -> "$denied denied"
                        allowed > 0 -> "$allowed/${declared.size} allow"
                        else -> "${declared.size} perms"
                    }
                    S40ListRow(
                        title = app.name,
                        subtitle = "v${app.version} • ${app.sizeKb} KB",
                        trailing = badge,
                        selected = idx == safeIdx,
                        theme = settings.theme,
                        onClick = {
                            onSelect(idx)
                            onOpenAppPerms(app.id)
                        }
                    )
                }
            }
        }
    }
}

@Composable
fun AppPermissionDetailScreen(
    appId: String,
    appName: String,
    declaredPermissions: List<SandboxPermission>,
    records: List<PermissionRecordEntity>,
    settings: S40Settings,
    selectedIndex: Int = 0,
    appMetaSubtitle: String = "",
    onCycle: (SandboxPermission) -> Unit,
    onResetApp: () -> Unit,
    onUninstallApp: (() -> Unit)? = null
) {
    val safeIdx = if (declaredPermissions.isEmpty()) 0 else selectedIndex.coerceIn(0, declaredPermissions.lastIndex)
    val listState = rememberLazyListState()
    LaunchedEffect(safeIdx, declaredPermissions.size) {
        if (declaredPermissions.isNotEmpty()) listState.ensureVisibleItem(safeIdx)
    }

    Column(modifier = Modifier.fillMaxSize().background(settings.theme.screenBg)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(settings.theme.accent.copy(alpha = 0.08f))
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = appName,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = settings.theme.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (appMetaSubtitle.isNotBlank()) {
                Text(
                    text = appMetaSubtitle,
                    fontSize = 10.sp,
                    color = settings.theme.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (onUninstallApp != null || declaredPermissions.isNotEmpty()) {
                Spacer(Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (declaredPermissions.isNotEmpty()) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(8.dp))
                                .background(settings.theme.dividerColor.copy(alpha = 0.35f))
                                .border(1.dp, settings.theme.dividerColor, RoundedCornerShape(8.dp))
                                .testTag("app_detail_reset_perms_button")
                                .clickable { onResetApp() }
                                .padding(horizontal = 8.dp, vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "Reset perms",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = settings.theme.textPrimary
                            )
                        }
                    }
                    if (onUninstallApp != null) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color(0xFFD32F2F).copy(alpha = 0.14f))
                                .border(1.dp, Color(0xFFD32F2F).copy(alpha = 0.45f), RoundedCornerShape(8.dp))
                                .testTag("app_detail_uninstall_button")
                                .clickable { onUninstallApp() }
                                .padding(horizontal = 8.dp, vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "Uninstall",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFFD32F2F)
                            )
                        }
                    }
                }
            }
        }
        if (declaredPermissions.isEmpty()) {
            Box(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Security,
                        contentDescription = null,
                        tint = settings.theme.textSecondary.copy(alpha = 0.45f),
                        modifier = Modifier.size(34.dp)
                    )
                    Text(
                        text = "No permissions requested",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = settings.theme.textPrimary
                    )
                }
            }
        } else {
            LazyColumn(state = listState, modifier = Modifier.weight(1f)) {
                itemsIndexed(declaredPermissions) { idx, perm ->
                    val cur = PermissionDecision.fromId(
                        records.find { it.appId == appId && it.permission == perm.id }?.decision
                            ?: PermissionDecision.ASK_EVERY_TIME.id
                    )
                    val statusText = when (cur) {
                        PermissionDecision.DONT_ALLOW -> "Denied"
                        PermissionDecision.WHILE_USING -> "Allowed"
                        PermissionDecision.ONLY_THIS_TIME -> "Once"
                        PermissionDecision.ASK_EVERY_TIME -> "Ask"
                    }
                    S40ListRow(
                        title = perm.label,
                        subtitle = "${perm.description} • ${cur.label}",
                        trailing = statusText,
                        selected = idx == safeIdx,
                        theme = settings.theme,
                        onClick = { onCycle(perm) }
                    )
                }
            }
        }
    }
}

@Composable
fun PermissionHistoryScreen(
    logs: List<PermissionLogEntity>,
    settings: S40Settings,
    onClear: () -> Unit
) {
    Column(modifier = Modifier.fillMaxSize().background(settings.theme.screenBg)) {
        if (logs.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text("No access log entries", fontSize = 13.sp, color = settings.theme.textSecondary)
            }
        } else {
            LazyColumn(modifier = Modifier.weight(1f)) {
                itemsIndexed(logs) { _, l ->
                    S40ListRow(
                        title = "${l.appName}: ${l.permission}",
                        trailing = l.decision.take(10),
                        selected = false,
                        theme = settings.theme
                    )
                }
            }
        }
    }
}

@Composable
fun WebHomeScreen(
    settings: S40Settings,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    onNavigate: (S40Screen) -> Unit,
    onClearData: () -> Unit
) {
    val items: List<Triple<String, String, androidx.compose.ui.graphics.vector.ImageVector>> = listOf(
        Triple("Home page", settings.browserHome.removePrefix("https://"), Icons.Filled.Language),
        Triple("Go to address", "", Icons.Filled.Language),
        Triple("Bookmarks", "", Icons.Filled.Bookmark),
        Triple("History", "", Icons.Filled.History),
        Triple("Saved pages", "", Icons.Filled.Bookmark),
        Triple("Browser settings", "", Icons.Filled.Security),
        Triple("Clear privacy data", "", Icons.Filled.History)
    )
    val safeIdx = selectedIndex.coerceIn(0, items.lastIndex)
    val listState = rememberLazyListState()
    LaunchedEffect(safeIdx) { listState.ensureVisibleItem(safeIdx) }

    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .background(settings.theme.screenBg)
            .padding(vertical = 4.dp)
    ) {
        itemsIndexed(items) { idx, meta ->
            val isSel = idx == safeIdx
            S40ListRow(
                title = meta.first,
                subtitle = meta.second,
                selected = isSel,
                theme = settings.theme,
                leading = {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(RoundedCornerShape(9.dp))
                            .background(if (isSel) Color.White.copy(alpha = 0.22f) else settings.theme.accent.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(meta.third, contentDescription = null, tint = if (isSel) Color.White else settings.theme.accent, modifier = Modifier.size(19.dp))
                    }
                }
            )
        }
    }
}

/**
 * In-app browser powered by the device's real Chromium / Android System WebView engine
 * using the genuine Android device identity (User-Agent), strict HTTPS/TLS 1.2/1.3,
 * persistent cookies & DOM storage, Safe Browsing, and D-pad arrow cursor navigation.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun WebBrowserScreen(
    url: String,
    settings: S40Settings,
    cursorX: Float,
    cursorY: Float,
    clickEvent: Int,
    scrollDelta: Pair<Int, Int>,
    backEvent: Int,
    reloadEvent: Int,
    onUrlChanged: (String) -> Unit = {}
) {
    var addr by remember(url) { mutableStateOf(com.example.engine.BrowserEnvironment.normalizeHttpsUrl(url)) }
    var lastLoadedUrl by remember { mutableStateOf("") }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var progress by remember { mutableIntStateOf(0) }
    var sslWarning by remember { mutableStateOf<String?>(null) }
    var pageError by remember { mutableStateOf<String?>(null) }
    val density = LocalDensity.current

    DisposableEffect(Unit) {
        onDispose {
            try {
                android.webkit.CookieManager.getInstance().flush()
            } catch (_: Exception) {
            }
            webViewRef?.stopLoading()
            webViewRef?.destroy()
            webViewRef = null
        }
    }

    LaunchedEffect(clickEvent) {
        if (clickEvent > 0) {
            webViewRef?.evaluateJavascript(
                """
                (function() {
                  var x = Math.round(window.innerWidth * $cursorX);
                  var y = Math.round(window.innerHeight * $cursorY);
                  var el = document.elementFromPoint(x, y);
                  if (el) {
                    el.focus && el.focus();
                    el.click && el.click();
                  }
                })();
                """.trimIndent(),
                null
            )
        }
    }

    LaunchedEffect(scrollDelta.first) {
        if (scrollDelta.first > 0) {
            webViewRef?.scrollBy(0, scrollDelta.second)
        }
    }

    LaunchedEffect(backEvent) {
        if (backEvent > 0 && webViewRef?.canGoBack() == true) {
            sslWarning = null
            pageError = null
            webViewRef?.goBack()
        }
    }

    LaunchedEffect(reloadEvent) {
        if (reloadEvent > 0) {
            sslWarning = null
            pageError = null
            webViewRef?.reload()
        }
    }

    val isSecure = addr.lowercase(Locale.US).startsWith("https://") && sslWarning == null

    Column(modifier = Modifier.fillMaxSize().background(Color.White)) {
        // Ultra-slim headerless HTTPS address pill with live TLS padlock indicator
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(26.dp)
                .background(settings.theme.statusBarBg)
                .padding(horizontal = 6.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(20.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color.White.copy(alpha = 0.94f))
                    .padding(horizontal = 7.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Security,
                        contentDescription = if (isSecure) "Secure HTTPS" else "Insecure connection",
                        tint = if (isSecure) Color(0xFF1B8A3A) else Color(0xFFD32F2F),
                        modifier = Modifier.size(11.dp)
                    )
                    Text(
                        text = addr.removePrefix("https://").removePrefix("http://"),
                        fontFamily = S40Mono,
                        fontSize = 11.sp,
                        color = Color(0xFF102030),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            if (progress in 1..99) {
                Text("${progress}%", fontFamily = S40Mono, fontSize = 11.sp, color = Color.White)
            }
        }

        if (progress in 1..99) {
            LinearProgressIndicator(
                progress = { progress / 100f },
                color = Color(0xFF42A5F5),
                trackColor = Color(0xFFE3F2FD),
                modifier = Modifier.fillMaxWidth().height(2.5.dp)
            )
        }

        if (sslWarning != null) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFFB71C1C))
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            ) {
                Text(
                    text = sslWarning.orEmpty(),
                    fontSize = 11.sp,
                    color = Color.White,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        } else if (pageError != null) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF37474F))
                    .padding(horizontal = 8.dp, vertical = 3.dp)
            ) {
                Text(
                    text = pageError.orEmpty(),
                    fontSize = 11.sp,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        BoxWithConstraints(modifier = Modifier.weight(1f).fillMaxWidth()) {
            val viewW = with(density) { maxWidth.toPx() }
            val viewH = with(density) { maxHeight.toPx() }

            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    val realUa = com.example.engine.BrowserEnvironment.realDeviceUserAgent(ctx)
                    WebView(ctx).apply {
                        val cm = android.webkit.CookieManager.getInstance()
                        cm.setAcceptCookie(true)
                        cm.setAcceptThirdPartyCookies(this, true)

                        this.settings.javaScriptEnabled = settings.browserJs
                        this.settings.javaScriptCanOpenWindowsAutomatically = false
                        this.settings.loadsImagesAutomatically = settings.browserImages && settings.configPreferredBrowser != "Lite Data"
                        this.settings.domStorageEnabled = true
                        this.settings.useWideViewPort = true
                        this.settings.loadWithOverviewMode = true
                        this.settings.setSupportZoom(true)
                        this.settings.builtInZoomControls = true
                        this.settings.displayZoomControls = false
                        this.settings.mediaPlaybackRequiresUserGesture = false
                        this.settings.mixedContentMode = if (settings.configTlsRequired) {
                            android.webkit.WebSettings.MIXED_CONTENT_NEVER_ALLOW
                        } else {
                            android.webkit.WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                        }
                        this.settings.allowFileAccess = false
                        this.settings.allowContentAccess = false
                        this.settings.cacheMode = if (settings.configPreferredBrowser == "Lite Data" || settings.configPreferredBrowser == "Nokia Proxy") {
                            android.webkit.WebSettings.LOAD_CACHE_ELSE_NETWORK
                        } else {
                            android.webkit.WebSettings.LOAD_DEFAULT
                        }
                        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                            this.settings.safeBrowsingEnabled = true
                        }
                        // Authentic real Android device Chromium UA (never a fake Series 40 string)
                        this.settings.userAgentString = realUa

                        webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                                val reqUri = request?.url ?: return false
                                val scheme = reqUri.scheme?.lowercase(Locale.US).orEmpty()
                                val isMainFrame = request.isForMainFrame
                                if (scheme == "https" || scheme == "http") {
                                    if (!isMainFrame) return false
                                    val target = com.example.engine.BrowserEnvironment.normalizeHttpsUrl(reqUri.toString(), settings.configTlsRequired)
                                    addr = target
                                    lastLoadedUrl = target
                                    onUrlChanged(target)
                                    if (settings.configTlsRequired && scheme == "http" && target.startsWith("https://")) {
                                        view?.loadUrl(target)
                                        return true
                                    }
                                    sslWarning = null
                                    pageError = null
                                    return false
                                }
                                // Block unsafe/non-web schemes inside the embedded browser
                                return isMainFrame
                            }

                            override fun onPageStarted(view: WebView?, startedUrl: String?, favicon: android.graphics.Bitmap?) {
                                if (!startedUrl.isNullOrBlank()) {
                                    addr = startedUrl
                                    lastLoadedUrl = startedUrl
                                    onUrlChanged(startedUrl)
                                }
                                sslWarning = null
                                pageError = null
                            }

                            override fun onPageFinished(view: WebView?, finishedUrl: String?) {
                                if (!finishedUrl.isNullOrBlank()) {
                                    addr = finishedUrl
                                    lastLoadedUrl = finishedUrl
                                    onUrlChanged(finishedUrl)
                                }
                                try {
                                    android.webkit.CookieManager.getInstance().flush()
                                } catch (_: Exception) {
                                }
                            }

                            override fun onReceivedSslError(
                                view: WebView?,
                                handler: android.webkit.SslErrorHandler?,
                                error: android.net.http.SslError?
                            ) {
                                // Never bypass TLS certificate errors — protect login credentials & tokens
                                handler?.cancel()
                                val reason = when (error?.primaryError) {
                                    android.net.http.SslError.SSL_EXPIRED -> "Certificate expired"
                                    android.net.http.SslError.SSL_IDMISMATCH -> "Hostname mismatch"
                                    android.net.http.SslError.SSL_UNTRUSTED -> "Untrusted certificate"
                                    android.net.http.SslError.SSL_NOTYETVALID -> "Certificate not yet valid"
                                    else -> "TLS error"
                                }
                                sslWarning = "Blocked insecure connection: $reason"
                            }

                            override fun onReceivedError(
                                view: WebView?,
                                request: WebResourceRequest?,
                                error: android.webkit.WebResourceError?
                            ) {
                                if (request?.isForMainFrame == true) {
                                    pageError = error?.description?.toString() ?: "Connection failed"
                                }
                            }
                        }
                        webChromeClient = object : WebChromeClient() {
                            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                progress = newProgress
                            }

                            override fun onPermissionRequest(request: android.webkit.PermissionRequest?) {
                                // Deny undeclared web camera/mic access silently for security
                                request?.deny()
                            }

                            override fun onGeolocationPermissionsShowPrompt(
                                origin: String?,
                                callback: android.webkit.GeolocationPermissions.Callback?
                            ) {
                                callback?.invoke(origin, false, false)
                            }
                        }
                        val safeInitial = com.example.engine.BrowserEnvironment.normalizeHttpsUrl(url, settings.configTlsRequired)
                        lastLoadedUrl = safeInitial
                        loadUrl(safeInitial)
                        webViewRef = this
                    }
                },
                update = { view ->
                    view.settings.javaScriptEnabled = settings.browserJs
                    view.settings.loadsImagesAutomatically = settings.browserImages && settings.configPreferredBrowser != "Lite Data"
                    view.settings.mixedContentMode = if (settings.configTlsRequired) {
                        android.webkit.WebSettings.MIXED_CONTENT_NEVER_ALLOW
                    } else {
                        android.webkit.WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                    }
                    view.settings.cacheMode = if (settings.configPreferredBrowser == "Lite Data" || settings.configPreferredBrowser == "Nokia Proxy") {
                        android.webkit.WebSettings.LOAD_CACHE_ELSE_NETWORK
                    } else {
                        android.webkit.WebSettings.LOAD_DEFAULT
                    }
                    val safeUrl = com.example.engine.BrowserEnvironment.normalizeHttpsUrl(url, settings.configTlsRequired)
                    if (safeUrl != lastLoadedUrl) {
                        lastLoadedUrl = safeUrl
                        sslWarning = null
                        pageError = null
                        view.loadUrl(safeUrl)
                    }
                }
            )

            // Iconic crisp Nokia S40 arrow pointer gliding via physical D-pad
            Canvas(
                modifier = Modifier
                    .offset {
                        IntOffset(
                            x = (cursorX * viewW).roundToInt(),
                            y = (cursorY * viewH).roundToInt()
                        )
                    }
                    .size(26.dp)
            ) {
                val p = Path().apply {
                    moveTo(0f, 0f)
                    lineTo(0f, size.height * 0.82f)
                    lineTo(size.width * 0.25f, size.height * 0.62f)
                    lineTo(size.width * 0.44f, size.height * 0.94f)
                    lineTo(size.width * 0.58f, size.height * 0.86f)
                    lineTo(size.width * 0.39f, size.height * 0.56f)
                    lineTo(size.width * 0.70f, size.height * 0.54f)
                    close()
                }
                drawPath(path = p, color = Color.White)
                drawPath(path = p, color = Color.Black, style = Stroke(width = 2.2f))
            }
        }
    }
}

@Composable
fun BookmarksListScreen(
    folder: String,
    bookmarks: List<BookmarkEntity>,
    settings: S40Settings,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    onOpenUrl: (String) -> Unit
) {
    val list = bookmarks.filter { it.folder == folder }
    val safeIdx = if (list.isEmpty()) 0 else selectedIndex.coerceIn(0, list.lastIndex)
    val listState = rememberLazyListState()
    LaunchedEffect(safeIdx, list.size) {
        if (list.isNotEmpty()) listState.ensureVisibleItem(safeIdx)
    }
    if (list.isEmpty()) {
        Box(Modifier.fillMaxSize().background(settings.theme.screenBg), contentAlignment = Alignment.Center) {
            Text("Empty $folder", fontSize = 13.sp, color = settings.theme.textSecondary)
        }
    } else {
        LazyColumn(state = listState, modifier = Modifier.fillMaxSize().background(settings.theme.screenBg)) {
            itemsIndexed(list) { idx, b ->
                S40ListRow(
                    title = b.title,
                    subtitle = b.url,
                    selected = idx == safeIdx,
                    theme = settings.theme,
                    onClick = {
                        onSelect(idx)
                        onOpenUrl(b.url)
                    }
                )
            }
        }
    }
}

@Composable
fun CompatReportScreen(settings: S40Settings) {
    InfoDocumentScreen(lines = J2meRuntime.compatibilityReport, settings = settings)
}
