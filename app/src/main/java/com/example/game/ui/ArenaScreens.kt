package com.example.game.ui

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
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
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.game.data.*
import com.example.game.engine.ArenaMatchEngine
import com.example.ui.theme.*
import java.util.Arrays
import java.util.Comparator
import kotlin.math.*

private const val ARENA_CAMERA_ZOOM = 1.32f

private enum class ArenaRenderKind {
    COVER, PICKUP, PARTICIPANT
}

private class ArenaRenderItem {
    var sortY: Float = 0f
    var kind: ArenaRenderKind = ArenaRenderKind.COVER
    var cover: ArenaCover? = null
    var pickup: ArenaPickup? = null
    var participant: ArenaParticipant? = null
}

private val ArenaRenderComparator = Comparator<ArenaRenderItem> { a, b ->
    a.sortY.compareTo(b.sortY)
}

private val HitFlashTint = ColorFilter.tint(Color(0xCCFFFFFF), BlendMode.SrcAtop)
private val BioCrateTint = ColorFilter.tint(Color(0x552E8B7D), BlendMode.SrcAtop)

/**
 * Канвас компактной арены 5 на 5 в стиле Mini DayZ 3/4:
 * карантинный сектор с укрытиями, припасами, вакцинными дротиками и 10 участниками.
 */
@Composable
fun ArenaCanvas(
    engine: ArenaMatchEngine,
    frameTick: Long,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val sprites = remember(context) { SpriteCache(context) }
    val muzzlePath = remember { Path() }
    val renderItems = remember { Array(96) { ArenaRenderItem() } }

    val namePaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            textSize = 21f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }
    }
    val floatTextPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            textSize = 24f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            setShadowLayer(4f, 0f, 1.5f, android.graphics.Color.BLACK)
        }
    }

    Canvas(modifier = modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height

        synchronized(engine.stateLock) {
            val shakeX = if (engine.screenShake > 0.2f) sin(frameTick * 1.7f) * engine.screenShake else 0f
            val shakeY = if (engine.screenShake > 0.2f) cos(frameTick * 2.1f) * engine.screenShake else 0f
            val camX = engine.cameraX + shakeX
            val camY = engine.cameraY + shakeY

            drawRect(Color(0xFF0A0D0C))

            scale(scaleX = ARENA_CAMERA_ZOOM, scaleY = ARENA_CAMERA_ZOOM, pivot = Offset(w * 0.5f, h * 0.5f)) {
                translate(left = w * 0.5f - camX, top = h * 0.5f - camY) {
                    drawArenaFloor(frameTick)

                    // Сбор объектов для строгой Y-сортировки в перспективе 3/4
                    var count = 0
                    fun pushCover(c: ArenaCover) {
                        if (count >= renderItems.size) return
                        val item = renderItems[count++]
                        item.kind = ArenaRenderKind.COVER
                        item.cover = c
                        item.pickup = null
                        item.participant = null
                        item.sortY = c.y + c.height
                    }
                    fun pushPickup(pk: ArenaPickup) {
                        if (count >= renderItems.size || !pk.active) return
                        val item = renderItems[count++]
                        item.kind = ArenaRenderKind.PICKUP
                        item.pickup = pk
                        item.cover = null
                        item.participant = null
                        item.sortY = pk.y + 8f
                    }
                    fun pushParticipant(p: ArenaParticipant) {
                        if (count >= renderItems.size) return
                        val item = renderItems[count++]
                        item.kind = ArenaRenderKind.PARTICIPANT
                        item.participant = p
                        item.cover = null
                        item.pickup = null
                        item.sortY = p.y
                    }

                    engine.covers.forEach(::pushCover)
                    engine.pickups.forEach(::pushPickup)
                    engine.participants.forEach(::pushParticipant)

                    Arrays.sort(renderItems, 0, count, ArenaRenderComparator)

                    for (i in 0 until count) {
                        val item = renderItems[i]
                        when (item.kind) {
                            ArenaRenderKind.COVER -> item.cover?.let { drawArenaCover(it, sprites, frameTick) }
                            ArenaRenderKind.PICKUP -> item.pickup?.let { drawArenaPickup(it, frameTick) }
                            ArenaRenderKind.PARTICIPANT -> item.participant?.let {
                                drawArenaParticipant(it, sprites, muzzlePath, namePaint, frameTick)
                            }
                        }
                    }

                    // Трассеры вакцинных дротиков
                    for (dart in engine.dartPool) {
                        if (!dart.active) continue
                        val ang = atan2(dart.vy, dart.vx)
                        val tailX = dart.x - cos(ang) * 18f
                        val tailY = dart.y - sin(ang) * 18f
                        val glow = if (dart.isBoosted) Color(0xFF80FFE5) else ThirstCyan
                        drawLine(glow.copy(alpha = 0.45f), Offset(tailX, tailY), Offset(dart.x, dart.y), 6.5f, StrokeCap.Round)
                        drawLine(Color.White, Offset(tailX + cos(ang) * 7f, tailY + sin(ang) * 7f), Offset(dart.x, dart.y), 2.8f, StrokeCap.Round)
                        drawCircle(BiohazardGreen, 3.4f, Offset(dart.x, dart.y))
                    }

                    // Частицы ударов и обращений
                    for (pt in engine.particlePool) {
                        if (!pt.active) continue
                        val a = (pt.life / pt.maxLife).coerceIn(0f, 1f)
                        drawCircle(Color(pt.colorHex).copy(alpha = a), pt.radius, Offset(pt.x, pt.y))
                    }

                    // Всплывающие числа/статусы
                    for (ft in engine.floatingTextPool) {
                        if (!ft.active) continue
                        val a = ((ft.life / ft.maxLife).coerceIn(0f, 1f) * 255).toInt()
                        val col = Color(ft.colorHex)
                        floatTextPaint.color = android.graphics.Color.argb(
                            a,
                            (col.red * 255).toInt(),
                            (col.green * 255).toInt(),
                            (col.blue * 255).toInt()
                        )
                        drawContext.canvas.nativeCanvas.drawText(ft.text, ft.x, ft.y, floatTextPaint)
                    }
                }
            }

            // Цветная виньетка стороны игрока и лёгкое предупреждение при низком запасе стойкости
            val local = engine.localParticipant()
            if (local != null) {
                val edgeTint = if (local.team == ArenaTeam.HUMAN) {
                    if (local.formIntegrity <= 42f) BloodCrimson.copy(alpha = 0.28f) else ThirstCyan.copy(alpha = 0.08f)
                } else {
                    if (local.formIntegrity <= 42f) BiohazardGreen.copy(alpha = 0.24f) else InfectionViolet.copy(alpha = 0.14f)
                }
                drawRect(
                    brush = androidx.compose.ui.graphics.Brush.radialGradient(
                        colors = listOf(Color.Transparent, edgeTint),
                        center = Offset(w * 0.5f, h * 0.5f),
                        radius = w * 0.65f
                    )
                )
            }
        }
    }
}

private fun DrawScope.drawArenaFloor(tick: Long) {
    val aw = ArenaMatchEngine.ARENA_W
    val ah = ArenaMatchEngine.ARENA_H

    // Базовый бетон карантинного сектора
    drawRect(Color(0xFF1D2224), Offset.Zero, Size(aw, ah))

    // Плиточная сетка пола
    val tile = 100f
    var gx = 0f
    while (gx <= aw) {
        drawLine(Color(0x280D1011), Offset(gx, 0f), Offset(gx, ah), 2f)
        gx += tile
    }
    var gy = 0f
    while (gy <= ah) {
        drawLine(Color(0x280D1011), Offset(0f, gy), Offset(aw, gy), 2f)
        gy += tile
    }

    // Стартовая зона Людей (запад) и Зомби (восток)
    drawRect(Color(0x163FA7D6), Offset(44f, 44f), Size(320f, ah - 88f))
    drawRect(Color(0x16D93B3B), Offset(aw - 364f, 44f), Size(320f, ah - 88f))

    // Центральный карантинный круг с перекрёстными полосами
    val pulse = 0.7f + 0.3f * sin(tick * 0.06f)
    drawCircle(
        color = Color(0x20E8922D),
        radius = 165f,
        center = Offset(aw * 0.5f, ah * 0.5f)
    )
    drawCircle(
        color = Color(0x55E8922D).copy(alpha = 0.35f * pulse),
        radius = 165f,
        center = Offset(aw * 0.5f, ah * 0.5f),
        style = Stroke(4f)
    )
    drawLine(Color(0x28E8922D), Offset(aw * 0.5f, 44f), Offset(aw * 0.5f, ah - 44f), 4f)
}

private fun DrawScope.drawArenaCover(c: ArenaCover, sprites: SpriteCache, tick: Long) {
    when (c.kind) {
        ArenaCoverKind.LAB_WALL -> {
            drawRect(Color(0x55000000), Offset(c.x + 5f, c.y + 8f), Size(c.width, c.height))
            val wallDrop = 20f
            drawRect(Color(0xFF2D3338), Offset(c.x, c.y + (c.height - wallDrop).coerceAtLeast(0f)), Size(c.width, min(c.height, wallDrop)))
            drawRect(Color(0xFF475058), Offset(c.x, c.y), Size(c.width, (c.height - wallDrop * 0.45f).coerceAtLeast(10f)))
            drawRect(Color(0xFF14181B), Offset(c.x, c.y), Size(c.width, c.height), style = Stroke(2f))
        }

        ArenaCoverKind.SANDBAGS -> {
            drawOval(Color(0x55000000), Offset(c.x - 2f, c.y + c.height * 0.25f), Size(c.width + 4f, c.height * 0.8f))
            drawRoundRect(Color(0xFF6B5C45), Offset(c.x, c.y), Size(c.width, c.height), CornerRadius(12f))
            drawRoundRect(Color(0xFF837156), Offset(c.x + 4f, c.y + 4f), Size(c.width - 8f, c.height * 0.46f), CornerRadius(8f))
            drawRoundRect(Color(0xFF1A1713), Offset(c.x, c.y), Size(c.width, c.height), CornerRadius(12f), style = Stroke(2f))
        }

        ArenaCoverKind.BIO_CONTAINER -> {
            drawOval(Color(0x66000000), Offset(c.x - 4f, c.y + c.height * 0.55f), Size(c.width + 8f, c.height * 0.55f))
            drawImage(
                image = sprites.crate,
                dstOffset = IntOffset(c.x.toInt(), (c.y - 12f).toInt()),
                dstSize = IntSize(c.width.toInt(), (c.height + 12f).toInt()),
                colorFilter = BioCrateTint,
                filterQuality = FilterQuality.None
            )
        }

        ArenaCoverKind.AMBULANCE -> {
            drawOval(Color(0x66000000), Offset(c.x + 8f, c.y + c.height * 0.42f), Size(c.width - 16f, c.height * 0.65f))
            drawImage(
                image = sprites.getVehicleSprites(VehicleType.AMBULANCE).sideRight,
                dstOffset = IntOffset(c.x.toInt(), (c.y - 14f).toInt()),
                dstSize = IntSize(c.width.toInt(), (c.height + 16f).toInt()),
                filterQuality = FilterQuality.None
            )
            // Проблесковый маячок на крыше скорой
            val redFlash = (tick / 14L) % 2L == 0L
            drawCircle(
                color = if (redFlash) Color(0x88FF4444) else Color(0x8838B6FF),
                radius = 12f,
                center = Offset(c.x + c.width * 0.58f, c.y + c.height * 0.14f)
            )
        }
    }
}

private fun DrawScope.drawArenaPickup(pk: ArenaPickup, tick: Long) {
    val pulse = 1f + 0.14f * sin(tick * 0.12f)
    val baseColor = if (pk.kind == ArenaPickupKind.ANTIDOTE_BOOST) BiohazardGreen else InfectionViolet
    drawCircle(baseColor.copy(alpha = 0.22f), 26f * pulse, Offset(pk.x, pk.y))
    drawCircle(baseColor.copy(alpha = 0.78f), 20f, Offset(pk.x, pk.y), style = Stroke(2.4f))
    drawCircle(Color(0xFF141A18), 13f, Offset(pk.x, pk.y))
    if (pk.kind == ArenaPickupKind.ANTIDOTE_BOOST) {
        drawLine(BiohazardGreen, Offset(pk.x - 6f, pk.y), Offset(pk.x + 6f, pk.y), 3.4f, StrokeCap.Round)
        drawLine(BiohazardGreen, Offset(pk.x, pk.y - 6f), Offset(pk.x, pk.y + 6f), 3.4f, StrokeCap.Round)
    } else {
        drawCircle(BloodCrimson, 5.5f, Offset(pk.x, pk.y))
        drawCircle(Color(0xFFE0B4FF), 2.5f, Offset(pk.x - 1.5f, pk.y - 1.5f))
    }
}

private fun DrawScope.drawArenaParticipant(
    p: ArenaParticipant,
    sprites: SpriteCache,
    muzzlePath: Path,
    namePaint: Paint,
    tick: Long
) {
    // Командное кольцо под ногами + аура игрока
    val ringColor = when {
        p.isLocalPlayer -> Color.White
        p.team == ArenaTeam.HUMAN -> BiohazardGreen
        else -> BloodCrimson
    }
    drawOval(
        color = ringColor.copy(alpha = if (p.isLocalPlayer) 0.90f else 0.62f),
        topLeft = Offset(p.x - 20f, p.y - 8f),
        size = Size(40f, 16f),
        style = Stroke(width = if (p.isLocalPlayer) 3.0f else 2.0f)
    )

    if (p.immunityTimer > 0f) {
        drawCircle(
            color = (if (p.team == ArenaTeam.HUMAN) BiohazardGreen else InfectionViolet).copy(alpha = 0.45f),
            radius = 28f,
            center = Offset(p.x, p.y - 14f),
            style = Stroke(3f)
        )
    }

    if (p.boostTimer > 0f) {
        drawCircle(
            color = EmberAmberLight.copy(alpha = 0.32f),
            radius = 25f,
            center = Offset(p.x, p.y - 12f)
        )
    }

    if (p.team == ArenaTeam.HUMAN) {
        // Вакцинатор в 3/4 (с внешностью игрока или бота)
        drawSurvivorCharacter3Quarter(
            x = p.x,
            y = p.y,
            aimAngle = p.aimAngle,
            facingLeft = p.facingLeft,
            walkPhase = p.walkPhase,
            isMoving = p.isMoving,
            isCrouching = false,
            isDodging = p.dashTimer > 0f,
            hitFlashTimer = p.hitFlashTimer,
            recoilOffset = p.recoilOffset,
            muzzleFlashTimer = p.attackVisualTimer,
            gender = p.appearance.gender,
            appearance = p.appearance,
            backpackLevel = 1,
            armorTier = ArmorTier.LIGHT,
            helmetTier = HelmetTier.NONE,
            hasLegacyArmor = true,
            isFlashlightOn = false,
            battery = 100f,
            equippedItem = ItemId.PISTOL,
            tick = tick,
            muzzleStarPath = muzzlePath
        )
        // Бирюзовый индикатор шприца на конце вакцинатора
        val tipX = p.x + cos(p.aimAngle) * 23f
        val tipY = (p.y - 25f) + sin(p.aimAngle) * 23f
        drawCircle(ThirstCyan, 3.6f, Offset(tipX, tipY))
    } else {
        // Зомби в 3/4: анимация укуса + пиксель-спрайт
        if (p.attackVisualTimer > 0f) {
            val tNorm = (p.attackVisualTimer / 0.22f).coerceIn(0f, 1f)
            val startDeg = Math.toDegrees(p.aimAngle.toDouble()).toFloat() - 52f
            drawArc(
                color = BloodCrimson.copy(alpha = 0.72f * tNorm),
                startAngle = startDeg,
                sweepAngle = 104f,
                useCenter = false,
                topLeft = Offset(p.x - 42f, (p.y - 16f) - 42f),
                size = Size(84f, 84f),
                style = Stroke(width = 8f, cap = StrokeCap.Round)
            )
        }
        drawOval(Color(0x66000000), Offset(p.x - 14f, p.y - 5f), Size(28f, 11f))
        val sprite = when (p.zombieArchetype) {
            ZombieArchetype.RUNNER -> sprites.zombieRunner
            ZombieArchetype.BRUTE -> sprites.zombieTank
            else -> sprites.zombieWalker
        }
        val bob = if (p.isMoving) abs(cos(p.walkPhase)) * 2.4f else 0f
        val facingRight = !p.facingLeft
        scale(scaleX = if (facingRight) 1f else -1f, scaleY = 1f, pivot = Offset(p.x, p.y)) {
            drawImage(
                image = sprite,
                dstOffset = IntOffset((p.x - 26f).toInt(), (p.y - 52f - bob).toInt()),
                dstSize = IntSize(52, 54),
                colorFilter = if (p.hitFlashTimer > 0f) HitFlashTint else null,
                filterQuality = FilterQuality.None
            )
        }
    }

    // Надголовая 3-сегментная шкала стойкости (видна всегда, чтобы оценивать 2-3 попадания)
    val barW = 36f
    val barH = 5f
    val barX = p.x - barW * 0.5f
    val barY = p.y - 63f
    val ratio = (p.formIntegrity / 100f).coerceIn(0f, 1f)
    val fillColor = if (p.team == ArenaTeam.HUMAN) BiohazardGreen else BloodCrimson

    drawRect(Color(0xCC0A0C0B), Offset(barX - 1f, barY - 1f), Size(barW + 2f, barH + 2f))
    drawRect(fillColor, Offset(barX, barY), Size(barW * ratio, barH))
    // 2 внутренние риски для деления на 3 сегмента
    drawLine(Color(0xCC0A0C0B), Offset(barX + barW / 3f, barY), Offset(barX + barW / 3f, barY + barH), 1.4f)
    drawLine(Color(0xCC0A0C0B), Offset(barX + (barW * 2f) / 3f, barY), Offset(barX + (barW * 2f) / 3f, barY + barH), 1.4f)

    // Позывной
    namePaint.color = when {
        p.isLocalPlayer -> android.graphics.Color.WHITE
        p.team == ArenaTeam.HUMAN -> Color(0xFF9DF08F).toArgb()
        else -> Color(0xFFFF8A8A).toArgb()
    }
    drawContext.canvas.nativeCanvas.drawText(p.displayName, p.x, barY - 6f, namePaint)
}

/**
 * Управление Twin-Stick для арены 5 на 5 + кнопка спецспособности ("ЗАЛП" / "РЫВОК").
 */
@Composable
fun ArenaTwinStickControls(
    engine: ArenaMatchEngine,
    hud: ArenaHudSnapshot,
    modifier: Modifier = Modifier
) {
    var movePointerId by remember { mutableStateOf<PointerId?>(null) }
    var moveOrigin by remember { mutableStateOf<Offset?>(null) }
    var moveThumb by remember { mutableStateOf<Offset?>(null) }

    var aimPointerId by remember { mutableStateOf<PointerId?>(null) }
    var aimThumbOffset by remember { mutableStateOf(Offset.Zero) }

    DisposableEffect(engine) {
        onDispose {
            movePointerId = null
            moveOrigin = null
            moveThumb = null
            aimPointerId = null
            aimThumbOffset = Offset.Zero
            engine.clearInputs()
        }
    }

    val isHuman = hud.localTeam == ArenaTeam.HUMAN
    val accent = if (isHuman) ThirstCyan else BloodCrimson
    val specialReady = hud.localSpecialCooldown <= 0.05f

    Box(
        modifier = modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing)
    ) {
        // Левый плавающий стик движения
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .fillMaxWidth(0.45f)
                .padding(top = 98.dp, bottom = 22.dp)
                .align(Alignment.CenterStart)
                .testTag("arena_move_zone")
                .pointerInput(Unit) {
                    val maxRadius = 105f
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent()
                            val activeId = movePointerId
                            if (activeId == null) {
                                val down = event.changes.firstOrNull {
                                    it.pressed && !it.previousPressed && !it.isConsumed
                                }
                                if (down != null) {
                                    movePointerId = down.id
                                    moveOrigin = down.position
                                    moveThumb = down.position
                                }
                            } else {
                                val change = event.changes.firstOrNull { it.id == activeId }
                                val origin = moveOrigin
                                if (change == null || !change.pressed || origin == null || event.changes.none { it.pressed }) {
                                    movePointerId = null
                                    moveOrigin = null
                                    moveThumb = null
                                    engine.moveInputX = 0f
                                    engine.moveInputY = 0f
                                } else {
                                    val dx = change.position.x - origin.x
                                    val dy = change.position.y - origin.y
                                    val dist = hypot(dx, dy)
                                    val clamped = dist.coerceAtMost(maxRadius)
                                    val nx = if (dist > 1f) dx / dist else 0f
                                    val ny = if (dist > 1f) dy / dist else 0f
                                    moveThumb = Offset(origin.x + nx * clamped, origin.y + ny * clamped)
                                    val mag = (dist / maxRadius).coerceIn(0f, 1f)
                                    engine.moveInputX = nx * mag
                                    engine.moveInputY = ny * mag
                                }
                            }
                        }
                    }
                }
        )

        // Отрисовка левого стика
        val origin = moveOrigin
        val thumb = moveThumb
        if (origin != null && thumb != null) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                drawCircle(Color(0x28101413), 58f, origin)
                drawCircle(TextPrimary.copy(alpha = 0.45f), 58f, origin, style = Stroke(2.4f))
                drawCircle(accent.copy(alpha = 0.85f), 26f, thumb)
            }
        }

        // Правый стик прицела и атаки (вакцинация / укус)
        Box(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 18.dp, bottom = 18.dp)
                .size(124.dp)
                .testTag("arena_aim_stick")
                .pointerInput(Unit) {
                    val maxRadius = 45f
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent()
                            val center = Offset(size.width / 2f, size.height / 2f)
                            val activeId = aimPointerId
                            if (activeId == null) {
                                val down = event.changes.firstOrNull { it.pressed && !it.previousPressed && !it.isConsumed }
                                if (down != null) {
                                    aimPointerId = down.id
                                    engine.isFiring = true
                                    updateArenaAim(down.position, center, maxRadius, engine) { aimThumbOffset = it }
                                } else if (engine.isFiring) {
                                    engine.isFiring = false
                                }
                            } else {
                                val change = event.changes.firstOrNull { it.id == activeId }
                                if (change == null || !change.pressed || event.changes.none { it.pressed }) {
                                    aimPointerId = null
                                    aimThumbOffset = Offset.Zero
                                    engine.aimInputX = 0f
                                    engine.aimInputY = 0f
                                    engine.isFiring = false
                                } else {
                                    engine.isFiring = true
                                    updateArenaAim(change.position, center, maxRadius, engine) { aimThumbOffset = it }
                                }
                            }
                        }
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val center = Offset(size.width / 2f, size.height / 2f)
                drawCircle(BunkerSlate.copy(alpha = 0.68f), 54f, center)
                drawCircle(accent.copy(alpha = 0.72f), 54f, center, style = Stroke(2.5f))
                drawCircle(accent.copy(alpha = 0.90f), 22f, center + aimThumbOffset)
            }
            Text(
                text = if (isHuman) "ВАКЦИНА" else "УКУС",
                style = MaterialTheme.typography.labelSmall,
                color = Color.White,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 10.sp
            )
        }

        // Кнопка спецспособности слева от правого стика (ЗАЛП для человека / РЫВОК для зомби)
        val specialBg = if (specialReady) accent.copy(alpha = 0.88f) else BunkerSlate.copy(alpha = 0.76f)
        Box(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 158.dp, bottom = 32.dp)
                .size(66.dp)
                .clip(CircleShape)
                .background(specialBg)
                .border(2.dp, if (specialReady) Color.White else BorderOlive, CircleShape)
                .clickable(enabled = specialReady) { engine.triggerSpecialQueued = true }
                .testTag("arena_special_button"),
            contentAlignment = Alignment.Center
        ) {
            if (!specialReady) {
                val ratio = (1f - hud.localSpecialCooldown / hud.localSpecialMaxCooldown.coerceAtLeast(1f)).coerceIn(0f, 1f)
                CircularProgressIndicator(
                    progress = { ratio },
                    modifier = Modifier.fillMaxSize().padding(3.dp),
                    color = accent,
                    trackColor = AshBlack,
                    strokeWidth = 3.dp
                )
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(
                    imageVector = if (isHuman) Icons.Default.Vaccines else Icons.Default.Bolt,
                    contentDescription = if (isHuman) "Залп вакцины" else "Рывок зомби",
                    tint = Color.White,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = if (specialReady) {
                        if (isHuman) "ЗАЛП" else "РЫВОК"
                    } else {
                        "${hud.localSpecialCooldown.roundToInt()}с"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 9.sp
                )
            }
        }
    }
}

private fun updateArenaAim(
    pos: Offset,
    center: Offset,
    maxRadius: Float,
    engine: ArenaMatchEngine,
    onOffset: (Offset) -> Unit
) {
    val dx = pos.x - center.x
    val dy = pos.y - center.y
    val dist = hypot(dx, dy)
    val clamped = dist.coerceAtMost(maxRadius)
    val nx = if (dist > 1f) dx / dist else 0f
    val ny = if (dist > 1f) dy / dist else 0f
    onOffset(Offset(nx * clamped, ny * clamped))
    if (dist > 6f) {
        engine.aimInputX = nx
        engine.aimInputY = ny
    }
}

/**
 * Тактический HUD арены 5 на 5:
 * - Табло счёта Люди : Зомби и 3-минутный таймер сверху по центру
 * - Карточка текущей стороны игрока + кнопка выхода в меню
 * - Компактный радар с 10 точками и припасами
 * - Оверлей жеребьёвки перед стартом и итоговая таблица после конца раунда
 */
@Composable
fun ArenaHud(
    hud: ArenaHudSnapshot,
    onPlayAgain: () -> Unit,
    onExitToMenu: () -> Unit,
    modifier: Modifier = Modifier
) {
    var confirmExit by remember { mutableStateOf(false) }

    val mins = (hud.remainingTimeSec.toInt().coerceAtLeast(0)) / 60
    val secs = (hud.remainingTimeSec.toInt().coerceAtLeast(0)) % 60
    val timerStr = "%02d:%02d".format(mins, secs)
    val isUrgentTime = hud.remainingTimeSec <= 30f && hud.phase == ArenaMatchPhase.ACTIVE

    Box(
        modifier = modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        // Верх-центр: главное табло 5v5
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .clip(RoundedCornerShape(12.dp))
                .background(BunkerSlate.copy(alpha = 0.88f))
                .border(1.2.dp, if (isUrgentTime) BloodCrimson else BorderOlive, RoundedCornerShape(12.dp))
                .padding(horizontal = 14.dp, vertical = 6.dp)
                .testTag("arena_scoreboard"),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("ЛЮДИ", style = MaterialTheme.typography.labelMedium, color = BiohazardGreen, fontWeight = FontWeight.Bold)
                    Text(
                        hud.humanCount.toString(),
                        style = MaterialTheme.typography.titleLarge,
                        color = BiohazardGreen,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier.testTag("arena_human_score")
                    )
                }

                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(if (isUrgentTime) BloodCrimson.copy(alpha = 0.25f) else AshBlack)
                        .padding(horizontal = 10.dp, vertical = 2.dp)
                ) {
                    Text(
                        timerStr,
                        style = MaterialTheme.typography.titleMedium,
                        color = if (isUrgentTime) Color(0xFFFF8A80) else EmberAmberLight,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier.testTag("arena_timer")
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        hud.zombieCount.toString(),
                        style = MaterialTheme.typography.titleLarge,
                        color = BloodCrimson,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier.testTag("arena_zombie_score")
                    )
                    Text("ЗОМБИ", style = MaterialTheme.typography.labelMedium, color = BloodCrimson, fontWeight = FontWeight.Bold)
                }
            }

            // Полоса из 10 индикаторов бойцов (слева зелёные люди, справа алые зомби)
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                repeat(hud.humanCount) {
                    Box(modifier = Modifier.size(10.dp, 5.dp).clip(RoundedCornerShape(2.dp)).background(BiohazardGreen))
                }
                repeat(hud.zombieCount) {
                    Box(modifier = Modifier.size(10.dp, 5.dp).clip(RoundedCornerShape(2.dp)).background(BloodCrimson))
                }
            }
        }

        // Верх-лево: текущая роль игрока, 3-сегментная стойкость и кнопка выхода
        val isHuman = hud.localTeam == ArenaTeam.HUMAN
        val roleColor = if (isHuman) BiohazardGreen else BloodCrimson
        Column(
            modifier = Modifier
                .align(Alignment.TopStart)
                .width(194.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(BunkerSlate.copy(alpha = 0.84f))
                .border(1.dp, roleColor.copy(alpha = 0.72f), RoundedCornerShape(10.dp))
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (isHuman) "ВЫ: ЧЕЛОВЕК" else "ВЫ: ЗОМБИ",
                    style = MaterialTheme.typography.labelMedium,
                    color = roleColor,
                    fontWeight = FontWeight.ExtraBold,
                    modifier = Modifier.testTag("arena_local_role")
                )
                Box(
                    modifier = Modifier
                        .defaultMinSize(minWidth = 48.dp, minHeight = 32.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(AshBlack.copy(alpha = 0.75f))
                        .border(1.dp, BorderOlive, RoundedCornerShape(6.dp))
                        .clickable { confirmExit = true }
                        .testTag("arena_exit_button")
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                        Icon(Icons.AutoMirrored.Filled.ExitToApp, contentDescription = "Выйти в меню", tint = TextSecondary, modifier = Modifier.size(13.dp))
                        Text("ВЫХОД", style = MaterialTheme.typography.labelSmall, color = TextSecondary, fontSize = 9.sp)
                    }
                }
            }

            // Стойкость текущей формы (3 сегмента)
            val integrityRatio = (hud.localIntegrity / 100f).coerceIn(0f, 1f)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(10.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(AshBlack)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(integrityRatio)
                        .background(roleColor)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Обращений: ${hud.localConversionsDone}",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextPrimary,
                    fontSize = 9.sp
                )
                Text(
                    text = if (hud.localBoostTimer > 0f) "БУСТ ${hud.localBoostTimer.roundToInt()}с" else "Цель: 10:0",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (hud.localBoostTimer > 0f) EmberAmberLight else TextSecondary,
                    fontSize = 9.sp
                )
            }
        }

        // Верх-право: мини-радар арены
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .size(116.dp, 84.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(AshBlack.copy(alpha = 0.82f))
                .border(1.dp, BorderOlive, RoundedCornerShape(10.dp))
                .padding(5.dp)
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val rw = size.width
                val rh = size.height
                drawLine(Color(0x33FFFFFF), Offset(rw * 0.5f, 0f), Offset(rw * 0.5f, rh), 1f)
                for (pk in hud.pickupDots) {
                    val col = if (pk.kind == ArenaPickupKind.ANTIDOTE_BOOST) BiohazardGreen else InfectionViolet
                    drawCircle(col.copy(alpha = 0.7f), 2.5f, Offset(pk.xNorm * rw, pk.yNorm * rh))
                }
                for (dot in hud.radarDots) {
                    val col = if (dot.team == ArenaTeam.HUMAN) BiohazardGreen else BloodCrimson
                    val radius = if (dot.isLocalPlayer) 4.2f else 2.8f
                    drawCircle(col, radius, Offset(dot.xNorm * rw, dot.yNorm * rh))
                    if (dot.isLocalPlayer) {
                        drawCircle(Color.White, 5.2f, Offset(dot.xNorm * rw, dot.yNorm * rh), style = Stroke(1.3f))
                    }
                }
            }
        }

        // Центральный баннер событий (заражение / излечение)
        AnimatedVisibility(
            visible = hud.eventBanner != null && hud.phase == ArenaMatchPhase.ACTIVE,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 64.dp)
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(BunkerSlate.copy(alpha = 0.90f))
                    .border(1.dp, EmberAmber, RoundedCornerShape(8.dp))
                    .padding(horizontal = 14.dp, vertical = 6.dp)
            ) {
                Text(
                    text = hud.eventBanner.orEmpty(),
                    style = MaterialTheme.typography.labelMedium,
                    color = EmberAmberLight,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        // Оверлей жеребьёвки перед стартом боя
        if (hud.phase == ArenaMatchPhase.ROULETTE_INTRO) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0x99050706)),
                contentAlignment = Alignment.Center
            ) {
                val introIsHuman = hud.localTeam == ArenaTeam.HUMAN
                val introCol = if (introIsHuman) BiohazardGreen else BloodCrimson
                Column(
                    modifier = Modifier
                        .widthIn(max = 420.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(BunkerSlate)
                        .border(2.dp, introCol, RoundedCornerShape(16.dp))
                        .padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("СЛУЧАЙНАЯ ЖЕРЕБЬЁВКА · 5 НА 5", style = MaterialTheme.typography.labelMedium, color = EmberAmberLight)
                    Text(
                        text = if (introIsHuman) "ВЫ — ЧЕЛОВЕК" else "ВЫ — ЗОМБИ",
                        style = MaterialTheme.typography.displaySmall,
                        color = introCol,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        text = if (introIsHuman) {
                            "Стреляйте дротиками с вакциной (2–3 попадания лечат зомби). Если укусят — вы станете зомби!"
                        } else {
                            "Кусайте людей и используйте РЫВОК (2–3 укуса заражают). Если вас вылечат — вы снова станете человеком!"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = TextPrimary,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = "Старт через ${hud.introRemainingSec.coerceAtLeast(0.1f).let { "%.1f".format(it) }} с...",
                        style = MaterialTheme.typography.labelMedium,
                        color = TextSecondary
                    )
                }
            }
        }

        // Итоговый экран после окончания раунда
        if (hud.phase == ArenaMatchPhase.FINISHED) {
            ArenaResultOverlay(
                hud = hud,
                onPlayAgain = onPlayAgain,
                onExitToMenu = onExitToMenu
            )
        }
    }

    if (confirmExit) {
        AlertDialog(
            onDismissRequest = { confirmExit = false },
            containerColor = BunkerSlate,
            title = { Text("Покинуть бой 5 на 5?", color = TextPrimary) },
            text = { Text("Текущий раунд будет завершён, основное сохранение выживания останется нетронутым.", color = TextSecondary) },
            confirmButton = {
                Button(
                    onClick = {
                        confirmExit = false
                        onExitToMenu()
                    },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) {
                    Text("ВЫЙТИ В МЕНЮ")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { confirmExit = false },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) {
                    Text("ОТМЕНА", color = TextSecondary)
                }
            }
        )
    }
}

@Composable
private fun ArenaResultOverlay(
    hud: ArenaHudSnapshot,
    onPlayAgain: () -> Unit,
    onExitToMenu: () -> Unit
) {
    val playerWon = hud.winnerTeam != null && hud.winnerTeam == hud.localTeam
    val isDraw = hud.winnerTeam == null
    val titleColor = when {
        isDraw -> EmberAmberLight
        playerWon -> BiohazardGreen
        else -> BloodCrimson
    }
    val titleText = when {
        isDraw -> "БОЕВАЯ НИЧЬЯ"
        playerWon -> "ПОБЕДА!"
        else -> "ПОРАЖЕНИЕ"
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xC8050706))
            .testTag("arena_result_overlay"),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 520.dp)
                .fillMaxHeight(0.92f)
                .clip(RoundedCornerShape(16.dp))
                .background(BunkerSlate)
                .border(2.dp, titleColor, RoundedCornerShape(16.dp))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(titleText, style = MaterialTheme.typography.headlineMedium, color = titleColor, fontWeight = FontWeight.ExtraBold)
                    Text(hud.finishReason, style = MaterialTheme.typography.labelMedium, color = TextSecondary)
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        "${hud.humanCount} : ${hud.zombieCount}",
                        style = MaterialTheme.typography.headlineSmall,
                        color = TextPrimary,
                        fontWeight = FontWeight.ExtraBold
                    )
                    if (hud.mvpName.isNotBlank()) {
                        Text(
                            "MVP: ${hud.mvpName} (${hud.mvpConversions})",
                            style = MaterialTheme.typography.labelSmall,
                            color = EmberAmberLight
                        )
                    }
                }
            }

            HorizontalDivider(color = BorderOlive)

            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                items(hud.scoreboard, key = { it.id }) { row ->
                    val teamCol = if (row.currentTeam == ArenaTeam.HUMAN) BiohazardGreen else BloodCrimson
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (row.isLocalPlayer) BunkerSurfaceElevated else BunkerSurface)
                            .border(
                                width = 1.dp,
                                color = if (row.isLocalPlayer) EmberAmber else BorderOlive.copy(alpha = 0.5f),
                                shape = RoundedCornerShape(8.dp)
                            )
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Box(modifier = Modifier.size(10.dp).clip(CircleShape).background(teamCol))
                            Text(
                                text = if (row.isLocalPlayer) "${row.displayName} (ВЫ)" else row.displayName,
                                style = MaterialTheme.typography.bodySmall,
                                color = TextPrimary,
                                fontWeight = if (row.isLocalPlayer) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Text(
                            text = row.currentTeam.title,
                            style = MaterialTheme.typography.labelSmall,
                            color = teamCol,
                            modifier = Modifier.width(64.dp)
                        )
                        Text(
                            text = "Обращ: ${row.conversionsDone}",
                            style = MaterialTheme.typography.labelSmall,
                            color = EmberAmberLight
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onPlayAgain,
                    modifier = Modifier.weight(1f).height(48.dp).testTag("arena_play_again_button")
                ) {
                    Text("ЕЩЁ РАУНД 5v5", fontWeight = FontWeight.Bold)
                }
                OutlinedButton(
                    onClick = onExitToMenu,
                    modifier = Modifier.weight(1f).height(48.dp).testTag("arena_back_menu_button")
                ) {
                    Text("В МЕНЮ", color = TextPrimary)
                }
            }
        }
    }
}
