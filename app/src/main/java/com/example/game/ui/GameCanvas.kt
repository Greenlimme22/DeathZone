package com.example.game.ui

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.example.game.data.*
import com.example.game.engine.GameEngine
import java.util.Arrays
import java.util.Comparator
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random

private const val CAMERA_ZOOM = 1.55f
private const val WALL_EXTRUDE_H = 60f

private val ShadowAlpha = Color(0x66000000)
private val BuildingDropShadow = Color(0x46050706)
private val WallTopColor = Color(0xFF565E66)
private val WallTopHighlight = Color(0xFF6B747D)
private val WallFacadeBrick = Color(0xFF473731)
private val WallFacadeConcrete = Color(0xFF394046)
private val WallFacadeSiding = Color(0xFF44483D)
private val WallFacadeShade = Color(0xFF23272A)
private val WallPlinthColor = Color(0xFF1F2422)
private val WallMortarColor = Color(0x38151819)
private val WallStreakColor = Color(0x44161A18)
private val WallBorderColor = Color(0xFF181C19)
private val WindowFrameColor = Color(0xFF1A2024)
private val WindowLintelColor = Color(0xFF5E666D)
private val WindowPaneColor = Color(0xFF2C3E47)
private val WindowGlintColor = Color(0x55A7D1E0)
private val AwningBaseColor = Color(0xFF54302A)
private val AwningStripeColor = Color(0xFF7D5C43)
private val RoofParapetColor = Color(0xFF2A2F33)
private val RoofMossColor = Color(0x662F4229)
private val RoofHvacBody = Color(0xFF60686E)
private val RoofHvacFan = Color(0xFF1E2326)
private val RoofChimneyBrick = Color(0xFF593831)
private val WoodColor = Color(0xFF524032)
private val WoodDarkColor = Color(0xFF382B21)
private val RustMetalColor = Color(0xFF6B4232)
private val DarkBloodColor = Color(0xFF7A1111)
private val MilitaryCrateFilter = ColorFilter.tint(Color(0x553B5E34), BlendMode.SrcAtop)
private val AirdropCrateFilter = ColorFilter.tint(Color(0x552E7D32), BlendMode.SrcAtop)
private val NavGroundLineColor = Color(0x5829E3FF)
private val NavGroundChevronColor = Color(0xCC5CEBFF)
private val NavBeaconOuterColor = Color(0x4429E3FF)
private val NavBeaconCoreColor = Color(0xDD29E3FF)

private val VignetteColors = listOf(Color.Transparent, Color(0x28050706), Color(0x72040605))

private enum class RenderKind {
    WALL, CAR, TREE, TREE_PINE, TREE_BIRCH, FALLEN_LOG, ROCK, SANDBAG, FUEL_PUMP, TOWER_FENCE,
    FENCE, LAMP_POST, POND, BENCH, FURNITURE,
    BARREL, CONTAINER, STRUCTURE, PORTAL, VEHICLE, NPC, WILDLIFE,
    SLEEP_COT, HELI_WRECK, RADIO_TOWER, ZOMBIE, PLAYER
}

private class RenderEntry {
    var sortY: Float = 0f
    var kind: RenderKind = RenderKind.WALL
    var obstacle: WorldObstacle? = null
    var barrel: ExplosiveBarrel? = null
    var container: LootContainer? = null
    var structure: BaseStructure? = null
    var portal: StairPortal? = null
    var vehicle: DrivableVehicle? = null
    var npc: NpcEntity? = null
    var zombie: ZombieEntity? = null
    var wildlife: WildlifeEntity? = null
}

/**
 * Оптимизированный Compose Canvas рендерер в 3/4 (Oblique 2.5D):
 * - Строгий Viewport Culling (прямоугольник камеры + 300 px + SpatialObstacleGrid)
 * - Y-сортировка глубины, многоэтажность и Подземный бункер (layer -1, 0, +1)
 * - Фауна, сосново-берёзовый лес, колышущаяся трава, 6 типов пропорциональных авто и сумерки
 */
@Composable
fun GameCanvas(
    engine: GameEngine,
    frameTick: Long,
    highQualityLighting: Boolean,
    prologueActive: Boolean = false,
    prologueTimeSec: Float = 0f,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val sprites = remember(context) { SpriteCache(context) }

    val textPaint = remember {
        Paint().apply {
            isAntiAlias = true
            textSize = 20f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
    }

    val labelPaint = remember {
        Paint().apply {
            isAntiAlias = true
            textSize = 22f
            color = Color(0xFFE3E6DF).toArgb()
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
            setShadowLayer(4f, 0f, 2f, android.graphics.Color.BLACK)
        }
    }

    val roofLabelPaint = remember {
        Paint().apply {
            isAntiAlias = true
            textSize = 24f
            color = Color(0xCCE3E6DF).toArgb()
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
            setShadowLayer(3f, 0f, 2f, android.graphics.Color.BLACK)
        }
    }

    val heliPaint = remember {
        Paint().apply {
            isAntiAlias = true
            textSize = 52f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
    }

    val flashlightPath = remember { Path() }
    val headlightLeftPath = remember { Path() }
    val headlightRightPath = remember { Path() }
    val muzzleStarPath = remember { Path() }
    val darkCutColors = remember { listOf(Color.Black, Color.Black.copy(alpha = 0.85f), Color.Transparent) }
    val glowCutColors = remember { listOf(Color.Black, Color.Transparent) }
    val nightHaloColors = remember { listOf(Color.Black, Color.Black.copy(alpha = 0.78f), Color.Transparent) }

    val renderEntries = remember { Array(720) { RenderEntry() } }
    val sortComparator = remember { Comparator<RenderEntry> { a, b -> a.sortY.compareTo(b.sortY) } }
    val roofAlphas = remember { FloatArray(100) { 0.94f } }

    Canvas(modifier = modifier.fillMaxSize()) {
        val tick = frameTick
        val centerX = size.width / 2f
        val centerY = size.height / 2f

        synchronized(engine.stateLock) {
            val activeLayer = engine.survivor.currentLayer
            val shakeX = if (engine.screenShake > 0.2f) (Random.nextFloat() - 0.5f) * engine.screenShake * 1.6f else 0f
            val shakeY = if (engine.screenShake > 0.2f) (Random.nextFloat() - 0.5f) * engine.screenShake * 1.6f else 0f
            val camX = engine.cameraX - shakeX
            val camY = engine.cameraY - shakeY
            val offsetX = centerX - camX
            val offsetY = centerY - camY

            val halfW = centerX / CAMERA_ZOOM + 300f
            val halfH = centerY / CAMERA_ZOOM + 300f
            val viewMinX = (camX - halfW).coerceAtLeast(0f)
            val viewMaxX = (camX + halfW).coerceAtMost(GameBalance.WORLD_WIDTH)
            val viewMinY = (camY - halfH).coerceAtLeast(0f)
            val viewMaxY = (camY + halfH).coerceAtMost(GameBalance.WORLD_HEIGHT)

            drawRect(color = if (activeLayer == -1) Color(0xFF0B0D0F) else Color(0xFF232922))

            scale(scaleX = CAMERA_ZOOM, scaleY = CAMERA_ZOOM, pivot = Offset(centerX, centerY)) {
                translate(left = offsetX, top = offsetY) {
                    if (activeLayer >= 0) {
                        drawCityTerrainAndRoads(engine, sprites, viewMinX, viewMaxX, viewMinY, viewMaxY)
                        if (activeLayer == 0) {
                            drawAmbientGrassAndWindDebris(viewMinX, viewMaxX, viewMinY, viewMaxY, tick)
                        }
                        if (activeLayer == 1) {
                            drawBuildingRoofs(engine, roofAlphas, roofLabelPaint, viewMinX, viewMaxX, viewMinY, viewMaxY, targetLayer = 0)
                            drawRect(Color(0xA806080B), Offset(viewMinX, viewMinY), Size(viewMaxX - viewMinX, viewMaxY - viewMinY))
                        }
                    }

                    if (activeLayer >= 0) {
                        drawBuildingGroundShadows(engine, activeLayer, viewMinX, viewMaxX, viewMinY, viewMaxY)
                    }
                    drawFloorDecors(engine, activeLayer, viewMinX, viewMaxX, viewMinY, viewMaxY)
                    if (activeLayer == 0) {
                        drawHelipadSurfaceIfVisible(engine, heliPaint, viewMinX, viewMaxX, viewMinY, viewMaxY)
                    } else if (activeLayer == -1) {
                        // Тёплый свет генератора / верстака в бункере
                        drawCircle(Color(0x33FFA726), 130f, Offset(engine.zone.bunkerX + 120f, engine.zone.bunkerY - 60f))
                    }

                    drawDecalsAndZones(engine, activeLayer, viewMinX, viewMaxX, viewMinY, viewMaxY)

                    // Кусты стелса
                    for (b in engine.zone.stealthBushes) {
                        if (b.layer != activeLayer) continue
                        if (b.x + b.radius < viewMinX || b.x - b.radius > viewMaxX || b.y + b.radius < viewMinY || b.y - b.radius > viewMaxY) continue
                        drawCircle(Color(0x66203B24), b.radius, Offset(b.x, b.y))
                        drawCircle(Color(0x552E4F32), b.radius * 0.72f, Offset(b.x - 5f, b.y - 4f))
                        drawCircle(Color(0x443B613F), b.radius * 0.45f, Offset(b.x + 6f, b.y + 4f))
                    }

                    // Тонкое красное кольцо авто-захвата на земле под целью
                    val lockX = engine.lockedTargetX
                    val lockY = engine.lockedTargetY
                    if (lockX != null && lockY != null && lockX in viewMinX..viewMaxX && lockY in viewMinY..viewMaxY) {
                        drawLockedTargetRing(lockX, lockY, engine.lockedTargetRadius, tick)
                    }

                    if (activeLayer == 0 && engine.navWaypoint != null && engine.navRoute.size >= 2) {
                        drawNavigatorGroundOverlay(engine, viewMinX, viewMaxX, viewMinY, viewMaxY, tick)
                    }

                    // Сбор видимых объектов текущего слоя в предвыделенный массив для Y-сортировки
                    var entryCount = 0
                    fun pushEntry(sortY: Float, kind: RenderKind): RenderEntry? {
                        if (entryCount >= renderEntries.size) return null
                        val e = renderEntries[entryCount++]
                        e.sortY = sortY
                        e.kind = kind
                        e.obstacle = null
                        e.barrel = null
                        e.container = null
                        e.structure = null
                        e.portal = null
                        e.vehicle = null
                        e.npc = null
                        e.zombie = null
                        e.wildlife = null
                        return e
                    }

                    engine.spatialGrid.forEachUniqueInBounds(viewMinX - 80f, viewMinY - 80f, viewMaxX + 80f, viewMaxY + 80f) { o ->
                        if (o.layer != activeLayer) return@forEachUniqueInBounds
                        if (o.x + o.width < viewMinX || o.x > viewMaxX || o.y + o.height < viewMinY || o.y - 90f > viewMaxY) return@forEachUniqueInBounds
                        val k = when (o.kind) {
                            ObstacleKind.WALL -> RenderKind.WALL
                            ObstacleKind.CAR -> RenderKind.CAR
                            ObstacleKind.TREE -> RenderKind.TREE
                            ObstacleKind.TREE_PINE -> RenderKind.TREE_PINE
                            ObstacleKind.TREE_BIRCH -> RenderKind.TREE_BIRCH
                            ObstacleKind.FALLEN_LOG -> RenderKind.FALLEN_LOG
                            ObstacleKind.ROCK -> RenderKind.ROCK
                            ObstacleKind.SANDBAG -> RenderKind.SANDBAG
                            ObstacleKind.FUEL_PUMP -> RenderKind.FUEL_PUMP
                            ObstacleKind.TOWER_FENCE -> RenderKind.TOWER_FENCE
                            ObstacleKind.FENCE -> RenderKind.FENCE
                            ObstacleKind.LAMP_POST -> RenderKind.LAMP_POST
                            ObstacleKind.POND -> RenderKind.POND
                            ObstacleKind.BENCH -> RenderKind.BENCH
                            ObstacleKind.FURNITURE -> RenderKind.FURNITURE
                        }
                        pushEntry(o.y + o.height, k)?.obstacle = o
                    }

                    for (bar in engine.barrels) {
                        if (bar.exploded || bar.layer != activeLayer) continue
                        if (bar.x !in viewMinX..viewMaxX || bar.y !in viewMinY..viewMaxY) continue
                        pushEntry(bar.y + bar.radius, RenderKind.BARREL)?.barrel = bar
                    }

                    for (c in engine.containers) {
                        if (c.layer != activeLayer) continue
                        if (c.x !in viewMinX..viewMaxX || c.y !in viewMinY..viewMaxY) continue
                        pushEntry(c.y + 14f, RenderKind.CONTAINER)?.container = c
                    }

                    for (s in engine.structures) {
                        if (s.hp <= 0f || s.layer != activeLayer) continue
                        if (s.x !in viewMinX..viewMaxX || s.y !in viewMinY..viewMaxY) continue
                        pushEntry(s.y + 14f, RenderKind.STRUCTURE)?.structure = s
                    }

                    for (portal in engine.zone.portals) {
                        if (portal.fromLayer != activeLayer) continue
                        if (portal.x !in viewMinX..viewMaxX || portal.y !in viewMinY..viewMaxY) continue
                        pushEntry(portal.y + 12f, RenderKind.PORTAL)?.portal = portal
                    }

                    if (activeLayer == 0) {
                        for (v in engine.vehicles) {
                            if (v.x + 130f < viewMinX || v.x - 130f > viewMaxX || v.y + 130f < viewMinY || v.y - 130f > viewMaxY) continue
                            pushEntry(v.y + 18f, RenderKind.VEHICLE)?.vehicle = v
                        }
                        engine.wildlifePool.forEachActive { w ->
                            if (w.x !in viewMinX..viewMaxX || w.y !in viewMinY..viewMaxY) return@forEachActive
                            pushEntry(w.y + 4f, RenderKind.WILDLIFE)?.wildlife = w
                        }
                    }

                    for (npc in engine.npcs) {
                        if (npc.hp <= 0f || npc.layer != activeLayer) continue
                        if (npc.x !in viewMinX..viewMaxX || npc.y !in viewMinY..viewMaxY) continue
                        pushEntry(npc.y + 4f, RenderKind.NPC)?.npc = npc
                    }

                    if (activeLayer == 0) {
                        val cotX = engine.zone.sleepCotX
                        val cotY = engine.zone.sleepCotY
                        if (cotX in viewMinX..viewMaxX && cotY in viewMinY..viewMaxY) {
                            pushEntry(cotY + 14f, RenderKind.SLEEP_COT)
                        }

                        val wreckX = engine.zone.helicopterWreckX
                        val wreckY = engine.zone.helicopterWreckY
                        if ((!prologueActive || prologueTimeSec >= 2.55f) &&
                            wreckX in (viewMinX - 80f)..(viewMaxX + 80f) &&
                            wreckY in (viewMinY - 80f)..(viewMaxY + 80f)
                        ) {
                            pushEntry(wreckY + 20f, RenderKind.HELI_WRECK)
                        }

                        if (engine.towerState.towerX in viewMinX..viewMaxX && engine.towerState.towerY in viewMinY..viewMaxY) {
                            pushEntry(engine.towerState.towerY + 24f, RenderKind.RADIO_TOWER)
                        }
                    }

                    engine.zombiePool.forEachActive { z ->
                        if (z.layer != activeLayer) return@forEachActive
                        if (z.x !in viewMinX..viewMaxX || z.y !in viewMinY..viewMaxY) return@forEachActive
                        pushEntry(z.y + 4f, RenderKind.ZOMBIE)?.zombie = z
                    }

                    if (!prologueActive || prologueTimeSec >= 3.0f) {
                        pushEntry(engine.survivor.y + 4f, RenderKind.PLAYER)
                    }

                    Arrays.sort(renderEntries, 0, entryCount, sortComparator)

                    val isNightNow = engine.currentDayPhase() == DayPhase.NIGHT
                    for (i in 0 until entryCount) {
                        val entry = renderEntries[i]
                        when (entry.kind) {
                            RenderKind.WALL -> entry.obstacle?.let { drawWall3Quarter(it) }
                            RenderKind.CAR -> entry.obstacle?.let { drawCar3Quarter(it, engine, sprites, tick) }
                            RenderKind.TREE -> entry.obstacle?.let { drawTree3Quarter(it, tick) }
                            RenderKind.TREE_PINE -> entry.obstacle?.let { drawPineTree3Quarter(it, sprites, tick) }
                            RenderKind.TREE_BIRCH -> entry.obstacle?.let { drawBirchTree3Quarter(it, tick) }
                            RenderKind.FALLEN_LOG -> entry.obstacle?.let { drawFallenLog3Quarter(it) }
                            RenderKind.ROCK -> entry.obstacle?.let { drawRock3Quarter(it) }
                            RenderKind.SANDBAG -> entry.obstacle?.let { drawSandbag3Quarter(it) }
                            RenderKind.FUEL_PUMP -> entry.obstacle?.let { drawFuelPump3Quarter(it) }
                            RenderKind.TOWER_FENCE -> entry.obstacle?.let { drawFence3Quarter(it) }
                            RenderKind.FENCE -> entry.obstacle?.let { drawCityFence3Quarter(it) }
                            RenderKind.LAMP_POST -> entry.obstacle?.let { drawLampPost3Quarter(it, isNightNow) }
                            RenderKind.POND -> entry.obstacle?.let { drawPond3Quarter(it, tick) }
                            RenderKind.BENCH -> entry.obstacle?.let { drawBench3Quarter(it) }
                            RenderKind.FURNITURE -> entry.obstacle?.let { drawFurniture3Quarter(it) }
                            RenderKind.BARREL -> entry.barrel?.let { drawBarrel3Quarter(it, sprites) }
                            RenderKind.CONTAINER -> entry.container?.let { drawContainer3Quarter(it, sprites, tick) }
                            RenderKind.STRUCTURE -> entry.structure?.let { drawStructure3Quarter(it, tick) }
                            RenderKind.PORTAL -> entry.portal?.let { drawPortal3Quarter(it, tick) }
                            RenderKind.VEHICLE -> entry.vehicle?.let { drawDrivableVehicle3Quarter(it, it.id == engine.survivor.drivingVehicleId, sprites, tick) }
                            RenderKind.NPC -> entry.npc?.let { drawNpc3Quarter(it, labelPaint) }
                            RenderKind.WILDLIFE -> entry.wildlife?.let { drawWildlife3Quarter(it, tick) }
                            RenderKind.SLEEP_COT -> drawSleepCot3Quarter(engine.zone.sleepCotX, engine.zone.sleepCotY)
                            RenderKind.HELI_WRECK -> drawCrashedHelicopterWreck(engine.zone.helicopterWreckX, engine.zone.helicopterWreckY, tick)
                            RenderKind.RADIO_TOWER -> drawRadioTower3Quarter(engine, tick)
                            RenderKind.ZOMBIE -> entry.zombie?.let { drawSingleZombie3Quarter(it, sprites, tick) }
                            RenderKind.PLAYER -> drawStylizedPlayer(engine, muzzleStarPath, tick)
                        }
                    }

                    if (activeLayer >= 0) {
                        drawBuildingRoofs(engine, roofAlphas, roofLabelPaint, viewMinX, viewMaxX, viewMinY, viewMaxY, targetLayer = activeLayer)
                    }

                    if (activeLayer == 0) {
                        drawEvacuationHelicopterOverlay(engine)
                    }

                    if (prologueActive) {
                        val wreckX = engine.zone.helicopterWreckX
                        val wreckY = engine.zone.helicopterWreckY
                        val startX = wreckX - 580f
                        val startY = wreckY - 120f
                        if (prologueTimeSec < 2.65f) {
                            val p = (prologueTimeSec / 2.5f).coerceIn(0f, 1f)
                            val hx = startX + (wreckX - startX) * p
                            val hy = startY + (wreckY - startY) * p - (1f - p) * 32f
                            drawFlyingPrologueHelicopter(hx, hy, prologueTimeSec * 24f, tick)
                        }
                        if (prologueTimeSec in 2.48f..3.15f) {
                            val blastT = ((prologueTimeSec - 2.48f) / 0.67f).coerceIn(0f, 1f)
                            val blastR = 50f + blastT * 190f
                            drawCircle(Color(0xFFFF8822).copy(alpha = (1f - blastT) * 0.85f), blastR, Offset(wreckX, wreckY - 12f))
                            drawCircle(Color(0xFFFFF5C0).copy(alpha = (1f - blastT) * 0.95f), blastR * 0.45f, Offset(wreckX, wreckY - 12f))
                        }
                    }

                    drawProjectilesAndParticles(engine, activeLayer, viewMinX, viewMaxX, viewMinY, viewMaxY, textPaint)
                }
            }

            // 3. Рассветный/закатный оттенок и Ночной Fog of War
            val twilightAlpha = engine.twilightTintAlpha()
            if (twilightAlpha > 0.01f && activeLayer >= 0) {
                val twilightCol = if (engine.currentDayPhase() == DayPhase.DAWN) {
                    Color(0xFFFFA756)
                } else {
                    Color(0xFFD96B38)
                }
                drawRect(color = twilightCol.copy(alpha = twilightAlpha))
            }

            val darkness = engine.darknessAlpha()
            if (darkness > 0.03f && activeLayer >= 0) {
                drawDynamicFogOfWar(
                    engine = engine,
                    camX = camX,
                    camY = camY,
                    centerX = centerX,
                    centerY = centerY,
                    viewMinX = viewMinX,
                    viewMaxX = viewMaxX,
                    viewMinY = viewMinY,
                    viewMaxY = viewMaxY,
                    darknessAlpha = darkness,
                    isBloodMoon = engine.isBloodMoonNight(),
                    highQuality = highQualityLighting,
                    tick = tick,
                    flashlightPath = flashlightPath,
                    headlightLeftPath = headlightLeftPath,
                    headlightRightPath = headlightRightPath,
                    darkCutColors = darkCutColors,
                    glowCutColors = glowCutColors,
                    nightHaloColors = nightHaloColors
                )
            }

            // 4. Погода + пылинки воздуха (только на улице)
            if (activeLayer == 0) {
                drawAtmosphericDustAndWeather(engine.weather, tick)
            }

            // 5. Затемнение пролога
            if (prologueActive) {
                when {
                    prologueTimeSec < 2.5f -> {
                        val skyDark = 0.24f + (prologueTimeSec / 2.5f) * 0.34f
                        drawRect(color = Color(0xFF06080A).copy(alpha = skyDark))
                    }
                    prologueTimeSec < 3.5f -> {
                        val seg = ((prologueTimeSec - 2.5f) / 1.0f).coerceIn(0f, 1f)
                        if (seg < 0.25f) {
                            val flashA = (1f - seg / 0.25f) * 0.80f
                            drawRect(color = Color(0xFFFFD89A).copy(alpha = flashA))
                        } else {
                            val blackA = ((seg - 0.25f) / 0.55f).coerceIn(0f, 1f)
                            drawRect(color = Color.Black.copy(alpha = blackA))
                        }
                    }
                    else -> {
                        val wakeA = (1f - ((prologueTimeSec - 3.5f) / 1.3f)).coerceIn(0f, 1f)
                        if (wakeA > 0.01f) drawRect(color = Color.Black.copy(alpha = wakeA))
                    }
                }
            }

            // Плавный переход между этажами и бункером (0.25 сек)
            if (engine.layerTransitionTimer > 0f) {
                val transAlpha = sin((engine.layerTransitionTimer / 0.25f) * PI.toFloat()).coerceIn(0f, 1f) * 0.88f
                drawRect(color = Color.Black.copy(alpha = transAlpha))
            }

            // 6. Виньетка
            drawRect(
                brush = Brush.radialGradient(
                    colors = VignetteColors,
                    center = Offset(centerX, centerY),
                    radius = size.maxDimension * 0.72f
                )
            )

            // 7. Контекстная подпись объекта над игроком
            if (!prologueActive) {
                val nearby = engine.findNearbyInteraction()
                if (nearby != null) {
                    val sx = centerX + (engine.survivor.x - camX) * CAMERA_ZOOM
                    val sy = centerY + (engine.survivor.y - camY) * CAMERA_ZOOM - 56f * CAMERA_ZOOM
                    val label = when (nearby) {
                        is ActiveInteraction.LootTarget -> nearby.title
                        is ActiveInteraction.CampfireTarget -> "Костёр"
                        is ActiveInteraction.StashTarget -> "Ящик базы"
                        is ActiveInteraction.SleepCotTarget -> "Лежак (Сон)"
                        is ActiveInteraction.RadioTowerTarget -> "Радиовышка (${nearby.partsCollected}/3)"
                        is ActiveInteraction.StairTarget -> nearby.label
                        is ActiveInteraction.BunkerHatchTarget -> nearby.label
                        is ActiveInteraction.TraderTarget -> "${nearby.name} (Торговля)"
                        is ActiveInteraction.NpcTalkTarget -> "${nearby.name} (Поговорить)"
                        is ActiveInteraction.VehicleTarget -> nearby.label
                        is ActiveInteraction.RefuelVehicleTarget -> "Заправить ${nearby.vehicleName}"
                    }
                    drawContext.canvas.nativeCanvas.drawText(label, sx, sy, labelPaint)
                }
            }
        }
    }
}

private fun DrawScope.drawCityTerrainAndRoads(
    engine: GameEngine,
    sprites: SpriteCache,
    viewMinX: Float,
    viewMaxX: Float,
    viewMinY: Float,
    viewMaxY: Float
) {
    val tileSize = 256
    val startX = (floor(viewMinX / tileSize).toInt() * tileSize).coerceAtLeast(0)
    val startY = (floor(viewMinY / tileSize).toInt() * tileSize).coerceAtLeast(0)
    val endX = viewMaxX.toInt()
    val endY = viewMaxY.toInt()

    var y = startY
    while (y <= endY) {
        var x = startX
        while (x <= endX) {
            drawImage(sprites.groundTile, topLeft = Offset(x.toFloat(), y.toFloat()))
            x += tileSize
        }
        y += tileSize
    }

    // Сетка городских дорог с разметкой (Viewport Culling)
    for (r in engine.zone.roads) {
        if (r.x + r.width < viewMinX || r.x > viewMaxX || r.y + r.height < viewMinY || r.y > viewMaxY) continue
        val rx = r.x.coerceAtLeast(viewMinX - 40f)
        val ry = r.y.coerceAtLeast(viewMinY - 40f)
        val rx2 = (r.x + r.width).coerceAtMost(viewMaxX + 40f)
        val ry2 = (r.y + r.height).coerceAtMost(viewMaxY + 40f)
        val rw = (rx2 - rx).coerceAtLeast(0f)
        val rh = (ry2 - ry).coerceAtLeast(0f)
        drawRect(Color(0xFF2E3236), Offset(rx, ry), Size(rw, rh))
        if (r.width > r.height) {
            drawLine(Color(0xFF4C5257), Offset(rx, r.y + 4f), Offset(rx2, r.y + 4f), 4f)
            drawLine(Color(0xFF4C5257), Offset(rx, r.y + r.height - 4f), Offset(rx2, r.y + r.height - 4f), 4f)
            var dx = (floor(rx / 90f) * 90f)
            while (dx < rx2) {
                drawRect(Color(0x88D4AF37), Offset(dx, r.y + r.height / 2f - 2f), Size(42f, 4f))
                dx += 90f
            }
        } else {
            drawLine(Color(0xFF4C5257), Offset(r.x + 4f, ry), Offset(r.x + 4f, ry2), 4f)
            drawLine(Color(0xFF4C5257), Offset(r.x + r.width - 4f, ry), Offset(r.x + r.width - 4f, ry2), 4f)
            var dy = (floor(ry / 90f) * 90f)
            while (dy < ry2) {
                drawRect(Color(0x88D4AF37), Offset(r.x + r.width / 2f - 2f, dy), Size(4f, 42f))
                dy += 90f
            }
        }
    }

    drawRect(
        color = Color(0xFF6B2A26),
        topLeft = Offset(12f, 12f),
        size = Size(GameBalance.WORLD_WIDTH - 24f, GameBalance.WORLD_HEIGHT - 24f),
        style = Stroke(width = 6f)
    )
}

/**
 * Процедурная колышущаяся трава на обочинах и полянах + перекати-листья на ветру (0-аллокаций).
 */
private fun DrawScope.drawAmbientGrassAndWindDebris(
    viewMinX: Float,
    viewMaxX: Float,
    viewMinY: Float,
    viewMaxY: Float,
    tick: Long
) {
    val step = 180f
    val startGx = (floor(viewMinX / step).toInt() * step).coerceAtLeast(180f)
    val startGy = (floor(viewMinY / step).toInt() * step).coerceAtLeast(180f)
    val wind = sin(tick * 0.05f) * 3.5f

    var gy = startGy
    while (gy < viewMaxY) {
        var gx = startGx
        while (gx < viewMaxX) {
            val ix = (gx / step).toInt()
            val iy = (gy / step).toInt()
            val hash = (ix * 73856093) xor (iy * 19349663)
            if ((hash and 3) != 0) {
                val px = gx + ((hash shr 2) and 63) - 32f
                val py = gy + ((hash shr 8) and 63) - 32f
                val bladeCol = if ((hash and 4) == 0) Color(0xFF394A32) else Color(0xFF495738)
                drawLine(bladeCol, Offset(px, py), Offset(px - 3f + wind, py - 9f), 2f, StrokeCap.Round)
                drawLine(bladeCol, Offset(px + 4f, py + 1f), Offset(px + 6f + wind * 1.15f, py - 10f), 2f, StrokeCap.Round)
                drawLine(Color(0xFF2D3B27), Offset(px - 3f, py + 1f), Offset(px - 6f + wind * 0.8f, py - 7f), 1.8f, StrokeCap.Round)
            }
            if ((hash and 31) == 0) {
                val leafDriftX = ((tick * 1.6f + (hash and 255)) % 220f) - 110f
                val leafDriftY = sin(tick * 0.06f + ix) * 14f
                val lx = gx + leafDriftX
                val ly = gy + leafDriftY
                drawOval(Color(0x886E5634), Offset(lx, ly), Size(6f, 3.2f))
            }
            gx += step
        }
        gy += step
    }
}

private fun DrawScope.drawFloorDecors(
    engine: GameEngine,
    activeLayer: Int,
    viewMinX: Float,
    viewMaxX: Float,
    viewMinY: Float,
    viewMaxY: Float
) {
    for (d in engine.zone.floorDecors) {
        if (d.layer != activeLayer) continue
        if (d.x + d.width < viewMinX || d.x > viewMaxX || d.y + d.height < viewMinY || d.y > viewMaxY) continue
        drawRect(Color(d.colorHex), Offset(d.x, d.y), Size(d.width, d.height))
        d.borderColorHex?.let { bc ->
            drawRect(Color(bc), Offset(d.x, d.y), Size(d.width, d.height), style = Stroke(3f))
        }
    }
}

private fun DrawScope.drawHelipadSurfaceIfVisible(
    engine: GameEngine,
    heliPaint: Paint,
    viewMinX: Float,
    viewMaxX: Float,
    viewMinY: Float,
    viewMaxY: Float
) {
    val ts = engine.towerState
    if (ts.helipadX + 110f < viewMinX || ts.helipadX - 110f > viewMaxX ||
        ts.helipadY + 110f < viewMinY || ts.helipadY - 110f > viewMaxY
    ) return
    drawHelipadSurface(engine, heliPaint)
}

private fun DrawScope.drawBuildingGroundShadows(
    engine: GameEngine,
    activeLayer: Int,
    viewMinX: Float,
    viewMaxX: Float,
    viewMinY: Float,
    viewMaxY: Float
) {
    for (b in engine.zone.buildings) {
        if (b.layer != activeLayer) continue
        if (b.x + b.width + 24f < viewMinX || b.x > viewMaxX || b.y + b.height + 24f < viewMinY || b.y > viewMaxY) continue
        drawRoundRect(
            color = BuildingDropShadow,
            topLeft = Offset(b.x + 14f, b.y + 16f),
            size = Size(b.width, b.height),
            cornerRadius = CornerRadius(6f)
        )
    }
}

private fun DrawScope.drawWall3Quarter(o: WorldObstacle) {
    // Полоса контактной тени у основания стены
    drawRect(ShadowAlpha, Offset(o.x + 6f, o.y + o.height - 3f), Size(o.width, 13f))
    val facadeTop = o.y + o.height - WALL_EXTRUDE_H
    val h = abs(o.id.hashCode())
    val baseFacade = when (h % 3) {
        0 -> WallFacadeBrick
        1 -> WallFacadeConcrete
        else -> WallFacadeSiding
    }

    // Высокий текстурированный фасад (60 px)
    drawRect(baseFacade, Offset(o.x, facadeTop), Size(o.width, WALL_EXTRUDE_H))
    // Сырой тёмный цоколь внизу стены
    drawRect(WallPlinthColor, Offset(o.x, o.y + o.height - 13f), Size(o.width, 13f))
    // Лёгкая тень под верхним карнизом
    drawRect(WallFacadeShade, Offset(o.x, facadeTop), Size(o.width, 6f))

    if (o.width > 56f) {
        // Горизонтальные ряды кирпича / сайдинга
        var rowY = facadeTop + 12f
        var rowIdx = 0
        while (rowY < o.y + o.height - 12f) {
            drawLine(WallMortarColor, Offset(o.x, rowY), Offset(o.x + o.width, rowY), 1.4f)
            if (h % 3 == 0 && o.width > 96f) {
                var bx = o.x + if (rowIdx % 2 == 0) 14f else 28f
                while (bx < o.x + o.width - 10f) {
                    drawLine(WallMortarColor, Offset(bx, rowY), Offset(bx, rowY + 10f), 1.2f)
                    bx += 28f
                }
            }
            rowY += 11f
            rowIdx++
        }

        // Потёки влаги и трещины
        if ((h and 1) == 0) {
            val sx = o.x + 22f + (h % 48)
            if (sx < o.x + o.width - 16f) {
                drawRect(WallStreakColor, Offset(sx, facadeTop + 8f), Size(5f, 36f))
                drawLine(WallBorderColor, Offset(sx + 8f, facadeTop + 14f), Offset(sx + 13f, facadeTop + 34f), 1.4f)
            }
        }
    }

    // Детализированные окна в рамах на широких южных стенах
    if (o.width > 95f) {
        var wx = o.x + 34f
        var winIdx = 0
        while (wx + 36f < o.x + o.width - 22f) {
            val wy = facadeTop + 12f
            // Перемычка сверху и подоконник снизу
            drawRect(WindowLintelColor, Offset(wx - 2f, wy - 3f), Size(32f, 4f))
            drawRect(WindowLintelColor, Offset(wx - 2f, wy + 27f), Size(32f, 4f))
            // Тёмная рама и глубокое стекло с переплётом
            drawRect(WindowFrameColor, Offset(wx, wy), Size(28f, 27f))
            drawRect(WindowPaneColor, Offset(wx + 3f, wy + 3f), Size(22f, 21f))
            drawLine(WindowFrameColor, Offset(wx + 14f, wy + 2f), Offset(wx + 14f, wy + 25f), 2f)
            drawLine(WindowFrameColor, Offset(wx + 2f, wy + 13f), Offset(wx + 26f, wy + 13f), 2f)
            // Блик на стекле
            drawLine(WindowGlintColor, Offset(wx + 5f, wy + 5f), Offset(wx + 11f, wy + 11f), 2f, StrokeCap.Round)
            drawLine(WindowGlintColor, Offset(wx + 16f, wy + 15f), Offset(wx + 22f, wy + 21f), 1.8f, StrokeCap.Round)
            if (((h + winIdx) % 3) == 0) {
                // Заколоченные доски
                drawLine(WoodColor, Offset(wx - 2f, wy + 6f), Offset(wx + 30f, wy + 11f), 3.4f)
                drawLine(WoodDarkColor, Offset(wx - 1f, wy + 19f), Offset(wx + 29f, wy + 15f), 3.2f)
            }
            wx += 92f
            winIdx++
        }
    }

    // Небольшой козырёк над входной дверью (рядом с разрывом _s1 южной стены)
    if ((o.id.endsWith("_s1") || o.id.startsWith("sch_s1")) && o.width > 40f) {
        val doorStartX = o.x + o.width - 2f
        drawRect(ShadowAlpha, Offset(doorStartX + 4f, facadeTop + 18f), Size(92f, 8f))
        drawRect(AwningBaseColor, Offset(doorStartX, facadeTop + 8f), Size(96f, 12f))
        drawRect(AwningStripeColor, Offset(doorStartX + 12f, facadeTop + 8f), Size(14f, 12f))
        drawRect(AwningStripeColor, Offset(doorStartX + 42f, facadeTop + 8f), Size(14f, 12f))
        drawRect(AwningStripeColor, Offset(doorStartX + 72f, facadeTop + 8f), Size(14f, 12f))
        drawRect(WallBorderColor, Offset(doorStartX, facadeTop + 8f), Size(96f, 12f), style = Stroke(1.6f))
    }

    // Верхняя кромка стены (парапет)
    drawRect(WallTopColor, Offset(o.x, o.y - WALL_EXTRUDE_H), Size(o.width, o.height))
    drawLine(WallTopHighlight, Offset(o.x + 1f, o.y - WALL_EXTRUDE_H + 2f), Offset(o.x + o.width - 1f, o.y - WALL_EXTRUDE_H + 2f), 2f)
    drawRect(WallBorderColor, Offset(o.x, o.y - WALL_EXTRUDE_H), Size(o.width, o.height), style = Stroke(1.8f))
    drawRect(WallBorderColor, Offset(o.x, facadeTop), Size(o.width, WALL_EXTRUDE_H), style = Stroke(1.6f))
}

private fun DrawScope.drawCar3Quarter(
    o: WorldObstacle,
    engine: GameEngine,
    sprites: SpriteCache,
    tick: Long
) {
    val carIdx = abs(o.id.hashCode())
    val angleSprites = sprites.getParkedCarSprites(carIdx)
    val cx = o.x + o.width * 0.5f
    val cy = o.y + o.height * 0.5f

    drawOval(ShadowAlpha, Offset(o.x + 2f, o.y + o.height - 14f), Size(o.width + 6f, 22f))

    if (o.width >= o.height) {
        val flipX = if ((carIdx and 2) != 0) -1f else 1f
        scale(scaleX = flipX, scaleY = 1f, pivot = Offset(cx, cy)) {
            drawImage(
                image = angleSprites.sideRight,
                dstOffset = IntOffset((o.x - 6f).toInt(), (o.y - o.height * 0.24f).toInt()),
                dstSize = IntSize((o.width + 12f).toInt(), (o.height * 1.24f).toInt()),
                filterQuality = FilterQuality.None
            )
        }
    } else {
        val verticalSprite = if ((carIdx and 2) != 0) angleSprites.front else angleSprites.back
        drawImage(
            image = verticalSprite,
            dstOffset = IntOffset((o.x - 8f).toInt(), (o.y - 8f).toInt()),
            dstSize = IntSize((o.width + 16f).toInt(), (o.height + 12f).toInt()),
            filterQuality = FilterQuality.None
        )
    }

    val alarm = engine.carAlarms.firstOrNull { it.obstacleId == o.id }
    if (alarm != null && alarm.triggered && alarm.timer > 0f) {
        val blink = (tick / 6) % 2 == 0L
        if (blink) {
            drawCircle(Color(0xAAFFF08A), 9f, Offset(o.x + o.width - 6f, o.y + 6f))
            drawCircle(Color(0xAAFFF08A), 9f, Offset(o.x + o.width - 6f, o.y + o.height - 12f))
        }
        val pulseR = 40f + ((tick * 6) % 120).toFloat()
        drawCircle(Color(0x66FF4545), pulseR, Offset(cx, cy), style = Stroke(2.5f))
    }
}

private fun DrawScope.drawTree3Quarter(o: WorldObstacle, tick: Long) {
    val cx = o.x + o.width / 2f
    val baseY = o.y + o.height - 6f
    val swayX = sin(tick * 0.04f + o.x * 0.02f) * 2.8f
    val swayY = cos(tick * 0.035f + o.y * 0.02f) * 1.4f

    drawOval(Color(0x58000000), Offset(cx - 34f, baseY - 10f), Size(74f, 24f))
    drawRoundRect(Color(0xFF3E2D20), Offset(cx - 8f, baseY - 34f), Size(16f, 34f), CornerRadius(4f))
    drawRoundRect(WallBorderColor, Offset(cx - 8f, baseY - 34f), Size(16f, 34f), CornerRadius(4f), style = Stroke(1.5f))

    val canopyY = baseY - 46f
    drawCircle(Color(0xCC222D1E), o.width * 0.68f, Offset(cx + swayX, canopyY + swayY))
    drawCircle(Color(0xDD35462F), o.width * 0.54f, Offset(cx - 3f + swayX, canopyY - 4f + swayY))
    drawCircle(Color(0xEE45573D), o.width * 0.38f, Offset(cx - 6f + swayX, canopyY - 9f + swayY))
    drawCircle(Color(0x55566B4C), o.width * 0.24f, Offset(cx + 6f + swayX, canopyY - 12f + swayY))
}

private fun DrawScope.drawRock3Quarter(o: WorldObstacle) {
    drawOval(ShadowAlpha, Offset(o.x + 2f, o.y + o.height - 12f), Size(o.width + 6f, 20f))
    drawRoundRect(Color(0xFF373B39), Offset(o.x, o.y - 10f), Size(o.width, o.height + 6f), CornerRadius(18f))
    drawRoundRect(Color(0xFF4C524F), Offset(o.x + 4f, o.y - 10f), Size(o.width * 0.85f, o.height * 0.68f), CornerRadius(14f))
    drawRoundRect(WallBorderColor, Offset(o.x, o.y - 10f), Size(o.width, o.height + 6f), CornerRadius(18f), style = Stroke(1.6f))
}

private fun DrawScope.drawSandbag3Quarter(o: WorldObstacle) {
    drawRoundRect(ShadowAlpha, Offset(o.x + 3f, o.y + 4f), Size(o.width, o.height), CornerRadius(6f))
    drawRoundRect(Color(0xFF544B38), Offset(o.x, o.y - 8f), Size(o.width, o.height + 6f), CornerRadius(6f))
    drawRoundRect(Color(0xFF70654D), Offset(o.x + 2f, o.y - 10f), Size(o.width - 4f, o.height * 0.62f), CornerRadius(6f))
    drawLine(Color(0xFF3D3628), Offset(o.x + o.width / 2f, o.y - 8f), Offset(o.x + o.width / 2f, o.y + o.height - 4f), 2f)
}

private fun DrawScope.drawFuelPump3Quarter(o: WorldObstacle) {
    drawRoundRect(ShadowAlpha, Offset(o.x + 3f, o.y + 4f), Size(o.width, o.height), CornerRadius(4f))
    drawRoundRect(RustMetalColor, Offset(o.x, o.y - 24f), Size(o.width, o.height + 20f), CornerRadius(5f))
    drawRect(Color(0xFF9EA6A2), Offset(o.x + 8f, o.y - 18f), Size(o.width - 16f, 18f))
    drawRoundRect(WallBorderColor, Offset(o.x, o.y - 24f), Size(o.width, o.height + 20f), CornerRadius(5f), style = Stroke(1.6f))
}

private fun DrawScope.drawFence3Quarter(o: WorldObstacle) {
    drawRect(Color(0xFF2B3032), Offset(o.x, o.y - 22f), Size(o.width, o.height + 20f))
    drawRect(RustMetalColor, Offset(o.x, o.y - 22f), Size(o.width, o.height + 20f), style = Stroke(2f))
}

private fun DrawScope.drawBarrel3Quarter(bar: ExplosiveBarrel, sprites: SpriteCache) {
    drawOval(ShadowAlpha, Offset(bar.x - 16f, bar.y + 2f), Size(34f, 14f))
    drawRoundRect(Color(0xFF6B1B17), Offset(bar.x - 14f, bar.y - 18f), Size(28f, 28f), CornerRadius(7f))
    drawLine(Color(0xFF42100E), Offset(bar.x - 13f, bar.y - 4f), Offset(bar.x + 13f, bar.y - 4f), 2f)
    drawImage(sprites.barrelSprite, dstOffset = IntOffset((bar.x - 15f).toInt(), (bar.y - 28f).toInt()), dstSize = IntSize(30, 22))
    drawRoundRect(WallBorderColor, Offset(bar.x - 14f, bar.y - 26f), Size(28f, 36f), CornerRadius(7f), style = Stroke(1.5f))
}

private fun DrawScope.drawContainer3Quarter(c: LootContainer, sprites: SpriteCache, tick: Long) {
    val alpha = if (c.searched) 0.65f else 1.0f
    drawOval(ShadowAlpha, Offset(c.x - 17f, c.y + 4f), Size(36f, 13f))

    when (c.kind) {
        ContainerKind.CRATE, ContainerKind.MILITARY_CRATE, ContainerKind.AIRDROP -> {
            val tint = when (c.kind) {
                ContainerKind.MILITARY_CRATE -> MilitaryCrateFilter
                ContainerKind.AIRDROP -> AirdropCrateFilter
                else -> null
            }
            drawImage(
                image = sprites.crate,
                dstOffset = IntOffset((c.x - 21f).toInt(), (c.y - 31f).toInt()),
                dstSize = IntSize(42, 42),
                alpha = alpha,
                colorFilter = tint,
                filterQuality = FilterQuality.None
            )
        }
        ContainerKind.MED_CABINET -> {
            drawRect(Color(0xFF7D8582).copy(alpha = alpha), Offset(c.x - 16f, c.y - 4f), Size(32f, 14f))
            drawImage(sprites.medCabinetSprite, dstOffset = IntOffset((c.x - 16f).toInt(), (c.y - 26f).toInt()), dstSize = IntSize(32, 24), alpha = alpha)
            drawRect(WallBorderColor.copy(alpha = alpha), Offset(c.x - 16f, c.y - 26f), Size(32f, 36f), style = Stroke(1.5f))
        }
        ContainerKind.CAR_TRUNK -> {
            val col = if (c.searched) Color(0xFF353D42) else Color(0xFF4B6375)
            drawRoundRect(col, Offset(c.x - 16f, c.y - 14f), Size(32f, 24f), CornerRadius(5f))
            drawRect(Color(0xFF9E8A44), Offset(c.x - 6f, c.y - 6f), Size(12f, 5f))
        }
        ContainerKind.CORPSE -> {
            drawOval(DarkBloodColor.copy(alpha = alpha * 0.7f), Offset(c.x - 16f, c.y - 6f), Size(32f, 18f))
            drawRoundRect(Color(0xFF4D3E3B).copy(alpha = alpha), Offset(c.x - 13f, c.y - 8f), Size(26f, 14f), CornerRadius(6f))
        }
        ContainerKind.BERRY_BUSH -> {
            drawCircle(Color(0xFF2E4D30).copy(alpha = alpha), 16f, Offset(c.x, c.y - 6f))
            if (!c.searched) {
                drawCircle(Color(0xFFA82C2C), 3.2f, Offset(c.x - 5f, c.y - 9f))
                drawCircle(Color(0xFFA82C2C), 3.2f, Offset(c.x + 6f, c.y - 2f))
                drawCircle(Color(0xFFA82C2C), 2.8f, Offset(c.x - 2f, c.y + 1f))
            }
        }
    }

    if (!c.searched) {
        val pulse = if ((tick / 15) % 2 == 0L) 4.8f else 3.4f
        drawCircle(
            color = if (c.kind == ContainerKind.AIRDROP) Color(0xFF6BCB5B) else Color(0xFFE8922D),
            radius = pulse,
            center = Offset(c.x + 12f, c.y - 22f)
        )
    }
}

private fun DrawScope.drawStructure3Quarter(s: BaseStructure, tick: Long) {
    when (s.kind) {
        StructureKind.CAMPFIRE -> {
            val flicker = 1f + sin(tick * 0.25f) * 0.14f
            drawCircle(Color(0x30FF8822), 78f * flicker, Offset(s.x, s.y))
            for (i in 0 until 8) {
                val a = i * (Math.PI / 4.0)
                drawCircle(Color(0xFF4A5056), 4.2f, Offset(s.x + (cos(a) * 14f).toFloat(), s.y + (sin(a) * 9f).toFloat()))
            }
            drawLine(WoodColor, Offset(s.x - 11f, s.y - 6f), Offset(s.x + 11f, s.y + 6f), 5f, StrokeCap.Round)
            drawLine(WoodDarkColor, Offset(s.x - 11f, s.y + 6f), Offset(s.x + 11f, s.y - 6f), 5f, StrokeCap.Round)
            drawOval(Color(0xFFD95B16), Offset(s.x - 9f * flicker, s.y - 16f * flicker), Size(18f * flicker, 20f * flicker))
            drawOval(Color(0xFFFF8C24), Offset(s.x - 6f * flicker + sin(tick * 0.35f) * 1.5f, s.y - 14f * flicker), Size(12f * flicker, 15f * flicker))
            drawCircle(Color(0xFFFFE57F), 3.6f * flicker, Offset(s.x, s.y - 5f))
            val sparkPhase = (tick % 40) / 40f
            drawCircle(
                Color(0xCCFFAA3B).copy(alpha = 1f - sparkPhase),
                2.2f,
                Offset(s.x + sin(tick * 0.18f) * 6f, s.y - 14f - sparkPhase * 22f)
            )
        }
        StructureKind.BARRICADE -> {
            drawRoundRect(ShadowAlpha, Offset(s.x - 26f, s.y - 2f), Size(56f, 16f), CornerRadius(4f))
            drawRoundRect(WoodColor, Offset(s.x - 28f, s.y - 20f), Size(56f, 26f), CornerRadius(4f))
            drawLine(WoodDarkColor, Offset(s.x - 26f, s.y - 7f), Offset(s.x + 26f, s.y - 7f), 2f)
            for (sx in -20..20 step 10) {
                drawLine(RustMetalColor, Offset(s.x + sx, s.y - 18f), Offset(s.x + sx, s.y - 30f), 3f, StrokeCap.Round)
            }
        }
        StructureKind.STORAGE_CRATE -> {
            drawOval(ShadowAlpha, Offset(s.x - 18f, s.y + 4f), Size(38f, 13f))
            drawRoundRect(Color(0xFF33402D), Offset(s.x - 18f, s.y - 8f), Size(36f, 18f), CornerRadius(4f))
            drawRoundRect(Color(0xFF47593F), Offset(s.x - 18f, s.y - 24f), Size(36f, 18f), CornerRadius(4f))
            drawRect(Color(0xFFC47F2D), Offset(s.x - 8f, s.y - 10f), Size(16f, 6f))
            drawRoundRect(WallBorderColor, Offset(s.x - 18f, s.y - 24f), Size(36f, 34f), CornerRadius(4f), style = Stroke(1.5f))
        }
    }
}

private fun DrawScope.drawSleepCot3Quarter(cotX: Float, cotY: Float) {
    drawRoundRect(ShadowAlpha, Offset(cotX - 22f, cotY - 4f), Size(48f, 22f), CornerRadius(6f))
    drawRoundRect(Color(0xFF2B382F), Offset(cotX - 24f, cotY - 12f), Size(48f, 24f), CornerRadius(6f))
    drawRoundRect(Color(0xFF394A3E), Offset(cotX - 24f, cotY - 18f), Size(48f, 20f), CornerRadius(6f))
    drawRoundRect(Color(0xFF8C948A), Offset(cotX - 20f, cotY - 14f), Size(12f, 12f), CornerRadius(3f))
}

private fun DrawScope.drawBuildingRoofs(
    engine: GameEngine,
    roofAlphas: FloatArray,
    roofLabelPaint: Paint,
    viewMinX: Float,
    viewMaxX: Float,
    viewMinY: Float,
    viewMaxY: Float,
    targetLayer: Int
) {
    val px = engine.survivor.x
    val py = engine.survivor.y
    engine.zone.buildings.forEachIndexed { idx, b ->
        if (b.layer != targetLayer || idx >= roofAlphas.size) return@forEachIndexed
        if (b.x + b.width < viewMinX || b.x > viewMaxX || b.y + b.height < viewMinY || b.y - WALL_EXTRUDE_H > viewMaxY) return@forEachIndexed

        val inside = engine.survivor.currentLayer == b.layer &&
            px in (b.x - 10f)..(b.x + b.width + 10f) && py in (b.y - 10f)..(b.y + b.height + 10f)
        val targetA = if (inside) 0.05f else 0.94f
        roofAlphas[idx] += (targetA - roofAlphas[idx]) * 0.16f
        val a = roofAlphas[idx]
        if (a <= 0.06f) return@forEachIndexed

        val roofTop = b.y - WALL_EXTRUDE_H
        val baseCol = Color(b.roofColorHex).copy(alpha = a)
        val ribCol = WallMortarColor.copy(alpha = a * 0.55f)
        val parapetCol = RoofParapetColor.copy(alpha = a)
        val outlineCol = WallBorderColor.copy(alpha = a)

        // Тень от свеса крыши на верхнюю часть южного фасада
        drawRect(ShadowAlpha.copy(alpha = a * 0.38f), Offset(b.x, roofTop + b.height), Size(b.width, 7f))

        // Основное полотно крыши
        drawRect(baseCol, Offset(b.x, roofTop), Size(b.width, b.height))

        // Текстура кровли (шиферные рёбра + ряды черепицы)
        var rx = b.x + 26f
        while (rx < b.x + b.width - 10f) {
            drawLine(ribCol, Offset(rx, roofTop + 6f), Offset(rx, roofTop + b.height - 6f), 2f)
            rx += 34f
        }
        var ry = roofTop + 32f
        while (ry < roofTop + b.height - 12f) {
            drawLine(ribCol, Offset(b.x + 6f, ry), Offset(b.x + b.width - 6f, ry), 1.6f)
            ry += 38f
        }

        // Рельефный парапет и карниз по периметру крыши
        drawRect(parapetCol, Offset(b.x, roofTop), Size(b.width, 7f))
        drawRect(parapetCol, Offset(b.x, roofTop + b.height - 7f), Size(b.width, 7f))
        drawRect(parapetCol, Offset(b.x, roofTop), Size(7f, b.height))
        drawRect(parapetCol, Offset(b.x + b.width - 7f, roofTop), Size(7f, b.height))

        // Пятна мха / потёки в углах кровли
        drawCircle(RoofMossColor.copy(alpha = a * 0.42f), 22f, Offset(b.x + 28f, roofTop + 26f))
        drawCircle(RoofMossColor.copy(alpha = a * 0.35f), 18f, Offset(b.x + b.width - 34f, roofTop + b.height - 28f))

        // Детали крыши: дымоходы, блоки кондиционеров (HVAC) и вентшахты
        if (b.width >= 260f && b.height >= 200f) {
            val bh = abs(b.id.hashCode())
            if (bh % 2 == 0) {
                // Кирпичный дымоход с тенью
                val chX = b.x + b.width * 0.22f
                val chY = roofTop + b.height * 0.24f
                drawRect(ShadowAlpha.copy(alpha = a * 0.45f), Offset(chX + 5f, chY + 6f), Size(28f, 24f))
                drawRect(RoofChimneyBrick.copy(alpha = a), Offset(chX, chY), Size(26f, 22f))
                drawRect(RoofHvacFan.copy(alpha = a), Offset(chX + 6f, chY + 6f), Size(14f, 10f))
                drawRect(outlineCol, Offset(chX, chY), Size(26f, 22f), style = Stroke(2f))
            } else {
                // Металлический блок вентиляции / кондиционера (HVAC)
                val acX = b.x + b.width * 0.72f
                val acY = roofTop + b.height * 0.25f
                drawRect(ShadowAlpha.copy(alpha = a * 0.45f), Offset(acX + 6f, acY + 6f), Size(38f, 30f))
                drawRect(RoofHvacBody.copy(alpha = a), Offset(acX, acY), Size(36f, 28f))
                drawCircle(RoofHvacFan.copy(alpha = a), 9f, Offset(acX + 18f, acY + 14f))
                drawRect(outlineCol, Offset(acX, acY), Size(36f, 28f), style = Stroke(2f))
            }
            // Небольшая вытяжная труба
            val vx = b.x + b.width * 0.78f
            val vy = roofTop + b.height * 0.72f
            drawCircle(ShadowAlpha.copy(alpha = a * 0.40f), 9f, Offset(vx + 3f, vy + 3f))
            drawCircle(RoofHvacBody.copy(alpha = a), 8f, Offset(vx, vy))
            drawCircle(RoofHvacFan.copy(alpha = a), 4f, Offset(vx, vy))
        }

        drawRect(outlineCol, Offset(b.x, roofTop), Size(b.width, b.height), style = Stroke(3f))
        roofLabelPaint.alpha = (a * 210).toInt().coerceIn(0, 255)
        drawContext.canvas.nativeCanvas.drawText(b.name.uppercase(), b.x + b.width / 2f, roofTop + b.height / 2f + 8f, roofLabelPaint)
    }
}

private fun DrawScope.drawDecalsAndZones(
    engine: GameEngine,
    activeLayer: Int,
    viewMinX: Float,
    viewMaxX: Float,
    viewMinY: Float,
    viewMaxY: Float
) {
    engine.decalPool.forEachActive { d ->
        if (d.layer != activeLayer || d.x !in viewMinX..viewMaxX || d.y !in viewMinY..viewMaxY) return@forEachActive
        val alpha = (d.life / d.maxLife).coerceIn(0f, 1f)
        if (d.isBootprint) {
            drawCircle(Color(0xFF141815).copy(alpha = alpha * 0.45f), d.radius, Offset(d.x, d.y))
        } else {
            drawCircle(DarkBloodColor.copy(alpha = alpha * 0.80f), d.radius, Offset(d.x, d.y))
            drawCircle(Color(0xFF420808).copy(alpha = alpha * 0.55f), d.radius * 0.6f, Offset(d.x + 2f, d.y + 1f))
        }
    }
    for (pc in engine.poisonClouds) {
        if (pc.layer != activeLayer) continue
        if (pc.x + pc.radius < viewMinX || pc.x - pc.radius > viewMaxX || pc.y + pc.radius < viewMinY || pc.y - pc.radius > viewMaxY) continue
        drawCircle(Color(0x334D255E), pc.radius, Offset(pc.x, pc.y))
        drawCircle(Color(0x667A4391), pc.radius * 0.65f, Offset(pc.x, pc.y))
    }
    for (fz in engine.fireZones) {
        if (fz.layer != activeLayer) continue
        if (fz.x + fz.radius < viewMinX || fz.x - fz.radius > viewMaxX || fz.y + fz.radius < viewMinY || fz.y - fz.radius > viewMaxY) continue
        drawCircle(Color(0x44B82820), fz.radius, Offset(fz.x, fz.y))
        drawCircle(Color(0x88FF8F2B), fz.radius * 0.58f, Offset(fz.x, fz.y))
    }
}

private fun DrawScope.drawProjectilesAndParticles(
    engine: GameEngine,
    activeLayer: Int,
    viewMinX: Float,
    viewMaxX: Float,
    viewMinY: Float,
    viewMaxY: Float,
    textPaint: Paint
) {
    engine.casingPool.forEachActive { c ->
        if (c.x !in viewMinX..viewMaxX || c.y !in viewMinY..viewMaxY) return@forEachActive
        rotate(degrees = Math.toDegrees(c.angle.toDouble()).toFloat(), pivot = Offset(c.x, c.y)) {
            drawRect(Color(0xFFC9A13B), Offset(c.x - 2.4f, c.y - 1.1f), Size(4.8f, 2.2f))
        }
    }
    engine.bulletPool.forEachActive { b ->
        if (b.layer != activeLayer || b.x !in viewMinX..viewMaxX || b.y !in viewMinY..viewMaxY) return@forEachActive
        if (b.isMolotov) {
            drawCircle(Color(0xFFFF8822), 7f, Offset(b.x, b.y))
            drawCircle(Color(0xFFFFE588), 3.5f, Offset(b.x, b.y))
        } else {
            val tailX = b.x - b.vx * 0.032f
            val tailY = b.y - b.vy * 0.032f
            val outerCol = if (b.fromEnemy) Color(0x88FF3838) else Color(0x66FF9E2C)
            val coreCol = if (b.fromEnemy) Color(0xFFFF8A80) else Color(0xFFFFF2A6)
            drawLine(outerCol, Offset(tailX, tailY), Offset(b.x, b.y), 5.5f, StrokeCap.Round)
            drawLine(coreCol, Offset(b.prevX, b.prevY), Offset(b.x, b.y), 2.5f, StrokeCap.Round)
        }
    }
    engine.particlePool.forEachActive { p ->
        if (p.x !in viewMinX..viewMaxX || p.y !in viewMinY..viewMaxY) return@forEachActive
        val alpha = (p.life / p.maxLife).coerceIn(0f, 1f)
        drawCircle(Color(p.colorHex).copy(alpha = alpha), p.radius, Offset(p.x, p.y))
    }
    engine.floatingTextPool.forEachActive { t ->
        if (t.x !in viewMinX..viewMaxX || t.y !in viewMinY..viewMaxY) return@forEachActive
        textPaint.color = Color(t.colorHex).copy(alpha = (t.life / t.maxLife).coerceIn(0f, 1f)).toArgb()
        drawContext.canvas.nativeCanvas.drawText(t.text, t.x, t.y, textPaint)
    }
}

private fun DrawScope.drawDynamicFogOfWar(
    engine: GameEngine,
    camX: Float,
    camY: Float,
    centerX: Float,
    centerY: Float,
    viewMinX: Float,
    viewMaxX: Float,
    viewMinY: Float,
    viewMaxY: Float,
    darknessAlpha: Float,
    isBloodMoon: Boolean,
    highQuality: Boolean,
    tick: Long,
    flashlightPath: Path,
    headlightLeftPath: Path,
    headlightRightPath: Path,
    darkCutColors: List<Color>,
    glowCutColors: List<Color>,
    nightHaloColors: List<Color>
) {
    val px = centerX + (engine.survivor.x - camX) * CAMERA_ZOOM
    val py = centerY + (engine.survivor.y - camY) * CAMERA_ZOOM - 18f * CAMERA_ZOOM
    val nightTint = if (isBloodMoon) Color(0xFF240507) else Color(0xFF040708)

    if (!highQuality) {
        drawRect(color = nightTint.copy(alpha = darknessAlpha * 0.78f))
        return
    }

    drawContext.canvas.nativeCanvas.saveLayer(0f, 0f, size.width, size.height, null)
    drawRect(color = nightTint.copy(alpha = darknessAlpha))

    val baseR = 132f * CAMERA_ZOOM
    drawCircle(
        brush = Brush.radialGradient(nightHaloColors, Offset(px, py), baseR),
        radius = baseR,
        center = Offset(px, py),
        blendMode = BlendMode.DstOut
    )

    if (engine.survivor.muzzleFlashTimer > 0f) {
        val flashR = 250f * CAMERA_ZOOM
        drawCircle(
            brush = Brush.radialGradient(glowCutColors, Offset(px, py), flashR),
            radius = flashR,
            center = Offset(px, py),
            blendMode = BlendMode.DstOut
        )
    }

    // Двойные мощные фары автомобиля (строго только при headlightsOn && fuel > 0f) или фонарик пешком
    val drivingV = engine.survivor.drivingVehicleId?.let { id -> engine.vehicles.firstOrNull { it.id == id } }
    if (drivingV != null) {
        if (drivingV.headlightsOn && drivingV.fuel > 0f) {
            val beamLen = 580f * CAMERA_ZOOM
            val halfSpread = 0.28f
            val a = drivingV.angle
            val frontDist = drivingV.vehicleType.lengthPx * 0.46f
            val sideOffset = drivingV.vehicleType.widthPx * 0.30f
            val perpX = -sin(a) * sideOffset * CAMERA_ZOOM
            val perpY = cos(a) * sideOffset * CAMERA_ZOOM
            val frontX = px + cos(a) * frontDist * CAMERA_ZOOM
            val frontY = (centerY + (engine.survivor.y - camY) * CAMERA_ZOOM) + sin(a) * frontDist * CAMERA_ZOOM

            val lx = frontX + perpX
            val ly = frontY + perpY
            headlightLeftPath.reset()
            headlightLeftPath.moveTo(lx, ly)
            headlightLeftPath.lineTo(lx + cos(a - halfSpread) * beamLen, ly + sin(a - halfSpread) * beamLen)
            headlightLeftPath.lineTo(lx + cos(a + halfSpread) * beamLen, ly + sin(a + halfSpread) * beamLen)
            headlightLeftPath.close()
            drawPath(headlightLeftPath, Brush.radialGradient(darkCutColors, Offset(lx, ly), beamLen), blendMode = BlendMode.DstOut)

            val rx = frontX - perpX
            val ry = frontY - perpY
            headlightRightPath.reset()
            headlightRightPath.moveTo(rx, ry)
            headlightRightPath.lineTo(rx + cos(a - halfSpread) * beamLen, ry + sin(a - halfSpread) * beamLen)
            headlightRightPath.lineTo(rx + cos(a + halfSpread) * beamLen, ry + sin(a + halfSpread) * beamLen)
            headlightRightPath.close()
            drawPath(headlightRightPath, Brush.radialGradient(darkCutColors, Offset(rx, ry), beamLen), blendMode = BlendMode.DstOut)
        }
    } else if (engine.survivor.isFlashlightOn && engine.survivor.battery > 0f) {
        val coneRange = (if (engine.weather == WeatherType.FOG) 280f else 430f) * CAMERA_ZOOM
        val halfCone = 0.42f
        val a = engine.survivor.aimAngle
        flashlightPath.reset()
        flashlightPath.moveTo(px, py)
        flashlightPath.lineTo(px + cos(a - halfCone) * coneRange, py + sin(a - halfCone) * coneRange)
        flashlightPath.lineTo(px + cos(a) * (coneRange * 1.10f), py + sin(a) * (coneRange * 1.10f))
        flashlightPath.lineTo(px + cos(a + halfCone) * coneRange, py + sin(a + halfCone) * coneRange)
        flashlightPath.close()
        drawPath(
            path = flashlightPath,
            brush = Brush.radialGradient(darkCutColors, Offset(px, py), coneRange),
            blendMode = BlendMode.DstOut
        )
    }

    // Уличные фонари на дорогах в зоне видимости
    if (engine.survivor.currentLayer == 0) {
        for (lamp in engine.zone.streetLamps) {
            if (lamp.x !in viewMinX..viewMaxX || lamp.y !in viewMinY..viewMaxY) continue
            val lx = centerX + (lamp.x - camX) * CAMERA_ZOOM
            val ly = centerY + (lamp.y - camY) * CAMERA_ZOOM
            val r = 135f * CAMERA_ZOOM
            drawCircle(Brush.radialGradient(glowCutColors, Offset(lx, ly), r), r, Offset(lx, ly), blendMode = BlendMode.DstOut)
        }
    }

    val flicker = 1f + sin(tick * 0.25f) * 0.06f
    for (s in engine.structures) {
        if (s.hp > 0f && s.kind == StructureKind.CAMPFIRE && s.layer == engine.survivor.currentLayer) {
            val sx = centerX + (s.x - camX) * CAMERA_ZOOM
            val sy = centerY + (s.y - camY) * CAMERA_ZOOM
            val r = 215f * CAMERA_ZOOM * flicker
            drawCircle(Brush.radialGradient(glowCutColors, Offset(sx, sy), r), r, Offset(sx, sy), blendMode = BlendMode.DstOut)
        }
    }
    for (fz in engine.fireZones) {
        if (fz.layer != engine.survivor.currentLayer) continue
        val fx = centerX + (fz.x - camX) * CAMERA_ZOOM
        val fy = centerY + (fz.y - camY) * CAMERA_ZOOM
        val r = 180f * CAMERA_ZOOM * flicker
        drawCircle(Brush.radialGradient(glowCutColors, Offset(fx, fy), r), r, Offset(fx, fy), blendMode = BlendMode.DstOut)
    }

    drawContext.canvas.nativeCanvas.restore()

    // Тёплый объёмный свет от фар поверх дороги при включённых фарах
    if (drivingV != null && drivingV.headlightsOn && drivingV.fuel > 0f) {
        drawPath(headlightLeftPath, color = Color(0x16FFF1B0))
        drawPath(headlightRightPath, color = Color(0x16FFF1B0))
    }
}

private fun DrawScope.drawAtmosphericDustAndWeather(weather: WeatherType, tick: Long) {
    val w = size.width.toInt().coerceAtLeast(1)
    val h = size.height.toInt().coerceAtLeast(1)

    for (i in 0 until 18) {
        val ax = ((i * 173 + tick * 2L) % w).toFloat()
        val ay = ((i * 119 + tick * 1L) % h).toFloat()
        drawCircle(Color(0x28D4D8C8), 1.6f + (i % 2) * 0.8f, Offset(ax, ay))
    }

    when (weather) {
        WeatherType.RAIN -> {
            val seed = (tick % 1000).toInt()
            for (i in 0 until 45) {
                val rx = ((i * 97 + seed * 19) % w).toFloat()
                val ry = ((i * 53 + seed * 29) % h).toFloat()
                drawLine(Color(0x449AB8C7), Offset(rx, ry), Offset(rx - 10f, ry + 26f), 1.5f)
            }
            for (i in 0 until 10) {
                val cycle = ((tick + i * 7) % 24) / 24f
                val cx = ((i * 199 + (tick / 24) * 83) % w).toFloat()
                val cy = ((i * 131 + (tick / 24) * 47) % h).toFloat()
                drawCircle(
                    color = Color(0xFF9AB8C7).copy(alpha = (1f - cycle) * 0.35f),
                    radius = 2f + cycle * 9f,
                    center = Offset(cx, cy),
                    style = Stroke(1.2f)
                )
            }
        }
        WeatherType.FOG -> drawRect(color = Color(0x2C64756E))
        WeatherType.CLEAR -> Unit
    }
}

private fun DrawScope.drawNavigatorGroundOverlay(
    engine: GameEngine,
    viewMinX: Float,
    viewMaxX: Float,
    viewMinY: Float,
    viewMaxY: Float,
    tick: Long
) {
    val wp = engine.navWaypoint ?: return
    val lookAhead = engine.navRoute.firstOrNull { hypot(it.x - engine.survivor.x, it.y - engine.survivor.y) >= 48f }
    val targetX = lookAhead?.x ?: wp.x
    val targetY = lookAhead?.y ?: wp.y
    val dirAngle = atan2(targetY - engine.survivor.y, targetX - engine.survivor.x)

    // Компактная навигационная стрелка у игрока без длинной полосы по земле
    val orbitR = if (engine.survivor.drivingVehicleId != null) 72f else 52f
    val ax = engine.survivor.x + cos(dirAngle) * orbitR
    val ay = engine.survivor.y + sin(dirAngle) * orbitR
    val ux = cos(dirAngle)
    val uy = sin(dirAngle)
    val px = -uy
    val py = ux
    val tipX = ax + ux * 11f
    val tipY = ay + uy * 11f
    drawLine(NavGroundChevronColor, Offset(ax - ux * 5f + px * 7f, ay - uy * 5f + py * 7f), Offset(tipX, tipY), strokeWidth = 3f, cap = StrokeCap.Round)
    drawLine(NavGroundChevronColor, Offset(ax - ux * 5f - px * 7f, ay - uy * 5f - py * 7f), Offset(tipX, tipY), strokeWidth = 3f, cap = StrokeCap.Round)

    if (wp.x in viewMinX..viewMaxX && wp.y in viewMinY..viewMaxY) {
        val pulse = 0.8f + 0.25f * sin(tick * 0.14f)
        drawCircle(NavBeaconOuterColor, 34f * pulse, Offset(wp.x, wp.y))
        drawCircle(NavBeaconCoreColor, 20f * pulse, Offset(wp.x, wp.y), style = Stroke(3f))
        drawCircle(NavBeaconCoreColor, 6f, Offset(wp.x, wp.y))
    }
}

