package com.example.game.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.game.data.*
import com.example.ui.theme.*
import kotlin.math.sin

/**
 * Экран создания и кастомизации персонажа (Landscape 2-pane UI).
 * Слева: тёмный подиум бункера с живой анимированной 3/4 моделью, поворотом и выбором пола.
 * Справа: прокручиваемые палитры и стили внешности.
 */
@Composable
fun CharacterCreatorScreen(
    frameTick: Long,
    appearance: CharacterAppearance,
    onUpdateAppearance: (CharacterAppearance) -> Unit,
    onBack: () -> Unit,
    onStartSurvival: () -> Unit
) {
    var previewFacingLeft by remember { mutableStateOf(false) }
    val previewMuzzlePath = remember { Path() }
    val podiumGlowColors = remember {
        listOf(Color(0x55E8922D), Color(0x2238453C), Color.Transparent)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(AshBlack)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(horizontal = 20.dp, vertical = 12.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "СОЗДАНИЕ ВЫЖИВШЕГО",
                    style = MaterialTheme.typography.titleLarge,
                    color = EmberAmberLight
                )
                Text(
                    text = "Настройте внешность перед высадкой в карантинную зону",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
            }

            Row(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Column(
                    modifier = Modifier
                        .weight(0.42f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(14.dp))
                        .background(BunkerSlate)
                        .border(1.5.dp, EmberAmber.copy(alpha = 0.55f), RoundedCornerShape(14.dp))
                        .padding(14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFF0E1211))
                            .border(1.dp, BorderOlive, RoundedCornerShape(12.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val cx = size.width * 0.5f
                            val cy = size.height * 0.68f
                            drawCircle(
                                brush = Brush.radialGradient(podiumGlowColors, Offset(cx, cy - 20f), size.minDimension * 0.55f),
                                radius = size.minDimension * 0.55f,
                                center = Offset(cx, cy - 20f)
                            )
                            drawOval(
                                color = Color(0xFF1F2623),
                                topLeft = Offset(cx - 72f, cy - 12f),
                                size = Size(144f, 34f)
                            )
                            val idleAim = if (previewFacingLeft) {
                                Math.PI.toFloat() + sin(frameTick * 0.03f) * 0.16f
                            } else {
                                sin(frameTick * 0.03f) * 0.16f
                            }
                            scale(scaleX = 2.7f, scaleY = 2.7f, pivot = Offset(cx, cy)) {
                                drawSurvivorCharacter3Quarter(
                                    x = cx,
                                    y = cy,
                                    aimAngle = idleAim,
                                    facingLeft = previewFacingLeft,
                                    walkPhase = frameTick * 0.09f,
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
                                    hasLegacyArmor = false,
                                    isFlashlightOn = false,
                                    battery = 100f,
                                    equippedItem = ItemId.PISTOL,
                                    tick = frameTick,
                                    muzzleStarPath = previewMuzzlePath
                                )
                            }
                        }

                        OutlinedButton(
                            onClick = { previewFacingLeft = !previewFacingLeft },
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(8.dp)
                                .heightIn(min = 48.dp)
                                .testTag("creator_flip_button")
                        ) {
                            Icon(Icons.Default.Refresh, contentDescription = "Повернуть персонажа", tint = EmberAmberLight)
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("ПОВЕРНУТЬ", style = MaterialTheme.typography.labelSmall, color = TextPrimary)
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = appearance.gender == SurvivorGender.BOY,
                            onClick = { onUpdateAppearance(appearance.copy(gender = SurvivorGender.BOY)) },
                            label = { Text("Парень", modifier = Modifier.padding(vertical = 4.dp)) },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("creator_gender_boy")
                        )
                        FilterChip(
                            selected = appearance.gender == SurvivorGender.GIRL,
                            onClick = { onUpdateAppearance(appearance.copy(gender = SurvivorGender.GIRL)) },
                            label = { Text("Девушка", modifier = Modifier.padding(vertical = 4.dp)) },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("creator_gender_girl")
                        )
                    }
                }

                Column(
                    modifier = Modifier
                        .weight(0.58f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(14.dp))
                        .background(BunkerSlate)
                        .border(1.5.dp, BorderOlive, RoundedCornerShape(14.dp))
                        .padding(14.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    ColorSwatchSection(
                        title = "ТОН КОЖИ",
                        hexColors = AppearancePalette.skinToneHex,
                        selectedIndex = appearance.skinToneIndex,
                        tagPrefix = "skin_swatch",
                        onSelect = { onUpdateAppearance(appearance.copy(skinToneIndex = it)) }
                    )

                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("ПРИЧЁСКА", style = MaterialTheme.typography.labelMedium, color = EmberAmberLight)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            HairStyle.entries.forEach { style ->
                                FilterChip(
                                    selected = appearance.hairStyle == style,
                                    onClick = { onUpdateAppearance(appearance.copy(hairStyle = style)) },
                                    label = { Text(style.title, style = MaterialTheme.typography.labelSmall) },
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("hair_style_${style.name}")
                                )
                            }
                        }
                    }

                    ColorSwatchSection(
                        title = "ЦВЕТ ВОЛОС",
                        hexColors = AppearancePalette.hairColorHex,
                        selectedIndex = appearance.hairColorIndex,
                        tagPrefix = "hair_color",
                        onSelect = { onUpdateAppearance(appearance.copy(hairColorIndex = it)) }
                    )

                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("БОРОДА / ЩЕТИНА", style = MaterialTheme.typography.labelMedium, color = EmberAmberLight)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            BeardStyle.entries.forEach { beard ->
                                FilterChip(
                                    selected = appearance.beardStyle == beard,
                                    onClick = { onUpdateAppearance(appearance.copy(beardStyle = beard)) },
                                    label = { Text(beard.title, style = MaterialTheme.typography.labelSmall) },
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("beard_style_${beard.name}")
                                )
                            }
                        }
                    }

                    ColorSwatchSection(
                        title = "ЦВЕТ ГЛАЗ",
                        hexColors = AppearancePalette.eyeColorHex,
                        selectedIndex = appearance.eyeColorIndex,
                        tagPrefix = "eye_color",
                        onSelect = { onUpdateAppearance(appearance.copy(eyeColorIndex = it)) }
                    )

                    ColorSwatchSection(
                        title = "ЦВЕТ КУРТКИ",
                        hexColors = AppearancePalette.jacketColorHex,
                        selectedIndex = appearance.jacketColorIndex,
                        tagPrefix = "jacket_color",
                        onSelect = { onUpdateAppearance(appearance.copy(jacketColorIndex = it)) }
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = onBack,
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("creator_back_button")
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Назад", tint = TextPrimary)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("НАЗАД", color = TextPrimary, fontWeight = FontWeight.Bold)
                }

                Button(
                    onClick = onStartSurvival,
                    modifier = Modifier
                        .height(48.dp)
                        .widthIn(min = 240.dp)
                        .testTag("creator_start_button")
                ) {
                    Text("НАЧАТЬ ВЫЖИВАНИЕ", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun ColorSwatchSection(
    title: String,
    hexColors: LongArray,
    selectedIndex: Int,
    tagPrefix: String,
    onSelect: (Int) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, style = MaterialTheme.typography.labelMedium, color = EmberAmberLight)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            hexColors.forEachIndexed { idx, hex ->
                val isSelected = idx == selectedIndex
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(BunkerSurface)
                        .border(
                            width = if (isSelected) 2.5.dp else 1.dp,
                            color = if (isSelected) EmberAmberLight else BorderOlive,
                            shape = CircleShape
                        )
                        .clickable { onSelect(idx) }
                        .padding(6.dp)
                        .testTag("${tagPrefix}_$idx"),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(CircleShape)
                            .background(Color(hex))
                    )
                }
            }
        }
    }
}
