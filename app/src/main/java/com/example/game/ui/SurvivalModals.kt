package com.example.game.ui

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Backpack
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Checkroom
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.LocalHospital
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Widgets
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.game.data.*
import com.example.ui.theme.*

@Composable
fun InventoryCraftModal(
    hud: HudSnapshot,
    onUse: (String) -> Unit,
    onDrop: (String) -> Unit,
    onAssignQuickSlot: (String, Int) -> Unit,
    onCraft: (CraftRecipe) -> Unit,
    onCraftTabOpened: () -> Unit = {},
    onOpenCharacter: () -> Unit = {},
    onClose: () -> Unit
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    val context = LocalContext.current
    val sprites = remember(context) { SpriteCache(context) }

    val highlightCraft = hud.tutorialStep == TutorialStep.OPEN_CRAFT
    val pulseTransition = rememberInfiniteTransition(label = "craftTut")
    val pulseAlpha by pulseTransition.animateFloat(
        initialValue = 0.45f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(650), RepeatMode.Reverse),
        label = "craftAlpha"
    )

    ModalShell(
        title = "РЮКЗАК УР.${hud.backpackLevel} (${hud.inventory.size}/${hud.maxSlots} · ${"%.1f".format(hud.usedWeight)}/${hud.maxWeight.toInt()} кг)",
        onClose = onClose
    ) {
        // Квестовая цель + быстрый переход к экипировке персонажа
        val hasTrans = hud.inventory.any { it.item == ItemId.QUEST_TRANSMITTER }
        val hasBat = hud.inventory.any { it.item == ItemId.QUEST_BATTERY }
        val hasEnc = hud.inventory.any { it.item == ItemId.QUEST_ENCRYPTOR }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(BunkerSurfaceElevated)
                .border(1.dp, EmberAmber.copy(alpha = 0.55f), RoundedCornerShape(8.dp))
                .padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Эвакуация (${hud.questPartsCount}/3):", style = MaterialTheme.typography.labelLarge, color = EmberAmberLight)
                QuestChip("Плата", hasTrans)
                QuestChip("Аккум.", hasBat)
                QuestChip("Шифр.", hasEnc)
            }
            OutlinedButton(
                onClick = onOpenCharacter,
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("open_character_from_inventory")
            ) {
                Icon(Icons.Default.Checkroom, contentDescription = null, tint = EmberAmberLight, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("СНАРЯЖЕНИЕ", style = MaterialTheme.typography.labelMedium, color = EmberAmberLight)
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        TabRow(selectedTabIndex = selectedTab, containerColor = BunkerSurface, contentColor = EmberAmberLight) {
            Tab(
                selected = selectedTab == 0,
                onClick = { selectedTab = 0 },
                text = { Text("ИНВЕНТАРЬ") },
                modifier = Modifier.testTag("inventory_tab_button")
            )
            Tab(
                selected = selectedTab == 1,
                onClick = {
                    selectedTab = 1
                    onCraftTabOpened()
                },
                text = {
                    Text(
                        text = if (highlightCraft) "★ КРАФТ И БАЗА" else "КРАФТ И БАЗА",
                        color = if (highlightCraft) EmberAmberLight.copy(alpha = pulseAlpha) else Color.Unspecified,
                        fontWeight = if (highlightCraft) FontWeight.Bold else FontWeight.Normal
                    )
                },
                modifier = Modifier
                    .then(
                        if (highlightCraft) Modifier.border(1.5.dp, EmberAmberLight.copy(alpha = pulseAlpha), RoundedCornerShape(6.dp))
                        else Modifier
                    )
                    .testTag("craft_tab_button")
            )
        }

        Spacer(modifier = Modifier.height(8.dp))

        if (selectedTab == 0) {
            if (highlightCraft) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(EmberAmber.copy(alpha = 0.16f))
                        .border(1.dp, EmberAmberLight, RoundedCornerShape(8.dp))
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = "Обучение: переключитесь на вкладку «КРАФТ И БАЗА» сверху, чтобы скрафтить бинт, мачете или рюкзак!",
                        style = MaterialTheme.typography.labelSmall,
                        color = EmberAmberLight
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
            }
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxSize()) {
                items(hud.inventory, key = { it.id }) { slot ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(BunkerSurface)
                            .border(1.dp, BorderOlive, RoundedCornerShape(8.dp))
                            .padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            ItemPixelIconBox(sprites, slot.item)
                            Column {
                                Text("${slot.item.displayName} x${slot.count}", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                                val detail = buildString {
                                    append("Вес: ${"%.2f".format(slot.item.weight * slot.count)} кг")
                                    if (slot.item.maxDurability > 0) append(" · Прочн: ${slot.durability}/${slot.item.maxDurability}")
                                    if (slot.item.magSize > 0) append(" · Маг: ${slot.magAmmo}/${slot.item.magSize}")
                                }
                                Text(detail, style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (slot.item.category in listOf(
                                    ItemCategory.WEAPON_MELEE, ItemCategory.WEAPON_RANGED, ItemCategory.THROWABLE,
                                    ItemCategory.MEDICAL, ItemCategory.FOOD_WATER, ItemCategory.STRUCTURE_KIT
                                )
                            ) {
                                for (q in 0..3) {
                                    OutlinedButton(
                                        onClick = { onAssignQuickSlot(slot.id, q) },
                                        contentPadding = PaddingValues(0.dp),
                                        modifier = Modifier.size(38.dp)
                                    ) { Text("${q + 1}", style = MaterialTheme.typography.labelSmall) }
                                }
                            }
                            if (slot.item.category in listOf(
                                    ItemCategory.MEDICAL, ItemCategory.FOOD_WATER, ItemCategory.STRUCTURE_KIT,
                                    ItemCategory.BACKPACK, ItemCategory.ARMOR, ItemCategory.HEADGEAR
                                ) || slot.item == ItemId.FUEL
                            ) {
                                val actionTitle = when (slot.item.category) {
                                    ItemCategory.ARMOR, ItemCategory.HEADGEAR, ItemCategory.BACKPACK -> "НАДЕТЬ"
                                    else -> "ИСП."
                                }
                                Button(
                                    onClick = { onUse(slot.id) },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                    modifier = Modifier.defaultMinSize(minHeight = 44.dp)
                                ) { Text(actionTitle, style = MaterialTheme.typography.labelSmall) }
                            }
                            if (slot.item.category != ItemCategory.QUEST) {
                                OutlinedButton(
                                    onClick = { onDrop(slot.id) },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                    modifier = Modifier.defaultMinSize(minHeight = 44.dp)
                                ) { Text("ВЫБР.", style = MaterialTheme.typography.labelSmall, color = BloodCrimson) }
                            }
                        }
                    }
                }
            }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxSize()) {
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(BunkerSurfaceElevated)
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (hud.isNearCampfire) "Костёр рядом: доступны ВСЕ рецепты, включая жарку мяса и мачете"
                            else "Доступен полевой крафт. Для ковки и жарки подойдите к костру",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (hud.isNearCampfire) BiohazardGreen else TextSecondary
                        )
                    }
                }
                items(CraftingCatalog.recipes, key = { it.id }) { recipe ->
                    val hasIngredients = recipe.ingredients.all { ing ->
                        hud.inventory.filter { it.item == ing.item }.sumOf { it.count } >= ing.count
                    }
                    val campfireOk = !recipe.requiresCampfire || hud.isNearCampfire
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(BunkerSurface)
                            .border(1.dp, if (hasIngredients && campfireOk) BiohazardGreen.copy(alpha = 0.65f) else BorderOlive, RoundedCornerShape(8.dp))
                            .padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            ItemPixelIconBox(sprites, recipe.output)
                            Column {
                                Text("${recipe.output.displayName} x${recipe.outputCount}", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                                val ingText = recipe.ingredients.joinToString(" + ") { "${it.item.displayName} x${it.count}" }
                                Text(
                                    text = if (recipe.requiresCampfire) "$ingText · (Нужен костёр)" else ingText,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (campfireOk) TextSecondary else EmberAmber
                                )
                            }
                        }
                        Button(
                            onClick = { onCraft(recipe) },
                            enabled = hasIngredients && campfireOk,
                            modifier = Modifier
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("craft_recipe_${recipe.id}")
                        ) { Text("СОЗДАТЬ", style = MaterialTheme.typography.labelMedium) }
                    }
                }
            }
        }
    }
}

@Composable
private fun QuestChip(label: String, collected: Boolean) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(4.dp))
            .background(if (collected) BiohazardGreen.copy(alpha = 0.25f) else AshBlack)
            .border(1.dp, if (collected) BiohazardGreen else BorderOlive, RoundedCornerShape(4.dp))
            .padding(horizontal = 6.dp, vertical = 2.dp)
    ) {
        Text(
            text = if (collected) "✓ $label" else label,
            style = MaterialTheme.typography.labelSmall,
            color = if (collected) BiohazardGreen else TextSecondary
        )
    }
}

@Composable
fun PerkSelectionModal(
    level: Int,
    choices: List<PerkId>,
    onSelect: (PerkId) -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(AshBlack.copy(alpha = 0.85f))
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(20.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 780.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(BunkerSlate)
                .border(2.dp, EmberAmberLight, RoundedCornerShape(16.dp))
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("ПОВЫШЕНИЕ УРОВНЯ (УР. $level)", style = MaterialTheme.typography.titleLarge, color = EmberAmberLight)
            Text("Выберите 1 навык выжившего", style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                choices.forEach { perk ->
                    Surface(
                        onClick = { onSelect(perk) },
                        color = BunkerSurface,
                        shape = RoundedCornerShape(10.dp),
                        border = androidx.compose.foundation.BorderStroke(1.5.dp, EmberAmber.copy(alpha = 0.72f)),
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 128.dp)
                            .testTag("perk_card_${perk.name}")
                    ) {
                        Column(
                            modifier = Modifier.fillMaxSize().padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(perk.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = EmberAmberLight)
                            Text(perk.description, style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
                            Spacer(modifier = Modifier.weight(1f))
                            Text("ВЫБРАТЬ", style = MaterialTheme.typography.labelMedium, color = BiohazardGreen)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ContainerLootModal(
    title: String,
    items: List<InventorySlot>,
    usedSlots: Int,
    maxSlots: Int,
    usedWeight: Float,
    maxWeight: Float,
    onTake: (InventorySlot) -> Unit,
    onTakeAll: (() -> Unit)?,
    onClose: () -> Unit
) {
    ModalShell(
        title = title,
        subtitle = "Рюкзак: $usedSlots/$maxSlots слотов · ${"%.1f".format(usedWeight)}/${maxWeight.toInt()} кг",
        onClose = onClose
    ) {
        if (onTakeAll != null && items.isNotEmpty()) {
            Button(
                onClick = onTakeAll,
                modifier = Modifier.fillMaxWidth().height(46.dp).testTag("take_all_button")
            ) {
                Text("ЗАБРАТЬ ВСЁ (${items.size})")
            }
            Spacer(modifier = Modifier.height(8.dp))
        }
        if (items.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("Контейнер пуст", color = TextSecondary)
            }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(items, key = { it.id }) { slot ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(BunkerSurface)
                            .border(1.dp, BorderOlive.copy(alpha = 0.65f), RoundedCornerShape(8.dp))
                            .padding(10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            ItemCategoryBadge(slot.item.category)
                            Column {
                                Text("${slot.item.displayName} x${slot.count}", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                                Text(
                                    "Вес: ${"%.2f".format(slot.item.weight * slot.count)} кг",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TextSecondary
                                )
                            }
                        }
                        Button(
                            onClick = { onTake(slot) },
                            modifier = Modifier.defaultMinSize(minHeight = 44.dp).testTag("take_item_${slot.id}")
                        ) { Text("ВЗЯТЬ") }
                    }
                }
            }
        }
    }
}

@Composable
fun StashTransferModal(
    stash: StashSnapshot,
    onTakeFromStash: (InventorySlot) -> Unit,
    onPutInStash: (InventorySlot) -> Unit,
    onClose: () -> Unit
) {
    ModalShell(title = "ЯЩИК ХРАНЕНИЯ БАЗЫ", onClose = onClose) {
        Row(modifier = Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(modifier = Modifier.weight(1f)) {
                Text("В ящике (${stash.storedItems.size})", style = MaterialTheme.typography.titleMedium, color = EmberAmberLight)
                Spacer(modifier = Modifier.height(6.dp))
                LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(stash.storedItems, key = { it.id }) { slot ->
                        Row(
                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp)).background(BunkerSurface).padding(8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                ItemCategoryBadge(slot.item.category)
                                Text("${slot.item.shortCode} x${slot.count}", color = TextPrimary)
                            }
                            Button(onClick = { onTakeFromStash(slot) }) { Text("ВЗЯТЬ") }
                        }
                    }
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text("В рюкзаке (${stash.inventoryItems.size})", style = MaterialTheme.typography.titleMedium, color = BiohazardGreen)
                Spacer(modifier = Modifier.height(6.dp))
                LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(stash.inventoryItems, key = { it.id }) { slot ->
                        Row(
                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp)).background(BunkerSurface).padding(8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                ItemCategoryBadge(slot.item.category)
                                Text("${slot.item.shortCode} x${slot.count}", color = TextPrimary)
                            }
                            OutlinedButton(onClick = { onPutInStash(slot) }) { Text("ПОЛОЖ.") }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ItemPixelIconBox(sprites: SpriteCache, item: ItemId) {
    Box(
        modifier = Modifier
            .size(36.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(AshBlack.copy(alpha = 0.84f))
            .border(1.dp, BorderOlive.copy(alpha = 0.75f), RoundedCornerShape(6.dp)),
        contentAlignment = Alignment.Center
    ) {
        Image(
            bitmap = sprites.getItemIcon(item),
            contentDescription = item.displayName,
            filterQuality = FilterQuality.None,
            modifier = Modifier.size(28.dp)
        )
    }
}

@Composable
private fun ItemCategoryBadge(category: ItemCategory) {
    val (icon, tint) = when (category) {
        ItemCategory.WEAPON_MELEE, ItemCategory.WEAPON_RANGED -> Icons.Default.GpsFixed to EmberAmberLight
        ItemCategory.THROWABLE -> Icons.Default.LocalFireDepartment to BloodCrimson
        ItemCategory.AMMO -> Icons.Default.Widgets to StaminaGold
        ItemCategory.MEDICAL -> Icons.Default.LocalHospital to BiohazardGreen
        ItemCategory.FOOD_WATER -> Icons.Default.Restaurant to ThirstCyan
        ItemCategory.QUEST -> Icons.Default.Star to Color(0xFFFFD54F)
        ItemCategory.BACKPACK -> Icons.Default.Backpack to EmberAmber
        ItemCategory.ARMOR -> Icons.Default.Security to BiohazardGreen
        ItemCategory.HEADGEAR -> Icons.Default.Security to EmberAmberLight
        ItemCategory.RESOURCE, ItemCategory.STRUCTURE_KIT -> Icons.Default.Build to TextSecondary
    }
    Box(
        modifier = Modifier
            .size(32.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(tint.copy(alpha = 0.16f))
            .border(1.dp, tint.copy(alpha = 0.55f), RoundedCornerShape(6.dp)),
        contentAlignment = Alignment.Center
    ) {
        Icon(imageVector = icon, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
    }
}

@Composable
fun SettingsModal(
    settings: GameSettings,
    showExitToMenu: Boolean,
    musicMotifName: String = "Пепельный реквием",
    onRegenerateMusic: () -> Unit = {},
    onUpdate: (GameSettings) -> Unit,
    onMainMenu: () -> Unit,
    onClose: () -> Unit
) {
    ModalShell(title = "НАСТРОЙКИ И ОПТИМИЗАЦИЯ", onClose = onClose) {
        LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Ограничение кадров (FPS)", color = TextPrimary)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = settings.targetFps == 30, onClick = { onUpdate(settings.copy(targetFps = 30)) }, label = { Text("30 FPS") })
                        FilterChip(selected = settings.targetFps == 60, onClick = { onUpdate(settings.copy(targetFps = 60)) }, label = { Text("60 FPS") })
                    }
                }
            }
            item {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Динамический свет / тени (Fog of War)", color = TextPrimary)
                    Switch(checked = settings.highQualityLighting, onCheckedChange = { onUpdate(settings.copy(highQualityLighting = it)) })
                }
            }
            item {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Подсказки обучения", color = TextPrimary)
                    Switch(checked = settings.showTutorial, onCheckedChange = { onUpdate(settings.copy(showTutorial = it)) })
                }
            }
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(BunkerSurface)
                        .border(1.dp, BorderOlive, RoundedCornerShape(8.dp))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.MusicNote, contentDescription = null, tint = EmberAmberLight, modifier = Modifier.size(18.dp))
                        Column {
                            Text("Генерация саундтрека", style = MaterialTheme.typography.labelLarge, color = TextPrimary)
                            Text("Тема: $musicMotifName", style = MaterialTheme.typography.labelSmall, color = EmberAmberLight)
                        }
                    }
                    OutlinedButton(
                        onClick = onRegenerateMusic,
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("regenerate_music_button")
                    ) {
                        Text("СМЕНИТЬ ТЕМУ", color = EmberAmberLight)
                    }
                }
            }
            item {
                Text("Громкость музыки и окружения: ${(settings.musicVolume * 100).toInt()}%", color = TextPrimary)
                Slider(value = settings.musicVolume, onValueChange = { onUpdate(settings.copy(musicVolume = it)) })
            }
            item {
                Text("Громкость эффектов (выстрелы/крики): ${(settings.sfxVolume * 100).toInt()}%", color = TextPrimary)
                Slider(value = settings.sfxVolume, onValueChange = { onUpdate(settings.copy(sfxVolume = it)) })
            }
            if (showExitToMenu) {
                item {
                    OutlinedButton(onClick = onMainMenu, modifier = Modifier.fillMaxWidth().height(48.dp)) {
                        Text("ВЫЙТИ В ГЛАВНОЕ МЕНЮ", color = BloodCrimson)
                    }
                }
            }
        }
    }
}

@Composable
private fun ModalShell(
    title: String,
    subtitle: String? = null,
    onClose: () -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(AshBlack.copy(alpha = 0.78f))
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(16.dp),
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
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.titleLarge, color = EmberAmberLight)
                    if (subtitle != null) {
                        Text(subtitle, style = MaterialTheme.typography.labelMedium, color = BiohazardGreen)
                    }
                }
                IconButton(onClick = onClose, modifier = Modifier.size(48.dp).testTag("close_modal_button")) {
                    Icon(Icons.Default.Close, contentDescription = "Закрыть", tint = TextPrimary)
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            content()
        }
    }
}

@Composable
fun TraderShopModal(
    shop: TraderShopSnapshot,
    usedSlots: Int,
    maxSlots: Int,
    onBuy: (TraderOffer) -> Unit,
    onSell: (InventorySlot) -> Unit,
    onAcceptContract: () -> Unit,
    onClaimContract: () -> Unit,
    onClose: () -> Unit
) {
    var selectedTab by remember { mutableIntStateOf(0) }

    ModalShell(
        title = "ТОРГОВЕЦ МАКС · БУНКЕР",
        subtitle = "Крышки: ${shop.caps} кр. · Рюкзак: $usedSlots/$maxSlots · Выполнено контрактов: ${shop.completedContracts}",
        onClose = onClose
    ) {
        // Блок контрактов Макса
        val c = shop.activeContract
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(BunkerSurfaceElevated)
                .border(1.dp, EmberAmber.copy(alpha = 0.65f), RoundedCornerShape(8.dp))
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (c == null) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("НОВЫЙ КОНТРАКТ ДОСТУПЕН", style = MaterialTheme.typography.titleMedium, color = EmberAmberLight)
                    Text("Берите задания на зачистку и доставку за крышки и боеприпасы", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                }
                Button(
                    onClick = onAcceptContract,
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("accept_contract_button")
                ) { Text("ВЗЯТЬ КОНТРАКТ") }
            } else {
                val ready = c.currentCount >= c.targetCount
                Column(modifier = Modifier.weight(1f)) {
                    Text(c.title, style = MaterialTheme.typography.titleMedium, color = if (ready) BiohazardGreen else TextPrimary)
                    Text(
                        "Прогресс: ${c.currentCount}/${c.targetCount} · Награда: ${c.rewardCaps} кр.${c.rewardItem?.let { " + ${it.shortCode} x${c.rewardItemCount}" } ?: ""}",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (ready) BiohazardGreen else EmberAmberLight
                    )
                }
                Button(
                    onClick = onClaimContract,
                    enabled = ready,
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("claim_contract_button")
                ) { Text(if (ready) "ЗАБРАТЬ НАГРАДУ" else "В ПРОЦЕССЕ") }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        TabRow(selectedTabIndex = selectedTab, containerColor = BunkerSurface, contentColor = EmberAmberLight) {
            Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }, text = { Text("КУПИТЬ ПРИПАСЫ") })
            Tab(selected = selectedTab == 1, onClick = { selectedTab = 1 }, text = { Text("ПРОДАТЬ ИЗ РЮКЗАКА (${shop.sellableItems.size})") })
        }

        Spacer(modifier = Modifier.height(8.dp))

        if (selectedTab == 0) {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxSize()) {
                items(shop.buyOffers, key = { "${it.item.name}_${it.count}" }) { offer ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(BunkerSurface)
                            .border(1.dp, BorderOlive, RoundedCornerShape(8.dp))
                            .padding(10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            ItemCategoryBadge(offer.item.category)
                            Column {
                                Text("${offer.item.displayName} x${offer.count}", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                                Text("Цена: ${offer.priceCaps} крышек · Вес: ${"%.2f".format(offer.item.weight * offer.count)} кг", style = MaterialTheme.typography.labelSmall, color = StaminaGold)
                            }
                        }
                        Button(
                            onClick = { onBuy(offer) },
                            enabled = shop.caps >= offer.priceCaps,
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("buy_${offer.item.name}")
                        ) { Text("КУПИТЬ (${offer.priceCaps})") }
                    }
                }
            }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxSize()) {
                items(shop.sellableItems, key = { it.id }) { slot ->
                    val sellPrice = (slot.item.basePriceCaps * 0.55f).toInt().coerceAtLeast(2)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(BunkerSurface)
                            .border(1.dp, BorderOlive, RoundedCornerShape(8.dp))
                            .padding(10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            ItemCategoryBadge(slot.item.category)
                            Column {
                                Text("${slot.item.displayName} x${slot.count}", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                                Text("Цена продажи: +$sellPrice кр. за шт.", style = MaterialTheme.typography.labelSmall, color = BiohazardGreen)
                            }
                        }
                        OutlinedButton(
                            onClick = { onSell(slot) },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("sell_${slot.id}")
                        ) { Text("ПРОДАТЬ +$sellPrice") }
                    }
                }
            }
        }
    }
}

@Composable
fun QuestLogModal(
    quests: List<QuestEntry>,
    storyChapters: List<StoryChapterInfo> = emptyList(),
    activeWaypoint: NavWaypoint?,
    onSelectQuestWaypoint: (QuestEntry) -> Unit,
    onOpenStory: (String) -> Unit = {},
    onSelectStoryWaypoint: (StoryChapterInfo) -> Unit = {},
    onClearWaypoint: () -> Unit,
    onClose: () -> Unit
) {
    var selectedTab by remember { mutableIntStateOf(0) }

    ModalShell(
        title = "СЮЖЕТ И ЗАДАЧИ ВЫЖИВАНИЯ",
        subtitle = "Читайте сюжетные главы, сайд-стори персонажей и ставьте точки на мини-карте",
        onClose = onClose
    ) {
        if (activeWaypoint != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(0xFF10242B))
                    .border(1.dp, Color(0xFF29E3FF), RoundedCornerShape(8.dp))
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Активная точка на карте: ${activeWaypoint.name}",
                    style = MaterialTheme.typography.labelMedium,
                    color = Color(0xFF29E3FF)
                )
                TextButton(
                    onClick = onClearWaypoint,
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("quest_clear_waypoint_button")
                ) {
                    Text("СБРОСИТЬ", color = TextSecondary)
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
        }

        TabRow(selectedTabIndex = selectedTab, containerColor = BunkerSurface, contentColor = EmberAmberLight) {
            Tab(
                selected = selectedTab == 0,
                onClick = { selectedTab = 0 },
                text = { Text("СЮЖЕТ И ИСТОРИИ (${storyChapters.size})") },
                modifier = Modifier.testTag("story_tab_button")
            )
            Tab(
                selected = selectedTab == 1,
                onClick = { selectedTab = 1 },
                text = { Text("ЗАДАЧИ И КАРТА (${quests.size})") },
                modifier = Modifier.testTag("tasks_tab_button")
            )
        }

        Spacer(modifier = Modifier.height(8.dp))

        if (selectedTab == 0) {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxSize()) {
                items(storyChapters, key = { it.id }) { ch ->
                    val badgeColor = if (ch.isMainStory) EmberAmberLight else ThirstCyan
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(BunkerSurface)
                            .border(
                                width = if (ch.isCompleted) 1.2.dp else 1.dp,
                                color = if (ch.isCompleted) BiohazardGreen.copy(alpha = 0.7f) else badgeColor.copy(alpha = 0.6f),
                                shape = RoundedCornerShape(10.dp)
                            )
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(badgeColor.copy(alpha = 0.2f))
                                        .border(1.dp, badgeColor, RoundedCornerShape(4.dp))
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        text = if (ch.isMainStory) "ГЛАВА ${ch.chapterNumber}" else "САЙД-СТОРИ",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = badgeColor,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                Text(
                                    text = if (ch.isCompleted) "✓ ${ch.title}" else ch.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = if (ch.isCompleted) BiohazardGreen else TextPrimary,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                        Text(
                            text = ch.summary,
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = { onOpenStory(ch.id) },
                                enabled = ch.isUnlocked,
                                modifier = Modifier
                                    .weight(1f)
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag("read_story_${ch.id}")
                            ) {
                                Icon(Icons.AutoMirrored.Filled.MenuBook, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(if (ch.isUnlocked) "ЧИТАТЬ ДИАЛОГ" else "ПОКА ЗАКРЫТО")
                            }
                            OutlinedButton(
                                onClick = { onSelectStoryWaypoint(ch) },
                                modifier = Modifier
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag("nav_story_${ch.id}")
                            ) {
                                Text("НА КАРТУ →", color = Color(0xFF29E3FF))
                            }
                        }
                    }
                }
            }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxSize()) {
                items(quests, key = { it.id }) { q ->
                    val isSelected = activeWaypoint != null &&
                        kotlin.math.abs(activeWaypoint.x - q.targetX) < 12f &&
                        kotlin.math.abs(activeWaypoint.y - q.targetY) < 12f
                    Surface(
                        onClick = { onSelectQuestWaypoint(q) },
                        color = if (isSelected) Color(0xFF132A30) else BunkerSurface,
                        shape = RoundedCornerShape(10.dp),
                        border = androidx.compose.foundation.BorderStroke(
                            width = if (isSelected) 1.5.dp else 1.dp,
                            color = when {
                                isSelected -> Color(0xFF29E3FF)
                                q.isCompleted -> BiohazardGreen.copy(alpha = 0.7f)
                                else -> BorderOlive
                            }
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 64.dp)
                            .testTag("quest_entry_${q.id}")
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(
                                modifier = Modifier.weight(1f).padding(end = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = if (q.isCompleted) "✓ ${q.title}" else q.title,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = if (q.isCompleted) BiohazardGreen else EmberAmberLight
                                    )
                                }
                                Text(
                                    text = q.description,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextSecondary
                                )
                            }
                            Column(
                                horizontalAlignment = Alignment.End,
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(if (q.isCompleted) BiohazardGreen.copy(alpha = 0.2f) else AshBlack)
                                        .border(1.dp, if (q.isCompleted) BiohazardGreen else BorderOlive, RoundedCornerShape(6.dp))
                                        .padding(horizontal = 8.dp, vertical = 3.dp)
                                ) {
                                    Text(
                                        text = q.progressText,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (q.isCompleted) BiohazardGreen else TextPrimary
                                    )
                                }
                                Text(
                                    text = if (isSelected) "НА КАРТЕ" else "ПОКАЗАТЬ →",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isSelected) Color(0xFF29E3FF) else EmberAmberLight
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
