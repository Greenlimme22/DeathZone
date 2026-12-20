package com.example.game.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Vaccines
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.game.data.ArmorTier
import com.example.game.data.CharacterAppearance
import com.example.game.data.HelmetTier
import com.example.game.data.ItemId
import com.example.game.data.LeaderboardEntry
import com.example.game.data.RunStats
import com.example.game.data.SurvivorGender
import com.example.game.data.VehicleType
import com.example.ui.theme.*
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Обновлённое мрачное меню выживания (sensorLandscape) в стиле Mini DayZ 3/4:
 * пиксельная дорога с асфальтом, патруль, сосны, силуэты зомби, генератор музыки,
 * луч фонаря, живой костёр и превью экипировки.
 */
@Composable
fun MainMenuScreen(
    frameTick: Long,
    hasSave: Boolean,
    savedPreview: SavedRunPreview?,
    bestRun: LeaderboardEntry?,
    selectedGender: SurvivorGender,
    appearance: CharacterAppearance = CharacterAppearance(gender = selectedGender),
    musicMotifName: String = "Пепельный реквием",
    onRegenerateMusic: () -> Unit = {},
    onSelectGender: (SurvivorGender) -> Unit,
    onContinue: () -> Unit,
    onNewGame: () -> Unit,
    onArena5v5: () -> Unit = {},
    onLeaderboard: () -> Unit,
    onSettings: () -> Unit
) {
    var confirmOverwrite by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val sprites = remember(context) { SpriteCache(context) }

    val beamPath = remember { Path() }
    val carBeamPath = remember { Path() }
    val previewMuzzlePath = remember { Path() }
    val skyColors = remember { listOf(Color(0xFF0A0F0E), Color(0xFF141D1A), Color(0xFF0D110F)) }
    val beamColors = remember { listOf(Color(0x58FFF1BD), Color(0x18FFE588), Color.Transparent) }
    val carHeadlightColors = remember { listOf(Color(0x66FFEFA6), Color(0x18FFD56B), Color.Transparent) }
    val fogColors = remember { listOf(Color(0x305B7065), Color.Transparent) }
    val menuAsphaltColor = remember { Color(0xFF202529) }
    val menuShoulderColor = remember { Color(0xFF2B312B) }
    val menuDashColor = remember { Color(0xFF7B6B38) }
    val menuWallRoofColor = remember { Color(0xFF23282C) }
    val menuWallFrontColor = remember { Color(0xFF31373C) }
    val menuWallShadeColor = remember { Color(0xFF171A1D) }
    val menuWindowGlow = remember { Color(0xBBFFB75E) }
    val menuRainColor = remember { Color(0x369AC0D1) }
    val menuFireHaloColor = remember { Color(0x36FF8822) }
    val menuFireCoreColor = remember { Color(0xFFFF9833) }
    val menuSparkColor = remember { Color(0xFFFFC16B) }

    Box(modifier = Modifier.fillMaxSize()) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val t = frameTick * 0.018f

            drawRect(Brush.verticalGradient(skyColors, 0f, h))

            // Движущийся ночной туман
            val fogShift = sin(t * 0.4f) * 80f
            drawCircle(
                Brush.radialGradient(fogColors, Offset(w * 0.62f + fogShift, h * 0.42f), w * 0.5f),
                w * 0.5f,
                Offset(w * 0.62f + fogShift, h * 0.42f)
            )

            // Бесшовная асфальтовая трасса в нижней половине фона
            val roadTop = h * 0.58f
            val roadH = h * 0.25f
            drawRect(menuShoulderColor, Offset(0f, roadTop - 10f), Size(w, roadH + 20f))
            drawRect(menuAsphaltColor, Offset(0f, roadTop), Size(w, roadH))
            val dashY = roadTop + roadH * 0.5f - 2f
            var dx = 28f
            while (dx < w) {
                drawRect(menuDashColor, Offset(dx, dashY), Size(46f, 4f))
                dx += 92f
            }

            // Объёмный 3/4 край заброшенного блокпоста сверху-справа с тёплым окошком
            val bX = w * 0.72f
            val bY = h * 0.06f
            val bW = w * 0.30f
            val bH = h * 0.30f
            val wallDrop = 34f
            drawRect(menuWallShadeColor, Offset(bX - 6f, bY + 8f), Size(bW + 10f, bH + wallDrop))
            drawRect(menuWallRoofColor, Offset(bX, bY), Size(bW, bH))
            drawRect(menuWallFrontColor, Offset(bX, bY + bH), Size(bW, wallDrop))
            drawRect(Color(0xFF101311), Offset(bX, bY), Size(bW, bH + wallDrop), style = Stroke(2f))
            // Трещина-окно на передней стене 3/4
            drawRect(menuWindowGlow, Offset(bX + 34f, bY + bH + 9f), Size(28f, 15f))
            drawRect(Color(0xFF14181C), Offset(bX + 34f, bY + bH + 9f), Size(28f, 15f), style = Stroke(2f))

            // Сосны в стиле Mini DayZ на заднем плане
            val pineScale = (h * 0.19f).roundToInt().coerceAtLeast(64)
            drawImage(
                image = sprites.treePine,
                dstOffset = IntOffset((w * 0.44f).roundToInt(), (h * 0.16f).roundToInt()),
                dstSize = IntSize(pineScale, (pineScale * 1.25f).roundToInt()),
                filterQuality = FilterQuality.None
            )
            drawImage(
                image = sprites.treePine,
                dstOffset = IntOffset((w * 0.56f).roundToInt(), (h * 0.11f).roundToInt()),
                dstSize = IntSize((pineScale * 1.15f).roundToInt(), (pineScale * 1.42f).roundToInt()),
                filterQuality = FilterQuality.None
            )
            drawImage(
                image = sprites.treePine,
                dstOffset = IntOffset((w * 0.89f).roundToInt(), (h * 0.42f).roundToInt()),
                dstSize = IntSize(pineScale, (pineScale * 1.25f).roundToInt()),
                filterQuality = FilterQuality.None
            )

            // Патрульный автомобиль в 3/4 с мерцающими мигалками и фарами
            val carW = (w * 0.19f).roundToInt().coerceIn(148, 260)
            val carH = (carW * 0.56f).roundToInt()
            val carLeft = (w * 0.47f).roundToInt()
            val carTop = (roadTop + roadH * 0.12f).roundToInt()

            val headlightX = (carLeft + carW - 6).toFloat()
            val headlightY = (carTop + carH * 0.62f)
            carBeamPath.reset()
            carBeamPath.moveTo(headlightX, headlightY - 8f)
            carBeamPath.lineTo(headlightX + w * 0.30f, headlightY - 68f)
            carBeamPath.lineTo(headlightX + w * 0.30f, headlightY + 78f)
            carBeamPath.lineTo(headlightX, headlightY + 8f)
            carBeamPath.close()
            drawPath(carBeamPath, Brush.radialGradient(carHeadlightColors, Offset(headlightX, headlightY), w * 0.30f))

            drawOval(Color(0x66000000), Offset(carLeft + 10f, carTop + carH * 0.72f), Size(carW - 20f, carH * 0.32f))
            drawImage(
                image = sprites.getVehicleSprites(VehicleType.POLICE).sideRight,
                dstOffset = IntOffset(carLeft, carTop),
                dstSize = IntSize(carW, carH),
                filterQuality = FilterQuality.None
            )
            // Проблесковый маячок на крыше патрульной машины
            val sirenBlue = (frameTick / 12L) % 2L == 0L
            val sirenColor = if (sirenBlue) Color(0x9938B6FF) else Color(0x99FF4444)
            drawCircle(sirenColor, 18f, Offset(carLeft + carW * 0.48f, carTop + carH * 0.24f))
            drawCircle(if (sirenBlue) Color(0xFF81D4FA) else Color(0xFFFF8A80), 4f, Offset(carLeft + carW * 0.48f, carTop + carH * 0.24f))

            // Силуэты зомби Nano Banana справа в луче света
            val zSize = (h * 0.12f).roundToInt().coerceIn(48, 86)
            val walkerX = (w * 0.78f + sin(t * 0.6f) * 8f).roundToInt()
            val walkerY = (roadTop + roadH * 0.28f).roundToInt()
            drawOval(Color(0x66000000), Offset(walkerX + 8f, walkerY + zSize * 0.78f), Size(zSize * 0.7f, 12f))
            drawImage(
                image = sprites.zombieWalker,
                dstOffset = IntOffset(walkerX, walkerY),
                dstSize = IntSize(zSize, zSize),
                alpha = 0.88f,
                filterQuality = FilterQuality.None
            )

            val runnerX = (w * 0.86f + cos(t * 0.9f) * 10f).roundToInt()
            val runnerY = (roadTop + roadH * 0.08f).roundToInt()
            drawImage(
                image = sprites.zombieRunner,
                dstOffset = IntOffset(runnerX, runnerY),
                dstSize = IntSize((zSize * 0.92f).roundToInt(), (zSize * 0.92f).roundToInt()),
                alpha = 0.82f,
                filterQuality = FilterQuality.None
            )

            // Скользящий луч фонарика со стороны лагеря
            val sweepAngle = -0.32f + sin(t * 0.55f) * 0.34f
            val originX = w * 0.38f
            val originY = h * 0.92f
            val beamLen = w * 0.58f
            beamPath.reset()
            beamPath.moveTo(originX, originY)
            beamPath.lineTo(originX + cos(sweepAngle - 0.19f) * beamLen, originY + sin(sweepAngle - 0.19f) * beamLen)
            beamPath.lineTo(originX + cos(sweepAngle + 0.19f) * beamLen, originY + sin(sweepAngle + 0.19f) * beamLen)
            beamPath.close()
            drawPath(beamPath, Brush.radialGradient(beamColors, Offset(originX, originY), beamLen))

            // Угловой костёр и летящие искры
            val fx = w * 0.43f
            val fy = h * 0.91f
            drawCircle(menuFireHaloColor, 82f + sin(t * 6f) * 8f, Offset(fx, fy))
            drawCircle(menuFireCoreColor, 11f, Offset(fx, fy))
            drawCircle(Color(0xFFFFE082), 5f, Offset(fx, fy - 3f))
            for (i in 0 until 14) {
                val p = ((frameTick * 0.025f + i * 0.17f) % 1f)
                val sx = fx + sin(t * 2f + i) * 24f
                val sy = fy - p * 150f
                drawCircle(menuSparkColor.copy(alpha = 1f - p), 2.4f, Offset(sx, sy))
            }

            // Моросящий дождь
            val wi = w.toInt().coerceAtLeast(1)
            val hi = h.toInt().coerceAtLeast(1)
            for (i in 0 until 40) {
                val rx = ((i * 101 + frameTick.toInt() * 14) % wi).toFloat()
                val ry = ((i * 67 + frameTick.toInt() * 23) % hi).toFloat()
                drawLine(menuRainColor, Offset(rx, ry), Offset(rx - 8f, ry + 22f), 1.4f)
            }

            // Мрачная кроваво-угольная виньетка по краям экрана
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(Color.Transparent, Color(0xAA090606), Color(0xDC050303)),
                    center = Offset(w * 0.5f, h * 0.5f),
                    radius = w * 0.62f
                )
            )
        }

        // Компоновка UI с учётом Safe Area
        Row(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 24.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Левая колонка: тактический заголовок, фичи выживания и кнопки запуска
            Column(
                modifier = Modifier
                    .widthIn(max = 340.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(EmberAmber.copy(alpha = 0.22f))
                            .border(1.dp, EmberAmber, RoundedCornerShape(6.dp))
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                    ) {
                        Text("MINI SURVIVAL · OFFLINE", style = MaterialTheme.typography.labelSmall, color = EmberAmberLight, fontWeight = FontWeight.Bold)
                    }
                    Text("v2.5", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                }

                Text("DEADZONE", style = MaterialTheme.typography.displaySmall, color = EmberAmberLight, fontWeight = FontWeight.ExtraBold)
                Text("Открытый город · Машины · Напарники · Радиовышка", style = MaterialTheme.typography.bodySmall, color = TextSecondary)

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    MenuFeatureBadge(Icons.Default.DirectionsCar, "Транспорт")
                    MenuFeatureBadge(Icons.Default.Shield, "Бункер")
                    MenuFeatureBadge(Icons.Default.Radio, "Эвакуация")
                }

                Spacer(modifier = Modifier.height(2.dp))

                Button(
                    onClick = onContinue,
                    enabled = hasSave,
                    modifier = Modifier.fillMaxWidth().height(52.dp).testTag("continue_button")
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("ПРОДОЛЖИТЬ", fontWeight = FontWeight.Bold)
                        if (hasSave && savedPreview != null) {
                            Text(
                                "День ${savedPreview.dayNumber} · HP ${savedPreview.hpPercent}%",
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    }
                }

                OutlinedButton(
                    onClick = { if (hasSave) confirmOverwrite = true else onNewGame() },
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("new_game_button")
                ) {
                    Text("НОВАЯ ИГРА", color = TextPrimary, fontWeight = FontWeight.Bold)
                }

                OutlinedButton(
                    onClick = onArena5v5,
                    colors = ButtonDefaults.outlinedButtonColors(containerColor = BiohazardGreen.copy(alpha = 0.14f)),
                    border = androidx.compose.foundation.BorderStroke(1.2.dp, BiohazardGreen.copy(alpha = 0.78f)),
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("arena_5v5_button")
                ) {
                    Icon(Icons.Default.Vaccines, contentDescription = null, tint = BiohazardGreen, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("ЗАРАЖЕНИЕ 5v5 · БОТЫ", color = BiohazardGreen, fontWeight = FontWeight.ExtraBold)
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = onLeaderboard,
                        modifier = Modifier.weight(1f).height(48.dp).testTag("leaderboard_button")
                    ) {
                        Text("РЕКОРДЫ", color = EmberAmberLight)
                    }
                    OutlinedButton(
                        onClick = onSettings,
                        modifier = Modifier.weight(1f).height(48.dp).testTag("menu_settings_button")
                    ) {
                        Text("НАСТРОЙКИ", color = TextSecondary)
                    }
                }

                // Генератор мрачного саундтрека прямо в меню
                OutlinedButton(
                    onClick = onRegenerateMusic,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("menu_regenerate_music_button")
                ) {
                    Icon(Icons.Default.MusicNote, contentDescription = null, tint = EmberAmberLight, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Саундтрек: $musicMotifName · Сменить", style = MaterialTheme.typography.labelSmall, color = TextPrimary)
                }
            }

            // Правая колонка: карточка выжившего с пиксель-арт иконками + Лучший забег
            Column(
                modifier = Modifier.width(316.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(BunkerSlate.copy(alpha = 0.88f))
                        .border(1.2.dp, EmberAmber.copy(alpha = 0.65f), RoundedCornerShape(14.dp))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("ПЕРСОНАЖ ВЫЖИВШЕГО", style = MaterialTheme.typography.labelMedium, color = EmberAmberLight)
                        Text("3/4 ПИКСЕЛЬ", style = MaterialTheme.typography.labelSmall, fontSize = 9.sp, color = BiohazardGreen)
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(92.dp, 86.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(AshBlack.copy(alpha = 0.78f))
                                .border(1.dp, BorderOlive, RoundedCornerShape(10.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Canvas(modifier = Modifier.fillMaxSize()) {
                                val cx = size.width * 0.5f
                                val cy = size.height * 0.76f
                                scale(scaleX = 1.65f, scaleY = 1.65f, pivot = Offset(cx, cy)) {
                                    drawSurvivorCharacter3Quarter(
                                        x = cx,
                                        y = cy,
                                        aimAngle = sin(frameTick * 0.025f) * 0.25f,
                                        facingLeft = false,
                                        walkPhase = frameTick * 0.1f,
                                        isMoving = false,
                                        isCrouching = false,
                                        isDodging = false,
                                        hitFlashTimer = 0f,
                                        recoilOffset = 0f,
                                        muzzleFlashTimer = 0f,
                                        gender = appearance.gender,
                                        appearance = appearance,
                                        backpackLevel = 2,
                                        armorTier = ArmorTier.LIGHT,
                                        helmetTier = HelmetTier.NONE,
                                        hasLegacyArmor = true,
                                        isFlashlightOn = true,
                                        battery = 90f,
                                        equippedItem = ItemId.PISTOL,
                                        tick = frameTick,
                                        muzzleStarPath = previewMuzzlePath
                                    )
                                }
                            }
                        }

                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                FilterChip(
                                    selected = selectedGender == SurvivorGender.BOY,
                                    onClick = { onSelectGender(SurvivorGender.BOY) },
                                    label = { Text("Парень", style = MaterialTheme.typography.labelSmall) },
                                    modifier = Modifier.weight(1f).testTag("gender_boy_chip")
                                )
                                FilterChip(
                                    selected = selectedGender == SurvivorGender.GIRL,
                                    onClick = { onSelectGender(SurvivorGender.GIRL) },
                                    label = { Text("Девушка", style = MaterialTheme.typography.labelSmall) },
                                    modifier = Modifier.weight(1f).testTag("gender_girl_chip")
                                )
                            }
                            Text(
                                text = selectedGender.subtitle,
                                style = MaterialTheme.typography.labelSmall,
                                color = TextSecondary
                            )
                            // Полоска пиксель-иконок стартового и нового оружия
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                MenuPixelIconChip(sprites, ItemId.PISTOL)
                                MenuPixelIconChip(sprites, ItemId.KATANA)
                                MenuPixelIconChip(sprites, ItemId.BACKPACK_TRAVEL)
                                MenuPixelIconChip(sprites, ItemId.BODY_ARMOR)
                            }
                        }
                    }
                }

                if (bestRun != null) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(BunkerSlate.copy(alpha = 0.86f))
                            .border(1.dp, EmberAmber.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text("ЛУЧШИЙ ЗАБЕГ", style = MaterialTheme.typography.labelMedium, color = EmberAmberLight)
                        Text(
                            text = if (bestRun.evacuated) "ЭВАКУИРОВАН" else bestRun.causeOfDeath,
                            style = MaterialTheme.typography.titleSmall,
                            color = if (bestRun.evacuated) BiohazardGreen else TextPrimary
                        )
                        HorizontalDivider(color = BorderOlive)
                        Text(
                            "Дней: ${bestRun.daysSurvived} · Зомби: ${bestRun.zombiesKilled} · ${bestRun.distanceMeters.toInt()} м",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                    }
                }
            }
        }
    }

    if (confirmOverwrite) {
        AlertDialog(
            onDismissRequest = { confirmOverwrite = false },
            containerColor = BunkerSlate,
            title = { Text("Начать заново?", color = EmberAmberLight) },
            text = { Text("Текущее сохранение (День ${savedPreview?.dayNumber ?: 1}) будет перезаписано.", color = TextPrimary) },
            confirmButton = {
                Button(onClick = {
                    confirmOverwrite = false
                    onNewGame()
                }) { Text("ПЕРЕЗАПИСАТЬ") }
            },
            dismissButton = {
                TextButton(onClick = { confirmOverwrite = false }) { Text("ОТМЕНА", color = TextSecondary) }
            }
        )
    }
}

@Composable
fun GameOverScreen(
    stats: RunStats,
    isNewRecord: Boolean,
    onRestart: () -> Unit,
    onMainMenu: () -> Unit
) {
    EndRunSummaryLayout(
        title = "ВЫ ПОГИБЛИ",
        titleColor = BloodCrimson,
        subtitle = stats.causeOfDeath,
        badgeText = if (isNewRecord) "НОВЫЙ РЕКОРД" else null,
        badgeColor = EmberAmberLight,
        stats = stats,
        primaryLabel = "НАЧАТЬ ЗАНОВО",
        onPrimary = onRestart,
        secondaryLabel = "В ГЛАВНОЕ МЕНЮ",
        onSecondary = onMainMenu
    )
}

@Composable
fun VictoryScreen(
    stats: RunStats,
    onContinueEndless: () -> Unit,
    onMainMenu: () -> Unit
) {
    EndRunSummaryLayout(
        title = "ЭВАКУАЦИЯ УСПЕШНА",
        titleColor = BiohazardGreen,
        subtitle = "Вертолёт вывез вас из зоны заражения",
        badgeText = "ЭВАКУИРОВАН",
        badgeColor = BiohazardGreen,
        stats = stats,
        primaryLabel = "ОСТАТЬСЯ В ЗОНЕ (БЕСКОНЕЧНЫЙ РЕЖИМ)",
        onPrimary = onContinueEndless,
        secondaryLabel = "В ГЛАВНОЕ МЕНЮ",
        onSecondary = onMainMenu
    )
}

@Composable
private fun EndRunSummaryLayout(
    title: String,
    titleColor: Color,
    subtitle: String,
    badgeText: String?,
    badgeColor: Color,
    stats: RunStats,
    primaryLabel: String,
    onPrimary: () -> Unit,
    secondaryLabel: String,
    onSecondary: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(AshBlack.copy(alpha = 0.94f))
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(20.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 520.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(BunkerSlate)
                .border(2.dp, titleColor.copy(alpha = 0.75f), RoundedCornerShape(16.dp))
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (badgeText != null) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(badgeColor.copy(alpha = 0.22f))
                        .border(1.dp, badgeColor, RoundedCornerShape(6.dp))
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text(badgeText, style = MaterialTheme.typography.labelMedium, color = badgeColor)
                }
            }
            Text(title, style = MaterialTheme.typography.displaySmall, color = titleColor)
            Text(subtitle, style = MaterialTheme.typography.titleMedium, color = TextPrimary)

            // Двухколоночная сетка статистики забега
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    StatRow("Дней прожито", "${stats.daysSurvived}")
                    StatRow("Убито зомби", "${stats.zombiesKilled}")
                    StatRow("Пройдено метров", "${stats.distanceMeters.toInt()} м")
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    StatRow("Обыскано контейнеров", "${stats.containersLooted}")
                    StatRow("Скрафчено предметов", "${stats.itemsCrafted}")
                }
            }

            Spacer(modifier = Modifier.height(4.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = onPrimary,
                    modifier = Modifier.weight(1f).height(48.dp).testTag("end_primary_button")
                ) {
                    Text(primaryLabel, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                }
                OutlinedButton(
                    onClick = onSecondary,
                    modifier = Modifier.weight(1f).height(48.dp).testTag("end_menu_button")
                ) {
                    Text(secondaryLabel, style = MaterialTheme.typography.labelMedium, color = TextPrimary)
                }
            }
        }
    }
}

@Composable
private fun MenuFeatureBadge(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(BunkerSlate.copy(alpha = 0.85f))
            .border(1.dp, BorderOlive, RoundedCornerShape(6.dp))
            .padding(horizontal = 7.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Icon(icon, contentDescription = null, tint = EmberAmberLight, modifier = Modifier.size(13.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, fontSize = 10.sp, color = TextPrimary)
    }
}

@Composable
private fun MenuPixelIconChip(sprites: SpriteCache, item: ItemId) {
    Box(
        modifier = Modifier
            .size(30.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(AshBlack.copy(alpha = 0.82f))
            .border(1.dp, BorderOlive, RoundedCornerShape(6.dp)),
        contentAlignment = Alignment.Center
    ) {
        Image(
            bitmap = sprites.getItemIcon(item),
            contentDescription = item.displayName,
            filterQuality = FilterQuality.None,
            modifier = Modifier.size(22.dp)
        )
    }
}


@Composable
private fun StatRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(6.dp))
            .background(BunkerSurface)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = TextSecondary)
        Text(value, style = MaterialTheme.typography.labelMedium, color = EmberAmberLight)
    }
}

@Composable
fun LeaderboardScreen(
    entries: List<LeaderboardEntry>,
    onBack: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(AshBlack)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(20.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 780.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(BunkerSlate)
                .border(1.5.dp, BorderOlive, RoundedCornerShape(14.dp))
                .padding(16.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                IconButton(onClick = onBack, modifier = Modifier.size(48.dp).testTag("leaderboard_back_button")) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Назад", tint = TextPrimary)
                }
                Text("ТАБЛИЦА РЕКОРДОВ (ТОП-10)", style = MaterialTheme.typography.titleLarge, color = EmberAmberLight)
            }
            Spacer(modifier = Modifier.height(8.dp))

            if (entries.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("Завершённых забегов пока нет", color = TextSecondary)
                }
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    itemsIndexed(entries, key = { _, e -> e.id }) { idx, e ->
                        val isTop = idx == 0
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (isTop) Color(0xFF2B2516) else BunkerSurface)
                                .border(1.dp, if (isTop) EmberAmberLight else BorderOlive, RoundedCornerShape(8.dp))
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "#${idx + 1}",
                                style = MaterialTheme.typography.titleMedium,
                                color = if (isTop) EmberAmberLight else TextSecondary,
                                modifier = Modifier.width(34.dp)
                            )
                            Text(e.dateText, style = MaterialTheme.typography.labelSmall, color = TextSecondary, modifier = Modifier.width(64.dp))
                            Text("${e.daysSurvived} дн.", style = MaterialTheme.typography.labelMedium, color = TextPrimary, modifier = Modifier.width(56.dp))
                            Text("${e.zombiesKilled} уб.", style = MaterialTheme.typography.labelMedium, color = TextPrimary, modifier = Modifier.width(64.dp))
                            Text("${e.distanceMeters.toInt()} м", style = MaterialTheme.typography.labelMedium, color = TextSecondary, modifier = Modifier.width(68.dp))
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(if (e.evacuated) BiohazardGreen.copy(alpha = 0.2f) else BloodCrimson.copy(alpha = 0.2f))
                                    .padding(horizontal = 8.dp, vertical = 3.dp)
                            ) {
                                Text(
                                    text = if (e.evacuated) "ЭВАКУИРОВАН" else e.causeOfDeath,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (e.evacuated) BiohazardGreen else TextPrimary
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
