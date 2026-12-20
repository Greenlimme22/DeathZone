package com.example.game.engine

import com.example.game.data.BaseStructure
import com.example.game.data.GameBalance
import com.example.game.data.MiniMapPoint
import com.example.game.data.MiniMapRect
import com.example.game.data.ObstacleKind
import com.example.game.data.StructureKind
import com.example.game.data.Vec2
import com.example.game.data.WorldObstacle
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Пространственный хэш-индекс (Spatial Hash Grid, ячейка 500x500 px) для O(1) выборки
 * препятствий при коллизиях, проверке видимости (LOS) и Viewport Culling на карте 7200×5400.
 */
class SpatialObstacleGrid(
    val cellSize: Float = 500f
) {
    val cols: Int = ceil(GameBalance.WORLD_WIDTH / cellSize).toInt()
    val rows: Int = ceil(GameBalance.WORLD_HEIGHT / cellSize).toInt()
    private val buckets = arrayOfNulls<ArrayList<IndexedObstacle>>(cols * rows)
    private var seenStamps = IntArray(0)
    private var stampCounter = 1

    class IndexedObstacle(val index: Int, val obs: WorldObstacle)

    fun build(obstacles: List<WorldObstacle>) {
        for (i in buckets.indices) {
            buckets[i]?.clear()
        }
        seenStamps = IntArray(obstacles.size)
        for (i in obstacles.indices) {
            val o = obstacles[i]
            val item = IndexedObstacle(i, o)
            val minC = floor(o.x / cellSize).toInt().coerceIn(0, cols - 1)
            val maxC = floor((o.x + o.width) / cellSize).toInt().coerceIn(0, cols - 1)
            val minR = floor(o.y / cellSize).toInt().coerceIn(0, rows - 1)
            val maxR = floor((o.y + o.height) / cellSize).toInt().coerceIn(0, rows - 1)
            for (r in minR..maxR) {
                for (c in minC..maxC) {
                    val idx = r * cols + c
                    var list = buckets[idx]
                    if (list == null) {
                        list = ArrayList(8)
                        buckets[idx] = list
                    }
                    list.add(item)
                }
            }
        }
    }

    inline fun forEachAtPoint(x: Float, y: Float, action: (WorldObstacle) -> Unit) {
        val c = floor(x / cellSize).toInt().coerceIn(0, cols - 1)
        val r = floor(y / cellSize).toInt().coerceIn(0, rows - 1)
        val list = getBucket(r * cols + c) ?: return
        for (i in 0 until list.size) {
            action(list[i].obs)
        }
    }

    inline fun forEachInBounds(
        minX: Float,
        minY: Float,
        maxX: Float,
        maxY: Float,
        action: (WorldObstacle) -> Unit
    ) {
        val minC = floor(minX / cellSize).toInt().coerceIn(0, cols - 1)
        val maxC = floor(maxX / cellSize).toInt().coerceIn(0, cols - 1)
        val minR = floor(minY / cellSize).toInt().coerceIn(0, rows - 1)
        val maxR = floor(maxY / cellSize).toInt().coerceIn(0, rows - 1)
        for (r in minR..maxR) {
            val rowBase = r * cols
            for (c in minC..maxC) {
                val list = getBucket(rowBase + c) ?: continue
                for (i in 0 until list.size) {
                    action(list[i].obs)
                }
            }
        }
    }

    /**
     * Обходит уникальные препятствия в видимом прямоугольнике без каких-либо аллокаций.
     */
    inline fun forEachUniqueInBounds(
        minX: Float,
        minY: Float,
        maxX: Float,
        maxY: Float,
        action: (WorldObstacle) -> Unit
    ) {
        val stamp = nextStamp()
        val minC = floor(minX / cellSize).toInt().coerceIn(0, cols - 1)
        val maxC = floor(maxX / cellSize).toInt().coerceIn(0, cols - 1)
        val minR = floor(minY / cellSize).toInt().coerceIn(0, rows - 1)
        val maxR = floor(maxY / cellSize).toInt().coerceIn(0, rows - 1)
        for (r in minR..maxR) {
            val rowBase = r * cols
            for (c in minC..maxC) {
                val list = getBucket(rowBase + c) ?: continue
                for (i in 0 until list.size) {
                    val entry = list[i]
                    if (markIfUnseen(entry.index, stamp)) {
                        action(entry.obs)
                    }
                }
            }
        }
    }

    @PublishedApi
    internal fun getBucket(idx: Int): ArrayList<IndexedObstacle>? = buckets[idx]

    @PublishedApi
    internal fun nextStamp(): Int {
        stampCounter++
        if (stampCounter >= Int.MAX_VALUE - 4) {
            seenStamps.fill(0)
            stampCounter = 1
        }
        return stampCounter
    }

    @PublishedApi
    internal fun markIfUnseen(index: Int, stamp: Int): Boolean {
        if (index >= seenStamps.size) return true
        if (seenStamps[index] == stamp) return false
        seenStamps[index] = stamp
        return true
    }
}

/**
 * Скользящая локальная навигационная сетка 40×40 (ячейка 80px -> 3200×3200 px вокруг игрока).
 * Без аллокаций на кадр — гарантирует мгновенный BFS на карте 120000×90000.
 */
class NavGrid(
    private val cellSize: Float = GameBalance.NAV_CELL_SIZE
) {
    companion object {
        const val GRID_DIM = 40
    }

    val cols: Int = GRID_DIM
    val rows: Int = GRID_DIM
    private val totalCells = cols * rows

    private val blocked = BooleanArray(totalCells)
    private val distField = IntArray(totalCells)
    private val queue = IntArray(totalCells)

    private var originX: Float = 0f
    private var originY: Float = 0f
    private var hasBuiltOrigin = false
    private var lastTargetCell = -1
    private var refreshTimer = 0f

    private var obstaclesRef: List<WorldObstacle> = emptyList()
    private var spatialGridRef: SpatialObstacleGrid? = null

    fun buildStaticGrid(obstacles: List<WorldObstacle>, spatialGrid: SpatialObstacleGrid? = null) {
        obstaclesRef = obstacles
        spatialGridRef = spatialGrid
        hasBuiltOrigin = false
        lastTargetCell = -1
    }

    private fun rebuildLocalWindow(centerX: Float, centerY: Float) {
        val windowSize = GRID_DIM * cellSize
        val rawOx = centerX - windowSize * 0.5f
        val rawOy = centerY - windowSize * 0.5f
        originX = (floor(rawOx / cellSize) * cellSize).coerceIn(0f, (GameBalance.WORLD_WIDTH - windowSize).coerceAtLeast(0f))
        originY = (floor(rawOy / cellSize) * cellSize).coerceIn(0f, (GameBalance.WORLD_HEIGHT - windowSize).coerceAtLeast(0f))
        hasBuiltOrigin = true

        blocked.fill(false)
        val pad = 14f
        val grid = spatialGridRef
        if (grid != null) {
            grid.forEachInBounds(originX - pad, originY - pad, originX + windowSize + pad, originY + windowSize + pad) { o ->
                if (o.layer != 0) return@forEachInBounds
                markObstacleInBlocked(o, pad)
            }
        } else {
            for (i in obstaclesRef.indices) {
                val o = obstaclesRef[i]
                if (o.layer != 0) continue
                if (o.x + o.width + pad < originX || o.x - pad > originX + windowSize ||
                    o.y + o.height + pad < originY || o.y - pad > originY + windowSize
                ) continue
                markObstacleInBlocked(o, pad)
            }
        }
    }

    private fun markObstacleInBlocked(o: WorldObstacle, pad: Float) {
        val minC = floor((o.x - pad - originX) / cellSize).toInt().coerceIn(0, cols - 1)
        val maxC = floor((o.x + o.width + pad - originX) / cellSize).toInt().coerceIn(0, cols - 1)
        val minR = floor((o.y - pad - originY) / cellSize).toInt().coerceIn(0, rows - 1)
        val maxR = floor((o.y + o.height + pad - originY) / cellSize).toInt().coerceIn(0, rows - 1)
        for (r in minR..maxR) {
            val rowBase = r * cols
            for (c in minC..maxC) {
                blocked[rowBase + c] = true
            }
        }
    }

    /**
     * Обновляет карту расстояний от позиции игрока не чаще 1 раза в 0.35 сек
     * и смещает локальное окно сетки при уходе игрока > 320 px от центра окна.
     */
    fun updateFlowFieldIfNeeded(dt: Float, targetX: Float, targetY: Float, force: Boolean = false) {
        val windowSize = GRID_DIM * cellSize
        val centerNowX = originX + windowSize * 0.5f
        val centerNowY = originY + windowSize * 0.5f
        val shiftedFar = !hasBuiltOrigin ||
            abs(targetX - centerNowX) > 320f ||
            abs(targetY - centerNowY) > 320f

        var needForce = force
        if (shiftedFar) {
            rebuildLocalWindow(targetX, targetY)
            needForce = true
        }

        refreshTimer -= dt
        val tc = ((targetX - originX) / cellSize).toInt().coerceIn(0, cols - 1)
        val tr = ((targetY - originY) / cellSize).toInt().coerceIn(0, rows - 1)
        val targetIdx = tr * cols + tc

        if (!needForce && refreshTimer > 0f && targetIdx == lastTargetCell) return
        refreshTimer = 0.35f
        lastTargetCell = targetIdx

        distField.fill(Int.MAX_VALUE)
        var head = 0
        var tail = 0
        distField[targetIdx] = 0
        queue[tail++] = targetIdx

        val dc = intArrayOf(1, -1, 0, 0, 1, 1, -1, -1)
        val dr = intArrayOf(0, 0, 1, -1, 1, -1, 1, -1)
        val cost = intArrayOf(10, 10, 10, 10, 14, 14, 14, 14)

        while (head < tail) {
            val cur = queue[head++]
            val cc = cur % cols
            val cr = cur / cols
            val curD = distField[cur]
            if (curD > 360) continue

            for (dir in 0 until 8) {
                val nc = cc + dc[dir]
                val nr = cr + dr[dir]
                if (nc !in 0 until cols || nr !in 0 until rows) continue
                val nIdx = nr * cols + nc
                if (blocked[nIdx]) continue
                if (dir >= 4 && (blocked[cr * cols + nc] || blocked[nr * cols + cc])) continue

                val nd = curD + cost[dir]
                if (nd < distField[nIdx]) {
                    distField[nIdx] = nd
                    if (tail < totalCells) {
                        queue[tail++] = nIdx
                    }
                }
            }
        }
    }

    fun sampleDirection(x: Float, y: Float, out: Vec2): Boolean {
        if (!hasBuiltOrigin) return false
        val cc = floor((x - originX) / cellSize).toInt()
        val cr = floor((y - originY) / cellSize).toInt()
        if (cc !in 0 until cols || cr !in 0 until rows) return false

        var bestDist = distField[cr * cols + cc]
        var bestC = cc
        var bestR = cr

        for (dr in -1..1) {
            for (dc in -1..1) {
                if (dc == 0 && dr == 0) continue
                val nc = cc + dc
                val nr = cr + dr
                if (nc !in 0 until cols || nr !in 0 until rows) continue
                val d = distField[nr * cols + nc]
                if (d < bestDist) {
                    bestDist = d
                    bestC = nc
                    bestR = nr
                }
            }
        }
        if (bestC == cc && bestR == cr) return false
        val tx = originX + (bestC + 0.5f) * cellSize
        val ty = originY + (bestR + 0.5f) * cellSize
        val dx = tx - x
        val dy = ty - y
        val len = hypot(dx, dy)
        if (len < 0.001f) return false
        out.set(dx / len, dy / len)
        return true
    }
}

object Pathfinding {

    /**
     * Двухпроходное разрешение коллизий Circle-vs-AABB с учётом слоя и SpatialGrid.
     */
    fun resolveCircleVsObstacles(
        pos: Vec2,
        radius: Float,
        obstacles: List<WorldObstacle>,
        structures: List<BaseStructure>,
        layer: Int = 0,
        spatialGrid: SpatialObstacleGrid? = null
    ) {
        repeat(2) {
            pos.x = pos.x.coerceIn(radius + 16f, GameBalance.WORLD_WIDTH - radius - 16f)
            pos.y = pos.y.coerceIn(radius + 16f, GameBalance.WORLD_HEIGHT - radius - 16f)

            if (spatialGrid != null) {
                spatialGrid.forEachInBounds(pos.x - radius - 4f, pos.y - radius - 4f, pos.x + radius + 4f, pos.y + radius + 4f) { obs ->
                    if (obs.layer == layer) {
                        pushOutFromRect(pos, radius, obs.x, obs.y, obs.width, obs.height)
                    }
                }
            } else {
                for (i in obstacles.indices) {
                    val obs = obstacles[i]
                    if (obs.layer != layer) continue
                    pushOutFromRect(pos, radius, obs.x, obs.y, obs.width, obs.height)
                }
            }
            for (i in structures.indices) {
                val s = structures[i]
                if (s.layer != layer || s.hp <= 0f) continue
                if (s.kind == StructureKind.BARRICADE) {
                    pushOutFromRect(pos, radius, s.x - 28f, s.y - 14f, 56f, 28f)
                } else if (s.kind == StructureKind.STORAGE_CRATE) {
                    pushOutFromRect(pos, radius, s.x - 18f, s.y - 18f, 36f, 36f)
                }
            }
        }
    }

    /**
     * Разрешение коллизий управляемого автомобиля с учётом его текущей ориентации (двухсферный корпус по длине/ширине).
     */
    fun resolveOrientedVehicleVsObstacles(
        pos: Vec2,
        angle: Float,
        lengthPx: Float,
        widthPx: Float,
        obstacles: List<WorldObstacle>,
        structures: List<BaseStructure>,
        layer: Int = 0,
        spatialGrid: SpatialObstacleGrid? = null
    ) {
        val c = kotlin.math.cos(angle)
        val s = kotlin.math.sin(angle)
        val bodyRadius = (widthPx * 0.43f).coerceAtLeast(28f)
        val spineHalf = (lengthPx * 0.46f - bodyRadius).coerceAtLeast(10f)
        val boundHalfX = abs(c) * (lengthPx * 0.5f) + abs(s) * (widthPx * 0.5f)
        val boundHalfY = abs(s) * (lengthPx * 0.5f) + abs(c) * (widthPx * 0.5f)

        val probe = Vec2()
        repeat(2) {
            pos.x = pos.x.coerceIn(boundHalfX + 14f, GameBalance.WORLD_WIDTH - boundHalfX - 14f)
            pos.y = pos.y.coerceIn(boundHalfY + 14f, GameBalance.WORLD_HEIGHT - boundHalfY - 14f)

            for (dirSign in -1..1 step 2) {
                val px = pos.x + c * spineHalf * dirSign
                val py = pos.y + s * spineHalf * dirSign
                probe.set(px, py)
                if (spatialGrid != null) {
                    spatialGrid.forEachInBounds(
                        probe.x - bodyRadius - 6f,
                        probe.y - bodyRadius - 6f,
                        probe.x + bodyRadius + 6f,
                        probe.y + bodyRadius + 6f
                    ) { obs ->
                        if (obs.layer == layer) {
                            pushOutFromRect(probe, bodyRadius, obs.x, obs.y, obs.width, obs.height)
                        }
                    }
                } else {
                    for (i in obstacles.indices) {
                        val obs = obstacles[i]
                        if (obs.layer != layer) continue
                        pushOutFromRect(probe, bodyRadius, obs.x, obs.y, obs.width, obs.height)
                    }
                }
                for (i in structures.indices) {
                    val st = structures[i]
                    if (st.layer != layer || st.hp <= 0f) continue
                    if (st.kind == StructureKind.BARRICADE) {
                        pushOutFromRect(probe, bodyRadius, st.x - 28f, st.y - 14f, 56f, 28f)
                    } else if (st.kind == StructureKind.STORAGE_CRATE) {
                        pushOutFromRect(probe, bodyRadius, st.x - 18f, st.y - 18f, 36f, 36f)
                    }
                }
                pos.x += (probe.x - px)
                pos.y += (probe.y - py)
            }
        }
    }

    /**
     * Точное расстояние от точки до ориентированного прямоугольника кузова автомобиля.
     */
    fun distanceToVehicleHull(
        px: Float,
        py: Float,
        vx: Float,
        vy: Float,
        angle: Float,
        lengthPx: Float,
        widthPx: Float
    ): Float {
        val c = kotlin.math.cos(angle)
        val s = kotlin.math.sin(angle)
        val dx = px - vx
        val dy = py - vy
        val localX = dx * c + dy * s
        val localY = -dx * s + dy * c
        val halfL = lengthPx * 0.5f
        val halfW = widthPx * 0.5f
        val cx = localX.coerceIn(-halfL, halfL)
        val cy = localY.coerceIn(-halfW, halfW)
        return hypot(localX - cx, localY - cy)
    }

    /**
     * Выталкивает существо (зомби/игрока) наружу из кузова автомобиля.
     */
    fun pushOutFromVehicleHull(
        pos: Vec2,
        entityRadius: Float,
        vx: Float,
        vy: Float,
        angle: Float,
        lengthPx: Float,
        widthPx: Float
    ) {
        val c = kotlin.math.cos(angle)
        val s = kotlin.math.sin(angle)
        val dx = pos.x - vx
        val dy = pos.y - vy
        val localX = dx * c + dy * s
        val localY = -dx * s + dy * c
        val halfL = lengthPx * 0.5f
        val halfW = widthPx * 0.5f
        val cx = localX.coerceIn(-halfL, halfL)
        val cy = localY.coerceIn(-halfW, halfW)
        val lx = localX - cx
        val ly = localY - cy
        val dist = hypot(lx, ly)
        if (dist < entityRadius) {
            val pushLocalX: Float
            val pushLocalY: Float
            if (dist > 0.001f) {
                val overlap = entityRadius - dist
                pushLocalX = (lx / dist) * overlap
                pushLocalY = (ly / dist) * overlap
            } else {
                val penX = halfL - abs(localX)
                val penY = halfW - abs(localY)
                if (penX < penY) {
                    pushLocalX = if (localX >= 0f) penX + entityRadius else -(penX + entityRadius)
                    pushLocalY = 0f
                } else {
                    pushLocalX = 0f
                    pushLocalY = if (localY >= 0f) penY + entityRadius else -(penY + entityRadius)
                }
            }
            pos.x += pushLocalX * c - pushLocalY * s
            pos.y += pushLocalX * s + pushLocalY * c
        }
    }

    private fun pushOutFromRect(
        pos: Vec2,
        radius: Float,
        rx: Float,
        ry: Float,
        rw: Float,
        rh: Float
    ) {
        val closestX = pos.x.coerceIn(rx, rx + rw)
        val closestY = pos.y.coerceIn(ry, ry + rh)
        val dx = pos.x - closestX
        val dy = pos.y - closestY
        val distSq = dx * dx + dy * dy
        if (distSq < radius * radius) {
            val dist = hypot(dx, dy)
            if (dist > 0.0001f) {
                val overlap = radius - dist
                pos.x += (dx / dist) * overlap
                pos.y += (dy / dist) * overlap
            } else {
                val left = abs(pos.x - rx)
                val right = abs(rx + rw - pos.x)
                val top = abs(pos.y - ry)
                val bottom = abs(ry + rh - pos.y)
                val minEdge = min(min(left, right), min(top, bottom))
                when (minEdge) {
                    left -> pos.x = rx - radius
                    right -> pos.x = rx + rw + radius
                    top -> pos.y = ry - radius
                    else -> pos.y = ry + rh + radius
                }
            }
        }
    }

    fun pointHitsObstacle(
        x: Float,
        y: Float,
        obstacles: List<WorldObstacle>,
        layer: Int = 0,
        spatialGrid: SpatialObstacleGrid? = null
    ): Boolean {
        if (spatialGrid != null) {
            var hit = false
            spatialGrid.forEachAtPoint(x, y) { o ->
                if (!hit && o.layer == layer &&
                    o.kind != ObstacleKind.TOWER_FENCE && o.kind != ObstacleKind.FENCE &&
                    o.kind != ObstacleKind.POND && o.kind != ObstacleKind.BENCH &&
                    o.kind != ObstacleKind.FALLEN_LOG &&
                    x in o.x..(o.x + o.width) && y in o.y..(o.y + o.height)
                ) {
                    hit = true
                }
            }
            return hit
        }
        for (i in obstacles.indices) {
            val o = obstacles[i]
            if (o.layer != layer) continue
            if (o.kind == ObstacleKind.TOWER_FENCE || o.kind == ObstacleKind.FENCE ||
                o.kind == ObstacleKind.POND || o.kind == ObstacleKind.BENCH ||
                o.kind == ObstacleKind.FALLEN_LOG
            ) continue
            if (x in o.x..(o.x + o.width) && y in o.y..(o.y + o.height)) {
                return true
            }
        }
        return false
    }

    fun hasLineOfSight(
        x1: Float,
        y1: Float,
        x2: Float,
        y2: Float,
        obstacles: List<WorldObstacle>,
        layer: Int = 0,
        spatialGrid: SpatialObstacleGrid? = null
    ): Boolean {
        val dist = hypot(x2 - x1, y2 - y1)
        val steps = (dist / 26f).toInt().coerceIn(2, 28)
        for (s in 1 until steps) {
            val t = s.toFloat() / steps.toFloat()
            val px = x1 + (x2 - x1) * t
            val py = y1 + (y2 - y1) * t
            if (spatialGrid != null) {
                var blocked = false
                spatialGrid.forEachAtPoint(px, py) { o ->
                    if (!blocked && o.layer == layer && (o.kind == ObstacleKind.WALL || o.kind == ObstacleKind.CAR)) {
                        if (px in o.x..(o.x + o.width) && py in o.y..(o.y + o.height)) {
                            blocked = true
                        }
                    }
                }
                if (blocked) return false
            } else {
                for (i in obstacles.indices) {
                    val o = obstacles[i]
                    if (o.layer != layer) continue
                    if (o.kind == ObstacleKind.WALL || o.kind == ObstacleKind.CAR) {
                        if (px in o.x..(o.x + o.width) && py in o.y..(o.y + o.height)) {
                            return false
                        }
                    }
                }
            }
        }
        return true
    }

    fun steerAroundObstacles(
        zx: Float,
        zy: Float,
        radius: Float,
        targetX: Float,
        targetY: Float,
        obstacles: List<WorldObstacle>,
        out: Vec2,
        layer: Int = 0,
        spatialGrid: SpatialObstacleGrid? = null
    ) {
        val baseAngle = atan2(targetY - zy, targetX - zx)
        val probeDist = radius + 32f
        val offsets = floatArrayOf(0f, 0.45f, -0.45f, 0.9f, -0.9f, 1.45f, -1.45f, 2.1f, -2.1f)

        var bestAngle = baseAngle
        var bestScore = Float.NEGATIVE_INFINITY

        for (offset in offsets) {
            val angle = baseAngle + offset
            val px = zx + cos(angle) * probeDist
            val py = zy + sin(angle) * probeDist
            val blocked = isCircleBlocked(px, py, radius * 0.85f, obstacles, layer, spatialGrid)
            val alignment = cos(offset)
            val score = if (blocked) alignment - 2.6f else alignment
            if (score > bestScore) {
                bestScore = score
                bestAngle = angle
            }
        }
        out.set(cos(bestAngle), sin(bestAngle))
    }

    private fun isCircleBlocked(
        x: Float,
        y: Float,
        radius: Float,
        obstacles: List<WorldObstacle>,
        layer: Int,
        spatialGrid: SpatialObstacleGrid?
    ): Boolean {
        if (x < radius + 16f || x > GameBalance.WORLD_WIDTH - radius - 16f ||
            y < radius + 16f || y > GameBalance.WORLD_HEIGHT - radius - 16f
        ) {
            return true
        }
        if (spatialGrid != null) {
            var hit = false
            spatialGrid.forEachInBounds(x - radius, y - radius, x + radius, y + radius) { o ->
                if (!hit && o.layer == layer) {
                    val cx = x.coerceIn(o.x, o.x + o.width)
                    val cy = y.coerceIn(o.y, o.y + o.height)
                    val dx = x - cx
                    val dy = y - cy
                    if (dx * dx + dy * dy < radius * radius) hit = true
                }
            }
            return hit
        }
        for (i in obstacles.indices) {
            val o = obstacles[i]
            if (o.layer != layer) continue
            val cx = x.coerceIn(o.x, o.x + o.width)
            val cy = y.coerceIn(o.y, o.y + o.height)
            val dx = x - cx
            val dy = y - cy
            if (dx * dx + dy * dy < radius * radius) return true
        }
        return false
    }
}

/**
 * Глобальный дорожный GPS-навигатор (A* по сетке 120×90 ячеек по 60 px, без аллокаций).
 * Отдаёт приоритет городским проспектам/улицам, корректно обходит здания, заборы и водоёмы.
 */
class WorldRoutePlanner {
    companion object {
        const val CELL_SIZE = 60f
        const val COLS = 120
        const val ROWS = 90
        private const val TOTAL = COLS * ROWS
        private val DC = intArrayOf(1, -1, 0, 0, 1, 1, -1, -1)
        private val DR = intArrayOf(0, 0, 1, -1, 1, -1, 1, -1)
    }

    private val blocked = BooleanArray(TOTAL)
    private val isRoad = BooleanArray(TOTAL)
    private val gScore = IntArray(TOTAL)
    private val parent = IntArray(TOTAL)
    private val closed = BooleanArray(TOTAL)

    private val heapCell = IntArray(TOTAL * 2)
    private val heapF = IntArray(TOTAL * 2)
    private val revPath = IntArray(TOTAL)
    private val cleanC = IntArray(TOTAL)
    private val cleanR = IntArray(TOTAL)

    fun build(obstacles: List<WorldObstacle>, roads: List<MiniMapRect>) {
        blocked.fill(false)
        isRoad.fill(false)

        for (r in 0 until ROWS) {
            val cy = (r + 0.5f) * CELL_SIZE
            for (c in 0 until COLS) {
                val cx = (c + 0.5f) * CELL_SIZE
                for (i in roads.indices) {
                    val rd = roads[i]
                    if (cx >= rd.x - 24f && cx <= rd.x + rd.width + 24f &&
                        cy >= rd.y - 24f && cy <= rd.y + rd.height + 24f
                    ) {
                        isRoad[r * COLS + c] = true
                        break
                    }
                }
            }
        }

        val pad = 8f
        for (i in obstacles.indices) {
            val o = obstacles[i]
            if (o.layer != 0) continue
            if (o.kind == ObstacleKind.LAMP_POST ||
                o.kind == ObstacleKind.BENCH ||
                o.kind == ObstacleKind.FURNITURE
            ) continue
            val minC = floor((o.x - pad) / CELL_SIZE).toInt().coerceIn(0, COLS - 1)
            val maxC = floor((o.x + o.width + pad) / CELL_SIZE).toInt().coerceIn(0, COLS - 1)
            val minR = floor((o.y - pad) / CELL_SIZE).toInt().coerceIn(0, ROWS - 1)
            val maxR = floor((o.y + o.height + pad) / CELL_SIZE).toInt().coerceIn(0, ROWS - 1)
            for (r in minR..maxR) {
                val cy = (r + 0.5f) * CELL_SIZE
                if (cy < o.y - pad || cy > o.y + o.height + pad) continue
                val base = r * COLS
                for (c in minC..maxC) {
                    val cx = (c + 0.5f) * CELL_SIZE
                    if (cx >= o.x - pad && cx <= o.x + o.width + pad) {
                        blocked[base + c] = true
                    }
                }
            }
        }
    }

    private fun findNearestWalkable(rawC: Int, rawR: Int): Int {
        val c0 = rawC.coerceIn(0, COLS - 1)
        val r0 = rawR.coerceIn(0, ROWS - 1)
        val direct = r0 * COLS + c0
        if (!blocked[direct]) return direct

        var bestIdx = -1
        var bestDistSq = Int.MAX_VALUE
        for (rad in 1..9) {
            val minR = (r0 - rad).coerceAtLeast(0)
            val maxR = (r0 + rad).coerceAtMost(ROWS - 1)
            val minC = (c0 - rad).coerceAtLeast(0)
            val maxC = (c0 + rad).coerceAtMost(COLS - 1)
            for (r in minR..maxR) {
                for (c in minC..maxC) {
                    val idx = r * COLS + c
                    if (!blocked[idx]) {
                        val dc = c - c0
                        val dr = r - r0
                        val d2 = dc * dc + dr * dr
                        if (d2 < bestDistSq) {
                            bestDistSq = d2
                            bestIdx = idx
                        }
                    }
                }
            }
            if (bestIdx >= 0) return bestIdx
        }
        return direct
    }

    /**
     * Строит оптимальный маршрут из точки (startX, startY) в (targetX, targetY),
     * заполняет outPoints точками маршрута и возвращает длину пути в пикселях.
     */
    fun computeRoute(
        startX: Float,
        startY: Float,
        targetX: Float,
        targetY: Float,
        outPoints: MutableList<MiniMapPoint>
    ): Float {
        outPoints.clear()
        val sc = floor(startX / CELL_SIZE).toInt()
        val sr = floor(startY / CELL_SIZE).toInt()
        val gc = floor(targetX / CELL_SIZE).toInt()
        val gr = floor(targetY / CELL_SIZE).toInt()

        val startIdx = findNearestWalkable(sc, sr)
        val goalIdx = findNearestWalkable(gc, gr)

        if (startIdx == goalIdx) {
            outPoints.add(MiniMapPoint(startX, startY))
            outPoints.add(MiniMapPoint(targetX, targetY))
            return hypot(targetX - startX, targetY - startY)
        }

        val goalC = goalIdx % COLS
        val goalR = goalIdx / COLS

        gScore.fill(Int.MAX_VALUE)
        parent.fill(-1)
        closed.fill(false)

        var heapSize = 0
        fun heapPush(cell: Int, f: Int) {
            if (heapSize >= heapCell.size) return
            var i = heapSize++
            while (i > 0) {
                val p = (i - 1) ushr 1
                if (heapF[p] <= f) break
                heapCell[i] = heapCell[p]
                heapF[i] = heapF[p]
                i = p
            }
            heapCell[i] = cell
            heapF[i] = f
        }

        fun heapPop(): Int {
            val top = heapCell[0]
            heapSize--
            if (heapSize > 0) {
                val lastCell = heapCell[heapSize]
                val lastF = heapF[heapSize]
                var i = 0
                val half = heapSize ushr 1
                while (i < half) {
                    var child = (i shl 1) + 1
                    val right = child + 1
                    if (right < heapSize && heapF[right] < heapF[child]) {
                        child = right
                    }
                    if (lastF <= heapF[child]) break
                    heapCell[i] = heapCell[child]
                    heapF[i] = heapF[child]
                    i = child
                }
                heapCell[i] = lastCell
                heapF[i] = lastF
            }
            return top
        }

        gScore[startIdx] = 0
        val startDx = abs((startIdx % COLS) - goalC)
        val startDy = abs((startIdx / COLS) - goalR)
        val startH = (min(startDx, startDy) * 11 + abs(startDx - startDy) * 8)
        heapPush(startIdx, startH)

        var found = false
        while (heapSize > 0) {
            val cur = heapPop()
            if (closed[cur]) continue
            closed[cur] = true
            if (cur == goalIdx) {
                found = true
                break
            }

            val cc = cur % COLS
            val cr = cur / COLS
            val curG = gScore[cur]

            for (dir in 0 until 8) {
                val nc = cc + DC[dir]
                val nr = cr + DR[dir]
                if (nc !in 0 until COLS || nr !in 0 until ROWS) continue
                val nIdx = nr * COLS + nc
                if (closed[nIdx] || blocked[nIdx]) continue
                if (dir >= 4 && (blocked[cr * COLS + nc] || blocked[nr * COLS + cc])) continue

                val stepCost = if (dir < 4) {
                    if (isRoad[nIdx]) 8 else 14
                } else {
                    if (isRoad[nIdx]) 11 else 20
                }
                val tentativeG = curG + stepCost
                if (tentativeG < gScore[nIdx]) {
                    gScore[nIdx] = tentativeG
                    parent[nIdx] = cur
                    val dx = abs(nc - goalC)
                    val dy = abs(nr - goalR)
                    val h = min(dx, dy) * 11 + abs(dx - dy) * 8
                    heapPush(nIdx, tentativeG + h)
                }
            }
        }

        if (!found) {
            outPoints.add(MiniMapPoint(startX, startY))
            outPoints.add(MiniMapPoint(targetX, targetY))
            return hypot(targetX - startX, targetY - startY)
        }

        var count = 0
        var trace = goalIdx
        while (trace != -1 && count < TOTAL) {
            revPath[count++] = trace
            trace = parent[trace]
        }

        var cleanCount = 0
        var prevDx = 99
        var prevDy = 99
        for (i in count - 1 downTo 0) {
            val cell = revPath[i]
            val c = cell % COLS
            val r = cell / COLS
            if (cleanCount == 0) {
                cleanC[cleanCount] = c
                cleanR[cleanCount] = r
                cleanCount++
            } else {
                val dx = c - cleanC[cleanCount - 1]
                val dy = r - cleanR[cleanCount - 1]
                if (i > 0 && dx == prevDx && dy == prevDy) {
                    cleanC[cleanCount - 1] = c
                    cleanR[cleanCount - 1] = r
                } else {
                    cleanC[cleanCount] = c
                    cleanR[cleanCount] = r
                    cleanCount++
                    prevDx = dx
                    prevDy = dy
                }
            }
        }

        outPoints.add(MiniMapPoint(startX, startY))
        for (i in 0 until cleanCount) {
            val wx = (cleanC[i] + 0.5f) * CELL_SIZE
            val wy = (cleanR[i] + 0.5f) * CELL_SIZE
            val last = outPoints.last()
            if (hypot(wx - last.x, wy - last.y) > 22f) {
                outPoints.add(MiniMapPoint(wx, wy))
            }
        }
        val last = outPoints.last()
        if (hypot(targetX - last.x, targetY - last.y) > 12f) {
            outPoints.add(MiniMapPoint(targetX, targetY))
        } else if (outPoints.size > 1) {
            outPoints[outPoints.lastIndex] = MiniMapPoint(targetX, targetY)
        }

        var totalPx = 0f
        for (i in 0 until outPoints.size - 1) {
            totalPx += hypot(outPoints[i + 1].x - outPoints[i].x, outPoints[i + 1].y - outPoints[i].y)
        }
        return max(totalPx, 1f)
    }
}

