package com.example.engine

import com.example.model.S40Key
import com.example.nativeos.NokiaNativeBridge
import com.example.sdk.AdaptiveViewport
import com.example.sdk.NokiaDisplayProfile
import com.example.sdk.NokiaScaleMode
import com.example.sdk.NokiaViewportObserver
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject
import kotlin.random.Random

/**
 * Legacy CLDC/MIDP lifecycle states.
 */
enum class MidletState { IDLE, ACTIVE, PAUSED, DESTROYED }

data class J2meCanvasSnapshot(
    val appId: String,
    val appName: String,
    val state: MidletState,
    val midletClass: String,
    val score: Int = 0,
    val highScore: Int = 0,
    val gameOver: Boolean = false,
    val gridCols: Int = 16,
    val gridRows: Int = 14,
    val viewport: AdaptiveViewport = AdaptiveViewport(),
    val nativeTick: Int = 0,
    // Snake state
    val snakeBody: List<Pair<Int, Int>> = listOf(5 to 6, 4 to 6, 3 to 6),
    val snakeFood: Pair<Int, Int> = 9 to 6,
    val snakeDir: Int = 1, // 0=up,1=right,2=down,3=left
    // Space Impact state
    val shipY: Int = 4,
    val bullets: List<Pair<Int, Int>> = emptyList(),
    val enemies: List<Pair<Int, Int>> = emptyList(),
    val lives: Int = 3,
    // Converter state
    val convCategoryIdx: Int = 0,
    val convInput: String = "100",
    // World Pulse (Extended API sandbox tester)
    val pulseLog: List<String> = emptyList(),
    val statusText: String = "MIDlet running"
)

interface J2meHostBridge {
    fun requestPermission(
        appId: String,
        appName: String,
        permission: SandboxPermission,
        reason: String,
        onResult: (Boolean) -> Unit
    )
    fun vibrate(ms: Long)
    fun beep(freq: Double, ms: Int)
    fun saveRms(appId: String, rmsJson: String)
    fun showToast(text: String)
}

/**
 * Two-layer Java ME Runtime:
 * 1) Legacy compatibility layer (CLDC 1.1 / MIDP 2.0 lifecycle, Canvas, RMS)
 * 2) Extended API layer (strictly gated through PermissionManager sandbox)
 */
class J2meRuntime(private val host: J2meHostBridge) : NokiaViewportObserver {
    private val _snapshot = MutableStateFlow(J2meCanvasSnapshot("", "", MidletState.IDLE, ""))
    val snapshot: StateFlow<J2meCanvasSnapshot> = _snapshot.asStateFlow()

    private val rmsCache = mutableMapOf<String, JSONObject>()
    private var activeDeclaredPermissions: Set<SandboxPermission> = emptySet()
    private var activeViewport: AdaptiveViewport = NokiaNativeBridge.viewportState.value

    override fun onViewportChanged(viewport: AdaptiveViewport) {
        activeViewport = viewport
        val cur = _snapshot.value
        if (cur.state == MidletState.IDLE || cur.state == MidletState.DESTROYED) return
        when (cur.midletClass) {
            "SnakeMidlet" -> {
                val (cols, rows) = viewport.snakeGridSize()
                val clampedBody = cur.snakeBody.map { (x, y) -> x.coerceIn(0, cols - 1) to y.coerceIn(0, rows - 1) }
                val clampedFood = cur.snakeFood.first.coerceIn(0, cols - 1) to cur.snakeFood.second.coerceIn(0, rows - 1)
                _snapshot.value = cur.copy(
                    viewport = viewport,
                    gridCols = cols,
                    gridRows = rows,
                    snakeBody = clampedBody,
                    snakeFood = clampedFood
                )
            }
            "SpaceImpactMidlet" -> {
                val (cols, rows) = viewport.spaceGridSize()
                _snapshot.value = cur.copy(
                    viewport = viewport,
                    gridCols = cols,
                    gridRows = rows,
                    shipY = cur.shipY.coerceIn(0, rows - 1),
                    bullets = cur.bullets.filter { it.first in 0 until cols && it.second in 0 until rows },
                    enemies = cur.enemies.map { (ex, ey) -> ex.coerceIn(0, cols - 1) to ey.coerceIn(0, rows - 1) }
                )
            }
            else -> {
                _snapshot.value = cur.copy(viewport = viewport)
            }
        }
    }

    // Layer 1: Lifecycle
    fun startApp(
        appId: String,
        appName: String,
        midletClass: String,
        initialRmsJson: String,
        declaredPermissions: Set<SandboxPermission> = emptySet(),
        displayProfile: NokiaDisplayProfile = NokiaDisplayProfile.AUTO_NATIVE,
        scaleMode: NokiaScaleMode = NokiaScaleMode.ADAPTIVE
    ) {
        activeDeclaredPermissions = declaredPermissions
        val targetW = if (displayProfile.baseW > 0) displayProfile.baseW else 128
        val targetH = if (displayProfile.baseH > 0) displayProfile.baseH else 160
        activeViewport = NokiaNativeBridge.resolveViewport(targetW, targetH, scaleMode)

        val json = try { JSONObject(initialRmsJson) } catch (_: Exception) { JSONObject() }
        rmsCache[appId] = json
        val hi = json.optInt("highScore", 0)
        val (snakeCols, snakeRows) = activeViewport.snakeGridSize()
        val (spaceCols, spaceRows) = activeViewport.spaceGridSize()

        _snapshot.value = when (midletClass) {
            "SnakeMidlet" -> J2meCanvasSnapshot(
                appId = appId,
                appName = appName,
                state = MidletState.ACTIVE,
                midletClass = midletClass,
                score = 0,
                highScore = hi,
                gridCols = snakeCols,
                gridRows = snakeRows,
                viewport = activeViewport,
                snakeBody = listOf(
                    (snakeCols / 2).coerceAtLeast(3) to (snakeRows / 2),
                    (snakeCols / 2 - 1).coerceAtLeast(2) to (snakeRows / 2),
                    (snakeCols / 2 - 2).coerceAtLeast(1) to (snakeRows / 2)
                ),
                snakeFood = ((snakeCols * 3) / 4).coerceAtMost(snakeCols - 1) to (snakeRows / 2),
                snakeDir = 1,
                statusText = "Arrows/2-4-6-8 • ${snakeCols}x${snakeRows}"
            )
            "SpaceImpactMidlet" -> J2meCanvasSnapshot(
                appId = appId,
                appName = appName,
                state = MidletState.ACTIVE,
                midletClass = midletClass,
                score = 0,
                highScore = hi,
                gridCols = spaceCols,
                gridRows = spaceRows,
                viewport = activeViewport,
                shipY = spaceRows / 2,
                enemies = listOf((spaceCols - 3) to (spaceRows / 4).coerceAtLeast(1), (spaceCols - 1) to ((spaceRows * 2) / 3)),
                lives = 3,
                statusText = "2/8 move, 5/OK fire • ${spaceCols}x${spaceRows}"
            )
            "NativeDisplayMidlet" -> J2meCanvasSnapshot(
                appId = appId,
                appName = appName,
                state = MidletState.ACTIVE,
                midletClass = midletClass,
                viewport = activeViewport,
                nativeTick = 0,
                statusText = "C++ Core • ${activeViewport.logicalW}x${activeViewport.logicalH} (${activeViewport.scalePercent}%)"
            )
            "ConverterMidlet" -> J2meCanvasSnapshot(
                appId = appId,
                appName = appName,
                state = MidletState.ACTIVE,
                midletClass = midletClass,
                viewport = activeViewport,
                convCategoryIdx = 0,
                convInput = "100",
                statusText = "◄► category, 0-9 value"
            )
            "WorldPulseMidlet" -> J2meCanvasSnapshot(
                appId = appId,
                appName = appName,
                state = MidletState.ACTIVE,
                midletClass = midletClass,
                viewport = activeViewport,
                pulseLog = listOf("CLDC-1.1 / Nokia SDK ready", NokiaNativeBridge.getTelemetry(), "Press 1-5 to test APIs"),
                statusText = "Sandbox API tester"
            )
            else -> {
                val jarFile = java.io.File(midletClass.removePrefix("file://"))
                val lines = if (jarFile.exists() && midletClass.endsWith(".jar", true)) {
                    val info = FileStorageEngine.parseJarFile(jarFile)
                    val perms = PermissionManager.declaredPermissionsFromManifest(info.rawManifest)
                    buildList {
                        add("JAR: ${jarFile.name} (${info.sizeKb} KB)")
                        add("Name: ${info.name}")
                        add("Vendor: ${info.vendor}")
                        add("Version: ${info.version}")
                        add("Profile: ${info.profile} / ${info.config}")
                        add("Main class: ${info.mainClass}")
                        add("Permissions: ${if (perms.isEmpty()) "None" else perms.joinToString { it.label }}")
                        add("Entries: ${info.entryCount} (${info.classEntries.size} classes)")
                        info.classEntries.take(6).forEach { add("• $it") }
                    }
                } else {
                    listOf("MIDlet: $appName", "Class: $midletClass")
                }
                J2meCanvasSnapshot(
                    appId = appId,
                    appName = appName,
                    state = MidletState.ACTIVE,
                    midletClass = midletClass,
                    pulseLog = lines,
                    statusText = if (jarFile.exists()) "JAR manifest" else "MIDlet"
                )
            }
        }
    }

    fun pauseApp() {
        val cur = _snapshot.value
        if (cur.state == MidletState.ACTIVE) {
            _snapshot.value = cur.copy(state = MidletState.PAUSED, statusText = "Paused")
        }
    }

    fun resumeApp() {
        val cur = _snapshot.value
        if (cur.state == MidletState.PAUSED) {
            _snapshot.value = cur.copy(state = MidletState.ACTIVE, statusText = "Resumed")
        }
    }

    fun destroyApp() {
        val cur = _snapshot.value
        _snapshot.value = cur.copy(state = MidletState.DESTROYED)
    }

    // Tick called periodically from coroutine loop while ACTIVE
    fun tick() {
        val cur = _snapshot.value
        if (cur.state != MidletState.ACTIVE || cur.gameOver) return
        when (cur.midletClass) {
            "SnakeMidlet" -> tickSnake(cur)
            "SpaceImpactMidlet" -> tickSpaceImpact(cur)
            "NativeDisplayMidlet" -> _snapshot.value = cur.copy(
                nativeTick = cur.nativeTick + 1,
                statusText = "C++ Core • ${cur.viewport.logicalW}x${cur.viewport.logicalH} (${cur.viewport.scalePercent}%)"
            )
        }
    }

    private fun tickSnake(cur: J2meCanvasSnapshot) {
        val cols = cur.gridCols.coerceAtLeast(12)
        val rows = cur.gridRows.coerceAtLeast(10)
        val head = cur.snakeBody.first()
        val next = when (cur.snakeDir) {
            0 -> head.first to (head.second - 1 + rows) % rows
            1 -> (head.first + 1) % cols to head.second
            2 -> head.first to (head.second + 1) % rows
            else -> (head.first - 1 + cols) % cols to head.second
        }
        if (next in cur.snakeBody) {
            val newHi = maxOf(cur.highScore, cur.score)
            saveRmsScore(cur.appId, newHi)
            triggerVibration(cur, 120L)
            host.beep(260.0, 140)
            _snapshot.value = cur.copy(gameOver = true, highScore = newHi, statusText = "Game Over! OK restart")
            return
        }
        val ate = next == cur.snakeFood
        val newBody = listOf(next) + if (ate) cur.snakeBody else cur.snakeBody.dropLast(1)
        val newScore = if (ate) cur.score + 10 else cur.score
        val newFood = if (ate) {
            host.beep(980.0, 45)
            triggerVibration(cur, 28L)
            var candidate = Random.nextInt(cols) to Random.nextInt(rows)
            var attempts = 0
            while (candidate in newBody && attempts < 64) {
                candidate = Random.nextInt(cols) to Random.nextInt(rows)
                attempts++
            }
            candidate
        } else cur.snakeFood
        val newHi = maxOf(cur.highScore, newScore)
        if (ate && newHi > cur.highScore) saveRmsScore(cur.appId, newHi)
        _snapshot.value = cur.copy(
            snakeBody = newBody,
            snakeFood = newFood,
            score = newScore,
            highScore = newHi
        )
    }

    private fun tickSpaceImpact(cur: J2meCanvasSnapshot) {
        val cols = cur.gridCols.coerceAtLeast(12)
        val rows = cur.gridRows.coerceAtLeast(7)
        val movedBullets = cur.bullets.map { it.first + 1 to it.second }.filter { it.first < cols }
        var movedEnemies = cur.enemies.map { it.first - 1 to it.second }
        if (Random.nextInt(100) < 35) {
            movedEnemies = movedEnemies + (cols - 1 to Random.nextInt(rows))
        }
        var score = cur.score
        var lives = cur.lives
        val survivingBullets = mutableListOf<Pair<Int, Int>>()
        val survivingEnemies = movedEnemies.toMutableList()
        for (b in movedBullets) {
            val hit = survivingEnemies.find { it.first == b.first && it.second == b.second }
                ?: survivingEnemies.find { it.first == b.first - 1 && it.second == b.second }
            if (hit != null) {
                survivingEnemies.remove(hit)
                score += 15
                host.beep(1040.0, 35)
            } else {
                survivingBullets.add(b)
            }
        }
        val crashed = survivingEnemies.filter { it.first <= 1 && it.second == cur.shipY }
        if (crashed.isNotEmpty()) {
            survivingEnemies.removeAll(crashed)
            lives -= 1
            host.beep(220.0, 110)
            triggerVibration(cur, 100L)
        }
        val filteredEnemies = survivingEnemies.filter { it.first >= 0 }
        val newHi = maxOf(cur.highScore, score)
        if (lives <= 0) {
            saveRmsScore(cur.appId, newHi)
            _snapshot.value = cur.copy(
                enemies = filteredEnemies,
                bullets = survivingBullets,
                score = score,
                highScore = newHi,
                lives = 0,
                gameOver = true,
                statusText = "Destroyed! OK restart"
            )
        } else {
            _snapshot.value = cur.copy(
                enemies = filteredEnemies,
                bullets = survivingBullets,
                score = score,
                highScore = newHi,
                lives = lives
            )
        }
    }

    // Layer 1: Key Event Handler
    fun handleKey(key: S40Key) {
        val cur = _snapshot.value
        if (cur.state != MidletState.ACTIVE) {
            if (cur.state == MidletState.PAUSED && key == S40Key.SELECT) resumeApp()
            return
        }
        when (cur.midletClass) {
            "SnakeMidlet" -> {
                if (cur.gameOver && (key == S40Key.SELECT || key == S40Key.NUM_5)) {
                    startApp(
                        cur.appId, cur.appName, cur.midletClass,
                        (rmsCache[cur.appId] ?: JSONObject()).toString(),
                        activeDeclaredPermissions,
                        scaleMode = activeViewport.mode
                    )
                    return
                }
                val newDir = when (key) {
                    S40Key.DPAD_UP, S40Key.NUM_2 -> if (cur.snakeDir != 2) 0 else cur.snakeDir
                    S40Key.DPAD_RIGHT, S40Key.NUM_6 -> if (cur.snakeDir != 3) 1 else cur.snakeDir
                    S40Key.DPAD_DOWN, S40Key.NUM_8 -> if (cur.snakeDir != 0) 2 else cur.snakeDir
                    S40Key.DPAD_LEFT, S40Key.NUM_4 -> if (cur.snakeDir != 1) 3 else cur.snakeDir
                    else -> cur.snakeDir
                }
                _snapshot.value = cur.copy(snakeDir = newDir)
            }
            "SpaceImpactMidlet" -> {
                val maxRow = (cur.gridRows - 1).coerceAtLeast(1)
                if (cur.gameOver && (key == S40Key.SELECT || key == S40Key.NUM_5)) {
                    startApp(
                        cur.appId, cur.appName, cur.midletClass,
                        (rmsCache[cur.appId] ?: JSONObject()).toString(),
                        activeDeclaredPermissions,
                        scaleMode = activeViewport.mode
                    )
                    return
                }
                when (key) {
                    S40Key.DPAD_UP, S40Key.NUM_2 -> _snapshot.value = cur.copy(shipY = (cur.shipY - 1).coerceAtLeast(0))
                    S40Key.DPAD_DOWN, S40Key.NUM_8 -> _snapshot.value = cur.copy(shipY = (cur.shipY + 1).coerceAtMost(maxRow))
                    S40Key.SELECT, S40Key.NUM_5, S40Key.DPAD_RIGHT -> {
                        host.beep(1320.0, 28)
                        _snapshot.value = cur.copy(bullets = cur.bullets + (2 to cur.shipY))
                    }
                    else -> Unit
                }
            }
            "ConverterMidlet" -> {
                val digit = when (key) {
                    S40Key.NUM_0 -> "0"
                    S40Key.NUM_1 -> "1"
                    S40Key.NUM_2 -> "2"
                    S40Key.NUM_3 -> "3"
                    S40Key.NUM_4 -> "4"
                    S40Key.NUM_5 -> "5"
                    S40Key.NUM_6 -> "6"
                    S40Key.NUM_7 -> "7"
                    S40Key.NUM_8 -> "8"
                    S40Key.NUM_9 -> "9"
                    S40Key.STAR -> "."
                    else -> null
                }
                when {
                    key == S40Key.DPAD_LEFT || key == S40Key.DPAD_UP ->
                        _snapshot.value = cur.copy(convCategoryIdx = (cur.convCategoryIdx + 3) % 4)
                    key == S40Key.DPAD_RIGHT || key == S40Key.DPAD_DOWN ->
                        _snapshot.value = cur.copy(convCategoryIdx = (cur.convCategoryIdx + 1) % 4)
                    key == S40Key.HASH ->
                        _snapshot.value = cur.copy(convInput = cur.convInput.dropLast(1).ifEmpty { "0" })
                    digit != null -> {
                        val base = if (cur.convInput == "0" && digit != ".") "" else cur.convInput
                        if (digit == "." && "." in base) return
                        _snapshot.value = cur.copy(convInput = (base + digit).take(9))
                    }
                }
            }
            "WorldPulseMidlet" -> {
                when (key) {
                    S40Key.NUM_1 -> callExtendedApi(cur, SandboxPermission.INTERNET, "Fetch UTC network status") {
                        appendLog("HTTP 200 OK — Simulated S40 gateway")
                    }
                    S40Key.NUM_2 -> callExtendedApi(cur, SandboxPermission.LOCATION, "Read cell tower region") {
                        appendLog("Cell: MCC 244 / MNC 05 (Helsinki sim)")
                    }
                    S40Key.NUM_3 -> callExtendedApi(cur, SandboxPermission.NOTIFICATIONS, "Show popup status alert") {
                        host.showToast("World Pulse: Alert sent!")
                        appendLog("Notification displayed")
                    }
                    S40Key.NUM_4 -> callExtendedApi(cur, SandboxPermission.CAMERA, "Read camera sensor metadata") {
                        appendLog("Camera hook ready (simulated 2MP)")
                    }
                    S40Key.NUM_5, S40Key.SELECT -> callExtendedApi(cur, SandboxPermission.VIBRATION, "Pulse haptic alert") {
                        host.vibrate(140L)
                        appendLog("Vibrate(140ms) executed")
                    }
                    else -> Unit
                }
            }
            else -> Unit
        }
    }

    // Layer 2: Strictly gated extended APIs (blocked silently if NOT declared in manifest)
    private fun triggerVibration(cur: J2meCanvasSnapshot, ms: Long) {
        if (SandboxPermission.VIBRATION !in activeDeclaredPermissions) return
        host.requestPermission(cur.appId, cur.appName, SandboxPermission.VIBRATION, "Vibrate device") { granted ->
            if (granted) host.vibrate(ms)
        }
    }

    private fun callExtendedApi(
        cur: J2meCanvasSnapshot,
        permission: SandboxPermission,
        reason: String,
        onAllowed: () -> Unit
    ) {
        if (permission !in activeDeclaredPermissions) {
            appendLog("BLOCKED (undeclared): ${permission.label}")
            return
        }
        host.requestPermission(cur.appId, cur.appName, permission, reason) { granted ->
            if (granted) {
                onAllowed()
            } else {
                appendLog("DENIED: ${permission.label}")
            }
        }
    }

    private fun appendLog(line: String) {
        val cur = _snapshot.value
        _snapshot.value = cur.copy(pulseLog = (cur.pulseLog + line).takeLast(7))
    }

    private fun saveRmsScore(appId: String, score: Int) {
        val json = rmsCache.getOrPut(appId) { JSONObject() }
        json.put("highScore", score)
        host.saveRms(appId, json.toString())
    }

    companion object {
        fun parseJadMetadata(raw: String): Map<String, String> =
            raw.lines()
                .mapNotNull { line ->
                    val idx = line.indexOf(':')
                    if (idx > 0) line.substring(0, idx).trim() to line.substring(idx + 1).trim() else null
                }
                .toMap()

        val compatibilityReport: List<Pair<String, String>> = listOf(
            "OS Core & HAL" to "C++17 Core + C11 HAL + CMake (Linux/Android)",
            "Adaptive Display" to "Density-independent logical viewport & auto-fit",
            "CLDC-1.1 Core" to "Supported (lifecycle, RMS, basic math)",
            "MIDP-2.0 Canvas" to "Supported (Snake, Space Impact adaptive)",
            "MIDP-2.0 Game Keys" to "Supported (D-pad + 2/4/5/6/8 mapped)",
            "RMS RecordStore" to "Supported (Phone memory)",
            "App access controls" to "Strict manifest-declared runtime permissions",
            "Raw JVM .class bytecode" to "JAD manifest install supported"
        )
    }
}
