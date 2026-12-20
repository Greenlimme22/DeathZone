package com.example.game.ui

import android.graphics.Paint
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
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.example.game.data.*
import com.example.game.engine.GameEngine
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

// Предвыделенные цвета и фильтры для 0-аллокаций в onDraw (объёмный 3/4 вид + Nano Banana спрайты)
private val HitFlashColorFilter = ColorFilter.tint(Color(0xD8FFFFFF), BlendMode.SrcAtop)

private val SkinColors = AppearancePalette.skinToneHex.map { Color(it) }
private val HairColors = AppearancePalette.hairColorHex.map { Color(it) }
private val EyeColors = AppearancePalette.eyeColorHex.map { Color(it) }
private val JacketColors = AppearancePalette.jacketColorHex.map { Color(it) }
private val JacketDarkColors = AppearancePalette.jacketColorHex.map { hex ->
    val c = Color(hex)
    Color(red = c.red * 0.72f, green = c.green * 0.72f, blue = c.blue * 0.72f, alpha = 1f)
}
private val ColorStubbleOverlay = Color(0x661C1E20)

private val ColorOutline = Color(0xFF121512)
private val ColorShadow = Color(0x66000000)
private val ColorBoots = Color(0xFF1A1E1C)
private val ColorPants = Color(0xFF2B322E)
private val ColorSkin = Color(0xFFB58E74)
private val ColorPack1 = Color(0xFF5A4939)
private val ColorPack2 = Color(0xFF425444)
private val ColorPack3 = Color(0xFF344536)
private val ColorBedroll = Color(0xFF706348)
private val ColorArmorLight = Color(0xFF3A4A3E)
private val ColorArmorMil = Color(0xFF232B27)
private val ColorHelmet = Color(0xFF28302C)
private val ColorHelmetHighlight = Color(0xFF414E47)
private val ColorBeanie = Color(0xFF574A3D)
private val ColorCap = Color(0xFF384752)
private val ColorMotoHelmet = Color(0xFF30383F)
private val ColorVisor = Color(0xFFE8922D)
private val ColorMetal = Color(0xFFB5BEB8)
private val ColorDarkMetal = Color(0xFF3A4045)
private val ColorWood = Color(0xFF6B4C35)
private val ColorMuzzleOuter = Color(0xDDFF9E2C)
private val ColorMuzzleCore = Color(0xFFFFF3B0)
private val ColorHeliBody = Color(0xFF38453C)
private val ColorHeliDark = Color(0xFF242D27)
private val ColorHeliCockpit = Color(0xFF5B8FA6)
private val ColorHeliBlade = Color(0x99CFD9D3)
private val ColorTowerSteel = Color(0xFF5A6360)
private val ColorScorchGround = Color(0x99121010)
private val ColorBurnFlameOuter = Color(0xDDFF6D1F)
private val ColorBurnFlameInner = Color(0xEEFFE082)
private val ColorHeadlightGlow = Color(0x66FFF4A3)
private val ColorTaillightGlow = Color(0x48FF3B3B)
private val ColorSmokeGrey = Color(0x996B7075)
private val ColorSmokeBlack = Color(0xBB1C1E20)
private val ColorBarBg = Color(0xBB0A0C0B)
private val ColorHpGreen = Color(0xFF6BCB5B)
private val ColorFuelAmber = Color(0xFFE8922D)
private val ColorBurnRed = Color(0xFFE53935)

private val ColorScreamer = Color(0xFFB59842)
private val ColorScreamerCloth = Color(0xFF594D30)

/**
 * Отрисовка выжившего в полный рост в перспективе 3/4.
 * Ноги стоят на координате (p.x, p.y) для точной Y-сортировки с препятствиями.
 */
fun DrawScope.drawStylizedPlayer(
    engine: GameEngine,
    muzzleStarPath: Path,
    tick: Long = 0L
) {
    val p = engine.survivor
    if (p.drivingVehicleId != null) return

    // Волна шума на плоскости земли
    if (engine.noiseRippleTimer > 0f) {
        val progress = 1f - (engine.noiseRippleTimer / 0.45f)
        drawOval(
            color = ColorVisor.copy(alpha = (1f - progress) * 0.45f),
            topLeft = Offset(p.x - engine.lastEmittedNoise * progress, p.y - engine.lastEmittedNoise * progress * 0.72f),
            size = Size(engine.lastEmittedNoise * progress * 2f, engine.lastEmittedNoise * progress * 1.44f),
            style = Stroke(width = 2.2f)
        )
    } else if (p.currentNoiseRadius > 28f) {
        drawOval(
            color = Color(0x22DCE3DB),
            topLeft = Offset(p.x - p.currentNoiseRadius, p.y - p.currentNoiseRadius * 0.72f),
            size = Size(p.currentNoiseRadius * 2f, p.currentNoiseRadius * 1.44f),
            style = Stroke(width = 1.2f)
        )
    }

    // Полумесяц взмаха ближнего боя
    if (p.meleeSwingVisualTimer > 0f) {
        val tNorm = (p.meleeSwingVisualTimer / 0.18f).coerceIn(0f, 1f)
        val eqItem = engine.activeEquippedSlot()?.item
        val reach = (eqItem?.range ?: 62f) * 0.92f
        val arcBase = when (eqItem) {
            ItemId.KATANA -> Color(0xFF90E0EF)
            ItemId.MACHETE -> Color(0xFFE0D2C0)
            ItemId.CROWBAR -> Color(0xFFE5594B)
            ItemId.AXE -> Color(0xFFE8922D)
            ItemId.BAT -> Color(0xFFD9B24C)
            else -> Color(0xFFDCE6E0)
        }
        val sweepDeg = if (eqItem == ItemId.KATANA) 136f else 112f
        val startDeg = Math.toDegrees(p.aimAngle.toDouble()).toFloat() - sweepDeg / 2f
        val pivotY = p.y - 18f

        drawArc(
            color = arcBase.copy(alpha = 0.35f * tNorm),
            startAngle = startDeg,
            sweepAngle = sweepDeg,
            useCenter = false,
            topLeft = Offset(p.x - reach, pivotY - reach),
            size = Size(reach * 2f, reach * 2f),
            style = Stroke(width = if (eqItem == ItemId.KATANA) 18f else 14f, cap = StrokeCap.Round)
        )
        drawArc(
            color = arcBase.copy(alpha = 0.90f * tNorm),
            startAngle = startDeg + 8f,
            sweepAngle = sweepDeg - 16f,
            useCenter = false,
            topLeft = Offset(p.x - reach * 0.95f, pivotY - reach * 0.95f),
            size = Size(reach * 1.9f, reach * 1.9f),
            style = Stroke(width = if (eqItem == ItemId.AXE || eqItem == ItemId.KATANA) 7f else 4.5f, cap = StrokeCap.Round)
        )
    }

    // Послесвечение при перекате
    if (p.isDodging) {
        drawOval(
            color = Color(0x4468B872),
            topLeft = Offset(p.x - p.dodgeDirX * 16f - 14f, p.y - p.dodgeDirY * 14f - 22f),
            size = Size(28f, 36f)
        )
    }

    drawSurvivorCharacter3Quarter(
        x = p.x,
        y = p.y,
        aimAngle = p.aimAngle,
        facingLeft = p.facingLeft,
        walkPhase = p.walkPhase,
        isMoving = p.isMoving,
        isCrouching = p.isCrouching,
        isDodging = p.isDodging,
        hitFlashTimer = p.hitFlashTimer,
        recoilOffset = p.recoilOffset,
        muzzleFlashTimer = p.muzzleFlashTimer,
        gender = p.gender,
        appearance = p.appearance,
        backpackLevel = p.backpackLevel,
        armorTier = p.armorTier,
        helmetTier = p.helmetTier,
        hasLegacyArmor = p.hasArmor,
        isFlashlightOn = p.isFlashlightOn,
        battery = p.battery,
        equippedItem = engine.activeEquippedSlot()?.item,
        tick = tick,
        muzzleStarPath = muzzleStarPath
    )
}

/**
 * Переиспользуемый 3/4 пиксель-арт персонаж (используется в игре, меню и редакторе персонажа).
 * Честно зеркалируется по facingLeft через scale(scaleX = -1f), поддерживает полную кастомизацию и экипировку PUBG.
 */
fun DrawScope.drawSurvivorCharacter3Quarter(
    x: Float,
    y: Float,
    aimAngle: Float,
    walkPhase: Float,
    isMoving: Boolean,
    isCrouching: Boolean,
    isDodging: Boolean,
    hitFlashTimer: Float,
    recoilOffset: Float,
    muzzleFlashTimer: Float,
    gender: SurvivorGender,
    backpackLevel: Int,
    armorTier: ArmorTier,
    helmetTier: HelmetTier,
    hasLegacyArmor: Boolean,
    isFlashlightOn: Boolean,
    battery: Float,
    equippedItem: ItemId?,
    tick: Long,
    muzzleStarPath: Path,
    facingLeft: Boolean = cos(aimAngle) < 0f,
    appearance: CharacterAppearance = CharacterAppearance(gender = gender)
) {
    // Мягкая овальная тень под ногами
    drawOval(
        color = ColorShadow,
        topLeft = Offset(x - 14f, y - 5f),
        size = Size(28f, 12f)
    )

    val effectiveGender = appearance.gender
    val skinCol = SkinColors[appearance.skinToneIndex.coerceIn(0, SkinColors.lastIndex)]
    val hairCol = HairColors[appearance.hairColorIndex.coerceIn(0, HairColors.lastIndex)]
    val eyeCol = EyeColors[appearance.eyeColorIndex.coerceIn(0, EyeColors.lastIndex)]
    val baseJacket = JacketColors[appearance.jacketColorIndex.coerceIn(0, JacketColors.lastIndex)]
    val hoodColor = JacketDarkColors[appearance.jacketColorIndex.coerceIn(0, JacketDarkColors.lastIndex)]

    val stride = if (isMoving) sin(walkPhase) * 6f else 0f
    val bob = if (isMoving) abs(cos(walkPhase)) * 2.5f else 0f
    val breath = sin(tick * 0.08f) * 1.1f
    val crouchSquash = if (isCrouching) 0.78f else 1f
    val feetY = y
    val hipY = feetY - 14f * crouchSquash - bob
    val shoulderY = hipY - 17f * crouchSquash - breath
    val headY = shoulderY - 9f

    val jacketColor = when {
        hitFlashTimer > 0f -> Color(0xFFD94141)
        isDodging -> Color(0xFF68B872)
        isCrouching -> baseJacket.copy(
            red = (baseJacket.red * 0.76f).coerceIn(0f, 1f),
            green = (baseJacket.green * 0.76f).coerceIn(0f, 1f),
            blue = (baseJacket.blue * 0.76f).coerceIn(0f, 1f)
        )
        else -> baseJacket
    }

    // Тело персонажа рисуется канонично смотрящим ВПРАВО (+X) и честно зеркалируется при facingLeft
    val bodyScaleX = if (facingLeft) -1f else 1f
    scale(scaleX = bodyScaleX, scaleY = 1f, pivot = Offset(x, y)) {
        // Ноги в шаге + ботинки
        val leftFootX = x - 4.5f + stride
        val rightFootX = x + 4.5f - stride
        drawLine(ColorOutline, Offset(x - 4f, hipY), Offset(leftFootX, feetY - 2f), 7f, StrokeCap.Round)
        drawLine(ColorPants, Offset(x - 4f, hipY), Offset(leftFootX, feetY - 2f), 4.5f, StrokeCap.Round)
        drawRoundRect(ColorBoots, Offset(leftFootX - 4f, feetY - 4f), Size(8f, 5f), CornerRadius(2f))

        drawLine(ColorOutline, Offset(x + 4f, hipY), Offset(rightFootX, feetY - 1f), 7f, StrokeCap.Round)
        drawLine(ColorPants, Offset(x + 4f, hipY), Offset(rightFootX, feetY - 1f), 4.5f, StrokeCap.Round)
        drawRoundRect(ColorBoots, Offset(rightFootX - 4f, feetY - 3f), Size(8f, 5f), CornerRadius(2f))

        // Рюкзак за спиной (уровни 1, 2, 3, 4)
        val packColor = when (backpackLevel) {
            1 -> ColorPack1
            2 -> Color(0xFF6B5338)
            3 -> ColorPack2
            else -> ColorPack3
        }
        val packW = 8f + backpackLevel.coerceIn(1, 4) * 1.8f
        val packH = 16f + backpackLevel.coerceIn(1, 4) * 1.3f
        val packX = x - 8f - packW
        drawRoundRect(packColor, Offset(packX, shoulderY + 1f), Size(packW, packH), CornerRadius(3f))
        drawRoundRect(ColorOutline, Offset(packX, shoulderY + 1f), Size(packW, packH), CornerRadius(3f), style = Stroke(1.5f))
        if (backpackLevel >= 2) {
            drawRect(Color(0xFF282D28), Offset(packX + 1.5f, shoulderY + 7f), Size(packW - 3f, 3f))
        }
        if (backpackLevel >= 4) {
            drawRoundRect(ColorBedroll, Offset(packX + 1f, shoulderY - 3.5f), Size(packW - 2f, 4.5f), CornerRadius(2f))
        }

        // Куртка / Парка (торс) + Капюшон у девушки
        val torsoW = if (effectiveGender == SurvivorGender.GIRL) 18.5f else 20.5f
        val torsoH = 19f * crouchSquash
        if (effectiveGender == SurvivorGender.GIRL) {
            val hoodX = x - 11f
            drawRoundRect(hoodColor, Offset(hoodX, shoulderY - 3f), Size(10f, 8f), CornerRadius(4f))
            drawRoundRect(ColorOutline, Offset(hoodX, shoulderY - 3f), Size(10f, 8f), CornerRadius(4f), style = Stroke(1.2f))
        }
        drawRoundRect(jacketColor, Offset(x - torsoW / 2f, shoulderY), Size(torsoW, torsoH), CornerRadius(6f))
        drawRoundRect(ColorOutline, Offset(x - torsoW / 2f, shoulderY), Size(torsoW, torsoH), CornerRadius(6f), style = Stroke(1.5f))

        // Молния спереди
        drawLine(Color(0xFF1F2422), Offset(x + 2f, shoulderY + 2f), Offset(x + 2f, shoulderY + torsoH - 2f), 1.4f)

        // Бронежилеты (PUBG-уровни)
        val effectiveArmor = when {
            armorTier != ArmorTier.NONE -> armorTier
            hasLegacyArmor -> ArmorTier.LIGHT
            else -> ArmorTier.NONE
        }
        when (effectiveArmor) {
            ArmorTier.LIGHT -> {
                drawRoundRect(ColorArmorLight, Offset(x - 7.5f, shoulderY + 2f), Size(15f, torsoH - 4.5f), CornerRadius(4f))
                drawRoundRect(ColorOutline, Offset(x - 7.5f, shoulderY + 2f), Size(15f, torsoH - 4.5f), CornerRadius(4f), style = Stroke(1.2f))
                drawLine(Color(0xFF566B5B), Offset(x - 5f, shoulderY + 6f), Offset(x + 5f, shoulderY + 6f), 1.6f)
            }
            ArmorTier.MILITARY -> {
                drawRoundRect(ColorArmorMil, Offset(x - 8.8f, shoulderY + 1f), Size(17.6f, torsoH - 2.5f), CornerRadius(4f))
                drawRoundRect(ColorOutline, Offset(x - 8.8f, shoulderY + 1f), Size(17.6f, torsoH - 2.5f), CornerRadius(4f), style = Stroke(1.3f))
                drawRect(Color(0xFF39473F), Offset(x - 11f, shoulderY + 1f), Size(4.5f, 6f))
                drawRect(Color(0xFF39473F), Offset(x + 6.5f, shoulderY + 1f), Size(4.5f, 6f))
                drawRect(Color(0xFF4F5E55), Offset(x - 6f, shoulderY + 9f), Size(12f, 4f))
            }
            ArmorTier.NONE -> Unit
        }

        // Хвост волос за головой (при стиле PONYTAIL)
        val headCenterX = x + 1f
        val headCenterY = headY + 1f
        if (helmetTier == HelmetTier.NONE && appearance.hairStyle == HairStyle.PONYTAIL) {
            val tailX = x - 7.5f
            drawOval(hairCol, Offset(tailX - 4f, headY - 1f), Size(8f, 11f))
            drawOval(ColorOutline, Offset(tailX - 4f, headY - 1f), Size(8f, 11f), style = Stroke(1.2f))
        }

        // Голова с выбранным тоном кожи
        drawCircle(skinCol, 8.2f, Offset(headCenterX, headCenterY))
        drawCircle(ColorOutline, 8.2f, Offset(headCenterX, headCenterY), style = Stroke(1.5f))

        // Глаз + борода/щетина/усы
        if (helmetTier != HelmetTier.MOTO_HELMET) {
            drawCircle(eyeCol, 1.9f, Offset(x + 5f, headY + 0.8f))

            when (appearance.beardStyle) {
                BeardStyle.NONE -> Unit
                BeardStyle.STUBBLE -> {
                    drawArc(
                        color = ColorStubbleOverlay,
                        startAngle = 5f,
                        sweepAngle = 125f,
                        useCenter = false,
                        topLeft = Offset(headCenterX - 6.6f, headCenterY - 4f),
                        size = Size(13.2f, 11.2f),
                        style = Stroke(width = 2.6f, cap = StrokeCap.Round)
                    )
                }
                BeardStyle.BEARD -> {
                    drawArc(
                        color = hairCol,
                        startAngle = 0f,
                        sweepAngle = 140f,
                        useCenter = true,
                        topLeft = Offset(headCenterX - 7.2f, headCenterY - 2f),
                        size = Size(15.2f, 11.5f)
                    )
                    drawRoundRect(hairCol, Offset(x + 1.5f, headCenterY + 3.5f), Size(7f, 5.2f), CornerRadius(2.5f))
                }
                BeardStyle.MUSTACHE -> {
                    drawRoundRect(hairCol, Offset(x + 2.2f, headCenterY + 2.2f), Size(6.4f, 2.3f), CornerRadius(1.2f))
                }
            }
        }

        // Причёска или надетый головной убор поверх
        when (helmetTier) {
            HelmetTier.NONE -> {
                when (appearance.hairStyle) {
                    HairStyle.SHORT, HairStyle.PONYTAIL -> {
                        drawArc(
                            color = hairCol,
                            startAngle = 175f,
                            sweepAngle = 190f,
                            useCenter = true,
                            topLeft = Offset(x - 8.4f, headY - 8.6f),
                            size = Size(17.2f, 13.5f)
                        )
                        drawArc(
                            color = ColorOutline,
                            startAngle = 175f,
                            sweepAngle = 190f,
                            useCenter = true,
                            topLeft = Offset(x - 8.4f, headY - 8.6f),
                            size = Size(17.2f, 13.5f),
                            style = Stroke(1.2f)
                        )
                    }
                    HairStyle.BUZZ -> {
                        drawArc(
                            color = hairCol,
                            startAngle = 188f,
                            sweepAngle = 164f,
                            useCenter = true,
                            topLeft = Offset(x - 7.6f, headY - 7.6f),
                            size = Size(16f, 9.5f)
                        )
                    }
                    HairStyle.MOHAWK -> {
                        drawRoundRect(hairCol, Offset(x - 3f, headY - 12.5f), Size(8.5f, 8f), CornerRadius(3f))
                        drawRoundRect(ColorOutline, Offset(x - 3f, headY - 12.5f), Size(8.5f, 8f), CornerRadius(3f), style = Stroke(1.2f))
                    }
                    HairStyle.BOB -> {
                        drawArc(
                            color = hairCol,
                            startAngle = 160f,
                            sweepAngle = 205f,
                            useCenter = true,
                            topLeft = Offset(x - 9f, headY - 9f),
                            size = Size(18f, 15.5f)
                        )
                        drawRoundRect(hairCol, Offset(x - 8.5f, headY - 2f), Size(6.5f, 11f), CornerRadius(3f))
                        drawRoundRect(ColorOutline, Offset(x - 8.5f, headY - 2f), Size(6.5f, 11f), CornerRadius(3f), style = Stroke(1.1f))
                    }
                }
            }
            HelmetTier.BEANIE -> {
                drawArc(
                    color = ColorBeanie,
                    startAngle = 180f,
                    sweepAngle = 180f,
                    useCenter = true,
                    topLeft = Offset(x - 9f, headY - 10f),
                    size = Size(18f, 15f)
                )
                drawRoundRect(Color(0xFF42372C), Offset(x - 9f, headY - 4f), Size(18f, 4f), CornerRadius(2f))
                drawRoundRect(ColorOutline, Offset(x - 9f, headY - 4f), Size(18f, 4f), CornerRadius(2f), style = Stroke(1.2f))
            }
            HelmetTier.CAP -> {
                drawArc(
                    color = ColorCap,
                    startAngle = 180f,
                    sweepAngle = 180f,
                    useCenter = true,
                    topLeft = Offset(x - 9f, headY - 9f),
                    size = Size(18f, 14f)
                )
                drawRoundRect(Color(0xFF28343C), Offset(x + 2f, headY - 3.5f), Size(10f, 3.2f), CornerRadius(1.5f))
                drawRoundRect(ColorOutline, Offset(x + 2f, headY - 3.5f), Size(10f, 3.2f), CornerRadius(1.5f), style = Stroke(1.1f))
            }
            HelmetTier.MOTO_HELMET -> {
                drawCircle(ColorMotoHelmet, 9.6f, Offset(headCenterX, headCenterY - 0.5f))
                drawCircle(ColorOutline, 9.6f, Offset(headCenterX, headCenterY - 0.5f), style = Stroke(1.6f))
                drawRoundRect(ColorVisor, Offset(x + 1f, headY - 2.5f), Size(7.5f, 5.2f), CornerRadius(2.5f))
                drawRoundRect(ColorOutline, Offset(x + 1f, headY - 2.5f), Size(7.5f, 5.2f), CornerRadius(2.5f), style = Stroke(1.1f))
            }
            HelmetTier.MILITARY_HELMET -> {
                drawArc(
                    color = ColorHelmet,
                    startAngle = 180f,
                    sweepAngle = 180f,
                    useCenter = true,
                    topLeft = Offset(x - 10f, headY - 10f),
                    size = Size(20f, 16.5f)
                )
                drawArc(
                    color = ColorOutline,
                    startAngle = 180f,
                    sweepAngle = 180f,
                    useCenter = true,
                    topLeft = Offset(x - 10f, headY - 10f),
                    size = Size(20f, 16.5f),
                    style = Stroke(1.5f)
                )
                drawCircle(ColorHelmetHighlight, 3.4f, Offset(x - 2f, headY - 5f))
            }
        }

        if (isFlashlightOn && battery > 0f) {
            drawCircle(ColorVisor, 2.8f, Offset(x + 7.5f, headY - 2.5f))
        }
    }

    // Руки и оружие, вращающиеся вокруг плеча в направлении прицеливания
    val pivot = Offset(x, shoulderY + 7f)
    val aimDeg = Math.toDegrees(aimAngle.toDouble()).toFloat()
    val aimFacingRight = cos(aimAngle) >= 0f
    val rec = recoilOffset

    rotate(degrees = aimDeg, pivot = pivot) {
        scale(scaleX = 1f, scaleY = if (aimFacingRight) 1f else -1f, pivot = pivot) {
            drawLine(ColorOutline, Offset(pivot.x + 1f, pivot.y + 1f), Offset(pivot.x + 13f - rec * 0.5f, pivot.y + 1f), 6.5f, StrokeCap.Round)
            drawLine(jacketColor, Offset(pivot.x + 1f, pivot.y + 1f), Offset(pivot.x + 12f - rec * 0.5f, pivot.y + 1f), 4.2f, StrokeCap.Round)

            when (equippedItem) {
                ItemId.KNIFE -> {
                    drawLine(ColorOutline, Offset(pivot.x + 10f, pivot.y), Offset(pivot.x + 24f, pivot.y), 5f, StrokeCap.Round)
                    drawLine(ColorMetal, Offset(pivot.x + 10f, pivot.y), Offset(pivot.x + 24f, pivot.y), 3f, StrokeCap.Round)
                }
                ItemId.BAT -> {
                    drawLine(ColorOutline, Offset(pivot.x + 8f, pivot.y + 2f), Offset(pivot.x + 28f, pivot.y - 4f), 6.5f, StrokeCap.Round)
                    drawLine(ColorWood, Offset(pivot.x + 8f, pivot.y + 2f), Offset(pivot.x + 28f, pivot.y - 4f), 4.5f, StrokeCap.Round)
                }
                ItemId.AXE -> {
                    drawLine(ColorWood, Offset(pivot.x + 8f, pivot.y + 2f), Offset(pivot.x + 27f, pivot.y), 4f, StrokeCap.Round)
                    drawRect(ColorMetal, Offset(pivot.x + 22f, pivot.y - 7f), Size(7f, 10f))
                    drawRect(ColorOutline, Offset(pivot.x + 22f, pivot.y - 7f), Size(7f, 10f), style = Stroke(1.4f))
                }
                ItemId.CROWBAR -> {
                    drawLine(ColorOutline, Offset(pivot.x + 8f, pivot.y + 2f), Offset(pivot.x + 27f, pivot.y - 1f), 5.5f, StrokeCap.Round)
                    drawLine(Color(0xFFB71C1C), Offset(pivot.x + 8f, pivot.y + 2f), Offset(pivot.x + 27f, pivot.y - 1f), 3.6f, StrokeCap.Round)
                    drawLine(ColorMetal, Offset(pivot.x + 25f, pivot.y - 1f), Offset(pivot.x + 29f, pivot.y - 5f), 3.4f, StrokeCap.Round)
                }
                ItemId.MACHETE -> {
                    drawLine(ColorDarkMetal, Offset(pivot.x + 8f, pivot.y + 1f), Offset(pivot.x + 14f, pivot.y + 1f), 4f, StrokeCap.Round)
                    drawLine(ColorOutline, Offset(pivot.x + 14f, pivot.y + 1f), Offset(pivot.x + 30f, pivot.y - 2f), 6.2f, StrokeCap.Round)
                    drawLine(ColorMetal, Offset(pivot.x + 14f, pivot.y + 1f), Offset(pivot.x + 30f, pivot.y - 2f), 4.2f, StrokeCap.Round)
                }
                ItemId.KATANA -> {
                    drawLine(Color(0xFF1A237E), Offset(pivot.x + 7f, pivot.y + 1f), Offset(pivot.x + 13f, pivot.y + 1f), 4f, StrokeCap.Round)
                    drawLine(Color(0xFFD9A641), Offset(pivot.x + 13f, pivot.y - 3f), Offset(pivot.x + 13f, pivot.y + 5f), 2.5f)
                    drawLine(ColorOutline, Offset(pivot.x + 14f, pivot.y + 1f), Offset(pivot.x + 39f, pivot.y - 4f), 4.5f, StrokeCap.Round)
                    drawLine(Color(0xFFE0F7FA), Offset(pivot.x + 14f, pivot.y + 1f), Offset(pivot.x + 39f, pivot.y - 4f), 2.7f, StrokeCap.Round)
                }
                ItemId.PISTOL -> {
                    drawLine(ColorOutline, Offset(pivot.x + 11f - rec, pivot.y - 1f), Offset(pivot.x + 24f - rec, pivot.y - 1f), 6f, StrokeCap.Round)
                    drawLine(ColorDarkMetal, Offset(pivot.x + 11f - rec, pivot.y - 1f), Offset(pivot.x + 24f - rec, pivot.y - 1f), 4f, StrokeCap.Round)
                }
                ItemId.SMG -> {
                    drawLine(ColorOutline, Offset(pivot.x + 8f - rec, pivot.y), Offset(pivot.x + 29f - rec, pivot.y), 6.2f, StrokeCap.Round)
                    drawLine(ColorDarkMetal, Offset(pivot.x + 8f - rec, pivot.y), Offset(pivot.x + 29f - rec, pivot.y), 4.2f, StrokeCap.Round)
                    drawLine(ColorMetal, Offset(pivot.x + 18f - rec, pivot.y + 2f), Offset(pivot.x + 20f - rec, pivot.y + 10f), 3f)
                }
                ItemId.CROSSBOW -> {
                    drawLine(ColorWood, Offset(pivot.x + 6f - rec, pivot.y), Offset(pivot.x + 28f - rec, pivot.y), 4.5f, StrokeCap.Round)
                    drawLine(ColorDarkMetal, Offset(pivot.x + 24f - rec, pivot.y - 12f), Offset(pivot.x + 24f - rec, pivot.y + 12f), 3f, StrokeCap.Round)
                    drawLine(ColorMetal, Offset(pivot.x + 14f - rec, pivot.y), Offset(pivot.x + 31f - rec, pivot.y), 1.8f)
                }
                ItemId.SHOTGUN -> {
                    drawLine(ColorWood, Offset(pivot.x + 5f - rec, pivot.y), Offset(pivot.x + 16f - rec, pivot.y), 5.5f, StrokeCap.Round)
                    drawLine(ColorDarkMetal, Offset(pivot.x + 15f - rec, pivot.y), Offset(pivot.x + 33f - rec, pivot.y), 4.5f, StrokeCap.Round)
                }
                ItemId.RIFLE -> {
                    drawLine(ColorDarkMetal, Offset(pivot.x + 5f - rec, pivot.y), Offset(pivot.x + 36f - rec, pivot.y), 4.5f, StrokeCap.Round)
                    drawLine(ColorMetal, Offset(pivot.x + 18f - rec, pivot.y + 2f), Offset(pivot.x + 21f - rec, pivot.y + 8f), 3f)
                }
                ItemId.SNIPER -> {
                    drawLine(Color(0xFF2E3B32), Offset(pivot.x + 4f - rec, pivot.y), Offset(pivot.x + 43f - rec, pivot.y), 4.8f, StrokeCap.Round)
                    drawRect(ColorDarkMetal, Offset(pivot.x + 14f - rec, pivot.y - 5.5f), Size(11f, 3.2f))
                }
                ItemId.MOLOTOV -> {
                    drawCircle(Color(0xFF476E3B), 5f, Offset(pivot.x + 15f, pivot.y))
                    drawCircle(ColorVisor, 2.5f, Offset(pivot.x + 18f, pivot.y - 2f))
                }
                else -> Unit
            }

            if (muzzleFlashTimer > 0f) {
                val mx = pivot.x + 35f - rec * 0.5f
                val my = pivot.y - 1f
                muzzleStarPath.reset()
                for (i in 0 until 10) {
                    val angle = i * (Math.PI / 5.0)
                    val r = if (i % 2 == 0) 14f else 4.5f
                    val sx = mx + (cos(angle) * r).toFloat()
                    val sy = my + (sin(angle) * r).toFloat()
                    if (i == 0) muzzleStarPath.moveTo(sx, sy) else muzzleStarPath.lineTo(sx, sy)
                }
                muzzleStarPath.close()
                drawPath(muzzleStarPath, color = ColorMuzzleOuter)
                drawCircle(ColorMuzzleCore, 4.2f, Offset(mx, my))
            }
        }
    }
}

/**
 * Отрисовка одного зомби в 3/4 полный рост:
 * WALKER, RUNNER и BRUTE используют пиксель-арт спрайты Nano Banana с FilterQuality.None,
 * SCREAMER рендерится процедурно с волнами крика.
 */
fun DrawScope.drawSingleZombie3Quarter(z: ZombieEntity, sprites: SpriteCache, tick: Long = 0L) {
    val arch = z.archetype
    val isFlashing = z.hitFlashTimer > 0f
    val facingRight = cos(z.facingAngle) >= 0f
    val dirSign = if (facingRight) 1f else -1f
    val bob = abs(cos(z.walkPhase)) * 2.2f
    val breath = sin(tick * 0.07f + z.id * 1.1f) * 1.0f

    if (z.aiState == ZombieAiState.SHRIEK) {
        drawOval(Color(0x88E8922D), Offset(z.x - arch.radius - 24f, z.y - 26f), Size((arch.radius + 24f) * 2f, 40f), style = Stroke(3f))
        drawOval(Color(0x44E8922D), Offset(z.x - arch.radius - 46f, z.y - 38f), Size((arch.radius + 46f) * 2f, 56f), style = Stroke(2f))
    }

    val shadowW = if (arch == ZombieArchetype.BRUTE) 38f else 25f
    drawOval(
        color = ColorShadow,
        topLeft = Offset(z.x - shadowW / 2f, z.y - 5f),
        size = Size(shadowW, 11f)
    )

    if (arch != ZombieArchetype.SCREAMER) {
        val sprite = when (arch) {
            ZombieArchetype.WALKER -> sprites.zombieWalker
            ZombieArchetype.RUNNER -> sprites.zombieRunner
            ZombieArchetype.BRUTE -> sprites.zombieTank
            ZombieArchetype.SCREAMER -> sprites.zombieWalker
        }
        val sprW = when (arch) {
            ZombieArchetype.BRUTE -> 76
            ZombieArchetype.RUNNER -> 50
            else -> 52
        }
        val sprH = when (arch) {
            ZombieArchetype.BRUTE -> 78
            ZombieArchetype.RUNNER -> 52
            else -> 54
        }
        val tiltDeg = when (arch) {
            ZombieArchetype.RUNNER -> 8f
            ZombieArchetype.WALKER -> sin(z.walkPhase) * 3.5f
            else -> sin(z.walkPhase) * 2.0f
        }
        val barY = z.y - sprH - 5f

        scale(scaleX = if (facingRight) 1f else -1f, scaleY = 1f, pivot = Offset(z.x, z.y)) {
            rotate(degrees = tiltDeg, pivot = Offset(z.x, z.y)) {
                drawImage(
                    image = sprite,
                    dstOffset = IntOffset((z.x - sprW * 0.5f).toInt(), (z.y - sprH + 4f - bob - breath * 0.4f).toInt()),
                    dstSize = IntSize(sprW, sprH),
                    colorFilter = if (isFlashing) HitFlashColorFilter else null,
                    filterQuality = FilterQuality.None
                )
            }
        }

        if (z.hp < z.maxHp) {
            val bw = if (arch == ZombieArchetype.BRUTE) 42f else 28f
            val ratio = (z.hp / z.maxHp).coerceIn(0f, 1f)
            drawRect(Color(0xAA0A0C0B), Offset(z.x - bw / 2f, barY), Size(bw, 4.5f))
            drawRect(Color(0xFFA62626), Offset(z.x - bw / 2f, barY), Size(bw * ratio, 4.5f))
        }
        return
    }

    // Крикун (процедурная отрисовка с характерной пастью)
    val stride = sin(z.walkPhase) * 4.5f
    val skinColor = if (isFlashing) Color.White else ColorScreamer
    val clothColor = if (isFlashing) Color.White else ColorScreamerCloth
    val legH = 15.5f
    val torsoH = 21f
    val headR = 8f
    val feetY = z.y
    val hipY = feetY - legH - bob
    val shoulderY = hipY - torsoH - breath
    val headY = shoulderY - headR * 0.85f

    drawLine(ColorOutline, Offset(z.x - 4f, hipY), Offset(z.x - 5f + stride * dirSign, feetY - 1f), 7f, StrokeCap.Round)
    drawLine(clothColor, Offset(z.x - 4f, hipY), Offset(z.x - 5f + stride * dirSign, feetY - 1f), 4.5f, StrokeCap.Round)
    drawLine(ColorOutline, Offset(z.x + 4f, hipY), Offset(z.x + 5f - stride * dirSign, feetY - 1f), 7f, StrokeCap.Round)
    drawLine(clothColor, Offset(z.x + 4f, hipY), Offset(z.x + 5f - stride * dirSign, feetY - 1f), 4.5f, StrokeCap.Round)

    drawLine(ColorOutline, Offset(z.x + dirSign * 2f, shoulderY + 5f), Offset(z.x + dirSign * 15f, shoulderY + 8f - stride * 0.4f), 6.2f, StrokeCap.Round)
    drawLine(skinColor, Offset(z.x + dirSign * 2f, shoulderY + 5f), Offset(z.x + dirSign * 15f, shoulderY + 8f - stride * 0.4f), 4f, StrokeCap.Round)
    drawRoundRect(clothColor, Offset(z.x - 8.5f, shoulderY), Size(17f, torsoH), CornerRadius(7f))
    drawRoundRect(ColorOutline, Offset(z.x - 8.5f, shoulderY), Size(17f, torsoH), CornerRadius(7f), style = Stroke(1.5f))
    if (!isFlashing) {
        drawLine(Color(0xFF3A301C), Offset(z.x - 5f, shoulderY + 4f), Offset(z.x + 5f, shoulderY + 14f), 2f)
    }
    val hx = z.x + dirSign * 1.5f
    drawCircle(skinColor, headR, Offset(hx, headY))
    drawCircle(ColorOutline, headR, Offset(hx, headY), style = Stroke(1.5f))
    if (!isFlashing) {
        val eyeColor = if (z.aiState == ZombieAiState.CHASE || z.aiState == ZombieAiState.ATTACK) Color(0xFFE83838) else Color(0xFFD0D66B)
        drawCircle(eyeColor, 2.0f, Offset(hx + dirSign * (headR * 0.45f), headY - 2f))
        drawOval(Color(0xFF1B0909), Offset(hx + dirSign * 2f - 3f, headY + 1.5f), Size(6f, 6.5f))
    }

    if (z.hp < z.maxHp) {
        val bw = 24f
        val barY = headY - headR - 9f
        val ratio = (z.hp / z.maxHp).coerceIn(0f, 1f)
        drawRect(Color(0xAA0A0C0B), Offset(z.x - bw / 2f, barY), Size(bw, 4.5f))
        drawRect(Color(0xFFA62626), Offset(z.x - bw / 2f, barY), Size(bw * ratio, 4.5f))
    }
}

/**
 * Обломки потерпевшего крушение вертолёта в стартовой зоне (3/4 вид, дым, искры).
 */
fun DrawScope.drawCrashedHelicopterWreck(wx: Float, wy: Float, tick: Long) {
    // Выжженная земля и след падения
    drawOval(Color(0x88151210), Offset(wx - 74f, wy - 20f), Size(148f, 52f))
    drawOval(Color(0x55291E16), Offset(wx - 58f, wy - 12f), Size(116f, 36f))

    // Оторванный хвост
    rotate(degrees = -18f, pivot = Offset(wx - 42f, wy - 6f)) {
        drawRoundRect(ColorHeliDark, Offset(wx - 68f, wy - 12f), Size(38f, 12f), CornerRadius(3f))
        drawRoundRect(ColorOutline, Offset(wx - 68f, wy - 12f), Size(38f, 12f), CornerRadius(3f), style = Stroke(1.5f))
    }

    // Покорёженный фюзеляж (3/4 высота)
    rotate(degrees = 11f, pivot = Offset(wx, wy)) {
        drawRoundRect(ColorHeliBody, Offset(wx - 34f, wy - 30f), Size(72f, 32f), CornerRadius(10f))
        drawRoundRect(ColorHeliDark, Offset(wx - 34f, wy - 12f), Size(72f, 14f), CornerRadius(5f))
        drawRoundRect(ColorOutline, Offset(wx - 34f, wy - 30f), Size(72f, 32f), CornerRadius(10f), style = Stroke(1.8f))
        // Разбитое стекло кабины
        drawRoundRect(Color(0xFF2B414C), Offset(wx + 14f, wy - 25f), Size(20f, 14f), CornerRadius(5f))
        drawLine(Color(0xFF8DB0C2), Offset(wx + 18f, wy - 23f), Offset(wx + 24f, wy - 14f), 1.5f)
        // Погнутая лопасть винта
        drawLine(Color(0xFF545D59), Offset(wx - 36f, wy - 34f), Offset(wx + 22f, wy - 26f), 4f, StrokeCap.Round)
        drawLine(Color(0xFF545D59), Offset(wx + 2f, wy - 44f), Offset(wx + 14f, wy - 14f), 4f, StrokeCap.Round)
    }

    // Тление двигателя + поднимающийся дым
    val flicker = 0.7f + 0.3f * sin(tick * 0.28f)
    drawCircle(Color(0x99FF6E24), 10f * flicker, Offset(wx + 4f, wy - 22f))
    for (i in 0 until 5) {
        val phase = ((tick * 0.025f + i * 0.2f) % 1f)
        val sx = wx + sin(tick * 0.08f + i) * 10f - phase * 18f
        val sy = wy - 28f - phase * 48f
        drawCircle(
            color = Color(0xFF242628).copy(alpha = (1f - phase) * 0.55f),
            radius = 7f + phase * 11f,
            center = Offset(sx, sy)
        )
    }
}

/**
 * Летящий горящий вертолёт для 5-секундного пролога крушения.
 */
fun DrawScope.drawFlyingPrologueHelicopter(hx: Float, hy: Float, rotorAngle: Float, tick: Long) {
    // Тень на земле ниже
    drawOval(Color(0x55000000), Offset(hx - 40f, hy + 46f), Size(84f, 26f))

    // Шлейф чёрного дыма и искр
    for (i in 1..6) {
        val sx = hx - i * 18f
        val sy = hy - 14f - i * 4f + sin(tick * 0.3f + i) * 3f
        drawCircle(Color(0xAA1F2022), 7f + i * 2.2f, Offset(sx, sy))
        if (i <= 3) {
            drawCircle(Color(0xCCFF8822), 4.5f - i * 0.8f, Offset(sx + 4f, sy + 2f))
        }
    }

    rotate(degrees = 12f, pivot = Offset(hx, hy)) {
        // Хвост
        drawRect(ColorHeliBody, Offset(hx - 74f, hy - 14f), Size(46f, 10f))
        drawRect(ColorOutline, Offset(hx - 74f, hy - 14f), Size(46f, 10f), style = Stroke(1.5f))
        // Корпус в 3/4
        drawRoundRect(ColorHeliBody, Offset(hx - 32f, hy - 28f), Size(68f, 34f), CornerRadius(12f))
        drawRoundRect(ColorHeliDark, Offset(hx - 32f, hy - 8f), Size(68f, 14f), CornerRadius(6f))
        drawRoundRect(ColorOutline, Offset(hx - 32f, hy - 28f), Size(68f, 34f), CornerRadius(12f), style = Stroke(1.8f))
        // Кабина
        drawRoundRect(ColorHeliCockpit, Offset(hx + 14f, hy - 22f), Size(18f, 16f), CornerRadius(6f))
        // Огонь в двигателе
        drawCircle(Color(0xDDFF7A1C), 9f, Offset(hx - 14f, hy - 24f))
        drawCircle(Color(0xFFFFE57F), 4.5f, Offset(hx - 14f, hy - 24f))
    }

    val rDeg = Math.toDegrees(rotorAngle.toDouble()).toFloat()
    rotate(degrees = rDeg, pivot = Offset(hx, hy - 28f)) {
        drawLine(ColorHeliBlade, Offset(hx - 82f, hy - 28f), Offset(hx + 82f, hy - 28f), 6.5f, StrokeCap.Round)
        drawLine(ColorHeliBlade, Offset(hx, hy - 28f - 82f), Offset(hx, hy - 28f + 82f), 6.5f, StrokeCap.Round)
    }
}

fun DrawScope.drawHelipadSurface(engine: GameEngine, heliPaint: Paint) {
    val ts = engine.towerState
    drawCircle(Color(0xFF282D2B), 92f, Offset(ts.helipadX, ts.helipadY))
    drawCircle(
        color = if (ts.phase == TowerPhase.LANDED_BOARDING) Color(0xFF6BCB5B) else Color(0xFF9E8A44),
        radius = 84f,
        center = Offset(ts.helipadX, ts.helipadY),
        style = Stroke(width = 4f)
    )
    heliPaint.color = android.graphics.Color.argb(210, 198, 174, 88)
    drawContext.canvas.nativeCanvas.drawText("H", ts.helipadX, ts.helipadY + 18f, heliPaint)

    if (ts.phase == TowerPhase.LANDED_BOARDING) {
        drawCircle(
            color = Color(0x446BCB5B),
            radius = 85f,
            center = Offset(ts.helipadX, ts.helipadY)
        )
    }
}

fun DrawScope.drawRadioTower3Quarter(engine: GameEngine, tick: Long) {
    val ts = engine.towerState
    val tx = ts.towerX
    val ty = ts.towerY

    // Основание и опора
    drawOval(ColorShadow, Offset(tx - 32f, ty - 6f), Size(68f, 24f))
    drawRect(Color(0xFF2B312F), Offset(tx - 24f, ty - 18f), Size(48f, 24f))
    drawRect(ColorTowerSteel, Offset(tx - 24f, ty - 18f), Size(48f, 24f), style = Stroke(3f))

    // Башня вышки вверх в 3/4 перспективе
    val topY = ty - 98f
    drawLine(ColorTowerSteel, Offset(tx - 20f, ty - 14f), Offset(tx - 7f, topY), 4f)
    drawLine(ColorTowerSteel, Offset(tx + 20f, ty - 14f), Offset(tx + 7f, topY), 4f)
    drawLine(ColorTowerSteel, Offset(tx - 16f, ty - 42f), Offset(tx + 12f, ty - 68f), 2.2f)
    drawLine(ColorTowerSteel, Offset(tx + 16f, ty - 42f), Offset(tx - 12f, ty - 68f), 2.2f)
    drawLine(ColorTowerSteel, Offset(tx - 12f, ty - 68f), Offset(tx + 7f, topY), 2f)
    drawLine(ColorTowerSteel, Offset(tx + 12f, ty - 68f), Offset(tx - 7f, topY), 2f)

    // Антенна на вершине + мигающий маячок
    drawLine(ColorTowerSteel, Offset(tx, topY), Offset(tx, topY - 18f), 3f)
    val blink = (tick / 12) % 2 == 0L
    val beaconColor = when (ts.phase) {
        TowerPhase.INACTIVE, TowerPhase.REPAIRING -> if (blink) Color(0xFFD93838) else Color(0xFF4D1111)
        else -> if (blink) Color(0xFF6BCB5B) else Color(0xFF1F541B)
    }
    drawCircle(beaconColor.copy(alpha = 0.35f), 14f, Offset(tx, topY - 18f))
    drawCircle(beaconColor, 6f, Offset(tx, topY - 18f))
}

fun DrawScope.drawEvacuationHelicopterOverlay(engine: GameEngine) {
    val ts = engine.towerState
    if (ts.phase != TowerPhase.HELICOPTER_ARRIVING && ts.phase != TowerPhase.LANDED_BOARDING) return
    val hx = ts.helipadX
    val hy = ts.helipadY + ts.heliOffsetY
    drawOval(
        color = Color(0x48000000),
        topLeft = Offset(ts.helipadX - 38f, ts.helipadY - 16f),
        size = Size(76f, 34f)
    )
    drawRect(ColorHeliBody, Offset(hx - 72f, hy - 14f), Size(46f, 10f))
    drawRoundRect(ColorHeliBody, Offset(hx - 30f, hy - 28f), Size(66f, 34f), CornerRadius(12f))
    drawRoundRect(ColorOutline, Offset(hx - 30f, hy - 28f), Size(66f, 34f), CornerRadius(12f), style = Stroke(1.6f))
    drawRoundRect(ColorHeliCockpit, Offset(hx + 14f, hy - 22f), Size(18f, 18f), CornerRadius(7f))

    val rDeg = Math.toDegrees(ts.heliRotorAngle.toDouble()).toFloat()
    rotate(degrees = rDeg, pivot = Offset(hx, hy - 26f)) {
        drawLine(ColorHeliBlade, Offset(hx - 82f, hy - 26f), Offset(hx + 82f, hy - 26f), 7f, StrokeCap.Round)
        drawLine(ColorHeliBlade, Offset(hx, hy - 26f - 82f), Offset(hx, hy - 26f + 82f), 7f, StrokeCap.Round)
    }
    drawCircle(Color(0x2899C2A8), 86f, Offset(hx, hy - 14f), style = Stroke(2f))
}

/**
 * Чёткое тонкое красное кольцо авто-прицела под захваченной целью.
 */
fun DrawScope.drawLockedTargetRing(x: Float, y: Float, radius: Float, tick: Long) {
    val pulse = 1f + sin(tick * 0.28f) * 0.06f
    val rx = radius * pulse
    val ry = radius * 0.68f * pulse
    drawOval(
        color = Color(0xFFE53935),
        topLeft = Offset(x - rx, y - ry * 0.5f - 4f),
        size = Size(rx * 2f, ry),
        style = Stroke(width = 2.2f)
    )
    drawLine(Color(0xFFFF6B6B), Offset(x - rx - 5f, y - 4f), Offset(x - rx + 4f, y - 4f), 2.2f, StrokeCap.Round)
    drawLine(Color(0xFFFF6B6B), Offset(x + rx - 4f, y - 4f), Offset(x + rx + 5f, y - 4f), 2.2f, StrokeCap.Round)
    drawLine(Color(0xFFFF6B6B), Offset(x, y - ry * 0.5f - 9f), Offset(x, y - ry * 0.5f - 1f), 2.2f, StrokeCap.Round)
    drawLine(Color(0xFFFF6B6B), Offset(x, y + ry * 0.5f - 7f), Offset(x, y + ry * 0.5f + 1f), 2.2f, StrokeCap.Round)
}

/**
 * Живые NPC (Торговец Макс, Дружественные выжившие, Мародёры) в стиле 3/4 с именем и полоской HP.
 */
fun DrawScope.drawNpc3Quarter(npc: NpcEntity, labelPaint: Paint) {
    if (npc.hp <= 0f || npc.ridingVehicleId != null) return
    val isFlashing = npc.hitFlashTimer > 0f
    val facingRight = cos(npc.facingAngle) >= 0f
    val dirSign = if (facingRight) 1f else -1f
    val stride = sin(npc.walkPhase) * 4.5f
    val bob = abs(cos(npc.walkPhase)) * 1.8f

    drawOval(ColorShadow, Offset(npc.x - 13f, npc.y - 5f), Size(26f, 11f))

    val jacketColor = when {
        isFlashing -> Color.White
        npc.kind == NpcKind.TRADER_MAX -> Color(0xFF8C6B3D)
        npc.kind == NpcKind.ALLY_SURVIVOR -> Color(0xFF3E687A)
        else -> Color(0xFF6B2828)
    }
    val hatColor = when (npc.kind) {
        NpcKind.TRADER_MAX -> Color(0xFF473723)
        NpcKind.ALLY_SURVIVOR -> Color(0xFF2B4552)
        NpcKind.MARAUDER -> Color(0xFF291416)
    }

    val feetY = npc.y
    val hipY = feetY - 14f - bob
    val shoulderY = hipY - 17f
    val headY = shoulderY - 9f

    // Ноги
    drawLine(ColorOutline, Offset(npc.x - 4f, hipY), Offset(npc.x - 4f + stride * dirSign, feetY - 1f), 6.5f, StrokeCap.Round)
    drawLine(ColorPants, Offset(npc.x - 4f, hipY), Offset(npc.x - 4f + stride * dirSign, feetY - 1f), 4.2f, StrokeCap.Round)
    drawLine(ColorOutline, Offset(npc.x + 4f, hipY), Offset(npc.x + 4f - stride * dirSign, feetY - 1f), 6.5f, StrokeCap.Round)
    drawLine(ColorPants, Offset(npc.x + 4f, hipY), Offset(npc.x + 4f - stride * dirSign, feetY - 1f), 4.2f, StrokeCap.Round)

    // Торс
    drawRoundRect(jacketColor, Offset(npc.x - 10f, shoulderY), Size(20f, 19f), CornerRadius(6f))
    drawRoundRect(ColorOutline, Offset(npc.x - 10f, shoulderY), Size(20f, 19f), CornerRadius(6f), style = Stroke(1.5f))

    // Голова и головной убор
    drawCircle(if (isFlashing) Color.White else ColorSkin, 8f, Offset(npc.x + dirSign, headY + 1f))
    drawCircle(ColorOutline, 8f, Offset(npc.x + dirSign, headY + 1f), style = Stroke(1.4f))
    drawArc(hatColor, 180f, 180f, true, Offset(npc.x - 9f, headY - 9f), Size(18f, 14f))
    if (npc.kind == NpcKind.TRADER_MAX) {
        drawCircle(Color(0xFFFFD54F), 2.4f, Offset(npc.x + dirSign * 4.5f, headY - 1f))
    } else if (npc.kind == NpcKind.MARAUDER) {
        drawRect(Color(0xFFB71C1C), Offset(npc.x - 6f, headY + 2f), Size(12f, 4f))
    }

    // Оружие у союзников и мародёров
    if (npc.kind != NpcKind.TRADER_MAX) {
        val pivot = Offset(npc.x, shoulderY + 7f)
        val deg = Math.toDegrees(npc.facingAngle.toDouble()).toFloat()
        rotate(degrees = deg, pivot = pivot) {
            drawLine(ColorDarkMetal, Offset(pivot.x + 6f, pivot.y), Offset(pivot.x + 28f, pivot.y), 4.2f, StrokeCap.Round)
        }
    }

    // Имя и HP-бар над головой NPC
    val barW = 36f
    val barY = headY - 19f
    if (npc.kind != NpcKind.TRADER_MAX) {
        val ratio = (npc.hp / npc.maxHp).coerceIn(0f, 1f)
        drawRect(Color(0xBB0A0C0B), Offset(npc.x - barW / 2f, barY), Size(barW, 4.5f))
        val barCol = if (npc.kind == NpcKind.ALLY_SURVIVOR) Color(0xFF4FC3F7) else Color(0xFFE53935)
        drawRect(barCol, Offset(npc.x - barW / 2f, barY), Size(barW * ratio, 4.5f))
    }
    val origColor = labelPaint.color
    val origSize = labelPaint.textSize
    labelPaint.textSize = 16f
    labelPaint.color = when (npc.kind) {
        NpcKind.TRADER_MAX -> android.graphics.Color.rgb(255, 213, 79)
        NpcKind.ALLY_SURVIVOR -> android.graphics.Color.rgb(129, 212, 250)
        NpcKind.MARAUDER -> android.graphics.Color.rgb(255, 118, 118)
    }
    val tagText = if (npc.kind == NpcKind.ALLY_SURVIVOR && npc.followTimerSec > 0f) "${npc.name} (Союзник)" else npc.name
    drawContext.canvas.nativeCanvas.drawText(tagText, npc.x, barY - 4f, labelPaint)
    labelPaint.color = origColor
    labelPaint.textSize = origSize
}

enum class VehicleViewFacing {
    SIDE_RIGHT,
    SIDE_LEFT,
    FRONT,
    BACK
}

data class VehicleOrientation(
    val facing: VehicleViewFacing,
    val tiltDeg: Float,
    val isVertical: Boolean
)

/**
 * Выбирает один из 3 ракурсов автомобиля (боковой с отзеркаливанием влево, спереди, сзади)
 * без переворота вверх колёсами и ограничивает наклон поворота в пределах ±12°.
 */
fun resolveVehicleOrientation(angleRad: Float): VehicleOrientation {
    val c = cos(angleRad)
    val s = sin(angleRad)
    return if (abs(c) >= abs(s)) {
        if (c >= 0f) {
            val deg = Math.toDegrees(atan2(s, c).toDouble()).toFloat().coerceIn(-12f, 12f)
            VehicleOrientation(VehicleViewFacing.SIDE_RIGHT, deg, isVertical = false)
        } else {
            val deg = (-Math.toDegrees(atan2(s, -c).toDouble()).toFloat()).coerceIn(-12f, 12f)
            VehicleOrientation(VehicleViewFacing.SIDE_LEFT, deg, isVertical = false)
        }
    } else {
        if (s >= 0f) {
            val deg = (-Math.toDegrees(atan2(c, s).toDouble()).toFloat()).coerceIn(-12f, 12f)
            VehicleOrientation(VehicleViewFacing.FRONT, deg, isVertical = true)
        } else {
            val deg = Math.toDegrees(atan2(c, -s).toDouble()).toFloat().coerceIn(-12f, 12f)
            VehicleOrientation(VehicleViewFacing.BACK, deg, isVertical = true)
        }
    }
}

/**
 * Управляемый автомобиль в едином пиксель-арт стиле (вид 3/4, 3 ракурса без переворота),
 * с эффектами дыма (<50% HP), чёрного дыма и искр (<25% HP), пожара и сгоревшего остова.
 */
fun DrawScope.drawDrivableVehicle3Quarter(
    v: DrivableVehicle,
    isOccupied: Boolean,
    sprites: SpriteCache,
    tick: Long
) {
    val orient = resolveVehicleOrientation(v.angle)
    val angleSprites = sprites.getVehicleSprites(v.vehicleType, destroyed = v.isDestroyed)
    val sprite = when (orient.facing) {
        VehicleViewFacing.SIDE_RIGHT, VehicleViewFacing.SIDE_LEFT -> angleSprites.sideRight
        VehicleViewFacing.FRONT -> angleSprites.front
        VehicleViewFacing.BACK -> angleSprites.back
    }

    val pivot = Offset(v.x, v.y)
    val halfL = v.vehicleType.lengthPx * 0.5f
    val halfW = v.vehicleType.widthPx * 0.5f
    val lightsActive = !v.isDestroyed && v.burnTimerSec < 0f && v.headlightsOn && v.fuel > 0f

    val drawW: Float
    val drawH: Float
    if (orient.isVertical) {
        drawW = v.vehicleType.widthPx + 24f
        drawH = v.vehicleType.lengthPx * 0.78f + 16f
    } else {
        drawW = v.vehicleType.lengthPx + 14f
        drawH = v.vehicleType.widthPx + 26f
    }

    rotate(degrees = orient.tiltDeg, pivot = pivot) {
        if (v.isDestroyed) {
            drawOval(
                color = ColorScorchGround,
                topLeft = Offset(v.x - drawW * 0.58f, v.y - drawH * 0.34f),
                size = Size(drawW * 1.16f, drawH * 0.88f)
            )
        } else {
            drawOval(
                color = ColorShadow,
                topLeft = Offset(v.x - drawW * 0.50f, v.y - drawH * 0.24f + 10f),
                size = Size(drawW, drawH * 0.72f)
            )
        }

        val scaleX = if (orient.facing == VehicleViewFacing.SIDE_LEFT) -1f else 1f
        scale(scaleX = scaleX, scaleY = 1f, pivot = pivot) {
            drawImage(
                image = sprite,
                dstOffset = IntOffset((v.x - drawW * 0.5f).toInt(), (v.y - drawH * 0.56f).toInt()),
                dstSize = IntSize(drawW.toInt(), drawH.toInt()),
                filterQuality = FilterQuality.None
            )
        }

        if (lightsActive) {
            when (orient.facing) {
                VehicleViewFacing.SIDE_RIGHT -> {
                    drawCircle(ColorHeadlightGlow, 13f, Offset(v.x + drawW * 0.48f, v.y + 4f))
                    if (isOccupied) drawCircle(ColorTaillightGlow, 9f, Offset(v.x - drawW * 0.48f, v.y + 4f))
                }
                VehicleViewFacing.SIDE_LEFT -> {
                    drawCircle(ColorHeadlightGlow, 13f, Offset(v.x - drawW * 0.48f, v.y + 4f))
                    if (isOccupied) drawCircle(ColorTaillightGlow, 9f, Offset(v.x + drawW * 0.48f, v.y + 4f))
                }
                VehicleViewFacing.FRONT -> {
                    drawCircle(ColorHeadlightGlow, 12f, Offset(v.x - drawW * 0.30f, v.y + drawH * 0.32f))
                    drawCircle(ColorHeadlightGlow, 12f, Offset(v.x + drawW * 0.30f, v.y + drawH * 0.32f))
                }
                VehicleViewFacing.BACK -> {
                    if (isOccupied || v.headlightsOn) {
                        drawCircle(ColorTaillightGlow, 10f, Offset(v.x - drawW * 0.30f, v.y + drawH * 0.30f))
                        drawCircle(ColorTaillightGlow, 10f, Offset(v.x + drawW * 0.30f, v.y + drawH * 0.30f))
                    }
                }
            }
        }
    }

    // Дым / Искры / Пламя при повреждении и пожаре
    if (!v.isDestroyed && v.burnTimerSec >= 0f) {
        val f1 = sin(tick * 0.35f) * 5f
        val f2 = cos(tick * 0.42f) * 4f
        drawOval(ColorBurnFlameOuter, Offset(v.x - 24f + f1, v.y - 36f), Size(48f, 38f))
        drawOval(ColorBurnFlameInner, Offset(v.x - 14f - f2, v.y - 28f), Size(28f, 24f))
        val p = ((tick * 0.055f) % 1f)
        drawCircle(ColorSmokeBlack, 12f + p * 16f, Offset(v.x + f1, v.y - 32f - p * 40f))
        drawCircle(ColorSmokeBlack, 9f + p * 12f, Offset(v.x - 14f, v.y - 44f - p * 32f))
    } else if (!v.isDestroyed && v.hp < v.maxHp * 0.50f) {
        val phase = ((tick * 0.045f) % 1f)
        val critical = v.hp < v.maxHp * 0.25f
        val hoodX = v.x + cos(v.angle) * (halfL * 0.35f)
        val hoodY = v.y + sin(v.angle) * (halfW * 0.25f) - 18f
        drawCircle(
            color = if (critical) ColorSmokeBlack else ColorSmokeGrey,
            radius = (if (critical) 11f else 8f) + phase * 14f,
            center = Offset(hoodX + sin(tick * 0.14f) * 5f, hoodY - phase * 28f)
        )
        if (critical) {
            drawCircle(
                color = ColorSmokeBlack,
                radius = 7f + ((phase + 0.5f) % 1f) * 11f,
                center = Offset(hoodX - 8f, hoodY - 10f - ((phase + 0.5f) % 1f) * 24f)
            )
            if ((tick / 4) % 2 == 0L) {
                drawCircle(ColorBurnFlameInner, 3.2f, Offset(hoodX + 5f, hoodY + 4f))
            }
        }
    }

    if (!v.isDestroyed && (isOccupied || v.hp < v.maxHp || v.fuel < 25f || v.burnTimerSec >= 0f)) {
        val barW = 68f
        val barY = v.y - drawH * 0.56f - 14f
        drawRect(ColorBarBg, Offset(v.x - barW / 2f, barY), Size(barW, 5f))
        if (v.burnTimerSec >= 0f) {
            drawRect(ColorBurnRed, Offset(v.x - barW / 2f, barY), Size(barW * (v.burnTimerSec / 3.5f).coerceIn(0f, 1f), 5f))
        } else {
            drawRect(ColorHpGreen, Offset(v.x - barW / 2f, barY), Size(barW * (v.hp / v.maxHp).coerceIn(0f, 1f), 5f))
        }
        drawRect(ColorBarBg, Offset(v.x - barW / 2f, barY + 6f), Size(barW, 4f))
        drawRect(ColorFuelAmber, Offset(v.x - barW / 2f, barY + 6f), Size(barW * (v.fuel / v.maxFuel).coerceIn(0f, 1f), 4f))
    }
}

/**
 * Лестница между этажами или укреплённый люк в Подземный бункер.
 */
fun DrawScope.drawPortal3Quarter(portal: StairPortal, tick: Long) {
    val pulse = 0.65f + 0.35f * sin(tick * 0.14f)
    if (portal.isBunkerHatch) {
        drawRoundRect(ColorShadow, Offset(portal.x - 28f, portal.y - 16f), Size(56f, 38f), CornerRadius(6f))
        drawRoundRect(Color(0xFF333D42), Offset(portal.x - 26f, portal.y - 20f), Size(52f, 36f), CornerRadius(5f))
        drawRoundRect(Color(0xFF546269), Offset(portal.x - 20f, portal.y - 14f), Size(40f, 24f), CornerRadius(4f))
        drawRoundRect(ColorOutline, Offset(portal.x - 26f, portal.y - 20f), Size(52f, 36f), CornerRadius(5f), style = Stroke(2f))
        drawCircle(Color(0xFF4FC3F7).copy(alpha = pulse), 6f, Offset(portal.x, portal.y - 24f))
    } else {
        drawRoundRect(Color(0xFF2B2824), Offset(portal.x - 28f, portal.y - 22f), Size(56f, 44f), CornerRadius(4f))
        for (step in 0 until 5) {
            val sy = portal.y - 18f + step * 8f
            drawRect(Color(0xFF5E564D), Offset(portal.x - 22f, sy), Size(44f, 6f))
            drawLine(ColorOutline, Offset(portal.x - 22f, sy + 6f), Offset(portal.x + 22f, sy + 6f), 1.4f)
        }
        drawCircle(Color(0xFFE8922D).copy(alpha = pulse), 5.5f, Offset(portal.x, portal.y - 28f))
    }
}

fun DrawScope.drawCityFence3Quarter(o: WorldObstacle) {
    drawRect(ColorShadow, Offset(o.x + 2f, o.y + o.height - 2f), Size(o.width, 8f))
    drawRect(Color(0xFF4B3D2D), Offset(o.x, o.y - 16f), Size(o.width, o.height + 14f))
    drawRect(WallBorderColorFallback, Offset(o.x, o.y - 16f), Size(o.width, o.height + 14f), style = Stroke(1.5f))
}

private val WallBorderColorFallback = Color(0xFF1A1E1B)

fun DrawScope.drawPond3Quarter(o: WorldObstacle, tick: Long) {
    drawRoundRect(Color(0xFF2C332D), Offset(o.x - 6f, o.y - 6f), Size(o.width + 12f, o.height + 12f), CornerRadius(24f))
    drawRoundRect(Color(0xFF22424F), Offset(o.x, o.y), Size(o.width, o.height), CornerRadius(20f))
    drawRoundRect(Color(0xFF2D5969), Offset(o.x + 12f, o.y + 10f), Size(o.width - 24f, o.height - 20f), CornerRadius(14f))
    val ripple = 14f + (tick % 36) * 1.1f
    drawCircle(Color(0x4481D4FA), ripple, Offset(o.x + o.width * 0.5f, o.y + o.height * 0.5f), style = Stroke(2f))
}

fun DrawScope.drawBench3Quarter(o: WorldObstacle) {
    drawRect(ColorShadow, Offset(o.x + 2f, o.y + o.height - 4f), Size(o.width, 10f))
    drawRoundRect(ColorWood, Offset(o.x, o.y - 8f), Size(o.width, o.height + 6f), CornerRadius(4f))
    drawRoundRect(ColorOutline, Offset(o.x, o.y - 8f), Size(o.width, o.height + 6f), CornerRadius(4f), style = Stroke(1.4f))
}

fun DrawScope.drawFurniture3Quarter(o: WorldObstacle) {
    drawRect(ColorShadow, Offset(o.x + 2f, o.y + o.height - 3f), Size(o.width, 9f))
    drawRoundRect(Color(0xFF5E4735), Offset(o.x, o.y - 12f), Size(o.width, o.height + 10f), CornerRadius(4f))
    drawRoundRect(Color(0xFF755A44), Offset(o.x + 2f, o.y - 12f), Size(o.width - 4f, o.height * 0.55f), CornerRadius(3f))
    drawRoundRect(ColorOutline, Offset(o.x, o.y - 12f), Size(o.width, o.height + 10f), CornerRadius(4f), style = Stroke(1.4f))
}

fun DrawScope.drawLampPost3Quarter(o: WorldObstacle, isNight: Boolean) {
    drawOval(ColorShadow, Offset(o.x - 6f, o.y), Size(22f, 12f))
    drawRect(ColorDarkMetal, Offset(o.x + 3f, o.y - 44f), Size(6f, 48f))
    drawCircle(if (isNight) Color(0xFFFFE082) else Color(0xFF7E878A), 6f, Offset(o.x + 6f, o.y - 46f))
    if (isNight) {
        drawCircle(Color(0x33FFD54F), 34f, Offset(o.x + 6f, o.y - 34f))
    }
}

fun DrawScope.drawPineTree3Quarter(o: WorldObstacle, sprites: SpriteCache, tick: Long) {
    val cx = o.x + o.width / 2f
    val baseY = o.y + o.height - 6f
    val swayDeg = sin(tick * 0.038f + o.x * 0.015f) * 2.2f
    drawOval(Color(0x58000000), Offset(cx - 32f, baseY - 10f), Size(70f, 24f))
    val treeW = (o.width * 2.15f).coerceAtLeast(108f)
    val treeH = (o.height * 2.45f).coerceAtLeast(124f)
    rotate(degrees = swayDeg, pivot = Offset(cx, baseY)) {
        drawImage(
            image = sprites.treePine,
            dstOffset = IntOffset((cx - treeW * 0.5f).toInt(), (baseY - treeH + 10f).toInt()),
            dstSize = IntSize(treeW.toInt(), treeH.toInt()),
            filterQuality = FilterQuality.None
        )
    }
}

fun DrawScope.drawBirchTree3Quarter(o: WorldObstacle, tick: Long) {
    val cx = o.x + o.width / 2f
    val baseY = o.y + o.height - 6f
    val swayX = sin(tick * 0.044f + o.y * 0.018f) * 3.2f
    drawOval(Color(0x52000000), Offset(cx - 28f, baseY - 9f), Size(62f, 20f))
    // Белый ствол с тёмными полосками берёзы
    drawRoundRect(Color(0xFFD5D7CE), Offset(cx - 6.5f, baseY - 38f), Size(13f, 38f), CornerRadius(3f))
    drawLine(Color(0xFF232724), Offset(cx - 5f, baseY - 26f), Offset(cx + 3f, baseY - 26f), 2f)
    drawLine(Color(0xFF232724), Offset(cx - 2f, baseY - 15f), Offset(cx + 5f, baseY - 15f), 2f)
    drawRoundRect(ColorOutline, Offset(cx - 6.5f, baseY - 38f), Size(13f, 38f), CornerRadius(3f), style = Stroke(1.3f))
    // Ажурная зелёно-золотистая крона
    val r = o.width * 0.56f
    drawCircle(Color(0xCC3C572E), r, Offset(cx + swayX, baseY - 48f))
    drawCircle(Color(0xDD58783C), r * 0.78f, Offset(cx - 6f + swayX, baseY - 54f))
    drawCircle(Color(0x668A9E47), r * 0.45f, Offset(cx + 8f + swayX, baseY - 58f))
}

fun DrawScope.drawFallenLog3Quarter(o: WorldObstacle) {
    drawOval(ColorShadow, Offset(o.x + 2f, o.y + o.height - 6f), Size(o.width + 6f, 16f))
    drawRoundRect(Color(0xFF4A3525), Offset(o.x, o.y - 8f), Size(o.width, o.height + 6f), CornerRadius(10f))
    drawRoundRect(Color(0xFF614734), Offset(o.x + 4f, o.y - 6f), Size(o.width - 8f, (o.height + 6f) * 0.45f), CornerRadius(8f))
    // Мох на поваленном стволе
    drawOval(Color(0xFF3E5E36), Offset(o.x + o.width * 0.22f, o.y - 7f), Size(24f, 10f))
    drawOval(Color(0xFF3E5E36), Offset(o.x + o.width * 0.62f, o.y - 5f), Size(18f, 9f))
    drawRoundRect(ColorOutline, Offset(o.x, o.y - 8f), Size(o.width, o.height + 6f), CornerRadius(10f), style = Stroke(1.5f))
}

/**
 * Отрисовка мирной и лесной фауны (голуби, вороны, собаки, кошки, олени, белки) в стиле 3/4.
 */
fun DrawScope.drawWildlife3Quarter(w: WildlifeEntity, tick: Long) {
    val facingRight = cos(w.facingAngle) >= 0f
    val dir = if (facingRight) 1f else -1f
    val lift = w.altitude
    val flap = sin(w.animPhase * 2.4f)
    val step = sin(w.animPhase * 1.5f) * 2.5f

    // Тень всегда на земле
    val shadowSize = when (w.kind) {
        WildlifeKind.DEER -> 26f
        WildlifeKind.DOG -> 18f
        else -> 11f
    }
    drawOval(
        color = ColorShadow,
        topLeft = Offset(w.x - shadowSize * 0.5f, w.y - 3f),
        size = Size(shadowSize, shadowSize * 0.45f)
    )

    val py = w.y - lift
    when (w.kind) {
        WildlifeKind.PIGEON, WildlifeKind.CROW -> {
            val bodyCol = if (w.kind == WildlifeKind.PIGEON) Color(0xFF83919C) else Color(0xFF1D2024)
            val wingCol = if (w.kind == WildlifeKind.PIGEON) Color(0xFFB0BEC5) else Color(0xFF2D333B)
            drawOval(bodyCol, Offset(w.x - 5.5f, py - 8f), Size(11f, 7f))
            drawCircle(bodyCol, 3.2f, Offset(w.x + dir * 4.5f, py - 8.5f))
            // Клюв
            drawLine(Color(0xFFE0A343), Offset(w.x + dir * 7f, py - 8.5f), Offset(w.x + dir * 10f, py - 8f), 1.6f)
            // Крылья (машут в полёте или сложены на земле)
            val wingSpan = if (lift > 2f || w.aiState == WildlifeAiState.FLY_AWAY) flap * 8f else -2f
            drawLine(wingCol, Offset(w.x - 1f, py - 6f), Offset(w.x - dir * 5f, py - 9f - wingSpan), 3.4f, StrokeCap.Round)
            drawLine(wingCol, Offset(w.x + 1f, py - 6f), Offset(w.x - dir * 2f, py - 10f - wingSpan * 0.8f), 2.8f, StrokeCap.Round)
        }
        WildlifeKind.DOG -> {
            val fur = Color(0xFF8C633E)
            drawLine(ColorOutline, Offset(w.x - 6f, py - 4f), Offset(w.x - 6f + step, py), 3.2f)
            drawLine(ColorOutline, Offset(w.x + 6f, py - 4f), Offset(w.x + 6f - step, py), 3.2f)
            drawRoundRect(fur, Offset(w.x - 9f, py - 12f), Size(18f, 9f), CornerRadius(4f))
            drawRoundRect(ColorOutline, Offset(w.x - 9f, py - 12f), Size(18f, 9f), CornerRadius(4f), style = Stroke(1.2f))
            // Хвост
            drawLine(fur, Offset(w.x - dir * 8f, py - 10f), Offset(w.x - dir * 14f, py - 14f + sin(tick * 0.3f) * 2f), 2.8f, StrokeCap.Round)
            // Голова + уши
            val hx = w.x + dir * 9f
            drawCircle(fur, 5f, Offset(hx, py - 13f))
            drawCircle(Color(0xFF4F341E), 2f, Offset(hx - dir * 2f, py - 17f))
        }
        WildlifeKind.CAT -> {
            val catCol = Color(0xFFA66B38)
            drawRoundRect(catCol, Offset(w.x - 6f, py - 8f), Size(12f, 6.5f), CornerRadius(3f))
            drawLine(catCol, Offset(w.x - dir * 5f, py - 6f), Offset(w.x - dir * 10f, py - 12f), 2.2f, StrokeCap.Round)
            val hx = w.x + dir * 6f
            drawCircle(catCol, 3.6f, Offset(hx, py - 9f))
            drawCircle(catCol, 1.4f, Offset(hx - 1.5f, py - 12.5f))
            drawCircle(catCol, 1.4f, Offset(hx + 1.5f, py - 12.5f))
        }
        WildlifeKind.DEER -> {
            val deerCol = Color(0xFF8A5D3B)
            // Длинные ноги
            drawLine(Color(0xFF5C3B22), Offset(w.x - 9f, py - 10f), Offset(w.x - 10f + step, py), 3f)
            drawLine(Color(0xFF5C3B22), Offset(w.x + 8f, py - 10f), Offset(w.x + 9f - step, py), 3f)
            // Тело
            drawRoundRect(deerCol, Offset(w.x - 13f, py - 21f), Size(26f, 13f), CornerRadius(6f))
            drawRoundRect(ColorOutline, Offset(w.x - 13f, py - 21f), Size(26f, 13f), CornerRadius(6f), style = Stroke(1.3f))
            // Шея и голова + рога
            val hx = w.x + dir * 13f
            drawLine(deerCol, Offset(w.x + dir * 8f, py - 18f), Offset(hx, py - 27f), 5.5f, StrokeCap.Round)
            drawCircle(deerCol, 4.6f, Offset(hx, py - 28f))
            drawLine(Color(0xFFD6C3A5), Offset(hx, py - 31f), Offset(hx - dir * 4f, py - 39f), 1.8f)
            drawLine(Color(0xFFD6C3A5), Offset(hx, py - 31f), Offset(hx + dir * 3f, py - 39f), 1.8f)
        }
        WildlifeKind.SQUIRREL -> {
            val sqCol = Color(0xFF9C5427)
            drawCircle(sqCol, 3.5f, Offset(w.x, py - 5f))
            // Пушистый хвост дугой вверх
            drawOval(Color(0xFFB56431), Offset(w.x - dir * 7f, py - 12f), Size(6f, 9f))
            drawCircle(sqCol, 2.5f, Offset(w.x + dir * 3f, py - 7f))
        }
    }
}

/**
 * Пиксельный портрет собеседника (крупный план по грудь) для сюжетных диалоговых окон.
 */
fun DrawScope.drawDialoguePortraitBust(
    speaker: SpeakerId,
    playerAppearance: CharacterAppearance,
    mouthOpen: Boolean,
    tick: Long
) {
    val w = size.width
    val h = size.height
    val cx = w * 0.5f
    val bob = sin(tick * 0.10f) * 1.4f
    val profile = StoryCatalog.speaker(speaker)

    // Фон портрета — тёмно-зелёный CRT/бункерный экран с лёгкими полосами
    drawRect(Color(0xFF101714))
    val scanStep = (h / 9f).coerceAtLeast(6f)
    var sy = 0f
    while (sy < h) {
        drawRect(Color(0x16000000), Offset(0f, sy), Size(w, 2f))
        sy += scanStep
    }

    if (speaker == SpeakerId.RADIO) {
        // Силуэт армейской радиостанции + пульсирующая волна сигнала
        val boxW = w * 0.56f
        val boxH = h * 0.44f
        drawRoundRect(Color(0xFF28353B), Offset(cx - boxW * 0.5f, h * 0.42f), Size(boxW, boxH), CornerRadius(6f))
        drawRoundRect(ColorOutline, Offset(cx - boxW * 0.5f, h * 0.42f), Size(boxW, boxH), CornerRadius(6f), style = Stroke(2f))
        drawLine(ColorMetal, Offset(cx + boxW * 0.28f, h * 0.42f), Offset(cx + boxW * 0.28f, h * 0.14f), 3.5f, StrokeCap.Round)
        val waveR = 10f + ((tick % 20) * 1.4f)
        drawCircle(Color(0xAA4FC3F7), waveR, Offset(cx + boxW * 0.28f, h * 0.14f), style = Stroke(2f))
        drawCircle(if (mouthOpen) Color(0xFF6BCB5B) else Color(0xFFE8922D), 5f, Offset(cx - boxW * 0.22f, h * 0.54f))
        drawRect(Color(0xFF161D20), Offset(cx - boxW * 0.12f, h * 0.62f), Size(boxW * 0.52f, boxH * 0.26f))
        return
    }

    val skin = if (speaker == SpeakerId.HERO) {
        SkinColors[playerAppearance.skinToneIndex.coerceIn(0, SkinColors.lastIndex)]
    } else {
        Color(0xFFD1A484)
    }
    val jacket = if (speaker == SpeakerId.HERO) {
        JacketColors[playerAppearance.jacketColorIndex.coerceIn(0, JacketColors.lastIndex)]
    } else {
        Color(profile.jacketColorHex)
    }
    val hair = if (speaker == SpeakerId.HERO) {
        HairColors[playerAppearance.hairColorIndex.coerceIn(0, HairColors.lastIndex)]
    } else {
        Color(profile.hairColorHex)
    }
    val eye = if (speaker == SpeakerId.HERO) {
        EyeColors[playerAppearance.eyeColorIndex.coerceIn(0, EyeColors.lastIndex)]
    } else {
        Color(0xFF2B3A42)
    }

    val torsoW = w * 0.64f
    val torsoY = h * 0.66f + bob
    drawRoundRect(jacket, Offset(cx - torsoW * 0.5f, torsoY), Size(torsoW, h * 0.40f), CornerRadius(12f))
    drawRoundRect(ColorOutline, Offset(cx - torsoW * 0.5f, torsoY), Size(torsoW, h * 0.40f), CornerRadius(12f), style = Stroke(2f))
    drawLine(Color(0xFF1C201E), Offset(cx, torsoY + 4f), Offset(cx, h), 2f)

    // Шея и голова
    val headR = (w * 0.22f).coerceAtLeast(16f)
    val headCy = h * 0.44f + bob
    drawRect(skin, Offset(cx - headR * 0.34f, headCy + headR * 0.6f), Size(headR * 0.68f, headR * 0.6f))
    drawCircle(skin, headR, Offset(cx, headCy))
    drawCircle(ColorOutline, headR, Offset(cx, headCy), style = Stroke(2f))

    // Глаза
    val eyeY = headCy - headR * 0.08f
    drawCircle(Color.White, 3.2f, Offset(cx - headR * 0.36f, eyeY))
    drawCircle(Color.White, 3.2f, Offset(cx + headR * 0.36f, eyeY))
    drawCircle(eye, 2.1f, Offset(cx - headR * 0.34f, eyeY))
    drawCircle(eye, 2.1f, Offset(cx + headR * 0.34f, eyeY))

    // Рот (открывается в такт пиксельной речи "бла-бла-бла")
    val mouthY = headCy + headR * 0.42f
    if (mouthOpen) {
        drawRoundRect(Color(0xFF2B1212), Offset(cx - headR * 0.24f, mouthY - 2f), Size(headR * 0.48f, 6f), CornerRadius(2f))
        drawRect(Color(0xFFE57373), Offset(cx - headR * 0.14f, mouthY + 1.5f), Size(headR * 0.28f, 2f))
    } else {
        drawLine(Color(0xFF4A2E25), Offset(cx - headR * 0.22f, mouthY), Offset(cx + headR * 0.22f, mouthY), 2.2f, StrokeCap.Round)
    }

    // Борода / щетина
    val drawBeard = if (speaker == SpeakerId.HERO) {
        playerAppearance.beardStyle == BeardStyle.BEARD
    } else profile.hasBeard
    if (drawBeard) {
        drawArc(
            color = hair.copy(alpha = 0.85f),
            startAngle = 15f,
            sweepAngle = 150f,
            useCenter = false,
            topLeft = Offset(cx - headR * 0.84f, headCy - headR * 0.1f),
            size = Size(headR * 1.68f, headR * 1.15f),
            style = Stroke(width = 4.5f, cap = StrokeCap.Round)
        )
    }

    // Причёска или каска
    if (profile.isHelmeted) {
        drawArc(
            color = ColorHelmet,
            startAngle = 180f,
            sweepAngle = 180f,
            useCenter = true,
            topLeft = Offset(cx - headR * 1.16f, headCy - headR * 1.24f),
            size = Size(headR * 2.32f, headR * 1.7f)
        )
        drawArc(
            color = ColorOutline,
            startAngle = 180f,
            sweepAngle = 180f,
            useCenter = true,
            topLeft = Offset(cx - headR * 1.16f, headCy - headR * 1.24f),
            size = Size(headR * 2.32f, headR * 1.7f),
            style = Stroke(2f)
        )
    } else {
        drawArc(
            color = hair,
            startAngle = 175f,
            sweepAngle = 190f,
            useCenter = true,
            topLeft = Offset(cx - headR * 1.06f, headCy - headR * 1.12f),
            size = Size(headR * 2.12f, headR * 1.38f)
        )
        if (profile.isFemale || (speaker == SpeakerId.HERO && playerAppearance.gender == SurvivorGender.GIRL)) {
            drawRoundRect(hair, Offset(cx - headR * 1.05f, headCy - headR * 0.25f), Size(headR * 0.36f, headR * 1.15f), CornerRadius(4f))
            drawRoundRect(hair, Offset(cx + headR * 0.69f, headCy - headR * 0.25f), Size(headR * 0.36f, headR * 1.15f), CornerRadius(4f))
        }
    }
}



