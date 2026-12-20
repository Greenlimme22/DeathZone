package com.example.game.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Backpack
import androidx.compose.material.icons.filled.Checkroom
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.HealthAndSafety
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.game.data.*
import com.example.ui.theme.*
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Экран персонажа и экипировки:
 * - Живой 3/4 пиксельный превью героя со всеми надетыми шлемами, броней, рюкзаком и оружием
 * - 4 слота экипировки (Голова, Броня, Рюкзак, В руках) со снятием обратно в сумку
 * - Список найденного снаряжения и оружия в рюкзаке для мгновенного надевания
 */
@Composable
fun CharacterEquipmentModal(
    hud: HudSnapshot,
    frameTick: Long,
    onEquipItem: (String) -> Unit,
    onEquipWeaponToHand: (String) -> Unit,
    onUnequipSlot: (EquipSlotKind) -> Unit,
    onOpenInventory: () -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val sprites = remember(context) { SpriteCache(context) }
    val previewMuzzlePath = remember { Path() }

    val activeSlot = hud.quickSlots.getOrNull(hud.activeQuickSlot)
    val equippedArmor = hud.equippedArmorItem ?: when (hud.armorTier) {
        ArmorTier.MILITARY -> ItemId.MILITARY_ARMOR
        ArmorTier.LIGHT -> ItemId.BODY_ARMOR
        ArmorTier.NONE -> if (hud.hasArmor) ItemId.BODY_ARMOR else null
    }
    val equippedHelmet = hud.equippedHelmetItem ?: when (hud.helmetTier) {
        HelmetTier.BEANIE -> ItemId.HAT_BEANIE
        HelmetTier.CAP -> ItemId.HAT_CAP
        HelmetTier.MOTO_HELMET -> ItemId.HELMET_MOTO
        HelmetTier.MILITARY_HELMET -> ItemId.HELMET_MILITARY
        HelmetTier.NONE -> null
    }
    val equippedBackpack = hud.equippedBackpackItem ?: when (hud.backpackLevel) {
        2 -> ItemId.BACKPACK_TRAVEL
        3 -> ItemId.BACKPACK_TACTICAL
        4 -> ItemId.BACKPACK_MILITARY
        else -> null
    }

    val gearInBag = remember(hud.inventory) {
        hud.inventory.filter {
            it.item.category == ItemCategory.ARMOR ||
                it.item.category == ItemCategory.HEADGEAR ||
                it.item.category == ItemCategory.BACKPACK ||
                it.item.category == ItemCategory.WEAPON_MELEE ||
                it.item.category == ItemCategory.WEAPON_RANGED
        }
    }

    val capInt = hud.maxHpCap.roundToInt().coerceAtLeast(1)
    val hpInt = hud.hp.roundToInt().coerceIn(0, capInt)
    val totalArmorPct = ((1f - (1f - hud.armorTier.damageReduction) * (1f - hud.helmetTier.damageReduction)) * 100f)
        .roundToInt()
        .coerceIn(0, 95)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(AshBlack.copy(alpha = 0.82f))
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(16.dp)
            .testTag("character_modal"),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 860.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(BunkerSlate)
                .border(1.5.dp, EmberAmber.copy(alpha = 0.72f), RoundedCornerShape(14.dp))
                .padding(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.Checkroom, contentDescription = null, tint = EmberAmberLight, modifier = Modifier.size(26.dp))
                    Column {
                        Text("ПЕРСОНАЖ И ЭКИПИРОВКА", style = MaterialTheme.typography.titleLarge, color = EmberAmberLight)
                        Text(
                            "Ур. ${hud.level} · HP $hpInt/$capInt · Защита -$totalArmorPct% · ${hud.caps} кр.",
                            style = MaterialTheme.typography.labelMedium,
                            color = BiohazardGreen
                        )
                    }
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        onClick = onOpenInventory,
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("character_to_inventory_button")
                    ) {
                        Icon(Icons.Default.Backpack, contentDescription = null, modifier = Modifier.size(16.dp), tint = EmberAmberLight)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("РЮКЗАК / КРАФТ", color = EmberAmberLight, style = MaterialTheme.typography.labelMedium)
                    }
                    IconButton(
                        onClick = onClose,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("close_character_modal_button")
                    ) {
                        Icon(Icons.Default.Close, contentDescription = "Закрыть", tint = TextPrimary)
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxSize(),
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Левая колонка: живой 3/4 герой + характеристики
                Column(
                    modifier = Modifier
                        .weight(0.39f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(12.dp))
                        .background(BunkerSurface)
                        .border(1.dp, BorderOlive, RoundedCornerShape(12.dp))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(AshBlack.copy(alpha = 0.84f))
                            .border(1.dp, BorderOlive.copy(alpha = 0.7f), RoundedCornerShape(10.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val cx = size.width * 0.5f
                            val cy = size.height * 0.70f
                            scale(scaleX = 2.05f, scaleY = 2.05f, pivot = Offset(cx, cy)) {
                                drawSurvivorCharacter3Quarter(
                                    x = cx,
                                    y = cy,
                                    aimAngle = sin(frameTick * 0.03f) * 0.25f,
                                    facingLeft = false,
                                    walkPhase = frameTick * 0.08f,
                                    isMoving = false,
                                    isCrouching = hud.isCrouching,
                                    isDodging = false,
                                    hitFlashTimer = 0f,
                                    recoilOffset = 0f,
                                    muzzleFlashTimer = 0f,
                                    gender = hud.gender,
                                    appearance = hud.appearance,
                                    backpackLevel = hud.backpackLevel,
                                    armorTier = hud.armorTier,
                                    helmetTier = hud.helmetTier,
                                    hasLegacyArmor = hud.hasArmor,
                                    isFlashlightOn = hud.isFlashlightOn,
                                    battery = hud.battery,
                                    equippedItem = activeSlot?.item,
                                    tick = frameTick,
                                    muzzleStarPath = previewMuzzlePath
                                )
                            }
                        }
                        Text(
                            text = if (hud.gender == SurvivorGender.GIRL) "ВЫЖИВШАЯ" else "ВЫЖИВШИЙ",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary,
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(8.dp)
                        )
                    }

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(AshBlack.copy(alpha = 0.65f))
                            .padding(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        GearStatRow(Icons.Default.HealthAndSafety, "Здоровье", "$hpInt/$capInt" + if (hud.isInfected) " (Зараж.)" else "", if (hud.isInfected) InfectionViolet else BloodCrimson)
                        GearStatRow(Icons.Default.Shield, "Общая броня", "-$totalArmorPct% урона", BiohazardGreen)
                        GearStatRow(Icons.Default.Backpack, "Вместимость", "Ур.${hud.backpackLevel} · ${hud.inventory.size}/${hud.maxSlots} сл. · ${hud.maxWeight.toInt()} кг", EmberAmberLight)
                        val perkText = if (hud.activePerks.isEmpty()) "Откроются с Ур. 2" else hud.activePerks.joinToString { it.title }
                        Text("Навыки: $perkText", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                    }
                }

                // Правая колонка: 4 активных слота + вещи в сумке
                Column(
                    modifier = Modifier
                        .weight(0.61f)
                        .fillMaxHeight(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("НАДЕТО СЕЙЧАС", style = MaterialTheme.typography.labelMedium, color = EmberAmberLight)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        EquippedSlotCard(
                            title = "ГОЛОВА",
                            item = equippedHelmet,
                            subline = if (equippedHelmet != null) "-${(hud.helmetTier.damageReduction * 100).roundToInt()}% ур." else "Пусто",
                            sprites = sprites,
                            canUnequip = equippedHelmet != null,
                            testTag = "unequip_headgear_button",
                            onUnequip = { onUnequipSlot(EquipSlotKind.HEADGEAR) },
                            modifier = Modifier.weight(1f)
                        )
                        EquippedSlotCard(
                            title = "БРОНЯ",
                            item = equippedArmor,
                            subline = if (equippedArmor != null) "-${(hud.armorTier.damageReduction * 100).roundToInt()}% ур." else "Пусто",
                            sprites = sprites,
                            canUnequip = equippedArmor != null,
                            testTag = "unequip_armor_button",
                            onUnequip = { onUnequipSlot(EquipSlotKind.ARMOR) },
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        EquippedSlotCard(
                            title = "РЮКЗАК",
                            item = equippedBackpack,
                            subline = "${hud.maxSlots} сл. / ${hud.maxWeight.toInt()} кг",
                            sprites = sprites,
                            canUnequip = equippedBackpack != null,
                            testTag = "unequip_backpack_button",
                            onUnequip = { onUnequipSlot(EquipSlotKind.BACKPACK) },
                            modifier = Modifier.weight(1f)
                        )
                        EquippedSlotCard(
                            title = "В РУКАХ (СЛОТ ${hud.activeQuickSlot + 1})",
                            item = activeSlot?.item,
                            subline = activeSlot?.let {
                                if (it.item.magSize > 0) "Маг: ${it.magAmmo}/${it.item.magSize}"
                                else "Урон: ${it.item.damage.toInt()}"
                            } ?: "Пусто",
                            sprites = sprites,
                            canUnequip = false,
                            testTag = "equipped_weapon_card",
                            onUnequip = {},
                            modifier = Modifier.weight(1f)
                        )
                    }

                    HorizontalDivider(color = BorderOlive)
                    Text("СНАРЯЖЕНИЕ И ОРУЖИЕ В РЮКЗАКЕ (${gearInBag.size})", style = MaterialTheme.typography.labelMedium, color = EmberAmberLight)

                    if (gearInBag.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(RoundedCornerShape(10.dp))
                                .background(BunkerSurface),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "Ищите броню, шлемы, рюкзаки и оружие в зданиях, ящиках или у Торговца Макса",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary,
                                modifier = Modifier.padding(16.dp)
                            )
                        }
                    } else {
                        LazyColumn(
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            items(gearInBag, key = { it.id }) { slot ->
                                val isWearable = slot.item.category == ItemCategory.ARMOR ||
                                    slot.item.category == ItemCategory.HEADGEAR ||
                                    slot.item.category == ItemCategory.BACKPACK
                                val isActiveWeapon = activeSlot?.id == slot.id
                                val desc = when (slot.item.category) {
                                    ItemCategory.ARMOR -> "Бронежилет · Снижает урон"
                                    ItemCategory.HEADGEAR -> "Защита головы"
                                    ItemCategory.BACKPACK -> when (slot.item) {
                                        ItemId.BACKPACK_TRAVEL -> "Ур.2: 18 слотов, 28 кг"
                                        ItemId.BACKPACK_TACTICAL -> "Ур.3: 22 слота, 35 кг"
                                        ItemId.BACKPACK_MILITARY -> "Ур.4: 28 слотов, 46 кг"
                                        else -> "Рюкзак"
                                    }
                                    ItemCategory.WEAPON_RANGED -> "Огнестрел · Урон ${slot.item.damage.toInt()} · Маг ${slot.magAmmo}/${slot.item.magSize}"
                                    ItemCategory.WEAPON_MELEE -> "Ближний бой · Урон ${slot.item.damage.toInt()} · Прочн ${slot.durability}"
                                    else -> slot.item.shortCode
                                }

                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(BunkerSurface)
                                        .border(1.dp, if (isActiveWeapon) BiohazardGreen else BorderOlive, RoundedCornerShape(8.dp))
                                        .padding(horizontal = 10.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(
                                        modifier = Modifier.weight(1f),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(36.dp)
                                                .clip(RoundedCornerShape(6.dp))
                                                .background(AshBlack)
                                                .border(1.dp, BorderOlive, RoundedCornerShape(6.dp)),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Image(
                                                bitmap = sprites.getItemIcon(slot.item),
                                                contentDescription = slot.item.displayName,
                                                filterQuality = FilterQuality.None,
                                                modifier = Modifier.size(28.dp)
                                            )
                                        }
                                        Column {
                                            Text(slot.item.displayName, style = MaterialTheme.typography.titleSmall, color = TextPrimary, fontWeight = FontWeight.Bold)
                                            Text(desc, style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                                        }
                                    }

                                    if (isWearable) {
                                        Button(
                                            onClick = { onEquipItem(slot.id) },
                                            modifier = Modifier
                                                .defaultMinSize(minHeight = 48.dp)
                                                .testTag("equip_item_${slot.item.name}")
                                        ) {
                                            Text("НАДЕТЬ", style = MaterialTheme.typography.labelMedium)
                                        }
                                    } else {
                                        Button(
                                            onClick = { onEquipWeaponToHand(slot.id) },
                                            enabled = !isActiveWeapon,
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = if (isActiveWeapon) BiohazardGreen else EmberAmber
                                            ),
                                            modifier = Modifier
                                                .defaultMinSize(minHeight = 48.dp)
                                                .testTag("equip_weapon_${slot.item.name}")
                                        ) {
                                            Text(if (isActiveWeapon) "В РУКАХ" else "В РУКИ", style = MaterialTheme.typography.labelMedium)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EquippedSlotCard(
    title: String,
    item: ItemId?,
    subline: String,
    sprites: SpriteCache,
    canUnequip: Boolean,
    testTag: String,
    onUnequip: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(BunkerSurfaceElevated)
            .border(1.dp, if (item != null) EmberAmber.copy(alpha = 0.65f) else BorderOlive, RoundedCornerShape(10.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(AshBlack)
                .border(1.dp, BorderOlive, RoundedCornerShape(8.dp)),
            contentAlignment = Alignment.Center
        ) {
            if (item != null) {
                Image(
                    bitmap = sprites.getItemIcon(item),
                    contentDescription = item.displayName,
                    filterQuality = FilterQuality.None,
                    modifier = Modifier.size(30.dp)
                )
            } else {
                Icon(
                    imageVector = when (title) {
                        "ГОЛОВА" -> Icons.Default.Security
                        "БРОНЯ" -> Icons.Default.Shield
                        "РЮКЗАК" -> Icons.Default.Backpack
                        else -> Icons.Default.GpsFixed
                    },
                    contentDescription = title,
                    tint = TextSecondary,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.labelSmall, fontSize = 9.sp, color = TextSecondary)
            Text(
                text = item?.displayName ?: "Не надето",
                style = MaterialTheme.typography.labelMedium,
                color = if (item != null) TextPrimary else TextSecondary,
                maxLines = 1
            )
            Text(subline, style = MaterialTheme.typography.labelSmall, fontSize = 10.sp, color = BiohazardGreen)
        }
        if (canUnequip) {
            OutlinedButton(
                onClick = onUnequip,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag(testTag)
            ) {
                Text("СНЯТЬ", style = MaterialTheme.typography.labelSmall, color = EmberAmberLight)
            }
        }
    }
}

@Composable
private fun GearStatRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    value: String,
    tint: Color
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(14.dp))
            Text(label, style = MaterialTheme.typography.labelSmall, color = TextSecondary)
        }
        Text(value, style = MaterialTheme.typography.labelSmall, color = TextPrimary, fontWeight = FontWeight.Bold)
    }
}
