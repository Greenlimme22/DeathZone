package com.example.game.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.game.data.*
import com.example.ui.theme.*
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

private val NavCyan = Color(0xFF29E3FF)

/**
 * Тактический HUD выживания:
 * - Кликабельная карточка героя ("ПЕРСОНАЖ / БРОНЯ") + стабильная 3-зонная шкала HP + XP/Уровень
 * - День/Погода/Кровавая ночь + таймер Эвакуации
 * - Всегда видимое пошаговое обучение (вкл. крафт) с кнопкой "Пропустить"
 * - Сюжет и задачи + GPS-навигатор + интерактивная мини-карта
 */
@Composable
fun GameHud(
    hud: HudSnapshot,
    onSelectQuickSlot: (Int) -> Unit,
    onOpenCharacter: () -> Unit = {},
    onOpenInventory: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenMap: () -> Unit = {},
    onOpenQuests: () -> Unit = {},
    onClearNav: () -> Unit = {},
    onSkipTutorial: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val sprites = remember(context) { SpriteCache(context) }

    val pulseTransition = rememberInfiniteTransition(label = "hudPulse")
    val pulseAlpha by pulseTransition.animateFloat(
        initialValue = 0.4f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(700), RepeatMode.Reverse),
        label = "hudAlpha"
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        // Левый верх: кликабельная карточка Выжившего ("ПЕРСОНАЖ / БРОНЯ") + Vitals + XP
        Column(
            modifier = Modifier
                .align(Alignment.TopStart)
                .width(196.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(BunkerSlate.copy(alpha = 0.74f))
                .border(1.dp, BorderOlive.copy(alpha = 0.85f), RoundedCornerShape(10.dp))
                .clickable(onClick = onOpenCharacter)
                .testTag("character_button")
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(Icons.Default.Person, contentDescription = "Меню персонажа", tint = EmberAmberLight, modifier = Modifier.size(14.dp))
                    Text("УР. ${hud.level}", style = MaterialTheme.typography.labelMedium, color = EmberAmberLight, fontWeight = FontWeight.Bold)
                }
                Text("${hud.caps} КР.", style = MaterialTheme.typography.labelMedium, color = StaminaGold)
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .background(EmberAmber.copy(alpha = 0.22f))
                        .border(0.8.dp, EmberAmber.copy(alpha = 0.75f), RoundedCornerShape(4.dp))
                        .padding(horizontal = 5.dp, vertical = 1.dp)
                ) {
                    val armorTag = when {
                        hud.armorTier == ArmorTier.MILITARY -> "БР-II"
                        hud.armorTier == ArmorTier.LIGHT || hud.hasArmor -> "БР-I"
                        else -> "ГЕРОЙ"
                    }
                    val gearStr = if (hud.helmetTier != HelmetTier.NONE && armorTag != "ГЕРОЙ") "$armorTag+ШЛ" else armorTag
                    Text(gearStr, style = MaterialTheme.typography.labelSmall, fontSize = 9.sp, color = EmberAmberLight)
                }
            }
            LinearProgressIndicator(
                progress = { (hud.xp.toFloat() / hud.xpForNext.coerceAtLeast(1)).coerceIn(0f, 1f) },
                color = EmberAmberLight,
                trackColor = AshBlack.copy(alpha = 0.65f),
                modifier = Modifier.fillMaxWidth().height(3.dp).clip(RoundedCornerShape(2.dp))
            )

            HealthCapBar(
                hp = hud.hp,
                maxHpCap = hud.maxHpCap,
                effectiveMaxHp = hud.effectiveMaxHp,
                isInfected = hud.isInfected
            )
            VitalBar("STM", hud.stamina, hud.maxStamina, StaminaGold, "${hud.stamina.roundToInt()}")
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                MiniNeedBar("ЕДА", hud.hunger, EmberAmber, Modifier.weight(1f))
                MiniNeedBar("ВОДА", hud.thirst, ThirstCyan, Modifier.weight(1f))
                MiniNeedBar("ФОН", hud.battery, BiohazardGreen, Modifier.weight(1f))
            }

            if (hud.isBleeding || hud.isInfected || hud.isExhausted || hud.isNearCampfire || hud.isInStealthBush) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.padding(top = 1.dp)) {
                    if (hud.isBleeding) StatusPill("КРОВЬ", BloodCrimson)
                    if (hud.isInfected) StatusPill("ЗАРАЖ.", InfectionViolet)
                    if (hud.isExhausted) StatusPill("УТОМЛ.", EmberAmber)
                    if (hud.isNearCampfire) StatusPill("КОСТЁР", BiohazardGreen)
                    if (hud.isInStealthBush) StatusPill("КУСТ", ThirstCyan)
                }
            }
        }

        // Центр верха: Часы, Этаж, Эвакуация и статус-строка
        Column(
            modifier = Modifier.align(Alignment.TopCenter),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(
                        if (hud.isBloodMoon) Color(0xAA3D0B0E) else BunkerSlate.copy(alpha = 0.68f)
                    )
                    .border(
                        1.dp,
                        if (hud.isBloodMoon) BloodCrimson else BorderOlive.copy(alpha = 0.7f),
                        RoundedCornerShape(10.dp)
                    )
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val phaseIcon = when (hud.dayPhase) {
                    DayPhase.NIGHT -> Icons.Default.NightsStay
                    DayPhase.DAY -> Icons.Default.WbSunny
                    else -> Icons.Default.WbTwilight
                }
                Icon(
                    imageVector = phaseIcon,
                    contentDescription = hud.dayPhase.title,
                    tint = if (hud.isBloodMoon) BloodCrimson else if (hud.dayPhase == DayPhase.NIGHT) ThirstCyan else EmberAmberLight,
                    modifier = Modifier.size(15.dp)
                )
                Text(
                    text = if (hud.isBloodMoon) {
                        "ДЕНЬ ${hud.dayNumber} · ${hud.clockText} · КРОВАВАЯ НОЧЬ"
                    } else {
                        "ДЕНЬ ${hud.dayNumber} · ${hud.clockText} · ${hud.dayPhase.title.uppercase()}"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = if (hud.isBloodMoon) Color(0xFFFF8888) else TextPrimary
                )
                val layerTag = when (hud.currentLayer) {
                    1 -> "2 ЭТАЖ"
                    -1 -> "БУНКЕР"
                    else -> "ГОРОД"
                }
                Text(
                    text = layerTag,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (hud.currentLayer != 0) ThirstCyan else BiohazardGreen
                )
                Text(
                    text = when (hud.weather) {
                        WeatherType.CLEAR -> "ЯСНО"
                        WeatherType.RAIN -> "ДОЖДЬ"
                        WeatherType.FOG -> "ТУМАН"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = if (hud.weather == WeatherType.RAIN) ThirstCyan else TextSecondary
                )
                Text(
                    text = "ШУМ: ${hud.noiseRadius.toInt()}",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (hud.noiseRadius > 260f) BloodCrimson else TextSecondary
                )
            }

            hud.drivingVehicle?.let { v ->
                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(BunkerSlate.copy(alpha = 0.86f))
                        .border(1.dp, EmberAmber, RoundedCornerShape(8.dp))
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.DirectionsCar, contentDescription = null, tint = EmberAmberLight, modifier = Modifier.size(16.dp))
                    Text(v.name.uppercase(), style = MaterialTheme.typography.labelMedium, color = TextPrimary)
                    Text("HP ${v.hp.toInt()}/${v.maxHp.toInt()}", style = MaterialTheme.typography.labelSmall, color = BiohazardGreen)
                    Text("БАК ${v.fuel.toInt()}%", style = MaterialTheme.typography.labelSmall, color = if (v.fuel < 20f) BloodCrimson else EmberAmberLight)
                    if (hud.passengerNames.isNotEmpty()) {
                        Text(
                            text = "+ ${hud.passengerNames.joinToString()}",
                            style = MaterialTheme.typography.labelSmall,
                            color = ThirstCyan,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            // Таймер эвакуации
            if (hud.towerPhase == TowerPhase.DEFENSE_HOLDOUT ||
                hud.towerPhase == TowerPhase.HELICOPTER_ARRIVING ||
                hud.towerPhase == TowerPhase.LANDED_BOARDING
            ) {
                Spacer(modifier = Modifier.height(4.dp))
                val sec = hud.towerHoldoutSec.toInt().coerceAtLeast(0)
                val mm = sec / 60
                val ss = sec % 60
                val timerText = if (hud.towerPhase == TowerPhase.LANDED_BOARDING) {
                    "ПОСАДКА В ВЕРТОЛЁТ: ${(hud.boardingProgress * 100).toInt()}%"
                } else {
                    "ЭВАКУАЦИЯ ЧЕРЕЗ %02d:%02d".format(mm, ss)
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0xCC1A2E20))
                        .border(1.5.dp, BiohazardGreen, RoundedCornerShape(8.dp))
                        .padding(horizontal = 12.dp, vertical = 4.dp)
                ) {
                    Text(timerText, style = MaterialTheme.typography.titleMedium, color = BiohazardGreen)
                }
            }

            // Единая строка статуса + постоянный блок обучения (никогда не скрывается статус-банером)
            val activeBanner = hud.statusBanner
            if (activeBanner != null) {
                Spacer(modifier = Modifier.height(4.dp))
                Box(
                    modifier = Modifier
                        .widthIn(max = 430.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(AshBlack.copy(alpha = 0.78f))
                        .border(1.dp, EmberAmber.copy(alpha = 0.85f), RoundedCornerShape(8.dp))
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text(activeBanner, style = MaterialTheme.typography.labelMedium, color = EmberAmberLight)
                }
            }
            if (hud.tutorialStep != TutorialStep.COMPLETED) {
                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    modifier = Modifier
                        .widthIn(max = 430.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(BunkerSlate.copy(alpha = 0.80f))
                        .border(1.dp, EmberAmberLight.copy(alpha = 0.65f), RoundedCornerShape(8.dp))
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Default.Info, contentDescription = null, tint = EmberAmberLight, modifier = Modifier.size(15.dp))
                    Text(
                        text = hud.tutorialStep.message,
                        style = MaterialTheme.typography.labelSmall,
                        color = TextPrimary,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = "Пропустить",
                        style = MaterialTheme.typography.labelSmall,
                        color = EmberAmberLight,
                        modifier = Modifier
                            .clickable(onClick = onSkipTutorial)
                            .padding(horizontal = 6.dp, vertical = 3.dp)
                            .testTag("skip_tutorial_button")
                    )
                }
            }

            if (hud.isReloading) {
                Spacer(modifier = Modifier.height(4.dp))
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .width(140.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(AshBlack.copy(alpha = 0.72f))
                        .padding(5.dp)
                ) {
                    Text("ПЕРЕЗАРЯДКА...", style = MaterialTheme.typography.labelSmall, color = EmberAmberLight)
                    Spacer(modifier = Modifier.height(2.dp))
                    LinearProgressIndicator(
                        progress = { hud.reloadProgress },
                        color = EmberAmber,
                        trackColor = BunkerSurface,
                        modifier = Modifier.fillMaxWidth().height(4.dp)
                    )
                }
            }
        }

        // Правый верх: Квест + Компас, Мини-радар шума, Рюкзак и Настройки
        Column(
            modifier = Modifier.align(Alignment.TopEnd),
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val highlightInv = hud.tutorialStep == TutorialStep.OPEN_CRAFT
                FilledTonalButton(
                    onClick = onOpenInventory,
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = BunkerSurfaceElevated,
                        contentColor = EmberAmberLight
                    ),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    modifier = Modifier
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        .then(
                            if (highlightInv) Modifier.border(2.dp, EmberAmberLight.copy(alpha = pulseAlpha), RoundedCornerShape(20.dp))
                            else Modifier
                        )
                        .testTag("inventory_button")
                ) {
                    Icon(Icons.Default.Backpack, contentDescription = "Рюкзак и крафт", modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(5.dp))
                    Text("РЮКЗАК (${hud.inventory.size}/${hud.maxSlots})", style = MaterialTheme.typography.labelMedium)
                }

                IconButton(
                    onClick = onOpenSettings,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(BunkerSlate.copy(alpha = 0.86f))
                        .border(1.dp, BorderOlive, RoundedCornerShape(10.dp))
                        .testTag("settings_button")
                ) {
                    Icon(Icons.Default.Settings, contentDescription = "Настройки", tint = TextPrimary)
                }
            }

            // Карточка активного мини-квеста + GPS-навигатор + кликабельная мини-карта 110×110 dp
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.Top
            ) {
                Column(
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    hud.activeQuest?.let { q ->
                        Column(
                            modifier = Modifier
                                .defaultMinSize(minHeight = 48.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(BunkerSlate.copy(alpha = 0.84f))
                                .border(1.dp, EmberAmber.copy(alpha = 0.72f), RoundedCornerShape(8.dp))
                                .clickable(onClick = onOpenQuests)
                                .padding(horizontal = 9.dp, vertical = 6.dp)
                                .testTag("quest_card_button"),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                CompassArrow(angleRad = hud.compassAngleRad, tint = EmberAmberLight)
                                Column {
                                    Text(q.title, style = MaterialTheme.typography.labelSmall, color = TextPrimary, fontWeight = FontWeight.Bold)
                                    Text(
                                        "Цель: ${q.progressText} · Сюжет/Задачи",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = EmberAmberLight
                                    )
                                }
                            }
                            hud.activeContract?.let { c ->
                                Text(
                                    text = "Контракт: ${c.currentCount}/${c.targetCount} (+${c.rewardCaps} кр.)",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (c.currentCount >= c.targetCount) BiohazardGreen else StaminaGold
                                )
                            }
                        }
                    }

                    hud.miniMap.navWaypoint?.let { wp ->
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color(0xD80D232A))
                                .border(1.2.dp, NavCyan, RoundedCornerShape(8.dp))
                                .clickable(onClick = onOpenMap)
                                .padding(start = 8.dp, top = 4.dp, bottom = 4.dp, end = 2.dp)
                                .testTag("hud_nav_banner"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            CompassArrow(
                                angleRad = hud.miniMap.nextTurnAngleRad ?: atan2(wp.y - hud.miniMap.playerY, wp.x - hud.miniMap.playerX),
                                tint = NavCyan
                            )
                            Column {
                                Text(
                                    text = wp.name,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TextPrimary,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "GPS: ${hud.miniMap.navRouteDistanceMeters.toInt()} м",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = NavCyan
                                )
                            }
                            IconButton(
                                onClick = onClearNav,
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("hud_clear_nav_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Сбросить маршрут",
                                    tint = TextSecondary,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }

                MiniMapWidget(
                    miniMap = hud.miniMap,
                    blips = hud.radarBlips,
                    onClick = onOpenMap
                )
            }
        }

        // Левый низ: 4 слота быстрого доступа
        Row(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = 12.dp, bottom = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            for (i in 0 until 4) {
                QuickSlotCard(
                    index = i,
                    slot = hud.quickSlots.getOrNull(i),
                    sprites = sprites,
                    isSelected = hud.activeQuickSlot == i,
                    onClick = { onSelectQuickSlot(i) }
                )
            }
        }
    }
}

@Composable
private fun CompassArrow(angleRad: Float, tint: Color = EmberAmberLight) {
    Canvas(modifier = Modifier.size(22.dp)) {
        val deg = Math.toDegrees(angleRad.toDouble()).toFloat()
        rotate(degrees = deg) {
            drawLine(tint, Offset(4f, size.height / 2f), Offset(size.width - 3f, size.height / 2f), 3f)
            drawLine(tint, Offset(size.width - 9f, size.height / 2f - 5f), Offset(size.width - 3f, size.height / 2f), 3f)
            drawLine(tint, Offset(size.width - 9f, size.height / 2f + 5f), Offset(size.width - 3f, size.height / 2f), 3f)
        }
    }
}

@Composable
private fun MiniMapWidget(
    miniMap: MiniMapSnapshot,
    blips: List<NoiseRadarBlip>,
    onClick: () -> Unit
) {
    val playerArrowPath = remember { Path() }
    val navPath = remember { Path() }
    Box(
        modifier = Modifier
            .size(110.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(AshBlack.copy(alpha = 0.78f))
            .border(
                1.2.dp,
                if (miniMap.navWaypoint != null) NavCyan.copy(alpha = 0.9f) else BorderOlive.copy(alpha = 0.9f),
                RoundedCornerShape(10.dp)
            )
            .clickable(onClick = onClick)
            .testTag("mini_map")
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val cx = w / 2f
            val cy = h / 2f
            val worldRadius = 1750f
            val scale = (w / 2f) / worldRadius

            drawLine(BorderOlive.copy(alpha = 0.20f), Offset(cx, 0f), Offset(cx, h), 1f)
            drawLine(BorderOlive.copy(alpha = 0.20f), Offset(0f, cy), Offset(w, cy), 1f)

            // Сетка городских дорог
            for (r in miniMap.roads) {
                val rx = cx + (r.x - miniMap.playerX) * scale
                val ry = cy + (r.y - miniMap.playerY) * scale
                val rw = r.width * scale
                val rh = r.height * scale
                if (rx + rw >= 0f && rx <= w && ry + rh >= 0f && ry <= h) {
                    drawRect(
                        color = Color(0xFF3E444A),
                        topLeft = Offset(rx.coerceAtLeast(0f), ry.coerceAtLeast(0f)),
                        size = Size(
                            (rx + rw).coerceAtMost(w) - rx.coerceAtLeast(0f),
                            (ry + rh).coerceAtMost(h) - ry.coerceAtLeast(0f)
                        )
                    )
                }
            }

            // Ближайшие здания
            for (b in miniMap.buildings) {
                val bx = cx + (b.x - miniMap.playerX) * scale
                val by = cy + (b.y - miniMap.playerY) * scale
                val bw = b.width * scale
                val bh = b.height * scale
                if (bx + bw >= 0f && bx <= w && by + bh >= 0f && by <= h) {
                    drawRect(Color(0xFF566068), Offset(bx, by), Size(bw, bh))
                    drawRect(BorderOlive, Offset(bx, by), Size(bw, bh), style = Stroke(1f))
                }
            }

            // Вход в Подземный бункер (синий значок, прижатый к краю если далеко)
            val dxB = miniMap.bunkerX - miniMap.playerX
            val dyB = miniMap.bunkerY - miniMap.playerY
            val clampedB = (hypot(dxB, dyB) * scale).coerceAtMost(w * 0.44f)
            val angB = atan2(dyB, dxB)
            val bkx = cx + cos(angB) * clampedB
            val bky = cy + sin(angB) * clampedB
            drawCircle(ThirstCyan.copy(alpha = 0.35f), 5.5f, Offset(bkx, bky))
            drawCircle(ThirstCyan, 3.2f, Offset(bkx, bky))

            // Автомобили (зелёно-бирюзовые ромбики/точки)
            for (v in miniMap.vehicles) {
                val mx = cx + (v.x - miniMap.playerX) * scale
                val my = cy + (v.y - miniMap.playerY) * scale
                if (mx in 3f..(w - 3f) && my in 3f..(h - 3f)) {
                    drawRect(Color(0xFF81C784), Offset(mx - 2.5f, my - 2.5f), Size(5f, 5f))
                }
            }

            // Необысканные ящики (жёлтые точки)
            for (pt in miniMap.unlootedContainers) {
                val mx = cx + (pt.x - miniMap.playerX) * scale
                val my = cy + (pt.y - miniMap.playerY) * scale
                if (mx in 3f..(w - 3f) && my in 3f..(h - 3f)) {
                    drawCircle(Color(0xFFE8C547), 2.5f, Offset(mx, my))
                }
            }

            // Дружественные выжившие (голубые) и Мародёры (алые)
            for (ally in miniMap.allies) {
                val mx = cx + (ally.x - miniMap.playerX) * scale
                val my = cy + (ally.y - miniMap.playerY) * scale
                if (mx in 3f..(w - 3f) && my in 3f..(h - 3f)) {
                    drawCircle(Color(0xFF4FC3F7), 2.8f, Offset(mx, my))
                }
            }
            for (mar in miniMap.marauders) {
                val mx = cx + (mar.x - miniMap.playerX) * scale
                val my = cy + (mar.y - miniMap.playerY) * scale
                if (mx in 3f..(w - 3f) && my in 3f..(h - 3f)) {
                    drawCircle(Color(0xFFE53935), 2.8f, Offset(mx, my))
                }
            }

            // Костры / база (оранжевые точки)
            for (cf in miniMap.campfires) {
                val mx = cx + (cf.x - miniMap.playerX) * scale
                val my = cy + (cf.y - miniMap.playerY) * scale
                if (mx in 3f..(w - 3f) && my in 3f..(h - 3f)) {
                    drawCircle(Color(0xFFFF8822), 3.4f, Offset(mx, my))
                }
            }

            // Цель квеста / Радиовышка (зелёная метка, прижатая к краю со стрелкой если далеко)
            val dxQ = miniMap.questTargetX - miniMap.playerX
            val dyQ = miniMap.questTargetY - miniMap.playerY
            val distQ = hypot(dxQ, dyQ)
            val clampedQ = (distQ * scale).coerceAtMost(w * 0.44f)
            val angleQ = atan2(dyQ, dxQ)
            val qx = cx + cos(angleQ) * clampedQ
            val qy = cy + sin(angleQ) * clampedQ
            drawCircle(BiohazardGreen.copy(alpha = 0.35f), 6.5f, Offset(qx, qy))
            drawCircle(BiohazardGreen, 3.8f, Offset(qx, qy))
            if (distQ > worldRadius * 0.92f) {
                val degQ = Math.toDegrees(angleQ.toDouble()).toFloat()
                rotate(degrees = degQ, pivot = Offset(qx, qy)) {
                    drawLine(BiohazardGreen, Offset(qx - 2f, qy - 3.5f), Offset(qx + 4.5f, qy), 2f)
                    drawLine(BiohazardGreen, Offset(qx - 2f, qy + 3.5f), Offset(qx + 4.5f, qy), 2f)
                }
            }

            // Линия маршрута GPS-навигатора на мини-карте
            if (miniMap.navRoute.size >= 2) {
                navPath.reset()
                navPath.moveTo(
                    cx + (miniMap.navRoute[0].x - miniMap.playerX) * scale,
                    cy + (miniMap.navRoute[0].y - miniMap.playerY) * scale
                )
                for (i in 1 until miniMap.navRoute.size) {
                    val pt = miniMap.navRoute[i]
                    navPath.lineTo(
                        cx + (pt.x - miniMap.playerX) * scale,
                        cy + (pt.y - miniMap.playerY) * scale
                    )
                }
                drawPath(navPath, color = NavCyan.copy(alpha = 0.35f), style = Stroke(width = 5f))
                drawPath(navPath, color = NavCyan, style = Stroke(width = 2.2f))
            }

            // Точка назначения GPS на мини-карте (яркая точка + стрелка направления на периметре)
            miniMap.navWaypoint?.let { wp ->
                val dxN = wp.x - miniMap.playerX
                val dyN = wp.y - miniMap.playerY
                val distN = hypot(dxN, dyN)
                val clampedN = (distN * scale).coerceAtMost(w * 0.44f)
                val angN = atan2(dyN, dxN)
                val nx = cx + cos(angN) * clampedN
                val ny = cy + sin(angN) * clampedN
                drawCircle(NavCyan.copy(alpha = 0.42f), 8f, Offset(nx, ny))
                drawCircle(Color.White, 4.4f, Offset(nx, ny), style = Stroke(1.4f))
                drawCircle(NavCyan, 4f, Offset(nx, ny))
                if (distN > worldRadius * 0.92f) {
                    val degN = Math.toDegrees(angN.toDouble()).toFloat()
                    rotate(degrees = degN, pivot = Offset(nx, ny)) {
                        drawLine(NavCyan, Offset(nx - 2f, ny - 4f), Offset(nx + 5.5f, ny), 2.2f)
                        drawLine(NavCyan, Offset(nx - 2f, ny + 4f), Offset(nx + 5.5f, ny), 2.2f)
                    }
                }
            }

            // Сильные звуки / угрозы на периметре
            for (b in blips) {
                val bx = cx + cos(b.angleRad) * (w * 0.42f) * b.intensity
                val by = cy + sin(b.angleRad) * (h * 0.42f) * b.intensity
                drawCircle(Color(b.colorHex), 3.2f, Offset(bx, by))
            }

            // Стрелка игрока по центру
            val deg = Math.toDegrees(miniMap.playerAimAngle.toDouble()).toFloat()
            rotate(degrees = deg, pivot = Offset(cx, cy)) {
                playerArrowPath.reset()
                playerArrowPath.moveTo(cx + 6.5f, cy)
                playerArrowPath.lineTo(cx - 4.5f, cy - 4.5f)
                playerArrowPath.lineTo(cx - 2f, cy)
                playerArrowPath.lineTo(cx - 4.5f, cy + 4.5f)
                playerArrowPath.close()
                drawPath(playerArrowPath, color = TextPrimary)
            }
        }

        // Подсказка "КАРТА" в нижнем углу мини-карты
        Row(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(4.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(AshBlack.copy(alpha = 0.78f))
                .padding(horizontal = 4.dp, vertical = 1.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Icon(Icons.Default.Map, contentDescription = "Открыть карту", tint = NavCyan, modifier = Modifier.size(10.dp))
            Text("КАРТА", fontSize = 8.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
        }
    }
}

@Composable
fun PrologueOverlay(
    prologueTimeSec: Float,
    onSkip: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(modifier = modifier.fillMaxSize()) {
        // Тонкие кинематографические полосы сверху и снизу
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(34.dp)
                .align(Alignment.TopCenter)
                .background(Color.Black.copy(alpha = 0.85f))
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(38.dp)
                .align(Alignment.BottomCenter)
                .background(Color.Black.copy(alpha = 0.85f))
        )

        // Кнопка «Пропустить» в углу
        FilledTonalButton(
            onClick = onSkip,
            colors = ButtonDefaults.filledTonalButtonColors(
                containerColor = BunkerSlate.copy(alpha = 0.86f),
                contentColor = EmberAmberLight
            ),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 14.dp, vertical = 12.dp)
                .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                .testTag("skip_prologue_button")
        ) {
            Text("Пропустить", style = MaterialTheme.typography.labelLarge)
        }

        // Текстовый позывной после крушения (3.4..5.0s)
        if (prologueTimeSec >= 3.35f) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .padding(bottom = 52.dp, start = 24.dp, end = 24.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(AshBlack.copy(alpha = 0.84f))
                    .border(1.dp, EmberAmber.copy(alpha = 0.7f), RoundedCornerShape(10.dp))
                    .padding(horizontal = 16.dp, vertical = 10.dp)
            ) {
                Text(
                    text = "Связь потеряна. Доберись до радиовышки и вызови эвакуацию",
                    style = MaterialTheme.typography.titleSmall,
                    color = EmberAmberLight
                )
            }
        }
    }
}

@Composable
private fun QuickSlotCard(
    index: Int,
    slot: InventorySlot?,
    sprites: SpriteCache,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    val borderColor = if (isSelected) EmberAmberLight else BorderOlive
    val bgColor = if (isSelected) BunkerSurfaceElevated.copy(alpha = 0.94f) else BunkerSlate.copy(alpha = 0.84f)
    Box(
        modifier = Modifier
            .size(width = 72.dp, height = 58.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(bgColor)
            .border(if (isSelected) 2.dp else 1.dp, borderColor, RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .testTag("quick_slot_$index")
            .padding(horizontal = 5.dp, vertical = 3.dp)
    ) {
        Text(
            text = "${index + 1}",
            style = MaterialTheme.typography.labelSmall,
            fontSize = 9.sp,
            color = TextSecondary,
            modifier = Modifier.align(Alignment.TopStart)
        )
        if (slot != null) {
            Image(
                bitmap = sprites.getItemIcon(slot.item),
                contentDescription = slot.item.displayName,
                filterQuality = FilterQuality.None,
                modifier = Modifier
                    .size(34.dp)
                    .align(Alignment.Center)
                    .offset(y = (-2).dp)
            )
            Text(
                text = slot.item.shortCode,
                style = MaterialTheme.typography.labelSmall,
                fontSize = 9.sp,
                fontWeight = FontWeight.SemiBold,
                color = TextSecondary,
                modifier = Modifier.align(Alignment.BottomStart)
            )
            val subText = when (slot.item.category) {
                ItemCategory.WEAPON_RANGED -> "${slot.magAmmo}/${slot.item.magSize}"
                ItemCategory.WEAPON_MELEE -> "${slot.durability}"
                else -> "x${slot.count}"
            }
            Text(
                text = subText,
                style = MaterialTheme.typography.labelSmall,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                color = EmberAmberLight,
                modifier = Modifier.align(Alignment.BottomEnd)
            )
        } else {
            Text(
                text = "—",
                style = MaterialTheme.typography.labelMedium,
                color = BorderOlive,
                modifier = Modifier.align(Alignment.Center)
            )
        }
    }
}

@Composable
private fun HealthCapBar(hp: Float, maxHpCap: Float, effectiveMaxHp: Float, isInfected: Boolean) {
    val effInt = effectiveMaxHp.roundToInt().coerceAtLeast(1)
    val capInt = maxHpCap.roundToInt().coerceIn(1, effInt)
    val hpInt = hp.roundToInt().coerceIn(0, capInt)
    val hpFrac = (hpInt.toFloat() / effInt.toFloat()).coerceIn(0f, 1f)
    val capFrac = (capInt.toFloat() / effInt.toFloat()).coerceIn(hpFrac, 1f)

    Column {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("HP", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
            Text(
                text = if (isInfected && capInt < effInt) "$hpInt/$capInt (ЗАР.)" else "$hpInt/$capInt",
                style = MaterialTheme.typography.labelSmall,
                color = if (isInfected) InfectionViolet else TextPrimary,
                fontWeight = FontWeight.Bold
            )
        }
        Spacer(modifier = Modifier.height(2.dp))
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(AshBlack)
        ) {
            // Заблокированный заражением потолок HP (правая зона)
            if (capFrac < 0.999f) {
                val lockX = size.width * capFrac
                drawRect(
                    color = InfectionViolet.copy(alpha = 0.45f),
                    topLeft = Offset(lockX, 0f),
                    size = Size(size.width - lockX, size.height)
                )
            }
            // Текущее здоровье
            if (hpFrac > 0f) {
                drawRect(
                    color = BloodCrimson,
                    topLeft = Offset.Zero,
                    size = Size(size.width * hpFrac, size.height)
                )
            }
        }
    }
}

@Composable
private fun VitalBar(label: String, value: Float, max: Float, color: Color, textValue: String) {
    Column {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = TextSecondary)
            Text(textValue, style = MaterialTheme.typography.labelSmall, color = TextPrimary)
        }
        Spacer(modifier = Modifier.height(2.dp))
        LinearProgressIndicator(
            progress = { (value / max.coerceAtLeast(1f)).coerceIn(0f, 1f) },
            color = color,
            trackColor = AshBlack,
            modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp))
        )
    }
}

@Composable
private fun MiniNeedBar(label: String, value: Float, color: Color, modifier: Modifier = Modifier) {
    Column(modifier = modifier) {
        Text("$label ${value.toInt()}", style = MaterialTheme.typography.labelSmall, color = if (value < 20f) BloodCrimson else TextSecondary)
        LinearProgressIndicator(
            progress = { (value / 100f).coerceIn(0f, 1f) },
            color = if (value < 20f) BloodCrimson else color,
            trackColor = AshBlack,
            modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp))
        )
    }
}

@Composable
private fun StatusPill(text: String, color: Color) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(4.dp))
            .background(color.copy(alpha = 0.24f))
            .border(1.dp, color, RoundedCornerShape(4.dp))
            .padding(horizontal = 5.dp, vertical = 2.dp)
    ) {
        Text(text, style = MaterialTheme.typography.labelSmall, color = TextPrimary)
    }
}
