package com.example.j2me

/**
 * Native implementation of MIDP 2.0 `javax.microedition.lcdui.game` scene graph classes:
 * `Layer`, `LayerManager`, `Sprite`, and `TiledLayer`.
 */
internal object MidpGameApiHandler {

    open class LayerState(
        var x: Int = 0,
        var y: Int = 0,
        var visible: Boolean = true
    ) {
        open fun getWidth(): Int = 0
        open fun getHeight(): Int = 0
        open fun paint(g: MidpGraphics) {}
    }

    class SpriteState(
        var image: MidpImage,
        var frameWidth: Int,
        var frameHeight: Int
    ) : LayerState() {
        var transform: Int = 0
        var refX: Int = 0
        var refY: Int = 0
        var colX: Int = 0
        var colY: Int = 0
        var colW: Int = frameWidth
        var colH: Int = frameHeight
        var rawFrameCount: Int = computeRawFrameCount(image, frameWidth, frameHeight)
        var frameSequence: IntArray = IntArray(rawFrameCount) { it }
        var seqIndex: Int = 0

        private val cols: Int get() = (image.width / frameWidth.coerceAtLeast(1)).coerceAtLeast(1)

        override fun getWidth(): Int = if (isTransposed(transform)) frameHeight else frameWidth
        override fun getHeight(): Int = if (isTransposed(transform)) frameWidth else frameHeight

        fun setImage(newImage: MidpImage, newFrameWidth: Int, newFrameHeight: Int) {
            val sizeChanged = newFrameWidth != frameWidth || newFrameHeight != frameHeight
            image = newImage
            frameWidth = newFrameWidth.coerceAtLeast(1)
            frameHeight = newFrameHeight.coerceAtLeast(1)
            rawFrameCount = computeRawFrameCount(image, frameWidth, frameHeight)
            if (sizeChanged || frameSequence.isEmpty()) {
                frameSequence = IntArray(rawFrameCount) { it }
                seqIndex = 0
                colX = 0
                colY = 0
                colW = frameWidth
                colH = frameHeight
            } else {
                seqIndex = seqIndex.coerceIn(0, frameSequence.lastIndex)
            }
        }

        fun replaceFrameSequence(seq: IntArray?) {
            frameSequence = if (seq == null || seq.isEmpty()) {
                IntArray(rawFrameCount) { it }
            } else {
                seq.copyOf()
            }
            seqIndex = 0
        }

        fun currentRawFrame(): Int {
            if (frameSequence.isEmpty()) return 0
            return frameSequence[seqIndex.coerceIn(0, frameSequence.lastIndex)]
                .coerceIn(0, (rawFrameCount - 1).coerceAtLeast(0))
        }

        fun setRefPixelPosition(rx: Int, ry: Int) {
            x = rx - refX
            y = ry - refY
        }

        fun bounds(): IntArray = intArrayOf(x + colX, y + colY, colW.coerceAtLeast(0), colH.coerceAtLeast(0))

        override fun paint(g: MidpGraphics) {
            if (!visible || rawFrameCount <= 0) return
            val raw = currentRawFrame()
            val c = cols
            val sx = (raw % c) * frameWidth
            val sy = (raw / c) * frameHeight
            g.drawRegion(image, sx, sy, frameWidth, frameHeight, transform, x, y, 20)
        }

        companion object {
            private fun computeRawFrameCount(img: MidpImage, fw: Int, fh: Int): Int {
                val c = (img.width / fw.coerceAtLeast(1)).coerceAtLeast(1)
                val r = (img.height / fh.coerceAtLeast(1)).coerceAtLeast(1)
                return (c * r).coerceAtLeast(1)
            }

            fun isTransposed(t: Int): Boolean = t == 4 || t == 5 || t == 6 || t == 7
        }
    }

    class TiledLayerState(
        val columns: Int,
        val rows: Int,
        var tileSet: MidpImage,
        var tileWidth: Int,
        var tileHeight: Int
    ) : LayerState() {
        private val cells = IntArray(columns.coerceAtLeast(0) * rows.coerceAtLeast(0))
        private val animTiles = mutableListOf<Int>()

        private val tilesPerRow: Int get() = (tileSet.width / tileWidth.coerceAtLeast(1)).coerceAtLeast(1)
        private val maxStaticTile: Int
            get() = tilesPerRow * (tileSet.height / tileHeight.coerceAtLeast(1)).coerceAtLeast(1)

        override fun getWidth(): Int = columns * tileWidth
        override fun getHeight(): Int = rows * tileHeight

        fun setStaticTileSet(img: MidpImage, tw: Int, th: Int) {
            val prevCount = maxStaticTile
            tileSet = img
            tileWidth = tw.coerceAtLeast(1)
            tileHeight = th.coerceAtLeast(1)
            if (maxStaticTile < prevCount) {
                cells.fill(0)
                animTiles.clear()
            }
        }

        fun createAnimatedTile(staticTileIndex: Int): Int {
            animTiles.add(staticTileIndex)
            return -animTiles.size
        }

        fun setAnimatedTile(animIndex: Int, staticTileIndex: Int) {
            val idx = -animIndex - 1
            if (idx in animTiles.indices) animTiles[idx] = staticTileIndex
        }

        fun getAnimatedTile(animIndex: Int): Int {
            val idx = -animIndex - 1
            return if (idx in animTiles.indices) animTiles[idx] else 0
        }

        fun setCell(col: Int, row: Int, tileIndex: Int) {
            if (col !in 0 until columns || row !in 0 until rows) return
            cells[row * columns + col] = tileIndex
        }

        fun getCell(col: Int, row: Int): Int {
            if (col !in 0 until columns || row !in 0 until rows) return 0
            return cells[row * columns + col]
        }

        fun fillCells(col: Int, row: Int, numCols: Int, numRows: Int, tileIndex: Int) {
            for (r in row until (row + numRows)) {
                for (c in col until (col + numCols)) {
                    setCell(c, r, tileIndex)
                }
            }
        }

        fun resolveTile(tileIndex: Int): Int = if (tileIndex < 0) getAnimatedTile(tileIndex) else tileIndex

        override fun paint(g: MidpGraphics) {
            if (!visible) return
            val perRow = tilesPerRow
            val maxTile = maxStaticTile
            for (r in 0 until rows) {
                val dy = y + r * tileHeight
                for (c in 0 until columns) {
                    val staticIdx = resolveTile(cells[r * columns + c])
                    if (staticIdx <= 0 || staticIdx > maxTile) continue
                    val idx0 = staticIdx - 1
                    val sx = (idx0 % perRow) * tileWidth
                    val sy = (idx0 / perRow) * tileHeight
                    g.drawRegion(tileSet, sx, sy, tileWidth, tileHeight, 0, x + c * tileWidth, dy, 20)
                }
            }
        }
    }

    class LayerManagerState {
        val layers = mutableListOf<JvmObject>()
        var viewX: Int = 0
        var viewY: Int = 0
        var viewW: Int = Int.MAX_VALUE
        var viewH: Int = Int.MAX_VALUE
    }

    fun handle(owner: String, name: String, desc: String, receiver: Any?, args: Array<Any?>): HostCallResult = when (owner) {
        "javax/microedition/lcdui/game/Layer" -> handleLayer(name, receiver, args)
        "javax/microedition/lcdui/game/LayerManager" -> handleLayerManager(name, receiver, args)
        "javax/microedition/lcdui/game/Sprite" -> handleSprite(name, desc, receiver, args)
        "javax/microedition/lcdui/game/TiledLayer" -> handleTiledLayer(name, receiver, args)
        else -> HostCallResult.NotHandled
    }

    private fun handleLayer(name: String, receiver: Any?, args: Array<Any?>): HostCallResult {
        val state = (receiver as? JvmObject)?.nativeData as? LayerState ?: return HostCallResult.Handled(0)
        return when (name) {
            "setPosition" -> {
                state.x = JvmConvert.toInt(args.getOrNull(0))
                state.y = JvmConvert.toInt(args.getOrNull(1))
                HostCallResult.Handled(null)
            }
            "move" -> {
                state.x += JvmConvert.toInt(args.getOrNull(0))
                state.y += JvmConvert.toInt(args.getOrNull(1))
                HostCallResult.Handled(null)
            }
            "getX" -> HostCallResult.Handled(state.x)
            "getY" -> HostCallResult.Handled(state.y)
            "getWidth" -> HostCallResult.Handled(state.getWidth())
            "getHeight" -> HostCallResult.Handled(state.getHeight())
            "setVisible" -> { state.visible = JvmConvert.toInt(args.getOrNull(0)) != 0; HostCallResult.Handled(null) }
            "isVisible" -> HostCallResult.Handled(if (state.visible) 1 else 0)
            "paint" -> {
                val g = (args.getOrNull(0) as? JvmObject)?.nativeData as? MidpGraphics
                if (g != null) state.paint(g)
                HostCallResult.Handled(null)
            }
            else -> HostCallResult.NotHandled
        }
    }

    private fun handleLayerManager(name: String, receiver: Any?, args: Array<Any?>): HostCallResult {
        val obj = receiver as? JvmObject ?: return HostCallResult.Handled(null)
        val mgr = (obj.nativeData as? LayerManagerState) ?: LayerManagerState().also { obj.nativeData = it }
        return when (name) {
            "<init>" -> { obj.nativeData = LayerManagerState(); HostCallResult.Handled(null) }
            "append" -> {
                val layer = args.getOrNull(0) as? JvmObject
                if (layer != null) {
                    mgr.layers.removeAll { it === layer }
                    mgr.layers.add(layer)
                }
                HostCallResult.Handled(null)
            }
            "insert" -> {
                val layer = args.getOrNull(0) as? JvmObject
                val idx = JvmConvert.toInt(args.getOrNull(1)).coerceIn(0, mgr.layers.size)
                if (layer != null) {
                    mgr.layers.removeAll { it === layer }
                    mgr.layers.add(idx.coerceIn(0, mgr.layers.size), layer)
                }
                HostCallResult.Handled(null)
            }
            "remove" -> {
                val layer = args.getOrNull(0) as? JvmObject
                if (layer != null) mgr.layers.removeAll { it === layer }
                HostCallResult.Handled(null)
            }
            "getLayerAt" -> HostCallResult.Handled(mgr.layers.getOrNull(JvmConvert.toInt(args.getOrNull(0))))
            "getSize" -> HostCallResult.Handled(mgr.layers.size)
            "setViewWindow" -> {
                mgr.viewX = JvmConvert.toInt(args.getOrNull(0))
                mgr.viewY = JvmConvert.toInt(args.getOrNull(1))
                mgr.viewW = JvmConvert.toInt(args.getOrNull(2)).coerceAtLeast(0)
                mgr.viewH = JvmConvert.toInt(args.getOrNull(3)).coerceAtLeast(0)
                HostCallResult.Handled(null)
            }
            "paint" -> {
                val g = (args.getOrNull(0) as? JvmObject)?.nativeData as? MidpGraphics
                val ox = JvmConvert.toInt(args.getOrNull(1))
                val oy = JvmConvert.toInt(args.getOrNull(2))
                if (g != null) {
                    val savedClipX = g.getClipX()
                    val savedClipY = g.getClipY()
                    val savedClipW = g.getClipWidth()
                    val savedClipH = g.getClipHeight()
                    if (mgr.viewW != Int.MAX_VALUE && mgr.viewH != Int.MAX_VALUE) {
                        g.clipRect(ox, oy, mgr.viewW, mgr.viewH)
                    }
                    val dx = ox - mgr.viewX
                    val dy = oy - mgr.viewY
                    g.translate(dx, dy)
                    // Back-to-front painting: highest index is furthest behind in MIDP LayerManager
                    for (i in mgr.layers.lastIndex downTo 0) {
                        (mgr.layers[i].nativeData as? LayerState)?.paint(g)
                    }
                    g.translate(-dx, -dy)
                    g.setClip(savedClipX, savedClipY, savedClipW, savedClipH)
                }
                HostCallResult.Handled(null)
            }
            else -> HostCallResult.NotHandled
        }
    }

    private fun handleSprite(name: String, desc: String, receiver: Any?, args: Array<Any?>): HostCallResult {
        val obj = receiver as? JvmObject ?: return HostCallResult.Handled(0)
        if (name == "<init>") {
            val first = args.getOrNull(0) as? JvmObject
            val state = when (val data = first?.nativeData) {
                is SpriteState -> SpriteState(data.image, data.frameWidth, data.frameHeight).also {
                    it.x = data.x
                    it.y = data.y
                    it.visible = data.visible
                    it.transform = data.transform
                    it.refX = data.refX
                    it.refY = data.refY
                    it.colX = data.colX
                    it.colY = data.colY
                    it.colW = data.colW
                    it.colH = data.colH
                    it.frameSequence = data.frameSequence.copyOf()
                    it.seqIndex = data.seqIndex
                }
                is MidpImage -> {
                    val fw = if (args.size >= 3) JvmConvert.toInt(args[1]) else data.width
                    val fh = if (args.size >= 3) JvmConvert.toInt(args[2]) else data.height
                    SpriteState(data, fw.coerceAtLeast(1), fh.coerceAtLeast(1))
                }
                else -> SpriteState(MidpImage.createMutable(1, 1), 1, 1)
            }
            obj.nativeData = state
            return HostCallResult.Handled(null)
        }
        val s = obj.nativeData as? SpriteState ?: return HostCallResult.NotHandled
        return when (name) {
            "setFrame" -> {
                val idx = JvmConvert.toInt(args.getOrNull(0))
                if (s.frameSequence.isNotEmpty()) {
                    s.seqIndex = idx.coerceIn(0, s.frameSequence.lastIndex)
                }
                HostCallResult.Handled(null)
            }
            "getFrame" -> HostCallResult.Handled(s.seqIndex)
            "getRawFrameCount" -> HostCallResult.Handled(s.rawFrameCount)
            "getFrameSequenceLength" -> HostCallResult.Handled(s.frameSequence.size)
            "nextFrame" -> {
                if (s.frameSequence.isNotEmpty()) s.seqIndex = (s.seqIndex + 1) % s.frameSequence.size
                HostCallResult.Handled(null)
            }
            "prevFrame" -> {
                if (s.frameSequence.isNotEmpty()) s.seqIndex = (s.seqIndex - 1 + s.frameSequence.size) % s.frameSequence.size
                HostCallResult.Handled(null)
            }
            "setFrameSequence" -> { s.replaceFrameSequence(args.getOrNull(0) as? IntArray); HostCallResult.Handled(null) }
            "setImage" -> {
                val img = (args.getOrNull(0) as? JvmObject)?.nativeData as? MidpImage
                if (img != null) {
                    s.setImage(img, JvmConvert.toInt(args.getOrNull(1)), JvmConvert.toInt(args.getOrNull(2)))
                }
                HostCallResult.Handled(null)
            }
            "setTransform" -> { s.transform = JvmConvert.toInt(args.getOrNull(0)) and 7; HostCallResult.Handled(null) }
            "defineReferencePixel" -> {
                s.refX = JvmConvert.toInt(args.getOrNull(0))
                s.refY = JvmConvert.toInt(args.getOrNull(1))
                HostCallResult.Handled(null)
            }
            "getRefPixelX" -> HostCallResult.Handled(s.x + s.refX)
            "getRefPixelY" -> HostCallResult.Handled(s.y + s.refY)
            "setRefPixelPosition" -> {
                s.setRefPixelPosition(JvmConvert.toInt(args.getOrNull(0)), JvmConvert.toInt(args.getOrNull(1)))
                HostCallResult.Handled(null)
            }
            "defineCollisionRectangle" -> {
                s.colX = JvmConvert.toInt(args.getOrNull(0))
                s.colY = JvmConvert.toInt(args.getOrNull(1))
                s.colW = JvmConvert.toInt(args.getOrNull(2)).coerceAtLeast(0)
                s.colH = JvmConvert.toInt(args.getOrNull(3)).coerceAtLeast(0)
                HostCallResult.Handled(null)
            }
            "collidesWith" -> HostCallResult.Handled(if (checkCollision(s, desc, args)) 1 else 0)
            else -> handleLayer(name, receiver, args)
        }
    }

    private fun handleTiledLayer(name: String, receiver: Any?, args: Array<Any?>): HostCallResult {
        val obj = receiver as? JvmObject ?: return HostCallResult.Handled(0)
        if (name == "<init>") {
            val cols = JvmConvert.toInt(args.getOrNull(0)).coerceAtLeast(0)
            val rows = JvmConvert.toInt(args.getOrNull(1)).coerceAtLeast(0)
            val img = ((args.getOrNull(2) as? JvmObject)?.nativeData as? MidpImage) ?: MidpImage.createMutable(1, 1)
            val tw = JvmConvert.toInt(args.getOrNull(3)).coerceAtLeast(1)
            val th = JvmConvert.toInt(args.getOrNull(4)).coerceAtLeast(1)
            obj.nativeData = TiledLayerState(cols, rows, img, tw, th)
            return HostCallResult.Handled(null)
        }
        val t = obj.nativeData as? TiledLayerState ?: return HostCallResult.NotHandled
        return when (name) {
            "createAnimatedTile" -> HostCallResult.Handled(t.createAnimatedTile(JvmConvert.toInt(args.getOrNull(0))))
            "setAnimatedTile" -> {
                t.setAnimatedTile(JvmConvert.toInt(args.getOrNull(0)), JvmConvert.toInt(args.getOrNull(1)))
                HostCallResult.Handled(null)
            }
            "getAnimatedTile" -> HostCallResult.Handled(t.getAnimatedTile(JvmConvert.toInt(args.getOrNull(0))))
            "setCell" -> {
                t.setCell(JvmConvert.toInt(args.getOrNull(0)), JvmConvert.toInt(args.getOrNull(1)), JvmConvert.toInt(args.getOrNull(2)))
                HostCallResult.Handled(null)
            }
            "getCell" -> HostCallResult.Handled(t.getCell(JvmConvert.toInt(args.getOrNull(0)), JvmConvert.toInt(args.getOrNull(1))))
            "fillCells" -> {
                t.fillCells(
                    JvmConvert.toInt(args.getOrNull(0)),
                    JvmConvert.toInt(args.getOrNull(1)),
                    JvmConvert.toInt(args.getOrNull(2)),
                    JvmConvert.toInt(args.getOrNull(3)),
                    JvmConvert.toInt(args.getOrNull(4))
                )
                HostCallResult.Handled(null)
            }
            "getColumns" -> HostCallResult.Handled(t.columns)
            "getRows" -> HostCallResult.Handled(t.rows)
            "getCellWidth" -> HostCallResult.Handled(t.tileWidth)
            "getCellHeight" -> HostCallResult.Handled(t.tileHeight)
            "setStaticTileSet" -> {
                val img = (args.getOrNull(0) as? JvmObject)?.nativeData as? MidpImage
                if (img != null) {
                    t.setStaticTileSet(img, JvmConvert.toInt(args.getOrNull(1)), JvmConvert.toInt(args.getOrNull(2)))
                }
                HostCallResult.Handled(null)
            }
            else -> handleLayer(name, receiver, args)
        }
    }

    private fun rectsOverlap(ax: Int, ay: Int, aw: Int, ah: Int, bx: Int, by: Int, bw: Int, bh: Int): Boolean =
        aw > 0 && ah > 0 && bw > 0 && bh > 0 && ax < bx + bw && ax + aw > bx && ay < by + bh && ay + ah > by

    private fun spritePixelAlpha(s: SpriteState, worldX: Int, worldY: Int): Int {
        val dx = worldX - s.x
        val dy = worldY - s.y
        val dw = s.getWidth()
        val dh = s.getHeight()
        if (dx !in 0 until dw || dy !in 0 until dh) return 0
        val fw = s.frameWidth
        val fh = s.frameHeight
        // Exact inverse mapping matching MidpImage.transformBitmap (transforms 0..7)
        val (lx, ly) = when (s.transform and 7) {
            1 -> dx to (fh - 1 - dy)                  // MIRROR_ROT180
            2 -> (fw - 1 - dx) to dy                  // MIRROR
            3 -> (fw - 1 - dx) to (fh - 1 - dy)       // ROT180
            4 -> dy to dx                             // MIRROR_ROT270
            5 -> dy to (fh - 1 - dx)                  // ROT90
            6 -> (fw - 1 - dy) to dx                  // ROT270
            7 -> (fw - 1 - dy) to (fh - 1 - dx)       // MIRROR_ROT90
            else -> dx to dy                          // NONE
        }
        val raw = s.currentRawFrame()
        val c = (s.image.width / fw.coerceAtLeast(1)).coerceAtLeast(1)
        val px = (raw % c) * fw + lx
        val py = (raw / c) * fh + ly
        val bmp = s.image.bitmap
        if (px !in 0 until bmp.width || py !in 0 until bmp.height) return 0
        return (bmp.getPixel(px, py) ushr 24) and 0xFF
    }

    private fun checkCollision(s: SpriteState, desc: String, args: Array<Any?>): Boolean {
        if (!s.visible) return false
        val a = s.bounds()
        val targetObj = args.getOrNull(0) as? JvmObject ?: return false
        return when {
            desc.startsWith("(Ljavax/microedition/lcdui/game/Sprite;") -> {
                val other = targetObj.nativeData as? SpriteState ?: return false
                if (!other.visible) return false
                val b = other.bounds()
                if (!rectsOverlap(a[0], a[1], a[2], a[3], b[0], b[1], b[2], b[3])) return false
                val pixelLevel = JvmConvert.toInt(args.getOrNull(1)) != 0
                if (!pixelLevel) return true
                val x1 = maxOf(a[0], b[0])
                val y1 = maxOf(a[1], b[1])
                val x2 = minOf(a[0] + a[2], b[0] + b[2])
                val y2 = minOf(a[1] + a[3], b[1] + b[3])
                for (wy in y1 until y2) {
                    for (wx in x1 until x2) {
                        if (spritePixelAlpha(s, wx, wy) != 0 && spritePixelAlpha(other, wx, wy) != 0) {
                            return true
                        }
                    }
                }
                false
            }
            desc.startsWith("(Ljavax/microedition/lcdui/game/TiledLayer;") -> {
                val layer = targetObj.nativeData as? TiledLayerState ?: return false
                if (!layer.visible || layer.tileWidth <= 0 || layer.tileHeight <= 0) return false
                if (!rectsOverlap(a[0], a[1], a[2], a[3], layer.x, layer.y, layer.getWidth(), layer.getHeight())) return false
                val pixelLevel = JvmConvert.toInt(args.getOrNull(1)) != 0
                val x1 = maxOf(a[0], layer.x)
                val y1 = maxOf(a[1], layer.y)
                val x2 = minOf(a[0] + a[2], layer.x + layer.getWidth())
                val y2 = minOf(a[1] + a[3], layer.y + layer.getHeight())
                val startC = ((x1 - layer.x) / layer.tileWidth).coerceIn(0, (layer.columns - 1).coerceAtLeast(0))
                val endC = ((x2 - 1 - layer.x) / layer.tileWidth).coerceIn(0, (layer.columns - 1).coerceAtLeast(0))
                val startR = ((y1 - layer.y) / layer.tileHeight).coerceIn(0, (layer.rows - 1).coerceAtLeast(0))
                val endR = ((y2 - 1 - layer.y) / layer.tileHeight).coerceIn(0, (layer.rows - 1).coerceAtLeast(0))
                val tilesPerRow = (layer.tileSet.width / layer.tileWidth.coerceAtLeast(1)).coerceAtLeast(1)
                val tileBmp = layer.tileSet.bitmap
                for (r in startR..endR) {
                    for (c in startC..endC) {
                        val staticIdx = layer.resolveTile(layer.getCell(c, r))
                        if (staticIdx <= 0) continue
                        if (!pixelLevel) return true
                        val tx0 = layer.x + c * layer.tileWidth
                        val ty0 = layer.y + r * layer.tileHeight
                        val ox1 = maxOf(x1, tx0)
                        val oy1 = maxOf(y1, ty0)
                        val ox2 = minOf(x2, tx0 + layer.tileWidth)
                        val oy2 = minOf(y2, ty0 + layer.tileHeight)
                        val idx0 = staticIdx - 1
                        val srcBaseX = (idx0 % tilesPerRow) * layer.tileWidth
                        val srcBaseY = (idx0 / tilesPerRow) * layer.tileHeight
                        for (wy in oy1 until oy2) {
                            for (wx in ox1 until ox2) {
                                if (spritePixelAlpha(s, wx, wy) == 0) continue
                                val px = srcBaseX + (wx - tx0)
                                val py = srcBaseY + (wy - ty0)
                                if (px in 0 until tileBmp.width && py in 0 until tileBmp.height &&
                                    ((tileBmp.getPixel(px, py) ushr 24) and 0xFF) != 0
                                ) {
                                    return true
                                }
                            }
                        }
                    }
                }
                false
            }
            desc.startsWith("(Ljavax/microedition/lcdui/Image;") -> {
                val img = targetObj.nativeData as? MidpImage ?: return false
                val ix = JvmConvert.toInt(args.getOrNull(1))
                val iy = JvmConvert.toInt(args.getOrNull(2))
                if (!rectsOverlap(a[0], a[1], a[2], a[3], ix, iy, img.width, img.height)) return false
                val pixelLevel = JvmConvert.toInt(args.getOrNull(3)) != 0
                if (!pixelLevel) return true
                val x1 = maxOf(a[0], ix)
                val y1 = maxOf(a[1], iy)
                val x2 = minOf(a[0] + a[2], ix + img.width)
                val y2 = minOf(a[1] + a[3], iy + img.height)
                val bmp = img.bitmap
                for (wy in y1 until y2) {
                    for (wx in x1 until x2) {
                        if (spritePixelAlpha(s, wx, wy) == 0) continue
                        val px = wx - ix
                        val py = wy - iy
                        if (px in 0 until bmp.width && py in 0 until bmp.height &&
                            ((bmp.getPixel(px, py) ushr 24) and 0xFF) != 0
                        ) {
                            return true
                        }
                    }
                }
                false
            }
            else -> false
        }
    }
}
