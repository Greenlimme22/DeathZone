package com.example.game.engine

import com.example.game.data.*
import kotlin.math.hypot

/**
 * Система прогрессии (XP, уровни, roguelite-выбор 1 из 3 перков) и динамические мини-квесты.
 */
class ProgressionManager {
    val activePerks = mutableListOf<PerkId>()
    var pendingPerkChoices: List<PerkId> = emptyList()
        private set

    var questStage: Int = 0 // 0..4

    var onLevelUpCallback: ((List<PerkId>) -> Unit)? = null

    fun reset() {
        activePerks.clear()
        pendingPerkChoices = emptyList()
        questStage = 0
    }

    fun restore(perks: List<PerkId>, stage: Int) {
        activePerks.clear()
        activePerks.addAll(perks)
        pendingPerkChoices = emptyList()
        questStage = stage.coerceIn(0, 4)
    }

    fun hasPerk(perk: PerkId): Boolean = activePerks.contains(perk)

    fun grantXp(survivor: SurvivorState, amount: Int) {
        if (amount <= 0) return
        survivor.xp += amount
        while (survivor.xp >= GameBalance.xpForNextLevel(survivor.level)) {
            survivor.xp -= GameBalance.xpForNextLevel(survivor.level)
            survivor.level++
            val available = PerkId.entries.filterNot { activePerks.contains(it) }
            if (available.isNotEmpty()) {
                pendingPerkChoices = available.shuffled().take(3)
                onLevelUpCallback?.invoke(pendingPerkChoices)
            }
        }
    }

    fun selectPerk(perk: PerkId, survivor: SurvivorState) {
        if (!activePerks.contains(perk)) {
            activePerks.add(perk)
            if (perk == PerkId.HARDENED) {
                survivor.bonusMaxHp += 20f
                survivor.maxHpCap += 20f
                survivor.hp = (survivor.hp + 20f).coerceAtMost(survivor.maxHpCap)
            }
        }
        pendingPerkChoices = emptyList()
    }

    fun computeActiveQuest(
        survivor: SurvivorState,
        inventory: List<InventorySlot>,
        containers: List<LootContainer>,
        towerState: RadioTowerState,
        airdrop: AirdropState
    ): ActiveQuest {
        // Приоритет 1: Аирдроп, если сброшен и ещё не пустой
        if (airdrop.active) {
            val dropContainer = containers.firstOrNull { it.id == airdrop.containerId }
            if (dropContainer != null && (!dropContainer.searched || dropContainer.items.isNotEmpty())) {
                return ActiveQuest(
                    type = QuestType.COLLECT_TOWER_PARTS,
                    title = "Аирдроп: забрать груз",
                    targetX = airdrop.x,
                    targetY = airdrop.y,
                    progressText = "${hypot(airdrop.x - survivor.x, airdrop.y - survivor.y).toInt() / 32} м"
                )
            }
        }

        // Подсчёт деталей вышки
        val hasTransmitter = inventory.any { it.item == ItemId.QUEST_TRANSMITTER }
        val hasBattery = inventory.any { it.item == ItemId.QUEST_BATTERY }
        val hasEncryptor = inventory.any { it.item == ItemId.QUEST_ENCRYPTOR }
        val partsCount = listOf(hasTransmitter, hasBattery, hasEncryptor).count { it }

        if (towerState.phase != TowerPhase.INACTIVE && towerState.phase != TowerPhase.EVACUATED) {
            return ActiveQuest(
                type = QuestType.ACTIVATE_AND_EVACUATE,
                title = "Оборона: эвакуация у вышки",
                targetX = towerState.helipadX,
                targetY = towerState.helipadY,
                progressText = "${towerState.holdoutRemainingSec.toInt()}с"
            )
        }

        if (partsCount >= 3 && !towerState.endlessMode) {
            return ActiveQuest(
                type = QuestType.ACTIVATE_AND_EVACUATE,
                title = "Активировать Радиовышку",
                targetX = towerState.towerX,
                targetY = towerState.towerY,
                progressText = "3/3 детали"
            )
        }

        // Промежуточные мини-квесты ведут к ключевым локациям с деталями
        val medCont = containers.firstOrNull { it.id == "loot_med" }
        val gasCont = containers.firstOrNull { it.id == "loot_gas" }
        val milCont = containers.firstOrNull { it.id == "loot_mil_1" }
        val gasDone = gasCont?.searched == true
        val medDone = medCont?.searched == true
        val milDone = milCont?.searched == true

        return when {
            !medDone && !hasTransmitter -> {
                questStage = 0
                ActiveQuest(
                    type = QuestType.CLEAR_CLINIC,
                    title = "Медпункт: Плата передатчика",
                    targetX = medCont?.x ?: 1780f,
                    targetY = medCont?.y ?: 1620f,
                    progressText = "$partsCount/3 дет."
                )
            }
            !gasDone && !hasBattery -> {
                questStage = 1
                ActiveQuest(
                    type = QuestType.LOOT_GAS_STATION,
                    title = "Заправка: Тяговый аккумулятор",
                    targetX = gasCont?.x ?: 1840f,
                    targetY = gasCont?.y ?: 4225f,
                    progressText = "$partsCount/3 дет."
                )
            }
            !milDone && !hasEncryptor -> {
                questStage = 2
                ActiveQuest(
                    type = QuestType.REACH_CHECKPOINT,
                    title = "Военный КПП: Шифратор",
                    targetX = milCont?.x ?: 5810f,
                    targetY = milCont?.y ?: 3020f,
                    progressText = "$partsCount/3 дет."
                )
            }
            else -> {
                questStage = 3
                ActiveQuest(
                    type = QuestType.ACTIVATE_AND_EVACUATE,
                    title = "Радиовышка (Эвакуация)",
                    targetX = towerState.towerX,
                    targetY = towerState.towerY,
                    progressText = "$partsCount/3 дет."
                )
            }
        }
    }

    fun buildQuestEntries(
        survivor: SurvivorState,
        inventory: List<InventorySlot>,
        containers: List<LootContainer>,
        towerState: RadioTowerState,
        airdrop: AirdropState,
        zone: GeneratedZone,
        activeContract: TraderContract?
    ): List<QuestEntry> {
        val list = mutableListOf<QuestEntry>()
        val hasTransmitter = inventory.any { it.item == ItemId.QUEST_TRANSMITTER }
        val hasBattery = inventory.any { it.item == ItemId.QUEST_BATTERY }
        val hasEncryptor = inventory.any { it.item == ItemId.QUEST_ENCRYPTOR }
        val partsCount = listOf(hasTransmitter, hasBattery, hasEncryptor).count { it }

        val campCont = containers.firstOrNull { it.id == "loot_camp" || it.id == "loot_heli_wreck" }
        val medCont = containers.firstOrNull { it.id == "loot_med" }
        val gasCont = containers.firstOrNull { it.id == "loot_gas" }
        val milCont = containers.firstOrNull { it.id == "loot_mil_1" }

        if (airdrop.active) {
            val dropCont = containers.firstOrNull { it.id == airdrop.containerId }
            val done = dropCont == null || (dropCont.searched && dropCont.items.isEmpty())
            val distM = (hypot(airdrop.x - survivor.x, airdrop.y - survivor.y) / GameBalance.PIXELS_PER_METER).toInt()
            list.add(
                QuestEntry(
                    id = "q_airdrop",
                    title = "Срочный груз: Аирдроп",
                    description = "Заберите редкое оружие, броню и медикаменты из контейнера снабжения.",
                    targetName = "Аирдроп",
                    targetX = airdrop.x,
                    targetY = airdrop.y,
                    isCompleted = done,
                    isPrimary = false,
                    progressText = if (done) "Забран" else "${distM} м"
                )
            )
        }

        if (activeContract != null) {
            val ready = if (activeContract.kind == TraderContractKind.DELIVER_MEDKITS) {
                inventory.filter { it.item == ItemId.MEDKIT }.sumOf { it.count } >= activeContract.targetCount
            } else {
                activeContract.currentCount >= activeContract.targetCount
            }
            list.add(
                QuestEntry(
                    id = "q_contract",
                    title = "Контракт Макса: ${activeContract.title}",
                    description = if (ready) "Задание готово — спуститесь в Подземный бункер к Максу за наградой." else "Выполните условие и вернитесь к торговцу Максу.",
                    targetName = "Бункер (Макс)",
                    targetX = zone.bunkerX,
                    targetY = zone.bunkerY,
                    isCompleted = false,
                    isPrimary = false,
                    progressText = if (ready) "Сдать Максу" else "${activeContract.currentCount}/${activeContract.targetCount}"
                )
            )
        }

        val campDone = campCont?.searched == true
        list.add(
            QuestEntry(
                id = "q_camp",
                title = "1. Обыскать ящик в стартовом лагере",
                description = "Подойдите к ящику у обломков вертолёта и нажмите ДЕЙСТВИЕ, чтобы забрать первые припасы и мачете.",
                targetName = "Лагерь выжившего",
                targetX = campCont?.x ?: zone.helicopterWreckX,
                targetY = campCont?.y ?: zone.helicopterWreckY,
                isCompleted = campDone,
                isPrimary = true,
                progressText = if (campDone) "Готово" else "Старт"
            )
        )

        val bunkerVisited = survivor.currentLayer == -1 || (campDone && survivor.caps != 55)
        list.add(
            QuestEntry(
                id = "q_bunker",
                title = "2. Посетить Подземный бункер и Макса",
                description = "Спуститесь через люк бункера — здесь безопасно ночью, можно купить патроны и взять контракт.",
                targetName = "Подземный бункер",
                targetX = zone.bunkerX,
                targetY = zone.bunkerY,
                isCompleted = bunkerVisited,
                isPrimary = false,
                progressText = if (bunkerVisited) "Открыт" else "${(hypot(zone.bunkerX - survivor.x, zone.bunkerY - survivor.y) / GameBalance.PIXELS_PER_METER).toInt()} м"
            )
        )

        val medX = medCont?.x ?: 1780f
        val medY = medCont?.y ?: 1620f
        list.add(
            QuestEntry(
                id = "q_clinic",
                title = "3. Больница: Плата передатчика",
                description = "Обыщите аптечный шкаф в Больнице на севере города — нужна 1-я деталь для радиовышки.",
                targetName = "Больница",
                targetX = medX,
                targetY = medY,
                isCompleted = hasTransmitter || medCont?.searched == true,
                isPrimary = true,
                progressText = if (hasTransmitter) "Найдено" else "${(hypot(medX - survivor.x, medY - survivor.y) / GameBalance.PIXELS_PER_METER).toInt()} м"
            )
        )

        val gasX = gasCont?.x ?: 1840f
        val gasY = gasCont?.y ?: 4225f
        list.add(
            QuestEntry(
                id = "q_gas",
                title = "4. Заправка: Тяговый аккумулятор",
                description = "Найдите тяжёлый аккумулятор на Автозаправке и заберите бензин для машины.",
                targetName = "Автозаправка",
                targetX = gasX,
                targetY = gasY,
                isCompleted = hasBattery || gasCont?.searched == true,
                isPrimary = true,
                progressText = if (hasBattery) "Найдено" else "${(hypot(gasX - survivor.x, gasY - survivor.y) / GameBalance.PIXELS_PER_METER).toInt()} м"
            )
        )

        val milX = milCont?.x ?: 5810f
        val milY = milCont?.y ?: 3020f
        list.add(
            QuestEntry(
                id = "q_mil",
                title = "5. Военный КПП: Блок шифратора",
                description = "Пробейтесь к военному ящику на восточном КПП и заберите 3-ю деталь радиовышки.",
                targetName = "Военный КПП",
                targetX = milX,
                targetY = milY,
                isCompleted = hasEncryptor || milCont?.searched == true,
                isPrimary = true,
                progressText = if (hasEncryptor) "Найдено" else "${(hypot(milX - survivor.x, milY - survivor.y) / GameBalance.PIXELS_PER_METER).toInt()} м"
            )
        )

        val evacDone = towerState.phase == TowerPhase.EVACUATED || towerState.endlessMode
        list.add(
            QuestEntry(
                id = "q_evac",
                title = "6. Радиовышка: Починка и эвакуация",
                description = "Когда собраны 3 детали ($partsCount/3), активируйте Радиовышку, удерживайте оборону и сядьте в вертолёт.",
                targetName = "Радиовышка (Эвакуация)",
                targetX = towerState.towerX,
                targetY = towerState.towerY,
                isCompleted = evacDone,
                isPrimary = true,
                progressText = when {
                    evacDone -> "Эвакуирован"
                    towerState.phase != TowerPhase.INACTIVE -> "${towerState.holdoutRemainingSec.toInt()}с"
                    else -> "$partsCount/3 дет."
                }
            )
        )
        return list
    }

    fun buildStoryChapters(
        survivor: SurvivorState,
        inventory: List<InventorySlot>,
        containers: List<LootContainer>,
        towerState: RadioTowerState,
        seenStoryIds: Set<String>,
        zone: GeneratedZone
    ): List<StoryChapterInfo> {
        val campDone = containers.firstOrNull { it.id == "loot_camp" || it.id == "loot_heli_wreck" }?.searched == true
        val hasTransmitter = inventory.any { it.item == ItemId.QUEST_TRANSMITTER }
        val hasBattery = inventory.any { it.item == ItemId.QUEST_BATTERY }
        val hasEncryptor = inventory.any { it.item == ItemId.QUEST_ENCRYPTOR }
        val medCont = containers.firstOrNull { it.id == "loot_med" }
        val gasCont = containers.firstOrNull { it.id == "loot_gas" }
        val milCont = containers.firstOrNull { it.id == "loot_mil_1" }

        return listOf(
            StoryChapterInfo(
                id = "main_crash",
                chapterNumber = 1,
                title = "Глава I • Пепел на взлётке",
                isMainStory = true,
                summary = "Очнитесь у обломков вертолёта, заберите первые припасы и поймайте аварийную частоту 104.5 МГц.",
                isUnlocked = true,
                isCompleted = campDone && seenStoryIds.contains("main_crash"),
                targetName = "Лагерь выжившего",
                targetX = zone.helicopterWreckX,
                targetY = zone.helicopterWreckY
            ),
            StoryChapterInfo(
                id = "main_bunker",
                chapterNumber = 2,
                title = "Глава II • Холодный приём",
                isMainStory = true,
                summary = "Доберитесь до Подземного бункера в центре и поговорите с Максом о пути эвакуации.",
                isUnlocked = true,
                isCompleted = seenStoryIds.contains("main_bunker"),
                targetName = "Подземный бункер",
                targetX = zone.bunkerX,
                targetY = zone.bunkerY,
                npcId = "npc_trader_max"
            ),
            StoryChapterInfo(
                id = "main_clinic",
                chapterNumber = 3,
                title = "Глава III • Белый халат в крови",
                isMainStory = true,
                summary = "В городской Больнице встретьте Дока Маркуса и заберите плату передатчика.",
                isUnlocked = true,
                isCompleted = hasTransmitter || medCont?.searched == true,
                targetName = "Больница",
                targetX = medCont?.x ?: 1780f,
                targetY = medCont?.y ?: 1620f,
                npcId = "npc_ally_clinic"
            ),
            StoryChapterInfo(
                id = "main_gas",
                chapterNumber = 4,
                title = "Глава IV • Запах бензина",
                isMainStory = true,
                summary = "На южной АЗС и восточном КПП найдите тяговый аккумулятор и военный шифратор.",
                isUnlocked = seenStoryIds.contains("main_bunker") || hasTransmitter || hasBattery,
                isCompleted = (hasBattery || gasCont?.searched == true) && (hasEncryptor || milCont?.searched == true),
                targetName = if (!hasBattery) "АЗС (Юг)" else "Военный КПП",
                targetX = if (!hasBattery) (gasCont?.x ?: 1840f) else (milCont?.x ?: 5810f),
                targetY = if (!hasBattery) (gasCont?.y ?: 4225f) else (milCont?.y ?: 3020f)
            ),
            StoryChapterInfo(
                id = "main_tower",
                chapterNumber = 5,
                title = "Глава V • Сигнал сквозь шторм",
                isMainStory = true,
                summary = "Запустите радиовышку на северо-востоке, отбейтесь от орды и сядьте в эвакуационный вертолёт.",
                isUnlocked = true,
                isCompleted = towerState.phase == TowerPhase.EVACUATED || towerState.endlessMode,
                targetName = "Радиовышка",
                targetX = towerState.towerX,
                targetY = towerState.towerY
            ),
            StoryChapterInfo(
                id = "side_viktor",
                chapterNumber = 1,
                title = "История • Мастерская Виктора",
                isMainStory = false,
                summary = "Поговорите с механиком у Гаража №1 — он подарит монтировку или вместительный Походный рюкзак.",
                isUnlocked = true,
                isCompleted = seenStoryIds.contains("side_viktor"),
                targetName = "Гараж №1 (Виктор)",
                targetX = 1545f,
                targetY = 2280f,
                npcId = "npc_mechanic_viktor"
            ),
            StoryChapterInfo(
                id = "side_elena",
                chapterNumber = 2,
                title = "История • Следы в парке",
                isMainStory = false,
                summary = "Найдите следопыта Елену у пруда в Городском парке — наводка на арбалет или напарница в команду.",
                isUnlocked = true,
                isCompleted = seenStoryIds.contains("side_elena"),
                targetName = "Городской парк (Елена)",
                targetX = 3290f,
                targetY = 3440f,
                npcId = "npc_ally_park"
            ),
            StoryChapterInfo(
                id = "side_markus",
                chapterNumber = 3,
                title = "История • Рецепт выживания",
                isMainStory = false,
                summary = "У Больницы Док Маркус поделится секретом лечения лимита HP и выдаст антибиотики.",
                isUnlocked = true,
                isCompleted = seenStoryIds.contains("side_markus"),
                targetName = "Больница (Док Маркус)",
                targetX = 1920f,
                targetY = 1980f,
                npcId = "npc_ally_clinic"
            ),
            StoryChapterInfo(
                id = "side_volkov",
                chapterNumber = 4,
                title = "История • Забытый арсенал",
                isMainStory = false,
                summary = "Сержант Волков у ТРЦ «Горизонт» расскажет о катане, ПП «Витязь» и может пойти с вами в бой.",
                isUnlocked = true,
                isCompleted = seenStoryIds.contains("side_volkov"),
                targetName = "ТРЦ «Горизонт» (Волков)",
                targetX = 4080f,
                targetY = 3050f,
                npcId = "npc_ally_east"
            )
        )
    }
}
