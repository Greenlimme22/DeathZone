package com.example.game.ui

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.example.game.data.*
import com.example.ui.theme.*
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.min

private val NavCyan = Color(0xFF29E3FF)
private val NavCyanGlow = Color(0x5529E3FF)
private val MapForestBg = Color(0xFF192219)
private val MapCityBg = Color(0xFF232924)
private val MapRoadColor = Color(0xFF3D4349)
private val MapRoadLineColor = Color(0x889E8A44)
private val MapBuildingFill = Color(0xFF535D65)
private val MapBuildingStroke = Color(0xFF202528)
private val MapCrateColor = Color(0xFFE8C547)
private val MapVehicleColor = Color(0xFF81C784)

@Composable
fun WorldMapModal(
    miniMap: MiniMapSnapshot,
    onSetWaypoint: (name: String, x: Float, y: Float, isCustomPin: Boolean) -> Unit,
    onClearWaypoint: () -> Unit,
    onClose: () -> Unit
) {
    var mapZoom by remember { mutableFloatStateOf(1f) }
    var camWorldX by remember { mutableFloatStateOf(GameBalance.WORLD_WIDTH * 0.5f) }
    var camWorldY by remember { mutableFloatStateOf(GameBalance.WORLD_HEIGHT * 0.5f) }
    var canvasSize by remember { mutableStateOf(IntSize(1, 1)) }

    val pulseTransition = rememberInfiniteTransition(label = "mapPinPulse")
    val pulseScale by pulseTransition.animateFloat(
        initialValue = 0.7f,
        targetValue = 1.45f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
        label = "mapPinScale"
    )

    val labelPaint = remember {
        Paint().apply {
            isAntiAlias = true
            textSize = 18f
            color = android.graphics.Color.rgb(227, 232, 224)
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
            setShadowLayer(4f, 0f, 1.5f, android.graphics.Color.BLACK)
        }
    }
    val poiPaint = remember {
        Paint().apply {
            isAntiAlias = true
            textSize = 20f
            color = android.graphics.Color.rgb(255, 224, 130)
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
            setShadowLayer(5f, 0f, 1.5f, android.graphics.Color.BLACK)
        }
    }
    val routePath = remember { Path() }
    val playerArrowPath = remember { Path() }
    val dashEffect = remember { PathEffect.dashPathEffect(floatArrayOf(12f, 8f), 0f) }

    val latestState = rememberUpdatedState(
        Triple(camWorldX, camWorldY, mapZoom) to Pair(canvasSize, miniMap)
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(AshBlack.copy(alpha = 0.88f))
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(12.dp)
            .testTag("world_map_modal")
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(14.dp))
                .background(BunkerSlate)
                .border(1.5.dp, BorderOlive, RoundedCornerShape(14.dp))
                .padding(12.dp)
        ) {
            // Заголовок тактической карты
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Default.Map, contentDescription = null, tint = NavCyan, modifier = Modifier.size(22.dp))
                    Column {
                        Text("ТАКТИЧЕСКАЯ КАРТА ЗОНЫ · GPS", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                        Text(
                            text = "Нажмите на любую точку карты или выберите объект справа, чтобы проложить маршрут",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary
                        )
                    }
                }
                IconButton(
                    onClick = onClose,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("close_map_button")
                ) {
                    Icon(Icons.Default.Close, contentDescription = "Закрыть карту", tint = TextPrimary)
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // ЛЕВАЯ ЧАСТЬ: Интерактивная карта мира 7200×5400 с Pan/Zoom и тапом для метки
                Box(
                    modifier = Modifier
                        .weight(0.68f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(10.dp))
                        .background(MapForestBg)
                        .border(1.dp, BorderOlive, RoundedCornerShape(10.dp))
                        .clipToBounds()
                        .onSizeChanged { canvasSize = it }
                        .pointerInput(Unit) {
                            detectTransformGestures { _, pan, zoom, _ ->
                                val (camZoomPair, sizeSnapPair) = latestState.value
                                val (cx, cy, curZoom) = camZoomPair
                                val sz = sizeSnapPair.first
                                val cw = sz.width.toFloat().coerceAtLeast(1f)
                                val ch = sz.height.toFloat().coerceAtLeast(1f)
                                val fit = min(cw / GameBalance.WORLD_WIDTH, ch / GameBalance.WORLD_HEIGHT)
                                val nextZoom = (curZoom * zoom).coerceIn(1f, 4.5f)
                                val activeScale = fit * nextZoom
                                mapZoom = nextZoom
                                camWorldX = (cx - pan.x / activeScale).coerceIn(0f, GameBalance.WORLD_WIDTH)
                                camWorldY = (cy - pan.y / activeScale).coerceIn(0f, GameBalance.WORLD_HEIGHT)
                            }
                        }
                        .pointerInput(Unit) {
                            detectTapGestures { tap ->
                                val (camZoomPair, sizeSnapPair) = latestState.value
                                val (cx, cy, curZoom) = camZoomPair
                                val sz = sizeSnapPair.first
                                val snap = sizeSnapPair.second
                                val cw = sz.width.toFloat().coerceAtLeast(1f)
                                val ch = sz.height.toFloat().coerceAtLeast(1f)
                                val fit = min(cw / GameBalance.WORLD_WIDTH, ch / GameBalance.WORLD_HEIGHT)
                                val activeScale = (fit * curZoom).coerceAtLeast(0.001f)
                                val wx = (cx + (tap.x - cw * 0.5f) / activeScale).coerceIn(48f, GameBalance.WORLD_WIDTH - 48f)
                                val wy = (cy + (tap.y - ch * 0.5f) / activeScale).coerceIn(48f, GameBalance.WORLD_HEIGHT - 48f)

                                val snapWorldRadius = 32f / activeScale
                                val hitPoi = snap.quickPois.minByOrNull { hypot(it.x - wx, it.y - wy) }
                                    ?.takeIf { hypot(it.x - wx, it.y - wy) <= snapWorldRadius }
                                if (hitPoi != null) {
                                    onSetWaypoint(hitPoi.name, hitPoi.x, hitPoi.y, false)
                                } else {
                                    val hitBld = snap.namedBuildings.firstOrNull {
                                        wx >= it.x && wx <= it.x + it.width && wy >= it.y && wy <= it.y + it.height
                                    }
                                    if (hitBld != null) {
                                        val cleanName = hitBld.name.replace(" (1 эт.)", "")
                                        onSetWaypoint(cleanName, hitBld.x + hitBld.width * 0.5f, hitBld.y + hitBld.height + 34f, false)
                                    } else {
                                        val gridX = (wx / GameBalance.PIXELS_PER_METER).toInt()
                                        val gridY = (wy / GameBalance.PIXELS_PER_METER).toInt()
                                        onSetWaypoint("Метка (${gridX}м, ${gridY}м)", wx, wy, true)
                                    }
                                }
                            }
                        }
                        .testTag("world_map_canvas")
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val cw = size.width
                        val ch = size.height
                        val fit = min(cw / GameBalance.WORLD_WIDTH, ch / GameBalance.WORLD_HEIGHT)
                        val activeScale = fit * mapZoom

                        fun sx(wx: Float) = cw * 0.5f + (wx - camWorldX) * activeScale
                        fun sy(wy: Float) = ch * 0.5f + (wy - camWorldY) * activeScale

                        // Городская черта внутри лесного периметра
                        val cityLeft = sx(450f)
                        val cityTop = sy(450f)
                        drawRect(
                            color = MapCityBg,
                            topLeft = Offset(cityLeft, cityTop),
                            size = Size((GameBalance.WORLD_WIDTH - 900f) * activeScale, (GameBalance.WORLD_HEIGHT - 900f) * activeScale)
                        )
                        drawRect(
                            color = BorderOlive.copy(alpha = 0.45f),
                            topLeft = Offset(sx(0f), sy(0f)),
                            size = Size(GameBalance.WORLD_WIDTH * activeScale, GameBalance.WORLD_HEIGHT * activeScale),
                            style = Stroke(2f)
                        )

                        // Дорожная сеть и жёлтая разметка
                        for (r in miniMap.roads) {
                            val rx = sx(r.x)
                            val ry = sy(r.y)
                            val rw = r.width * activeScale
                            val rh = r.height * activeScale
                            drawRect(MapRoadColor, Offset(rx, ry), Size(rw, rh))
                            if (rw >= rh) {
                                drawLine(
                                    MapRoadLineColor,
                                    Offset(rx, ry + rh * 0.5f),
                                    Offset(rx + rw, ry + rh * 0.5f),
                                    strokeWidth = (1.5f * mapZoom).coerceAtMost(3f),
                                    pathEffect = dashEffect
                                )
                            } else {
                                drawLine(
                                    MapRoadLineColor,
                                    Offset(rx + rw * 0.5f, ry),
                                    Offset(rx + rw * 0.5f, ry + rh),
                                    strokeWidth = (1.5f * mapZoom).coerceAtMost(3f),
                                    pathEffect = dashEffect
                                )
                            }
                        }

                        // Здания и подписи ключевых локаций
                        for (b in miniMap.namedBuildings) {
                            val bx = sx(b.x)
                            val by = sy(b.y)
                            val bw = b.width * activeScale
                            val bh = b.height * activeScale
                            drawRect(MapBuildingFill, Offset(bx, by), Size(bw, bh))
                            drawRect(MapBuildingStroke, Offset(bx, by), Size(bw, bh), style = Stroke(1.4f))

                            val isNamedLandmark = b.id.contains("school") || b.id.contains("hospital") ||
                                b.id.contains("mall") || b.id.contains("warehouse") ||
                                b.id.contains("bunker") || b.id.contains("kpp") ||
                                b.id.contains("gas") || b.id.contains("shop_")
                            if (isNamedLandmark || mapZoom >= 1.85f) {
                                labelPaint.textSize = if (mapZoom >= 1.8f) 21f else 17f
                                val shortLabel = b.name.replace(" (1 эт.)", "")
                                drawContext.canvas.nativeCanvas.drawText(
                                    shortLabel,
                                    bx + bw * 0.5f,
                                    by + bh * 0.5f + 6f,
                                    labelPaint
                                )
                            }
                        }

                        // Необысканные ящики (жёлтые точки при приближении или заметно)
                        val crateR = (2.2f * mapZoom).coerceIn(2f, 4.5f)
                        for (pt in miniMap.unlootedContainers) {
                            drawCircle(MapCrateColor.copy(alpha = 0.85f), crateR, Offset(sx(pt.x), sy(pt.y)))
                        }

                        // Исправные авто (зелёные квадратики)
                        val vehHalf = (3.4f * mapZoom).coerceIn(3f, 6.5f)
                        for (v in miniMap.vehicles) {
                            val vx = sx(v.x)
                            val vy = sy(v.y)
                            drawRect(MapVehicleColor, Offset(vx - vehHalf, vy - vehHalf), Size(vehHalf * 2f, vehHalf * 2f))
                        }

                        // Аирдроп
                        miniMap.airdropPoint?.let { ap ->
                            val ax = sx(ap.x)
                            val ay = sy(ap.y)
                            drawCircle(Color(0x5529B6F6), 14f, Offset(ax, ay))
                            drawCircle(Color(0xFF29B6F6), 6f, Offset(ax, ay))
                            poiPaint.textSize = 18f
                            drawContext.canvas.nativeCanvas.drawText("ГРУЗ", ax, ay - 14f, poiPaint)
                        }

                        // Подземный бункер (Макс)
                        val bkx = sx(miniMap.bunkerX)
                        val bky = sy(miniMap.bunkerY)
                        drawCircle(ThirstCyan.copy(alpha = 0.28f), 13f, Offset(bkx, bky))
                        drawCircle(ThirstCyan, 6f, Offset(bkx, bky))
                        poiPaint.textSize = 18f
                        drawContext.canvas.nativeCanvas.drawText("БУНКЕР", bkx, bky - 12f, poiPaint)

                        // Радиовышка и Вертолётная площадка
                        val twx = sx(miniMap.radioTowerX)
                        val twy = sy(miniMap.radioTowerY)
                        drawCircle(BiohazardGreen.copy(alpha = 0.28f), 14f, Offset(twx, twy))
                        drawCircle(BiohazardGreen, 6.5f, Offset(twx, twy))
                        drawContext.canvas.nativeCanvas.drawText("ВЫШКА", twx, twy - 13f, poiPaint)

                        val hx = sx(miniMap.helipadX)
                        val hy = sy(miniMap.helipadY)
                        drawCircle(EmberAmberLight, 5.5f, Offset(hx, hy), style = Stroke(2f))

                        // Маршрут GPS-навигатора
                        if (miniMap.navRoute.size >= 2) {
                            routePath.reset()
                            routePath.moveTo(sx(miniMap.navRoute[0].x), sy(miniMap.navRoute[0].y))
                            for (i in 1 until miniMap.navRoute.size) {
                                routePath.lineTo(sx(miniMap.navRoute[i].x), sy(miniMap.navRoute[i].y))
                            }
                            drawPath(
                                path = routePath,
                                color = NavCyanGlow,
                                style = Stroke(width = 11f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                            )
                            drawPath(
                                path = routePath,
                                color = NavCyan,
                                style = Stroke(width = 4.2f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                            )
                        }

                        // Точка назначения GPS
                        miniMap.navWaypoint?.let { wp ->
                            val wx = sx(wp.x)
                            val wy = sy(wp.y)
                            drawCircle(NavCyan.copy(alpha = 0.34f), 15f * pulseScale, Offset(wx, wy))
                            drawCircle(NavCyan, 7f, Offset(wx, wy))
                            drawCircle(AshBlack, 3f, Offset(wx, wy))
                            poiPaint.textSize = 20f
                            drawContext.canvas.nativeCanvas.drawText(
                                "${wp.name} (${miniMap.navRouteDistanceMeters.toInt()}м)",
                                wx,
                                wy - 18f,
                                poiPaint
                            )
                        }

                        // Позиция и направление взгляда игрока
                        val px = sx(miniMap.playerX)
                        val py = sy(miniMap.playerY)
                        drawCircle(EmberAmberLight.copy(alpha = 0.28f), 13f, Offset(px, py))
                        val deg = Math.toDegrees(miniMap.playerAimAngle.toDouble()).toFloat()
                        rotate(degrees = deg, pivot = Offset(px, py)) {
                            playerArrowPath.reset()
                            playerArrowPath.moveTo(px + 10f, py)
                            playerArrowPath.lineTo(px - 6.5f, py - 6.5f)
                            playerArrowPath.lineTo(px - 3f, py)
                            playerArrowPath.lineTo(px - 6.5f, py + 6.5f)
                            playerArrowPath.close()
                            drawPath(playerArrowPath, TextPrimary)
                            drawPath(playerArrowPath, AshBlack, style = Stroke(1.5f))
                        }
                    }

                    // Плавающая легенда снизу слева
                    Row(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(8.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(AshBlack.copy(alpha = 0.78f))
                            .border(1.dp, BorderOlive.copy(alpha = 0.6f), RoundedCornerShape(8.dp))
                            .padding(horizontal = 8.dp, vertical = 5.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        LegendDot(NavCyan, "Маршрут")
                        LegendDot(ThirstCyan, "Бункер")
                        LegendDot(BiohazardGreen, "Вышка")
                        LegendDot(MapVehicleColor, "Авто")
                        LegendDot(MapCrateColor, "Лут")
                    }

                    // Кнопки масштаба и центрирования на игроке
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        MapControlIconBtn(
                            icon = Icons.Default.Add,
                            desc = "Приблизить",
                            tag = "map_zoom_in"
                        ) {
                            mapZoom = (mapZoom * 1.45f).coerceIn(1f, 4.5f)
                        }
                        MapControlIconBtn(
                            icon = Icons.Default.Remove,
                            desc = "Отдалить",
                            tag = "map_zoom_out"
                        ) {
                            mapZoom = (mapZoom / 1.45f).coerceIn(1f, 4.5f)
                            if (mapZoom <= 1.05f) {
                                camWorldX = GameBalance.WORLD_WIDTH * 0.5f
                                camWorldY = GameBalance.WORLD_HEIGHT * 0.5f
                            }
                        }
                        MapControlIconBtn(
                            icon = Icons.Default.MyLocation,
                            desc = "Найти меня",
                            tag = "map_center_player"
                        ) {
                            mapZoom = 2.0f
                            camWorldX = miniMap.playerX
                            camWorldY = miniMap.playerY
                        }
                    }
                }

                // ПРАВАЯ ЧАСТЬ: Панель навигатора (активный маршрут + быстрый выбор целей)
                Column(
                    modifier = Modifier
                        .weight(0.32f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(10.dp))
                        .background(BunkerSurface)
                        .border(1.dp, BorderOlive, RoundedCornerShape(10.dp))
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // Блок текущего маршрута
                    val wp = miniMap.navWaypoint
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (wp != null) Color(0xFF142A32) else BunkerSurfaceElevated)
                            .border(
                                1.2.dp,
                                if (wp != null) NavCyan else BorderOlive,
                                RoundedCornerShape(8.dp)
                            )
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = if (wp != null) Icons.Default.Navigation else Icons.Default.LocationOn,
                                contentDescription = null,
                                tint = if (wp != null) NavCyan else TextSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = wp?.name ?: "Маршрут не выбран",
                                style = MaterialTheme.typography.titleSmall,
                                color = if (wp != null) TextPrimary else TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        if (wp != null) {
                            Text(
                                text = "По дороге: ~${miniMap.navRouteDistanceMeters.toInt()} м",
                                style = MaterialTheme.typography.labelMedium,
                                color = NavCyan
                            )
                            OutlinedButton(
                                onClick = onClearWaypoint,
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = BloodCrimson),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag("clear_nav_button")
                            ) {
                                Text("СБРОСИТЬ МАРШРУТ", style = MaterialTheme.typography.labelMedium)
                            }
                        } else {
                            Text(
                                text = "Выберите цель ниже или ткните в карту",
                                style = MaterialTheme.typography.labelSmall,
                                color = TextSecondary
                            )
                        }
                    }

                    Text("КУДА НАПРАВИТЬСЯ", style = MaterialTheme.typography.labelMedium, color = EmberAmberLight)

                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(miniMap.quickPois, key = { it.id }) { poi ->
                            val distM = (hypot(poi.x - miniMap.playerX, poi.y - miniMap.playerY) / GameBalance.PIXELS_PER_METER).toInt()
                            val isSelected = miniMap.navWaypoint?.name == poi.name
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 48.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (isSelected) Color(0xFF17313A) else BunkerSurfaceElevated)
                                    .border(
                                        1.dp,
                                        if (isSelected) NavCyan else BorderOlive.copy(alpha = 0.7f),
                                        RoundedCornerShape(8.dp)
                                    )
                                    .clickable {
                                        onSetWaypoint(poi.name, poi.x, poi.y, false)
                                        // Центрируем камеру на середине между игроком и целью с плавным обзором
                                        camWorldX = (miniMap.playerX + poi.x) * 0.5f
                                        camWorldY = (miniMap.playerY + poi.y) * 0.5f
                                        mapZoom = 1.35f
                                    }
                                    .padding(horizontal = 10.dp, vertical = 7.dp)
                                    .testTag("poi_${poi.id}"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(10.dp)
                                        .clip(CircleShape)
                                        .background(Color(poi.category.colorHex))
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = poi.name,
                                        style = MaterialTheme.typography.labelLarge,
                                        color = TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = poi.category.label,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color(poi.category.colorHex)
                                    )
                                }
                                Text(
                                    text = "${distM}м",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (isSelected) NavCyan else StaminaGold,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }

                    Button(
                        onClick = onClose,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (wp != null) NavCyan else EmberAmber,
                            contentColor = AshBlack
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("start_nav_go_button")
                    ) {
                        Text(
                            text = if (wp != null) "К ИГРЕ ПО МАРШРУТУ" else "ЗАКРЫТЬ КАРТУ",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LegendDot(color: Color, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(color))
        Text(text, style = MaterialTheme.typography.labelSmall, color = TextPrimary)
    }
}

@Composable
private fun MapControlIconBtn(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    desc: String,
    tag: String,
    onClick: () -> Unit
) {
    IconButton(
        onClick = onClick,
        modifier = Modifier
            .size(48.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(BunkerSlate.copy(alpha = 0.88f))
            .border(1.dp, BorderOlive, RoundedCornerShape(10.dp))
            .testTag(tag)
    ) {
        Icon(icon, contentDescription = desc, tint = TextPrimary)
    }
}
