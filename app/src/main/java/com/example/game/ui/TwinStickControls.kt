package com.example.game.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsRun
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.game.data.HudSnapshot
import com.example.game.data.TutorialStep
import com.example.game.engine.GameEngine
import com.example.ui.theme.*
import kotlin.math.hypot

/**
 * Независимое мультитач-управление Twin-Stick через awaitPointerEventScope + PointerId:
 * Левый стик, правый стик прицела/стрельбы и все кнопки действий обрабатываются параллельно
 * без конфликтов, залипаний и сброса при нажатии нескольких пальцев одновременно.
 */
@Composable
fun TwinStickControls(
    engine: GameEngine,
    hud: HudSnapshot,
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
            engine.moveInputX = 0f
            engine.moveInputY = 0f
            engine.aimInputX = 0f
            engine.aimInputY = 0f
            engine.isFiring = false
            engine.isSprintingInput = false
            engine.isInteractHeld = false
        }
    }

    val pulseTransition = rememberInfiniteTransition(label = "tutPulse")
    val pulseAlpha by pulseTransition.animateFloat(
        initialValue = 0.35f,
        targetValue = 0.95f,
        animationSpec = infiniteRepeatable(tween(700), RepeatMode.Reverse),
        label = "tutAlpha"
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing)
    ) {
        // Левая сенсорная зона: плавающий стик движения (строго выше нижней полосы Quick Slots и ниже верхнего HUD)
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .fillMaxWidth(0.45f)
                .padding(top = 116.dp, bottom = 96.dp)
                .align(Alignment.CenterStart)
                .pointerInput(Unit) {
                    val maxRadius = 110f
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent()
                            val activeId = movePointerId
                            if (activeId == null) {
                                val down = event.changes.firstOrNull {
                                    it.pressed && !it.previousPressed && !it.isConsumed &&
                                        it.position.y in 0f..(size.height.toFloat() - 8f)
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
                                    engine.isSprintingInput = false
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
                                    engine.isSprintingInput = mag > 0.88f
                                }
                            }
                        }
                    }
                }
        )

        // Правый стик прицела и стрельбы (сначала отступ позиционирования, затем строгий hit-box 126.dp)
        Box(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 18.dp, bottom = 18.dp)
                .size(126.dp)
                .testTag("aim_fire_stick")
                .pointerInput(Unit) {
                    val maxRadius = 46f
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
                                    updateAim(down.position, center, maxRadius, engine) { aimThumbOffset = it }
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
                                    updateAim(change.position, center, maxRadius, engine) { aimThumbOffset = it }
                                }
                            }
                        }
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            val isDriving = hud.drivingVehicle != null
            val highlightSticks = hud.tutorialStep == TutorialStep.MOVE_AND_AIM
            Box(
                modifier = Modifier
                    .size(106.dp)
                    .clip(CircleShape)
                    .background(if (isDriving) EmberAmber.copy(alpha = 0.24f) else BloodCrimson.copy(alpha = 0.24f))
                    .border(
                        width = if (highlightSticks) 3.dp else 2.dp,
                        color = if (highlightSticks) EmberAmberLight.copy(alpha = pulseAlpha) else EmberAmber.copy(alpha = 0.78f),
                        shape = CircleShape
                    ),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .offset(
                            x = (aimThumbOffset.x / 3f).dp,
                            y = (aimThumbOffset.y / 3f).dp
                        )
                        .size(46.dp)
                        .clip(CircleShape)
                        .background(EmberAmber.copy(alpha = 0.35f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isDriving) Icons.Default.NotificationsActive else Icons.Default.MyLocation,
                        contentDescription = if (isDriving) "Гудок автомобиля" else "Прицел и огонь",
                        tint = EmberAmberLight,
                        modifier = Modifier.size(28.dp)
                    )
                }
            }
        }

        // Отрисовка плавающего левого джойстика (строго в той же зоне padding top = 116.dp, bottom = 96.dp)
        Canvas(
            modifier = Modifier
                .fillMaxHeight()
                .fillMaxWidth(0.45f)
                .padding(top = 116.dp, bottom = 96.dp)
                .align(Alignment.CenterStart)
        ) {
            val origin = moveOrigin
            val thumb = moveThumb
            if (origin != null && thumb != null) {
                drawCircle(
                    color = TextPrimary.copy(alpha = 0.16f),
                    radius = 110f,
                    center = origin,
                    style = Stroke(width = 3f)
                )
                drawCircle(
                    color = EmberAmber.copy(alpha = 0.75f),
                    radius = 40f,
                    center = thumb
                )
            }
        }

        // Дуга кнопок действий: каждая использует pointerInput(awaitEachGesture) для 100% мультитача
        Row(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 162.dp, bottom = 22.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val nearby = hud.nearbyInteraction
            if (nearby != null) {
                val interactLabel = when (nearby) {
                    is com.example.game.data.ActiveInteraction.StairTarget -> if (nearby.toLayer > 0) "2 ЭТАЖ" else "1 ЭТАЖ"
                    is com.example.game.data.ActiveInteraction.BunkerHatchTarget -> if (nearby.toLayer < 0) "БУНКЕР" else "НАВЕРХ"
                    is com.example.game.data.ActiveInteraction.TraderTarget -> "ТОРГОВЛЯ"
                    is com.example.game.data.ActiveInteraction.NpcTalkTarget -> "ГОВОРИТЬ"
                    is com.example.game.data.ActiveInteraction.VehicleTarget -> if (nearby.isExiting) "ВЫЙТИ" else "В АВТО"
                    is com.example.game.data.ActiveInteraction.RefuelVehicleTarget -> "ЗАПРАВИТЬ"
                    else -> "ДЕЙСТВИЕ"
                }
                InteractButton(
                    label = interactLabel,
                    progress = hud.lootProgress,
                    highlighted = hud.tutorialStep == TutorialStep.LOOT_CONTAINER,
                    pulseAlpha = pulseAlpha,
                    onPressStart = {
                        engine.isInteractHeld = true
                        engine.enqueueCommand(com.example.game.engine.GameCommand.TriggerInteract)
                    },
                    onPressEnd = { engine.isInteractHeld = false }
                )
            }

            if (hud.drivingVehicle == null) {
                ActionCircleButton(
                    icon = Icons.AutoMirrored.Filled.DirectionsRun,
                    label = "РЫВОК",
                    active = hud.dodgeReady,
                    activeColor = BiohazardGreen,
                    highlighted = hud.tutorialStep == TutorialStep.STEALTH_AND_DODGE,
                    pulseAlpha = pulseAlpha,
                    testTag = "dodge_button",
                    onPress = { engine.enqueueCommand(com.example.game.engine.GameCommand.TriggerDodge) }
                )

                ActionCircleButton(
                    icon = Icons.Default.Refresh,
                    label = "ЗАРЯД",
                    active = !hud.isReloading,
                    activeColor = EmberAmber,
                    highlighted = false,
                    pulseAlpha = pulseAlpha,
                    testTag = "reload_button",
                    onPress = { engine.enqueueCommand(com.example.game.engine.GameCommand.StartReload) }
                )

                ActionCircleButton(
                    icon = Icons.Default.VisibilityOff,
                    label = "СТЕЛС",
                    active = hud.isCrouching,
                    activeColor = ThirstCyan,
                    highlighted = hud.tutorialStep == TutorialStep.STEALTH_AND_DODGE,
                    pulseAlpha = pulseAlpha,
                    testTag = "stealth_button",
                    onPress = { engine.enqueueCommand(com.example.game.engine.GameCommand.ToggleStealth) }
                )
            }

            val lightActive = hud.drivingVehicle?.headlightsOn ?: hud.isFlashlightOn
            ActionCircleButton(
                icon = if (hud.drivingVehicle != null) Icons.Default.DirectionsCar else Icons.Default.FlashlightOn,
                label = if (hud.drivingVehicle != null) "ФАРЫ" else "СВЕТ",
                active = lightActive,
                activeColor = StaminaGold,
                highlighted = hud.tutorialStep == TutorialStep.PREPARE_FOR_NIGHT,
                pulseAlpha = pulseAlpha,
                testTag = "flashlight_button",
                onPress = { engine.enqueueCommand(com.example.game.engine.GameCommand.ToggleFlashlight) }
            )
        }
    }
}

private inline fun updateAim(
    pos: Offset,
    center: Offset,
    maxRadius: Float,
    engine: GameEngine,
    setThumb: (Offset) -> Unit
) {
    val dx = pos.x - center.x
    val dy = pos.y - center.y
    val dist = hypot(dx, dy)
    val mag = (dist / maxRadius).coerceIn(0f, 1f)
    if (mag <= 0.12f) {
        // Тап или короткое удержание без перетаскивания -> Smart Auto-Aim
        setThumb(Offset.Zero)
        engine.aimInputX = 0f
        engine.aimInputY = 0f
    } else {
        val clamped = dist.coerceAtMost(maxRadius)
        val nx = dx / dist
        val ny = dy / dist
        setThumb(Offset(nx * clamped, ny * clamped))
        engine.aimInputX = nx * mag
        engine.aimInputY = ny * mag
    }
}

@Composable
private fun ActionCircleButton(
    icon: ImageVector,
    label: String,
    active: Boolean,
    activeColor: Color,
    highlighted: Boolean,
    pulseAlpha: Float,
    testTag: String,
    onPress: () -> Unit
) {
    val bg = if (active) activeColor.copy(alpha = 0.28f) else BunkerSurface.copy(alpha = 0.80f)
    val border = if (highlighted) EmberAmberLight.copy(alpha = pulseAlpha) else if (active) activeColor else BorderOlive
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier = Modifier
                .size(52.dp)
                .clip(CircleShape)
                .background(bg)
                .border(if (highlighted) 2.5.dp else 1.5.dp, border, CircleShape)
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        onPress()
                        while (true) {
                            val event = awaitPointerEvent()
                            val c = event.changes.firstOrNull { it.id == down.id }
                            if (c == null || !c.pressed) break
                        }
                    }
                }
                .testTag(testTag),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (active) TextPrimary else TextSecondary,
                modifier = Modifier.size(24.dp)
            )
        }
        Spacer(modifier = Modifier.height(2.dp))
        Text(text = label, style = MaterialTheme.typography.labelSmall, color = TextSecondary)
    }
}

@Composable
private fun InteractButton(
    label: String,
    progress: Float,
    highlighted: Boolean,
    pulseAlpha: Float,
    onPressStart: () -> Unit,
    onPressEnd: () -> Unit
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier = Modifier
                .size(58.dp)
                .clip(CircleShape)
                .background(EmberAmber.copy(alpha = 0.34f))
                .border(
                    width = if (highlighted) 3.dp else 2.dp,
                    color = EmberAmberLight.copy(alpha = if (highlighted) pulseAlpha else 1f),
                    shape = CircleShape
                )
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        onPressStart()
                        while (true) {
                            val event = awaitPointerEvent()
                            val c = event.changes.firstOrNull { it.id == down.id }
                            if (c == null || !c.pressed) {
                                onPressEnd()
                                break
                            }
                        }
                    }
                }
                .testTag("interact_button"),
            contentAlignment = Alignment.Center
        ) {
            if (progress > 0.01f) {
                CircularProgressIndicator(
                    progress = { progress },
                    color = EmberAmberLight,
                    strokeWidth = 4.dp,
                    modifier = Modifier.size(52.dp)
                )
            }
            Icon(
                imageVector = Icons.Default.PanTool,
                contentDescription = label,
                tint = TextPrimary,
                modifier = Modifier.size(26.dp)
            )
        }
        Spacer(modifier = Modifier.height(2.dp))
        Text(text = label, style = MaterialTheme.typography.labelSmall, color = EmberAmberLight)
    }
}
