package com.example.game.engine

import com.example.game.data.*
import java.util.UUID
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.math.*
import kotlin.random.Random

sealed interface GameCommand {
    data class TakeFromContainer(val containerId: String, val slotId: String) : GameCommand
    data class TakeAllFromContainer(val containerId: String) : GameCommand
    data class MoveToStash(val structureId: String, val slotId: String) : GameCommand
    data class TakeFromStash(val structureId: String, val slotId: String) : GameCommand
    data class UseItem(val slotId: String) : GameCommand
    data class DropItem(val slotId: String) : GameCommand
    data class AssignQuickSlot(val slotId: String, val index: Int) : GameCommand
    data class Craft(val recipe: CraftRecipe) : GameCommand
    data class SelectPerk(val perk: PerkId) : GameCommand
    data class SelectQuickSlot(val index: Int) : GameCommand
    data class BuyFromTrader(val item: ItemId, val count: Int, val priceCaps: Int) : GameCommand
    data class SellToTrader(val slotId: String) : GameCommand
    object AcceptTraderContract : GameCommand
    object ClaimTraderContract : GameCommand
    object ToggleVehicleHeadlights : GameCommand
    object HonkVehicleHorn : GameCommand
    object TriggerInteract : GameCommand
    object TriggerDodge : GameCommand
    object ToggleStealth : GameCommand
    object ToggleFlashlight : GameCommand
    object StartReload : GameCommand
    data class SetNavWaypoint(val name: String, val x: Float, val y: Float, val isCustomPin: Boolean = false) : GameCommand
    object ClearNavWaypoint : GameCommand
    data class UnequipSlot(val slotKind: EquipSlotKind) : GameCommand
    object AdvanceDialogue : GameCommand
    data class SelectDialogueChoice(val choiceId: String) : GameCommand
    data class OpenStoryChapter(val storyId: String) : GameCommand
}

/**
 * Ядро симуляции DeadZone (плотный город 7200×5400):
 * - Потокобезопасная очередь команд GameCommand и единый stateLock
 * - SpatialObstacleGrid + скользящая NavGrid (O(1) коллизии и 60 FPS)
 * - Живая фауна (голуби, вороны, собаки, кошки, олени, белки) и динамическая подгрузка зомби
 * - Система пола, кастомизации внешности и PUBG-экипировки (жилеты, шлемы/шапки, рюкзаки 1-3 ур.)
 * - Пропорциональные авто (6 типов), 22-минутные сутки, Радиовышка и эвакуация
 */
class GameEngine(
    private val soundEngine: SoundEngine,
    private val haptics: HapticController
) {
    val stateLock = Any()
    private val commandQueue = ConcurrentLinkedQueue<GameCommand>()
    val zone: GeneratedZone = WorldGenerator.generateZone()
    val spatialGrid = SpatialObstacleGrid().apply { build(zone.obstacles) }
    val navGrid = NavGrid().apply { buildStaticGrid(zone.obstacles, spatialGrid) }
    val routePlanner = WorldRoutePlanner().apply { build(zone.obstacles, zone.roads) }
    val zombieAi = ZombieAiSystem(navGrid, spatialGrid)
    val progression = ProgressionManager()
    val tutorial = TutorialManager()

    private val layer0Buildings: List<BuildingZone> = zone.buildings.filter { it.layer == 0 }
    private val layer0BuildingRects: List<MiniMapRect> = layer0Buildings.map { MiniMapRect(it.x, it.y, it.width, it.height) }
    private val staticPois: List<MapPoi> = buildStaticPois()

    var navWaypoint: NavWaypoint? = null
    val navRoute = mutableListOf<MiniMapPoint>()
    var navRouteDistanceMeters: Float = 0f
    private var navRouteRefreshTimer: Float = 0f
    private var lastNavCalcX: Float = 0f
    private var lastNavCalcY: Float = 0f

    val survivor = SurvivorState()
    val runStats = RunStats()
    val inventory = mutableListOf<InventorySlot>()
    val quickSlotIds = arrayOfNulls<String>(4)
    val structures = mutableListOf<BaseStructure>()
    val containers = mutableListOf<LootContainer>()
    val barrels = mutableListOf<ExplosiveBarrel>()
    val carAlarms = mutableListOf<CarAlarmState>()
    val vehicles = mutableListOf<DrivableVehicle>()
    val npcs = mutableListOf<NpcEntity>()

    val fireZones = mutableListOf<FireZone>()
    val poisonClouds = mutableListOf<PoisonCloud>()
    val towerState = RadioTowerState(
        towerX = zone.towerX,
        towerY = zone.towerY,
        helipadX = zone.helipadX,
        helipadY = zone.helipadY
    )
    val airdrop = AirdropState()

    // Пулы объектов для 0-GC работы на 60 FPS
    val zombiePool = ObjectPool(140, { ZombieEntity() }, { it.active }, { e, a -> e.active = a })
    val wildlifePool = ObjectPool(120, { WildlifeEntity() }, { it.active }, { e, a -> e.active = a })
    val bulletPool = ObjectPool(110, { BulletEntity() }, { it.active }, { e, a -> e.active = a })
    val casingPool = ObjectPool(64, { ShellCasingEntity() }, { it.active }, { e, a -> e.active = a })
    val particlePool = ObjectPool(180, { ParticleEntity() }, { it.active }, { e, a -> e.active = a })
    val floatingTextPool = ObjectPool(56, { FloatingTextEntity() }, { it.active }, { e, a -> e.active = a })
    val decalPool = ObjectPool(100, { BloodDecalEntity() }, { it.active }, { e, a -> e.active = a })

    var dayNumber: Int = 1
    var timeOfDay: Float = 0.34f
    var weather: WeatherType = WeatherType.CLEAR
    private var weatherTimer: Float = 55f
    private var nightSpawnTimer: Float = 12f
    private var ambientZombieTimer: Float = 3.0f
    private var towerWaveTimer: Float = 12f
    private var bleedDecalTimer: Float = 0f
    private var bootprintTimer: Float = 0f
    private var footstepAudioTimer: Float = 0f
    private var airdropSmokeTimer: Float = 0f
    private var statusBanner: String? = null
    private var statusBannerTimer: Float = 0f
    var layerTransitionTimer: Float = 0f

    var activeContract: TraderContract? = null
    var completedContractsCount: Int = 0

    // Координаты цели для отрисовки красного кольца Smart Auto-Aim / Aim Assist
    var lockedTargetX: Float? = null
    var lockedTargetY: Float? = null
    var lockedTargetRadius: Float = 20f

    var cameraX: Float = survivor.x
    var cameraY: Float = survivor.y
    var screenShake: Float = 0f
    var noiseRippleTimer: Float = 0f
    var lastEmittedNoise: Float = 0f
    val radarBlips = mutableListOf<NoiseRadarBlip>()

    // Twin-stick ввод
    var moveInputX: Float = 0f
    var moveInputY: Float = 0f
    var aimInputX: Float = 0f
    var aimInputY: Float = 0f
    var isFiring: Boolean = false
    var isSprintingInput: Boolean = false
    var isInteractHeld: Boolean = false
    private var wasFiringInVehicle: Boolean = false

    // Канал обыска, починки и обратные вызовы UI
    var lootingContainer: LootContainer? = null
    var lootProgress: Float = 0f
    var onContainerOpened: ((ContainerLootSnapshot) -> Unit)? = null
    var onContainerUpdated: ((ContainerLootSnapshot) -> Unit)? = null
    var onStashOpened: ((StashSnapshot) -> Unit)? = null
    var onStashUpdated: ((StashSnapshot) -> Unit)? = null
    var onTraderOpened: ((TraderShopSnapshot) -> Unit)? = null
    var onTraderUpdated: ((TraderShopSnapshot) -> Unit)? = null
    var onRequestAutoSave: (() -> Unit)? = null
    var onEvacuationVictory: (() -> Unit)? = null
    var onTutorialCompleted: (() -> Unit)? = null

    val seenStoryIds = mutableSetOf<String>()
    var activeDialogue: DialogueSession? = null
    var onDialogueUpdated: ((DialogueSession?) -> Unit)? = null

    private var nextZombieId = 1
    private val movePosVec = Vec2()
    private val npcMoveVec = Vec2()
    private val wildlifeMoveVec = Vec2()

    init {
        startNewGame(tutorialCompleted = false, tutorialEnabled = true)
    }

    fun enqueueCommand(command: GameCommand) {
        commandQueue.offer(command)
    }

    fun processCommandsSynchronized() {
        synchronized(stateLock) {
            processQueuedCommandsLocked()
        }
    }

    private fun processQueuedCommandsLocked() {
        while (true) {
            val cmd = commandQueue.poll() ?: break
            when (cmd) {
                is GameCommand.TakeFromContainer -> handleTakeFromContainerLocked(cmd.containerId, cmd.slotId)
                is GameCommand.TakeAllFromContainer -> handleTakeAllFromContainerLocked(cmd.containerId)
                is GameCommand.MoveToStash -> handleMoveToStashLocked(cmd.structureId, cmd.slotId)
                is GameCommand.TakeFromStash -> handleTakeFromStashLocked(cmd.structureId, cmd.slotId)
                is GameCommand.UseItem -> useInventorySlot(cmd.slotId)
                is GameCommand.DropItem -> dropItem(cmd.slotId)
                is GameCommand.AssignQuickSlot -> assignQuickSlot(cmd.slotId, cmd.index)
                is GameCommand.Craft -> craftRecipe(cmd.recipe)
                is GameCommand.SelectPerk -> progression.selectPerk(cmd.perk, survivor)
                is GameCommand.SelectQuickSlot -> selectOrUseQuickSlot(cmd.index)
                is GameCommand.BuyFromTrader -> handleBuyFromTraderLocked(cmd.item, cmd.count, cmd.priceCaps)
                is GameCommand.SellToTrader -> handleSellToTraderLocked(cmd.slotId)
                GameCommand.AcceptTraderContract -> handleAcceptTraderContractLocked()
                GameCommand.ClaimTraderContract -> handleClaimTraderContractLocked()
                GameCommand.ToggleVehicleHeadlights -> toggleVehicleHeadlightsLocked()
                GameCommand.HonkVehicleHorn -> honkVehicleHornLocked()
                GameCommand.TriggerInteract -> triggerNearbyInteraction()
                GameCommand.TriggerDodge -> triggerDodgeRoll()
                GameCommand.ToggleStealth -> toggleStealth()
                GameCommand.ToggleFlashlight -> toggleFlashlight()
                GameCommand.StartReload -> startReload()
                is GameCommand.SetNavWaypoint -> setNavWaypointLocked(cmd.name, cmd.x, cmd.y, cmd.isCustomPin)
                GameCommand.ClearNavWaypoint -> clearNavWaypointLocked()
                is GameCommand.UnequipSlot -> unequipSlotLocked(cmd.slotKind)
                GameCommand.AdvanceDialogue -> advanceDialogueLocked()
                is GameCommand.SelectDialogueChoice -> selectDialogueChoiceLocked(cmd.choiceId)
                is GameCommand.OpenStoryChapter -> openStoryDialogueLocked(cmd.storyId, force = true)
            }
        }
    }

    private fun handleTakeFromContainerLocked(containerId: String, slotId: String) {
        val c = containers.firstOrNull { it.id == containerId } ?: return
        val idx = c.items.indexOfFirst { it.id == slotId }
        if (idx < 0 || idx >= c.items.size) return
        val slot = c.items[idx]
        if (addItemToInventory(slot)) {
            c.items.removeAt(idx)
            soundEngine.playLootPickup()
            onContainerUpdated?.invoke(ContainerLootSnapshot(c.id, c.kind.title, c.items.toList()))
        }
    }

    private fun handleTakeAllFromContainerLocked(containerId: String) {
        val c = containers.firstOrNull { it.id == containerId } ?: return
        if (c.items.isEmpty()) {
            onContainerUpdated?.invoke(ContainerLootSnapshot(c.id, c.kind.title, emptyList()))
            return
        }
        val snapshotCopy = c.items.toList()
        val takenIds = HashSet<String>()
        for (slot in snapshotCopy) {
            if (addItemToInventory(slot)) {
                takenIds.add(slot.id)
            }
        }
        if (takenIds.isNotEmpty()) {
            c.items.removeAll { it.id in takenIds }
            soundEngine.playLootPickup()
        }
        onContainerUpdated?.invoke(ContainerLootSnapshot(c.id, c.kind.title, c.items.toList()))
    }

    private fun handleMoveToStashLocked(structureId: String, slotId: String) {
        val s = structures.firstOrNull { it.id == structureId } ?: return
        val slot = inventory.firstOrNull { it.id == slotId } ?: return
        s.storedItems.add(slot)
        dropItem(slot.id)
        soundEngine.playLootPickup()
        onStashUpdated?.invoke(StashSnapshot(s.id, s.kind.title, s.storedItems.toList(), inventory.toList()))
    }

    private fun handleTakeFromStashLocked(structureId: String, slotId: String) {
        val s = structures.firstOrNull { it.id == structureId } ?: return
        val idx = s.storedItems.indexOfFirst { it.id == slotId }
        if (idx < 0 || idx >= s.storedItems.size) return
        val slot = s.storedItems[idx]
        if (addItemToInventory(slot)) {
            s.storedItems.removeAt(idx)
            soundEngine.playLootPickup()
            onStashUpdated?.invoke(StashSnapshot(s.id, s.kind.title, s.storedItems.toList(), inventory.toList()))
        }
    }

    fun startNewGame(
        tutorialCompleted: Boolean = false,
        tutorialEnabled: Boolean = true,
        gender: SurvivorGender = survivor.gender,
        appearance: CharacterAppearance? = null
    ) = synchronized(stateLock) {
        val finalAppearance = appearance ?: survivor.appearance.copy(gender = gender)
        val finalGender = finalAppearance.gender
        commandQueue.clear()
        zombiePool.releaseAll()
        wildlifePool.releaseAll()
        bulletPool.releaseAll()
        casingPool.releaseAll()
        particlePool.releaseAll()
        floatingTextPool.releaseAll()
        decalPool.releaseAll()
        fireZones.clear()
        poisonClouds.clear()
        radarBlips.clear()
        progression.reset()

        survivor.apply {
            x = 760f
            y = 2650f
            aimAngle = 0f
            facingLeft = false
            walkPhase = 0f
            isMoving = false
            recoilOffset = 0f
            muzzleFlashTimer = 0f
            hp = GameBalance.MAX_HP
            maxHpCap = GameBalance.MAX_HP
            bonusMaxHp = 0f
            hasArmor = false
            armorTier = ArmorTier.NONE
            helmetTier = HelmetTier.NONE
            equippedArmorItem = null
            equippedHelmetItem = null
            equippedBackpackItem = null
            this.gender = finalGender
            this.appearance = finalAppearance
            stamina = GameBalance.MAX_STAMINA
            hunger = 90f
            thirst = 88f
            battery = 95f
            isBleeding = false
            isInfected = false
            isExhausted = false
            isCrouching = false
            isFlashlightOn = true
            isDodging = false
            dodgeTimer = 0f
            dodgeCooldown = 0f
            attackCooldown = 0f
            reloadTimer = 0f
            isReloading = false
            backpackLevel = 1
            activeQuickSlot = 0
            kills = 0
            level = 1
            xp = 0
            currentLayer = 0
            caps = 55
            drivingVehicleId = null
        }
        seenStoryIds.clear()
        activeDialogue = null
        onDialogueUpdated?.invoke(null)

        dayNumber = 1
        timeOfDay = 0.34f
        weather = WeatherType.CLEAR
        weatherTimer = 55f
        ambientZombieTimer = 3.0f
        layerTransitionTimer = 0f
        lockedTargetX = null
        lockedTargetY = null
        activeContract = null
        completedContractsCount = 0
        cameraX = survivor.x
        cameraY = survivor.y
        lootingContainer = null
        lootProgress = 0f
        airdrop.active = false
        navWaypoint = null
        navRoute.clear()
        navRouteDistanceMeters = 0f
        navRouteRefreshTimer = 0f

        towerState.apply {
            phase = TowerPhase.INACTIVE
            repairProgress = 0f
            holdoutRemainingSec = GameBalance.EVAC_HOLDOUT_SECONDS
            boardingProgressSec = 0f
            heliOffsetY = -520f
            endlessMode = false
        }

        runStats.apply {
            daysSurvived = 1
            zombiesKilled = 0
            distanceMeters = 0f
            containersLooted = 0
            itemsCrafted = 0
            causeOfDeath = "Выжил"
        }

        inventory.clear()
        val knife = WorldGenerator.slot(ItemId.KNIFE, 1)
        val pistol = WorldGenerator.slot(ItemId.PISTOL, 1)
        val bandage = WorldGenerator.slot(ItemId.BANDAGE, 2)
        val food = WorldGenerator.slot(ItemId.CANNED_FOOD, 1)
        inventory.addAll(
            listOf(
                knife,
                pistol,
                WorldGenerator.slot(ItemId.AMMO_9MM, 24),
                bandage,
                food,
                WorldGenerator.slot(ItemId.WATER_BOTTLE, 1),
                WorldGenerator.slot(ItemId.RAGS, 2)
            )
        )
        quickSlotIds[0] = pistol.id
        quickSlotIds[1] = knife.id
        quickSlotIds[2] = bandage.id
        quickSlotIds[3] = food.id

        structures.clear()
        structures.addAll(zone.defaultStructures.map { it.copy(storedItems = it.storedItems.toMutableList()) })

        containers.clear()
        containers.addAll(zone.containers.map { it.copy(items = it.items.toMutableList(), searched = false) })

        barrels.clear()
        barrels.addAll(zone.barrels.map { it.copy(exploded = false) })

        carAlarms.clear()
        carAlarms.addAll(zone.carAlarms.map { it.copy(triggered = false, timer = 0f) })

        vehicles.clear()
        vehicles.addAll(zone.defaultVehicles.map { it.copy() })

        npcs.clear()
        npcs.addAll(zone.defaultNpcs.map { it.copy() })

        zone.zombieSpawns.forEach { (zx, zy, archLayer) ->
            spawnZombie(zx, zy, archLayer.first, archLayer.second)
        }
        zone.defaultWildlife.forEachIndexed { idx, (wx, wy, wKind) ->
            spawnWildlife("wl_$idx", wKind, wx, wy)
        }
        tutorial.resetForRun(tutorialCompleted, tutorialEnabled, survivor.aimAngle)
        showBanner("День 1: Исследуйте город, бункер и найдите 3 детали вышки")
    }

    fun restoreFromSave(data: SavedWorldData, tutorialCompleted: Boolean, tutorialEnabled: Boolean) = synchronized(stateLock) {
        commandQueue.clear()
        zombiePool.releaseAll()
        wildlifePool.releaseAll()
        bulletPool.releaseAll()
        casingPool.releaseAll()
        particlePool.releaseAll()
        floatingTextPool.releaseAll()
        decalPool.releaseAll()
        fireZones.clear()
        poisonClouds.clear()

        dayNumber = data.dayNumber
        timeOfDay = data.timeOfDay
        weather = data.weather
        survivor.apply {
            x = data.survivor.x
            y = data.survivor.y
            aimAngle = data.survivor.aimAngle
            facingLeft = data.survivor.facingLeft
            hp = data.survivor.hp
            maxHpCap = data.survivor.maxHpCap
            bonusMaxHp = data.survivor.bonusMaxHp
            hasArmor = data.survivor.hasArmor
            armorTier = data.survivor.armorTier
            helmetTier = data.survivor.helmetTier
            equippedArmorItem = data.survivor.equippedArmorItem
            equippedHelmetItem = data.survivor.equippedHelmetItem
            equippedBackpackItem = data.survivor.equippedBackpackItem
            appearance = data.survivor.appearance
            gender = data.survivor.appearance.gender
            stamina = data.survivor.stamina
            hunger = data.survivor.hunger
            thirst = data.survivor.thirst
            battery = data.survivor.battery
            isBleeding = data.survivor.isBleeding
            isInfected = data.survivor.isInfected
            isCrouching = data.survivor.isCrouching
            isFlashlightOn = data.survivor.isFlashlightOn
            backpackLevel = data.survivor.backpackLevel.coerceIn(1, 4)
            activeQuickSlot = data.survivor.activeQuickSlot
            kills = data.survivor.kills
            level = data.survivor.level
            xp = data.survivor.xp
            currentLayer = data.survivor.currentLayer
            caps = data.survivor.caps
            drivingVehicleId = data.survivor.drivingVehicleId
        }
        seenStoryIds.clear()
        seenStoryIds.addAll(data.seenStoryIds)
        activeDialogue = null
        onDialogueUpdated?.invoke(null)
        runStats.apply {
            daysSurvived = data.runStats.daysSurvived
            zombiesKilled = data.runStats.zombiesKilled
            distanceMeters = data.runStats.distanceMeters
            containersLooted = data.runStats.containersLooted
            itemsCrafted = data.runStats.itemsCrafted
            causeOfDeath = data.runStats.causeOfDeath
        }
        progression.restore(data.perks, data.questStage)

        inventory.clear()
        inventory.addAll(data.inventory)
        for (i in 0 until 4) quickSlotIds[i] = data.quickSlots.getOrNull(i)

        structures.clear()
        structures.addAll(data.structures)

        containers.clear()
        containers.addAll(zone.containers.map {
            val searched = data.searchedContainerIds.contains(it.id)
            it.copy(items = if (searched) mutableListOf() else it.items.toMutableList(), searched = searched)
        })

        barrels.clear()
        barrels.addAll(zone.barrels.map { it.copy(exploded = data.explodedBarrelIds.contains(it.id)) })

        carAlarms.clear()
        carAlarms.addAll(zone.carAlarms.map {
            it.copy(triggered = data.triggeredCarAlarmIds.contains(it.obstacleId), timer = 0f)
        })

        vehicles.clear()
        if (data.vehicles.isNotEmpty()) {
            vehicles.addAll(data.vehicles.map { it.copy() })
        } else {
            vehicles.addAll(zone.defaultVehicles.map { it.copy() })
        }

        npcs.clear()
        val npcById = data.npcStates.associateBy { it.id }
        npcs.addAll(zone.defaultNpcs.map { def ->
            val saved = npcById[def.id]
            if (saved != null) {
                def.copy(
                    x = saved.x,
                    y = saved.y,
                    layer = saved.layer,
                    hp = saved.hp,
                    helped = saved.helped,
                    followTimerSec = saved.followTimerSec,
                    ridingVehicleId = saved.ridingVehicleId
                )
            } else def.copy()
        })

        activeContract = data.activeContract?.copy()
        completedContractsCount = data.completedContracts

        towerState.phase = data.towerState.phase
        towerState.holdoutRemainingSec = data.towerState.holdoutRemainingSec
        towerState.endlessMode = data.towerState.endlessMode

        airdrop.active = data.airdropState.active
        airdrop.x = data.airdropState.x
        airdrop.y = data.airdropState.y
        airdrop.containerId = data.airdropState.containerId
        if (airdrop.active && containers.none { it.id == airdrop.containerId }) {
            spawnAirdropContainerAt(airdrop.x, airdrop.y, airdrop.containerId)
        }

        zone.zombieSpawns.forEach { (zx, zy, archLayer) ->
            if (archLayer.second != survivor.currentLayer || hypot(zx - survivor.x, zy - survivor.y) > 280f) {
                spawnZombie(zx, zy, archLayer.first, archLayer.second)
            }
        }
        if (data.wildlifeStates.isNotEmpty()) {
            data.wildlifeStates.forEach { w ->
                spawnWildlife(w.id, w.kind, w.x, w.y)
            }
        } else {
            zone.defaultWildlife.forEachIndexed { idx, (wx, wy, wKind) ->
                spawnWildlife("wl_$idx", wKind, wx, wy)
            }
        }
        cameraX = survivor.x
        cameraY = survivor.y
        layerTransitionTimer = 0f
        navWaypoint = data.navWaypoint
        if (data.navWaypoint != null) {
            recomputeNavRouteLocked()
        } else {
            navRoute.clear()
            navRouteDistanceMeters = 0f
        }
        tutorial.resetForRun(tutorialCompleted, tutorialEnabled, survivor.aimAngle)
        showBanner("Загружено: День $dayNumber")
    }

    fun exportSaveData(): SavedWorldData = synchronized(stateLock) {
        val savedWildlife = mutableListOf<SavedWildlifeState>()
        wildlifePool.forEachActive { w ->
            savedWildlife.add(SavedWildlifeState(w.id, w.kind, w.homeX, w.homeY))
        }
        SavedWorldData(
            dayNumber = dayNumber,
            timeOfDay = timeOfDay,
            weather = weather,
            survivor = survivor.copy(),
            runStats = runStats.copy(),
            perks = progression.activePerks.toList(),
            questStage = progression.questStage,
            inventory = inventory.toList(),
            quickSlots = quickSlotIds.toList(),
            structures = structures.map { it.copy(storedItems = it.storedItems.toMutableList()) },
            searchedContainerIds = containers.filter { it.searched }.map { it.id }.toSet(),
            explodedBarrelIds = barrels.filter { it.exploded }.map { it.id }.toSet(),
            triggeredCarAlarmIds = carAlarms.filter { it.triggered }.map { it.obstacleId }.toSet(),
            towerState = towerState.copy(),
            airdropState = airdrop.copy(),
            vehicles = vehicles.map { it.copy() },
            npcStates = npcs.map { SavedNpcState(it.id, it.x, it.y, it.layer, it.hp, it.helped, it.followTimerSec, it.ridingVehicleId) },
            wildlifeStates = savedWildlife,
            activeContract = activeContract?.copy(),
            completedContracts = completedContractsCount,
            navWaypoint = navWaypoint?.copy(),
            seenStoryIds = seenStoryIds.toSet()
        )
    }

    /**
     * 22 реальные минуты на сутки:
     * - DAY: 0.25..0.75 (~11 минут)
     * - DUSK: 0.75..0.886 (~3 минуты)
     * - NIGHT: 0.886..1.0 и 0.0..0.114 (~5 минут)
     * - DAWN: 0.114..0.25 (~3 минуты)
     */
    fun currentDayPhase(): DayPhase = when {
        timeOfDay >= 0.886f || timeOfDay < 0.114f -> DayPhase.NIGHT
        timeOfDay < 0.25f -> DayPhase.DAWN
        timeOfDay <= 0.75f -> DayPhase.DAY
        else -> DayPhase.DUSK
    }

    fun currentClockText(): String {
        val totalMinutes = (timeOfDay.coerceIn(0f, 0.9999f) * 24f * 60f).toInt()
        val hh = (totalMinutes / 60) % 24
        val mm = totalMinutes % 60
        return "%02d:%02d".format(hh, mm)
    }

    fun isBloodMoonNight(): Boolean = dayNumber % 3 == 0 && currentDayPhase() == DayPhase.NIGHT

    fun darknessAlpha(): Float {
        if (survivor.currentLayer == -1) return 0f
        val baseNight = when {
            timeOfDay in 0.25f..0.75f -> 0.0f
            timeOfDay > 0.75f && timeOfDay < 0.886f -> ((timeOfDay - 0.75f) / 0.136f) * 0.88f
            timeOfDay in 0.114f..0.25f -> (1f - (timeOfDay - 0.114f) / 0.136f) * 0.88f
            else -> 0.88f
        }
        val weatherBias = when (weather) {
            WeatherType.CLEAR -> 0f
            WeatherType.RAIN -> 0.09f
            WeatherType.FOG -> 0.14f
        }
        return (baseNight + weatherBias).coerceIn(0f, 0.92f)
    }

    fun twilightTintAlpha(): Float {
        if (survivor.currentLayer == -1) return 0f
        return when {
            timeOfDay in 0.114f..0.25f -> sin(((timeOfDay - 0.114f) / 0.136f) * PI.toFloat()).coerceIn(0f, 1f) * 0.19f
            timeOfDay > 0.75f && timeOfDay < 0.886f -> sin(((timeOfDay - 0.75f) / 0.136f) * PI.toFloat()).coerceIn(0f, 1f) * 0.24f
            else -> 0f
        }
    }

    fun isPlayerInStealthBush(): Boolean =
        survivor.drivingVehicleId == null && zone.stealthBushes.any {
            it.layer == survivor.currentLayer && hypot(survivor.x - it.x, survivor.y - it.y) <= it.radius
        }

    fun step(dtRaw: Float): Unit = synchronized(stateLock) {
        processQueuedCommandsLocked()
        if (survivor.hp <= 0f) {
            isFiring = false
            return
        }
        if (activeDialogue != null) {
            isFiring = false
            moveInputX = 0f
            moveInputY = 0f
            aimInputX = 0f
            aimInputY = 0f
            isSprintingInput = false
            return
        }
        val dt = dtRaw.coerceIn(0.001f, 0.05f)
        if (layerTransitionTimer > 0f) {
            layerTransitionTimer = (layerTransitionTimer - dt).coerceAtLeast(0f)
        }

        updateDayAndWeather(dt)
        updateSurvivor(dt)
        updateNavigatorLocked(dt)
        updateCombatAndFiring(dt)
        updateLootingAndTower(dt)
        updateNpcs(dt)
        updateWildlife(dt)
        maintainAmbientZombies(dt)
        updateBullets(dt)
        updateCarAlarmsAndAirdrop(dt)
        updateVehiclesBurnAndSmoke(dt)

        val activeVehicle = survivor.drivingVehicleId?.let { vid ->
            vehicles.firstOrNull { it.id == vid && !it.isDestroyed && it.burnTimerSec < 0f }
        }

        zombieAi.updateZombies(
            dt = dt,
            zombiePool = zombiePool,
            survivor = survivor,
            obstacles = zone.obstacles,
            structures = structures,
            carAlarms = carAlarms,
            isNight = currentDayPhase() == DayPhase.NIGHT,
            isBloodMoon = isBloodMoonNight(),
            isFog = weather == WeatherType.FOG,
            isInStealthBush = isPlayerInStealthBush(),
            hasShadowPerk = progression.hasPerk(PerkId.SHADOW),
            towerState = towerState,
            activeVehicle = activeVehicle,
            onDamagePlayer = { dmg, arch ->
                if (survivor.drivingVehicleId != null) {
                    val v = vehicles.firstOrNull { it.id == survivor.drivingVehicleId && !it.isDestroyed && it.burnTimerSec < 0f }
                    if (v != null) {
                        val isBrute = arch == ZombieArchetype.BRUTE
                        val hullDmg = if (isBrute) dmg * 1.45f else dmg * 0.55f
                        damageVehicleLocked(
                            v = v,
                            damage = hullDmg,
                            hitX = v.x + (Random.nextFloat() - 0.5f) * v.vehicleType.widthPx * 0.6f,
                            hitY = v.y + (Random.nextFloat() - 0.5f) * v.vehicleType.widthPx * 0.6f,
                            isBrute = isBrute
                        )
                    }
                } else {
                    applyDamageToPlayer(dmg, arch.deathCause, canBleed = true, canInfect = arch == ZombieArchetype.BRUTE || Random.nextFloat() < 0.12f)
                }
            },
            onZombieDamaged = { z, dmg, angle, show -> damageZombie(z, dmg, angle, show) },
            onScreamerShriek = { sx, sy ->
                soundEngine.playScreamerShriek()
                spawnFloatingText(sx, sy - 24f, "КРИК!", 0xFFFFB75E)
            },
            onDodgedText = { px, py -> spawnFloatingText(px, py, "УКЛОН", 0xFF6BCB5B) },
            onZombieAggro = { arch -> soundEngine.playZombieGrowl(arch) }
        )

        updateZonesAndDecals(dt)
        updateRadarBlips()

        var closestChaserArch: ZombieArchetype? = null
        var closestChaserDist = 380f
        zombiePool.forEachActive { z ->
            if (z.layer == survivor.currentLayer &&
                (z.aiState == ZombieAiState.CHASE || z.aiState == ZombieAiState.ATTACK)
            ) {
                val d = hypot(z.x - survivor.x, z.y - survivor.y)
                if (d < closestChaserDist) {
                    closestChaserDist = d
                    closestChaserArch = z.archetype
                }
            }
        }
        closestChaserArch?.let { soundEngine.playZombieGrowl(it) }

        val intenseMusic = isBloodMoonNight() ||
            (currentDayPhase() == DayPhase.NIGHT && survivor.currentLayer >= 0) ||
            towerState.phase == TowerPhase.DEFENSE_HOLDOUT ||
            towerState.phase == TowerPhase.HELICOPTER_ARRIVING ||
            closestChaserArch != null
        soundEngine.setMusicContext(inMenu = false, intense = intenseMusic)

        val lookAheadDist = if (survivor.drivingVehicleId != null) 96f else 52f
        val targetCamX = survivor.x + cos(survivor.aimAngle) * lookAheadDist
        val targetCamY = survivor.y + sin(survivor.aimAngle) * lookAheadDist
        cameraX += (targetCamX - cameraX) * (1f - exp(-8.5f * dt))
        cameraY += (targetCamY - cameraY) * (1f - exp(-8.5f * dt))
        if (screenShake > 0f) screenShake = (screenShake - 28f * dt).coerceAtLeast(0f)
        if (noiseRippleTimer > 0f) noiseRippleTimer = (noiseRippleTimer - dt).coerceAtLeast(0f)
        if (statusBannerTimer > 0f) {
            statusBannerTimer -= dt
            if (statusBannerTimer <= 0f) statusBanner = null
        }

        soundEngine.tickAmbientWind(isNight = currentDayPhase() == DayPhase.NIGHT && survivor.currentLayer >= 0, isRain = weather == WeatherType.RAIN && survivor.currentLayer == 0)
    }

    private fun updateDayAndWeather(dt: Float) {
        val prevPhase = currentDayPhase()
        timeOfDay += dt / GameBalance.DAY_CYCLE_SECONDS
        if (timeOfDay >= 1f) {
            timeOfDay -= 1f
            dayNumber++
            runStats.daysSurvived = dayNumber
            progression.grantXp(survivor, 45)
            showBanner(if (dayNumber % 3 == 0) "День $dayNumber: Приближается Кровавая ночь!" else "Наступил День $dayNumber (+45 XP)")
            if (dayNumber % 2 == 0) triggerAirdropEvent()
            onRequestAutoSave?.invoke()
        }

        val curPhase = currentDayPhase()
        if (prevPhase != curPhase) {
            if (curPhase == DayPhase.DUSK || curPhase == DayPhase.NIGHT) {
                tutorial.onNightOrDuskReached(curPhase, survivor.isFlashlightOn)
                if (isBloodMoonNight()) {
                    soundEngine.playScreamerShriek()
                    showBanner("КРОВАВАЯ НОЧЬ! Орда идёт к вашей позиции!")
                }
            }
        }

        weatherTimer -= dt
        if (weatherTimer <= 0f) {
            weatherTimer = Random.nextFloat() * 45f + 35f
            val r = Random.nextFloat()
            weather = when {
                r < 0.52f -> WeatherType.CLEAR
                r < 0.80f -> WeatherType.RAIN
                else -> WeatherType.FOG
            }
            if (weather != WeatherType.CLEAR) showBanner("Погода: ${weather.title}")
        }

        if (currentDayPhase() == DayPhase.NIGHT && survivor.currentLayer == 0) {
            nightSpawnTimer -= dt
            val interval = if (isBloodMoonNight()) 6.5f else 13f
            val cap = if (isBloodMoonNight()) 72 else 58
            if (nightSpawnTimer <= 0f && zombiePool.countActive() < cap) {
                nightSpawnTimer = interval
                spawnZombiePerimeter(if (isBloodMoonNight() && Random.nextFloat() < 0.2f) ZombieArchetype.BRUTE else null)
            }
        }
    }

    private fun updateSurvivor(dt: Float) {
        if (survivor.hitFlashTimer > 0f) survivor.hitFlashTimer -= dt
        if (survivor.meleeSwingVisualTimer > 0f) survivor.meleeSwingVisualTimer -= dt
        if (survivor.muzzleFlashTimer > 0f) survivor.muzzleFlashTimer -= dt
        if (survivor.recoilOffset > 0f) survivor.recoilOffset = (survivor.recoilOffset - 35f * dt).coerceAtLeast(0f)
        if (survivor.dodgeCooldown > 0f) survivor.dodgeCooldown -= dt
        if (survivor.attackCooldown > 0f) survivor.attackCooldown -= dt

        val needMul = if (progression.hasPerk(PerkId.HARDENED)) 0.80f else 1.0f
        survivor.hunger = (survivor.hunger - GameBalance.HUNGER_DRAIN_PER_SEC * needMul * dt).coerceAtLeast(0f)
        survivor.thirst = (survivor.thirst - GameBalance.THIRST_DRAIN_PER_SEC * needMul * dt).coerceAtLeast(0f)

        val lowNeeds = survivor.hunger < GameBalance.CRITICAL_NEED_THRESHOLD || survivor.thirst < GameBalance.CRITICAL_NEED_THRESHOLD
        survivor.isExhausted = lowNeeds || survivor.stamina < 12f

        if (survivor.hunger <= 0f || survivor.thirst <= 0f) {
            survivor.hp = (survivor.hp - GameBalance.STARVATION_HP_DRAIN * dt).coerceAtLeast(0f)
            if (survivor.hp <= 0f) runStats.causeOfDeath = "Смерть от голода/жажды"
        }

        if (survivor.isBleeding) {
            survivor.hp = (survivor.hp - GameBalance.BLEED_HP_DRAIN * dt).coerceAtLeast(0f)
            if (survivor.hp <= 0f) runStats.causeOfDeath = "Истёк кровью"
            bleedDecalTimer -= dt
            if (bleedDecalTimer <= 0f) {
                bleedDecalTimer = 0.65f
                addDecal(survivor.x, survivor.y, 7f, isBootprint = false, angle = 0f, layer = survivor.currentLayer)
            }
        }

        val maxBase = GameBalance.MAX_HP + survivor.bonusMaxHp
        if (survivor.isInfected) {
            survivor.maxHpCap = (survivor.maxHpCap - GameBalance.INFECTION_MAX_HP_PENALTY_PER_SEC * dt)
                .coerceIn(GameBalance.MIN_INFECTED_MAX_HP, maxBase)
        } else {
            survivor.maxHpCap = maxBase
        }
        survivor.hp = survivor.hp.coerceIn(0f, survivor.maxHpCap)

        val batMul = if (progression.hasPerk(PerkId.POWER_SAVER)) 0.65f else 1.0f
        if (survivor.isFlashlightOn && currentDayPhase() != DayPhase.DAY && survivor.drivingVehicleId == null && survivor.currentLayer >= 0) {
            survivor.battery = (survivor.battery - GameBalance.BATTERY_DRAIN_PER_SEC * batMul * dt).coerceAtLeast(0f)
            if (survivor.battery <= 0f) {
                survivor.isFlashlightOn = false
                showBanner("Батарея фонарика разряжена!")
            }
        }

        if (survivor.isReloading) {
            survivor.reloadTimer -= dt
            if (survivor.reloadTimer <= 0f) completeReload()
        }

        // Управление автомобилем (Блок 5)
        val drivingId = survivor.drivingVehicleId
        if (drivingId != null) {
            val vehicle = vehicles.firstOrNull { it.id == drivingId }
            if (vehicle != null && !vehicle.isDestroyed && vehicle.burnTimerSec < 0f && vehicle.hp > 0f) {
                updateDrivingVehicle(dt, vehicle)
                return
            } else {
                survivor.drivingVehicleId = null
            }
        }

        val prevX = survivor.x
        val prevY = survivor.y
        movePosVec.set(survivor.x, survivor.y)
        val inputMag = hypot(moveInputX, moveInputY).coerceAtMost(1f)

        if (survivor.isDodging) {
            survivor.isMoving = true
            survivor.dodgeTimer -= dt
            movePosVec.x += survivor.dodgeDirX * GameBalance.DODGE_SPEED * dt
            movePosVec.y += survivor.dodgeDirY * GameBalance.DODGE_SPEED * dt
            if (survivor.dodgeTimer <= 0f) survivor.isDodging = false
        } else if (inputMag > 0.08f) {
            survivor.isMoving = true
            if (lootingContainer != null && inputMag > 0.25f) {
                lootingContainer = null
                lootProgress = 0f
            }

            val wantsSprint = (isSprintingInput || inputMag > 0.88f) && !survivor.isCrouching && survivor.stamina > 6f
            var speed = when {
                survivor.isCrouching -> GameBalance.CROUCH_SPEED
                wantsSprint -> GameBalance.SPRINT_SPEED
                else -> GameBalance.WALK_SPEED
            }
            if (lowNeeds) speed *= 0.78f

            val nx = moveInputX / inputMag
            val ny = moveInputY / inputMag
            movePosVec.x += nx * speed * inputMag * dt
            movePosVec.y += ny * speed * inputMag * dt
            survivor.walkPhase += speed * inputMag * dt * 0.09f

            val stepNoiseMul = if (progression.hasPerk(PerkId.SILENT_STEP)) 0.70f else 1.0f
            if (wantsSprint) {
                survivor.stamina = (survivor.stamina - GameBalance.SPRINT_STAMINA_DRAIN * dt).coerceAtLeast(0f)
                emitNoise(GameBalance.NOISE_SPRINT * stepNoiseMul, ripple = false)
            } else if (survivor.isCrouching) {
                emitNoise(GameBalance.NOISE_CROUCH * stepNoiseMul, ripple = false)
            } else {
                emitNoise(GameBalance.NOISE_WALK * stepNoiseMul, ripple = false)
            }

            footstepAudioTimer -= dt
            if (footstepAudioTimer <= 0f) {
                footstepAudioTimer = if (wantsSprint) 0.26f else 0.42f
                soundEngine.playFootstep(survivor.isCrouching, weather == WeatherType.RAIN && survivor.currentLayer == 0)
            }

            if (weather == WeatherType.RAIN && survivor.currentLayer == 0) {
                bootprintTimer -= dt
                if (bootprintTimer <= 0f) {
                    bootprintTimer = 0.28f
                    addDecal(survivor.x, survivor.y, 4f, isBootprint = true, angle = atan2(ny, nx), layer = survivor.currentLayer)
                }
            }

            if (hypot(aimInputX, aimInputY) <= 0.12f && !isFiring) {
                survivor.aimAngle = atan2(ny, nx)
                if (abs(moveInputX) > 0.1f) {
                    survivor.facingLeft = moveInputX < -0.1f
                }
            }
        } else {
            survivor.isMoving = false
            survivor.currentNoiseRadius = (survivor.currentNoiseRadius - 240f * dt).coerceAtLeast(0f)
        }

        val maxStam = GameBalance.MAX_STAMINA + if (progression.hasPerk(PerkId.ATHLETE)) 25f else 0f
        if (!survivor.isDodging && (!isSprintingInput || inputMag <= 0.88f || survivor.isCrouching)) {
            val regenMul = (if (lowNeeds) 0.55f else 1f) * (if (progression.hasPerk(PerkId.ATHLETE)) 1.25f else 1f)
            survivor.stamina = (survivor.stamina + GameBalance.STAMINA_REGEN_PER_SEC * regenMul * dt).coerceAtMost(maxStam)
        }

        Pathfinding.resolveCircleVsObstacles(movePosVec, GameBalance.PLAYER_RADIUS, zone.obstacles, structures, survivor.currentLayer, spatialGrid)
        val movedPx = hypot(movePosVec.x - prevX, movePosVec.y - prevY)
        runStats.distanceMeters += movedPx / GameBalance.PIXELS_PER_METER
        survivor.x = movePosVec.x
        survivor.y = movePosVec.y
        survivor.hp = survivor.hp.coerceIn(0f, survivor.maxHpCap)

        tutorial.onPlayerMovedAndAimed(runStats.distanceMeters, survivor.aimAngle)
    }

    private fun updateDrivingVehicle(dt: Float, v: DrivableVehicle) {
        val prevX = v.x
        val prevY = v.y
        val inputMag = hypot(moveInputX, moveInputY).coerceAtMost(1f)
        val maxSpd = v.vehicleType.maxSpeed
        if (inputMag > 0.10f) {
            if (v.fuel > 0f) {
                val targetAngle = atan2(moveInputY, moveInputX)
                val diff = normalizeAngle(targetAngle - v.angle)
                val maxTurn = GameBalance.VEHICLE_TURN_RATE * dt
                v.angle = normalizeAngle(v.angle + diff.coerceIn(-maxTurn, maxTurn))
                v.speed = (v.speed + GameBalance.VEHICLE_ACCEL * inputMag * dt).coerceAtMost(maxSpd)
                v.fuel = (v.fuel - GameBalance.VEHICLE_FUEL_DRAIN_PER_SEC * inputMag * dt).coerceAtLeast(0f)
                emitNoise(180f + abs(v.speed) * 0.78f, ripple = false)
            } else {
                v.speed *= exp(-GameBalance.VEHICLE_DRAG * dt)
                if (statusBanner == null) showBanner("Бензин закончился! Заправьте машину канистрой")
            }
        } else {
            v.speed *= exp(-GameBalance.VEHICLE_DRAG * dt)
            if (abs(v.speed) < 6f) v.speed = 0f
            survivor.currentNoiseRadius = (survivor.currentNoiseRadius - 240f * dt).coerceAtLeast(0f)
        }

        movePosVec.set(v.x + cos(v.angle) * v.speed * dt, v.y + sin(v.angle) * v.speed * dt)
        val beforeResX = movePosVec.x
        val beforeResY = movePosVec.y
        Pathfinding.resolveOrientedVehicleVsObstacles(
            pos = movePosVec,
            angle = v.angle,
            lengthPx = v.vehicleType.lengthPx,
            widthPx = v.vehicleType.widthPx,
            obstacles = zone.obstacles,
            structures = structures,
            layer = 0,
            spatialGrid = spatialGrid
        )
        if (hypot(movePosVec.x - beforeResX, movePosVec.y - beforeResY) > 1.5f) {
            v.speed *= 0.48f
        }
        v.x = movePosVec.x
        v.y = movePosVec.y
        survivor.x = v.x
        survivor.y = v.y
        survivor.aimAngle = v.angle
        survivor.facingLeft = cos(v.angle) < 0f
        survivor.isMoving = abs(v.speed) > 15f
        runStats.distanceMeters += hypot(v.x - prevX, v.y - prevY) / GameBalance.PIXELS_PER_METER

        // Таран зомби и мародёров на скорости по точному контуру кузова
        if (abs(v.speed) > GameBalance.VEHICLE_RAM_MIN_SPEED) {
            zombiePool.forEachActive { z ->
                if (z.layer == 0 && Pathfinding.distanceToVehicleHull(
                        z.x, z.y, v.x, v.y, v.angle, v.vehicleType.lengthPx, v.vehicleType.widthPx
                    ) <= z.archetype.radius + 8f
                ) {
                    damageZombie(z, GameBalance.VEHICLE_RAM_DAMAGE, v.angle)
                    v.speed *= 0.86f
                    damageVehicleLocked(v, 7f, z.x, z.y)
                }
            }
            for (npc in npcs) {
                if (npc.kind == NpcKind.MARAUDER && npc.hp > 0f && npc.layer == 0 &&
                    Pathfinding.distanceToVehicleHull(
                        npc.x, npc.y, v.x, v.y, v.angle, v.vehicleType.lengthPx, v.vehicleType.widthPx
                    ) <= 22f
                ) {
                    damageNpc(npc, GameBalance.VEHICLE_RAM_DAMAGE, v.angle)
                    v.speed *= 0.85f
                    damageVehicleLocked(v, 9f, npc.x, npc.y)
                }
            }
        }
        tutorial.onPlayerMovedAndAimed(runStats.distanceMeters, survivor.aimAngle)
    }

    private fun damageVehicleLocked(
        v: DrivableVehicle,
        damage: Float,
        hitX: Float,
        hitY: Float,
        isBrute: Boolean = false
    ) {
        if (v.isDestroyed || v.burnTimerSec >= 0f) return
        v.hp = (v.hp - damage).coerceAtLeast(0f)
        soundEngine.playMetalHit()
        haptics.pulseDamage()
        screenShake = max(screenShake, if (isBrute) 8f else 4.5f)
        val sparkCount = if (isBrute) 8 else 5
        repeat(sparkCount) { idx ->
            particlePool.acquire()?.let { p ->
                val a = Random.nextFloat() * 6.283f
                val spd = 95f + Random.nextFloat() * 140f
                p.x = hitX
                p.y = hitY
                p.vx = cos(a) * spd
                p.vy = sin(a) * spd
                p.radius = if (idx % 2 == 0) 2.5f else 1.8f
                p.life = 0.24f + Random.nextFloat() * 0.14f
                p.maxLife = p.life
                p.colorHex = if (idx % 2 == 0) 0xFFFFD54F else 0xFFFF8F2B
            }
        }
        if (v.hp <= 0f) {
            startVehicleBurnLocked(v)
        }
    }

    private fun startVehicleBurnLocked(v: DrivableVehicle) {
        if (v.isDestroyed || v.burnTimerSec >= 0f) return
        v.hp = 0f
        v.speed = 0f
        v.headlightsOn = false
        v.burnTimerSec = 3.5f

        if (survivor.drivingVehicleId == v.id) {
            survivor.drivingVehicleId = null
            val ejectDist = v.vehicleType.widthPx * 0.5f + 26f
            val exitPos = Vec2(v.x + cos(v.angle + 1.57f) * ejectDist, v.y + sin(v.angle + 1.57f) * ejectDist)
            Pathfinding.resolveCircleVsObstacles(exitPos, GameBalance.PLAYER_RADIUS, zone.obstacles, structures, 0, spatialGrid)
            survivor.x = exitPos.x
            survivor.y = exitPos.y
            applyDamageToPlayer(12f, "Пожар в машине", canBleed = false, canInfect = false)
        }
        ejectAlliesFromVehicleLocked(v)
        showBanner("Машина горит!")
        soundEngine.playMetalHit()
    }

    private fun ejectAlliesFromVehicleLocked(v: DrivableVehicle) {
        var passengerIdx = 0
        for (npc in npcs) {
            if (npc.kind == NpcKind.ALLY_SURVIVOR && npc.ridingVehicleId == v.id) {
                npc.ridingVehicleId = null
                val sideSign = if (passengerIdx % 2 == 0) -1f else 1f
                val ejectDist = v.vehicleType.widthPx * 0.5f + 26f + (passengerIdx / 2) * 18f
                val exitPos = Vec2(
                    v.x + cos(v.angle + 1.57f * sideSign) * ejectDist,
                    v.y + sin(v.angle + 1.57f * sideSign) * ejectDist
                )
                Pathfinding.resolveCircleVsObstacles(exitPos, 16f, zone.obstacles, structures, 0, spatialGrid)
                npc.layer = 0
                npc.x = exitPos.x
                npc.y = exitPos.y
                passengerIdx++
            }
        }
    }

    private fun explodeVehicleLocked(v: DrivableVehicle) {
        if (v.isDestroyed) return
        v.burnTimerSec = -1f
        v.isDestroyed = true
        v.hp = 0f
        v.speed = 0f
        v.fuel = 0f
        v.headlightsOn = false
        if (survivor.drivingVehicleId == v.id) {
            survivor.drivingVehicleId = null
        }
        ejectAlliesFromVehicleLocked(v)

        soundEngine.playExplosion()
        haptics.pulseExplosion()
        screenShake = max(screenShake, 18f)
        emitNoise(950f, ripple = true)
        spawnFireZone(v.x, v.y, 0)

        repeat(18) { idx ->
            particlePool.acquire()?.let { p ->
                val a = Random.nextFloat() * 6.283f
                val spd = 70f + Random.nextFloat() * 210f
                p.x = v.x
                p.y = v.y
                p.vx = cos(a) * spd
                p.vy = sin(a) * spd
                p.radius = 4f + Random.nextFloat() * 5f
                p.life = 0.45f + Random.nextFloat() * 0.35f
                p.maxLife = p.life
                p.colorHex = when (idx % 3) {
                    0 -> 0xFFFF7024
                    1 -> 0xFFFFD54F
                    else -> 0xFF282828
                }
            }
        }

        val blastRadius = 165f
        zombiePool.forEachActive { z ->
            if (z.layer == 0) {
                val d = hypot(z.x - v.x, z.y - v.y)
                if (d <= blastRadius) {
                    damageZombie(z, 190f * (1f - d / (blastRadius + 25f)), atan2(z.y - v.y, z.x - v.x))
                }
            }
        }
        for (npc in npcs) {
            if (npc.kind == NpcKind.MARAUDER && npc.hp > 0f && npc.layer == 0) {
                val d = hypot(npc.x - v.x, npc.y - v.y)
                if (d <= blastRadius) {
                    damageNpc(npc, 160f * (1f - d / (blastRadius + 25f)), atan2(npc.y - v.y, npc.x - v.x))
                }
            }
        }
        if (survivor.currentLayer == 0 && !survivor.isDodging) {
            val dPlayer = hypot(survivor.x - v.x, survivor.y - v.y)
            if (dPlayer <= 150f) {
                applyDamageToPlayer(55f * (1f - dPlayer / 170f), "Взрыв автомобиля", canBleed = true, canInfect = false)
            }
        }
        zombieAi.alertZombiesNear(zombiePool, v.x, v.y, v.x, v.y, 920f, 0)
        showBanner("${v.name} взорвался!")
    }

    private fun updateVehiclesBurnAndSmoke(dt: Float) {
        for (v in vehicles) {
            if (v.isDestroyed) continue
            if (v.burnTimerSec >= 0f) {
                v.burnTimerSec -= dt
                if (survivor.currentLayer == 0 && Random.nextFloat() < 0.72f) {
                    particlePool.acquire()?.let { p ->
                        val hoodX = v.x + cos(v.angle) * (v.vehicleType.lengthPx * 0.25f)
                        val hoodY = v.y + sin(v.angle) * (v.vehicleType.lengthPx * 0.25f)
                        p.x = hoodX + (Random.nextFloat() - 0.5f) * 24f
                        p.y = hoodY + (Random.nextFloat() - 0.5f) * 16f
                        p.vx = (Random.nextFloat() - 0.5f) * 28f
                        p.vy = -42f - Random.nextFloat() * 36f
                        p.radius = 4f + Random.nextFloat() * 5f
                        p.life = 0.45f + Random.nextFloat() * 0.25f
                        p.maxLife = p.life
                        p.colorHex = if (Random.nextFloat() < 0.55f) 0xFFFF6D1F else 0xFF1E1E1E
                    }
                }
                if (v.burnTimerSec <= 0f) {
                    explodeVehicleLocked(v)
                }
            } else if (survivor.currentLayer == 0 && v.hp < v.maxHp * 0.50f && Random.nextFloat() < 0.22f) {
                val critical = v.hp < v.maxHp * 0.25f
                particlePool.acquire()?.let { p ->
                    val hoodX = v.x + cos(v.angle) * (v.vehicleType.lengthPx * 0.28f)
                    val hoodY = v.y + sin(v.angle) * (v.vehicleType.lengthPx * 0.28f)
                    p.x = hoodX + (Random.nextFloat() - 0.5f) * 14f
                    p.y = hoodY - 6f
                    p.vx = (Random.nextFloat() - 0.5f) * 16f
                    p.vy = -24f - Random.nextFloat() * 18f
                    p.radius = if (critical) 5f + Random.nextFloat() * 4f else 4f + Random.nextFloat() * 3f
                    p.life = 0.55f
                    p.maxLife = 0.55f
                    p.colorHex = if (critical) {
                        if (Random.nextFloat() < 0.28f) 0xFFFFAB40 else 0xFF1A1C1E
                    } else {
                        0xFF6B7075
                    }
                }
            }
        }
    }

    private fun updateCombatAndFiring(dt: Float) {
        if (survivor.drivingVehicleId != null) {
            lockedTargetX = null
            lockedTargetY = null
            if (isFiring && !wasFiringInVehicle) {
                honkVehicleHornLocked()
            }
            wasFiringInVehicle = isFiring
            return
        }
        wasFiringInVehicle = false

        val slot = activeEquippedSlot()
        val item = slot?.item
        val weaponRange = max(item?.range ?: 550f, 550f)
        val aimMag = hypot(aimInputX, aimInputY)

        if (aimMag > 0.12f) {
            // Ручное перетаскивание стика + мягкий Aim Assist ±18° (0.31416 rad)
            val rawAngle = atan2(aimInputY, aimInputX)
            val assisted = findBestEnemyTarget(weaponRange + 60f, rawAngle, 0.31416f)
            if (assisted) {
                val tx = lockedTargetX ?: survivor.x
                val ty = lockedTargetY ?: survivor.y
                survivor.aimAngle = atan2(ty - survivor.y, tx - survivor.x)
            } else {
                survivor.aimAngle = rawAngle
                lockedTargetX = null
                lockedTargetY = null
            }
            survivor.facingLeft = cos(survivor.aimAngle) < 0f
        } else {
            // Умный авто-захват (Tap / Hold) ближайшего видимого врага в радиусе оружия (>= 550 px)
            val found = findBestEnemyTarget(weaponRange, null, null)
            if (found && isFiring) {
                val tx = lockedTargetX ?: survivor.x
                val ty = lockedTargetY ?: survivor.y
                survivor.aimAngle = atan2(ty - survivor.y, tx - survivor.x)
                survivor.facingLeft = cos(survivor.aimAngle) < 0f
            } else {
                if (!found) {
                    lockedTargetX = null
                    lockedTargetY = null
                }
                if (isFiring) {
                    survivor.facingLeft = cos(survivor.aimAngle) < 0f
                }
            }
        }

        if (!isFiring || survivor.attackCooldown > 0f || survivor.isReloading || survivor.isDodging) return
        if (slot == null || item == null) return

        when (item.category) {
            ItemCategory.WEAPON_MELEE -> {
                val stamCost = item.staminaCost * if (progression.hasPerk(PerkId.BUTCHER)) 0.80f else 1f
                if (survivor.stamina < stamCost) {
                    showBanner("Недостаточно выносливости!")
                    survivor.attackCooldown = 0.35f
                    return
                }
                survivor.stamina -= stamCost
                survivor.attackCooldown = item.fireRateSec
                survivor.meleeSwingVisualTimer = 0.18f
                soundEngine.playMeleeSwing()
                performMeleeArc(slot)
            }
            ItemCategory.WEAPON_RANGED -> {
                if (slot.durability <= 0) {
                    showBanner("${item.displayName} сломано! Нужен ремкомплект")
                    survivor.attackCooldown = 0.4f
                    return
                }
                if (slot.magAmmo <= 0) {
                    val ammoItem = item.ammoType
                    val reserveAmmo = if (ammoItem != null) countItem(ammoItem) else 0
                    if (reserveAmmo > 0) {
                        startReload()
                        survivor.attackCooldown = 0.3f
                    } else {
                        if (!tryAutoSwitchToMelee()) {
                            showBanner("Нет патронов (${ammoItem?.shortCode ?: ""})!")
                        }
                        survivor.attackCooldown = 0.35f
                    }
                    return
                }
                fireRangedWeapon(slot)
            }
            ItemCategory.THROWABLE -> throwMolotov(slot)
            else -> Unit
        }
    }

    private fun findBestEnemyTarget(maxRange: Float, rayAngle: Float?, maxConeRad: Float?): Boolean {
        if (survivor.currentLayer < 0) return false
        var bestX = 0f
        var bestY = 0f
        var bestR = 20f
        var bestScore = Float.MAX_VALUE
        var found = false

        zombiePool.forEachActive { z ->
            if (z.layer != survivor.currentLayer) return@forEachActive
            val d = hypot(z.x - survivor.x, z.y - survivor.y)
            if (d > maxRange) return@forEachActive
            val angleTo = atan2(z.y - survivor.y, z.x - survivor.x)
            val angDiff = if (rayAngle != null && maxConeRad != null) abs(normalizeAngle(angleTo - rayAngle)) else 0f
            if (maxConeRad != null && angDiff > maxConeRad) return@forEachActive
            if (!Pathfinding.hasLineOfSight(survivor.x, survivor.y, z.x, z.y, zone.obstacles, survivor.currentLayer, spatialGrid)) {
                return@forEachActive
            }
            val score = if (rayAngle != null) angDiff * 420f + d else d
            if (score < bestScore) {
                bestScore = score
                bestX = z.x
                bestY = z.y
                bestR = z.archetype.radius + 6f
                found = true
            }
        }

        for (npc in npcs) {
            if (npc.kind != NpcKind.MARAUDER || npc.hp <= 0f || npc.layer != survivor.currentLayer) continue
            val d = hypot(npc.x - survivor.x, npc.y - survivor.y)
            if (d > maxRange) continue
            val angleTo = atan2(npc.y - survivor.y, npc.x - survivor.x)
            val angDiff = if (rayAngle != null && maxConeRad != null) abs(normalizeAngle(angleTo - rayAngle)) else 0f
            if (maxConeRad != null && angDiff > maxConeRad) continue
            if (!Pathfinding.hasLineOfSight(survivor.x, survivor.y, npc.x, npc.y, zone.obstacles, survivor.currentLayer, spatialGrid)) {
                continue
            }
            val score = if (rayAngle != null) angDiff * 420f + d else d
            if (score < bestScore) {
                bestScore = score
                bestX = npc.x
                bestY = npc.y
                bestR = 24f
                found = true
            }
        }

        if (found) {
            lockedTargetX = bestX
            lockedTargetY = bestY
            lockedTargetRadius = bestR
        }
        return found
    }

    private fun performMeleeArc(slot: InventorySlot) {
        val item = slot.item
        val dmgMul = if (progression.hasPerk(PerkId.BUTCHER)) 1.25f else 1f
        val maxArc = if (item == ItemId.KATANA) 1.35f else 1.08f
        var hitAny = false
        var wasSilentBackstab = false

        zombiePool.forEachActive { z ->
            if (z.layer != survivor.currentLayer) return@forEachActive
            val dist = hypot(z.x - survivor.x, z.y - survivor.y)
            if (dist <= item.range + z.archetype.radius) {
                val angleToZ = atan2(z.y - survivor.y, z.x - survivor.x)
                val diff = abs(normalizeAngle(angleToZ - survivor.aimAngle))
                if (diff <= maxArc) {
                    val isBackstab = survivor.isCrouching && item == ItemId.KNIFE && zombieAi.isBackstabAngle(survivor.x, survivor.y, z)
                    val isKatanaCrit = item == ItemId.KATANA && Random.nextFloat() < 0.25f
                    val bonusFlat = if (item == ItemId.MACHETE && (z.archetype == ZombieArchetype.WALKER || z.archetype == ZombieArchetype.RUNNER)) 10f else 0f
                    val mult = when {
                        isBackstab -> 4.0f
                        isKatanaCrit -> 1.6f
                        else -> 1.0f
                    }
                    val finalDmg = (item.damage + bonusFlat) * dmgMul * mult
                    if (isBackstab) {
                        wasSilentBackstab = true
                        spawnFloatingText(z.x, z.y - 34f, "СКРЫТЫЙ ×4!", 0xFF6BCB5B)
                    } else if (isKatanaCrit) {
                        spawnFloatingText(z.x, z.y - 34f, "РАССЕЧЕНИЕ!", 0xFF90E0EF)
                    }
                    damageZombie(z, finalDmg, survivor.aimAngle)
                    hitAny = true
                }
            }
        }

        for (npc in npcs) {
            if (npc.kind != NpcKind.MARAUDER || npc.hp <= 0f || npc.layer != survivor.currentLayer) continue
            val dist = hypot(npc.x - survivor.x, npc.y - survivor.y)
            if (dist <= item.range + 18f) {
                val angleToN = atan2(npc.y - survivor.y, npc.x - survivor.x)
                if (abs(normalizeAngle(angleToN - survivor.aimAngle)) <= maxArc) {
                    damageNpc(npc, item.damage * dmgMul, survivor.aimAngle)
                    hitAny = true
                }
            }
        }

        emitNoise(if (wasSilentBackstab) 28f else item.noiseRadius, ripple = !wasSilentBackstab)
        if (hitAny) {
            soundEngine.playHit()
            haptics.pulseShot(heavy = false)
            screenShake = max(screenShake, 4.5f)
            degradeSlotDurability(slot.id, 1)
        }
    }

    private fun fireRangedWeapon(slot: InventorySlot) {
        val item = slot.item
        survivor.attackCooldown = item.fireRateSec
        survivor.muzzleFlashTimer = if (item == ItemId.CROSSBOW) 0.01f else 0.06f
        survivor.recoilOffset = when (item) {
            ItemId.SHOTGUN, ItemId.SNIPER -> 8.5f
            ItemId.CROSSBOW -> 2.5f
            else -> 4.5f
        }
        val isHeavy = item == ItemId.SHOTGUN || item == ItemId.SNIPER
        if (item == ItemId.CROSSBOW) {
            soundEngine.playMeleeSwing()
        } else {
            soundEngine.playGunshot(heavy = isHeavy)
        }
        haptics.pulseShot(heavy = isHeavy)
        screenShake = max(screenShake, if (isHeavy) 10f else if (item == ItemId.CROSSBOW) 2f else 4.5f)
        emitNoise(item.noiseRadius, ripple = item != ItemId.CROSSBOW)

        val spreadMul = if (progression.hasPerk(PerkId.SHARPSHOOTER)) 0.70f else 1f
        val dmgMul = if (progression.hasPerk(PerkId.SHARPSHOOTER)) 1.20f else 1f
        val shoulderY = survivor.y - (if (survivor.isCrouching) 19f else 24f) + 7f
        val candMuzzleX = survivor.x + cos(survivor.aimAngle) * 30f
        val candMuzzleY = shoulderY + sin(survivor.aimAngle) * 30f
        val muzzleClear = !Pathfinding.pointHitsObstacle(candMuzzleX, candMuzzleY, zone.obstacles, survivor.currentLayer, spatialGrid)
        val muzzleX = if (muzzleClear) candMuzzleX else survivor.x
        val muzzleY = if (muzzleClear) candMuzzleY else shoulderY

        repeat(item.pellets) {
            val b = bulletPool.acquire() ?: return@repeat
            val spread = (Random.nextFloat() - 0.5f) * 2f * item.spreadRad * spreadMul
            val angle = survivor.aimAngle + spread
            val speed = when (item) {
                ItemId.SNIPER -> 1180f
                ItemId.CROSSBOW -> 980f
                else -> 860f
            }
            b.x = muzzleX
            b.y = muzzleY
            b.prevX = survivor.x
            b.prevY = survivor.y
            b.vx = cos(angle) * speed
            b.vy = sin(angle) * speed
            val isCrit = (progression.hasPerk(PerkId.HEADHUNTER) && Random.nextFloat() < 0.18f) ||
                (item == ItemId.SNIPER && Random.nextFloat() < 0.30f)
            b.damage = item.damage * dmgMul * if (isCrit) 1.75f else 1.0f
            b.distanceTraveled = 0f
            b.maxRange = item.range
            b.isMolotov = false
            b.layer = survivor.currentLayer
            b.fromEnemy = false
            b.fromAlly = false
        }

        if (item != ItemId.CROSSBOW) {
            casingPool.acquire()?.let { c ->
                val ejectAngle = survivor.aimAngle + (PI.toFloat() / 2f) + (Random.nextFloat() - 0.5f) * 0.5f
                c.x = survivor.x
                c.y = survivor.y
                c.vx = cos(ejectAngle) * (70f + Random.nextFloat() * 40f)
                c.vy = sin(ejectAngle) * (70f + Random.nextFloat() * 40f)
                c.angle = Random.nextFloat() * 6.28f
                c.life = 1.6f
            }
        }

        val idx = inventory.indexOfFirst { it.id == slot.id }
        if (idx >= 0) {
            val cur = inventory[idx]
            inventory[idx] = cur.copy(
                magAmmo = (cur.magAmmo - 1).coerceAtLeast(0),
                durability = (cur.durability - 1).coerceAtLeast(0)
            )
        }
    }

    private fun throwMolotov(slot: InventorySlot) {
        survivor.attackCooldown = slot.item.fireRateSec
        val b = bulletPool.acquire() ?: return
        b.x = survivor.x
        b.y = survivor.y
        b.prevX = survivor.x
        b.prevY = survivor.y
        b.vx = cos(survivor.aimAngle) * 390f
        b.vy = sin(survivor.aimAngle) * 390f
        b.damage = slot.item.damage
        b.distanceTraveled = 0f
        b.maxRange = 280f
        b.isMolotov = true
        b.layer = survivor.currentLayer
        b.fromEnemy = false
        b.fromAlly = false
        consumeItemById(slot.id, 1)
    }

    private fun spawnNpcBullet(
        fromX: Float,
        fromY: Float,
        angle: Float,
        layer: Int,
        damage: Float,
        fromEnemy: Boolean,
        fromAlly: Boolean
    ) {
        val b = bulletPool.acquire() ?: return
        val speed = if (fromEnemy) 640f else 780f
        b.x = fromX + cos(angle) * 20f
        b.y = fromY + sin(angle) * 20f
        b.prevX = fromX
        b.prevY = fromY
        b.vx = cos(angle) * speed
        b.vy = sin(angle) * speed
        b.damage = damage
        b.distanceTraveled = 0f
        b.maxRange = 540f
        b.isMolotov = false
        b.layer = layer
        b.fromEnemy = fromEnemy
        b.fromAlly = fromAlly
    }

    private fun updateNpcs(dt: Float) {
        for (npc in npcs) {
            if (npc.hp <= 0f) continue
            if (npc.hitFlashTimer > 0f) npc.hitFlashTimer -= dt
            if (npc.shootCooldown > 0f) npc.shootCooldown -= dt

            val distToPlayer = hypot(npc.x - survivor.x, npc.y - survivor.y)
            val isFollowing = npc.kind == NpcKind.ALLY_SURVIVOR && npc.followTimerSec > 0f
            if (!isFollowing && distToPlayer > GameBalance.ACTIVE_SIM_RADIUS) continue

            when (npc.kind) {
                NpcKind.TRADER_MAX -> {
                    npc.facingAngle = atan2(survivor.y - npc.y, survivor.x - npc.x)
                }

                NpcKind.ALLY_SURVIVOR -> {
                    val activeCar = survivor.drivingVehicleId?.let { vid ->
                        vehicles.firstOrNull { it.id == vid && !it.isDestroyed && it.burnTimerSec < 0f }
                    }

                    // Если союзник сидел в машине, но игрок вышел или машина уничтожена — высаживаемся рядом
                    val currentRideId = npc.ridingVehicleId
                    if (currentRideId != null && (activeCar == null || activeCar.id != currentRideId)) {
                        val oldCar = vehicles.firstOrNull { it.id == currentRideId }
                        if (oldCar != null) {
                            ejectAlliesFromVehicleLocked(oldCar)
                        } else {
                            npc.ridingVehicleId = null
                        }
                    }

                    if (npc.followTimerSec > 0f) {
                        val timeDecay = if (npc.ridingVehicleId != null) dt * 0.25f else dt
                        npc.followTimerSec = (npc.followTimerSec - timeDecay).coerceAtLeast(0f)
                        if (npc.layer != survivor.currentLayer && npc.ridingVehicleId == null) {
                            npc.layer = survivor.currentLayer
                            npc.x = survivor.x + 26f
                            npc.y = survivor.y + 12f
                        }
                    }

                    // Посадка в машину игрока при сопровождении
                    if (activeCar != null && npc.followTimerSec > 0f && npc.layer == 0 && npc.ridingVehicleId == null) {
                        val dCar = hypot(activeCar.x - npc.x, activeCar.y - npc.y)
                        if (dCar <= 135f) {
                            npc.ridingVehicleId = activeCar.id
                            npc.x = activeCar.x
                            npc.y = activeCar.y
                            npc.layer = 0
                            soundEngine.playUiClick()
                            spawnFloatingText(activeCar.x, activeCar.y - 36f, "${npc.name} в авто!", 0xFF4FC3F7)
                            showBanner("${npc.name} сел(а) в машину!")
                        }
                    }

                    if (npc.ridingVehicleId != null && activeCar != null) {
                        npc.x = activeCar.x
                        npc.y = activeCar.y
                        npc.layer = 0
                    }

                    // Считаем зомби рядом: если игрок помог зачистить окрестность — награждаем и включаем сопровождение
                    var nearestEnemyX = 0f
                    var nearestEnemyY = 0f
                    var nearestEnemyDist = if (npc.ridingVehicleId != null) 410f else 360f
                    var hasThreat = false

                    zombiePool.forEachActive { z ->
                        if (z.layer != npc.layer) return@forEachActive
                        val d = hypot(z.x - npc.x, z.y - npc.y)
                        if (d < nearestEnemyDist && Pathfinding.hasLineOfSight(npc.x, npc.y, z.x, z.y, zone.obstacles, npc.layer, spatialGrid)) {
                            nearestEnemyDist = d
                            nearestEnemyX = z.x
                            nearestEnemyY = z.y
                            hasThreat = true
                        }
                    }
                    for (other in npcs) {
                        if (other.kind == NpcKind.MARAUDER && other.hp > 0f && other.layer == npc.layer) {
                            val d = hypot(other.x - npc.x, other.y - npc.y)
                            if (d < nearestEnemyDist && Pathfinding.hasLineOfSight(npc.x, npc.y, other.x, other.y, zone.obstacles, npc.layer, spatialGrid)) {
                                nearestEnemyDist = d
                                nearestEnemyX = other.x
                                nearestEnemyY = other.y
                                hasThreat = true
                            }
                        }
                    }

                    if (!npc.helped && npc.id != "npc_bunker_guard" && distToPlayer < 210f && !hasThreat) {
                        npc.helped = true
                        npc.followTimerSec = 120f
                        survivor.caps += 35
                        progression.grantXp(survivor, 40)
                        spawnFloatingText(npc.x, npc.y - 34f, "+35 КРЫШЕК!", 0xFFFFD54F)
                        showBanner("${npc.name} спасён! +35 крышек (следует 2 мин)")
                    }

                    if (hasThreat) {
                        npc.facingAngle = atan2(nearestEnemyY - npc.y, nearestEnemyX - npc.x)
                        if (npc.shootCooldown <= 0f) {
                            npc.shootCooldown = if (npc.weaponItem == ItemId.RIFLE) 0.42f else 0.72f
                            soundEngine.playGunshot(heavy = false)
                            spawnNpcBullet(
                                fromX = npc.x,
                                fromY = npc.y,
                                angle = npc.facingAngle + (Random.nextFloat() - 0.5f) * 0.08f,
                                layer = npc.layer,
                                damage = 24f,
                                fromEnemy = false,
                                fromAlly = true
                            )
                        }
                    }

                    if (npc.ridingVehicleId == null && npc.followTimerSec > 0f && npc.layer == survivor.currentLayer) {
                        val destX = activeCar?.x ?: survivor.x
                        val destY = activeCar?.y ?: survivor.y
                        val distToDest = hypot(destX - npc.x, destY - npc.y)
                        val minFollowDist = if (activeCar != null) 42f else 78f
                        if (distToDest > minFollowDist) {
                            Pathfinding.steerAroundObstacles(npc.x, npc.y, 16f, destX, destY, zone.obstacles, npcMoveVec, npc.layer, spatialGrid)
                            val spd = if (activeCar != null) 285f else 160f
                            npcMoveVec.set(npc.x + npcMoveVec.x * spd * dt, npc.y + npcMoveVec.y * spd * dt)
                            Pathfinding.resolveCircleVsObstacles(npcMoveVec, 16f, zone.obstacles, structures, npc.layer, spatialGrid)
                            npc.x = npcMoveVec.x
                            npc.y = npcMoveVec.y
                            npc.walkPhase += spd * dt * 0.08f
                            if (!hasThreat) npc.facingAngle = atan2(destY - npc.y, destX - npc.x)
                        }
                    }
                }

                NpcKind.MARAUDER -> {
                    val seesPlayer = npc.layer == survivor.currentLayer && distToPlayer <= 470f &&
                        Pathfinding.hasLineOfSight(npc.x, npc.y, survivor.x, survivor.y, zone.obstacles, npc.layer, spatialGrid)
                    if (seesPlayer) {
                        npc.facingAngle = atan2(survivor.y - npc.y, survivor.x - npc.x)
                        if (distToPlayer > 260f) {
                            Pathfinding.steerAroundObstacles(npc.x, npc.y, 16f, survivor.x, survivor.y, zone.obstacles, npcMoveVec, npc.layer, spatialGrid)
                            val spd = 115f
                            npcMoveVec.set(npc.x + npcMoveVec.x * spd * dt, npc.y + npcMoveVec.y * spd * dt)
                            Pathfinding.resolveCircleVsObstacles(npcMoveVec, 16f, zone.obstacles, structures, npc.layer, spatialGrid)
                            npc.x = npcMoveVec.x
                            npc.y = npcMoveVec.y
                            npc.walkPhase += spd * dt * 0.08f
                        }
                        if (npc.shootCooldown <= 0f) {
                            npc.shootCooldown = if (npc.weaponItem == ItemId.RIFLE) 0.85f else 1.15f
                            soundEngine.playGunshot(heavy = false)
                            spawnNpcBullet(
                                fromX = npc.x,
                                fromY = npc.y,
                                angle = npc.facingAngle + (Random.nextFloat() - 0.5f) * 0.14f,
                                layer = npc.layer,
                                damage = if (npc.weaponItem == ItemId.RIFLE) 15f else 11f,
                                fromEnemy = true,
                                fromAlly = false
                            )
                        }
                    } else {
                        npc.patrolTimer -= dt
                        if (npc.patrolTimer <= 0f) {
                            npc.patrolTimer = 2.6f
                            npc.patrolAngle = Random.nextFloat() * 6.283f
                        }
                        val destX = npc.homeX + cos(npc.patrolAngle) * 75f
                        val destY = npc.homeY + sin(npc.patrolAngle) * 75f
                        if (hypot(destX - npc.x, destY - npc.y) > 12f) {
                            val ang = atan2(destY - npc.y, destX - npc.x)
                            npc.facingAngle = ang
                            npcMoveVec.set(npc.x + cos(ang) * 42f * dt, npc.y + sin(ang) * 42f * dt)
                            Pathfinding.resolveCircleVsObstacles(npcMoveVec, 16f, zone.obstacles, structures, npc.layer, spatialGrid)
                            npc.x = npcMoveVec.x
                            npc.y = npcMoveVec.y
                            npc.walkPhase += 42f * dt * 0.08f
                        }
                    }
                }
            }
        }
    }

    private fun updateWildlife(dt: Float) {
        if (survivor.currentLayer != 0) return
        val loudGunshot = lastEmittedNoise > 280f && noiseRippleTimer > 0f
        wildlifePool.forEachActive { w ->
            val dPlayer = hypot(survivor.x - w.x, survivor.y - w.y)
            if (dPlayer > GameBalance.ACTIVE_SIM_RADIUS && w.aiState != WildlifeAiState.FLY_AWAY) {
                return@forEachActive
            }
            w.animPhase += dt * if (w.aiState == WildlifeAiState.ROAM) 4.5f else 8.5f
            if (w.barkCooldown > 0f) w.barkCooldown -= dt

            if (w.aiState == WildlifeAiState.FLY_AWAY) {
                w.altitude += 96f * dt
                val flySpd = w.kind.speed * 1.45f
                w.x += cos(w.facingAngle) * flySpd * dt
                w.y += sin(w.facingAngle) * flySpd * dt
                if (w.altitude > 480f) {
                    wildlifePool.release(w)
                }
                return@forEachActive
            }

            // Поиск ближайшего зомби для реакции (лай собак / бегство животных)
            var nearZombieX = 0f
            var nearZombieY = 0f
            var nearZombieDist = 250f
            zombiePool.forEachActive { z ->
                if (z.layer != 0) return@forEachActive
                val dz = hypot(z.x - w.x, z.y - w.y)
                if (dz < nearZombieDist) {
                    nearZombieDist = dz
                    nearZombieX = z.x
                    nearZombieY = z.y
                }
            }

            val playerDrivingFast = survivor.drivingVehicleId != null && survivor.isMoving
            val spookDist = if (playerDrivingFast) w.kind.fleeRadius * 1.35f else w.kind.fleeRadius
            val spookedByPlayer = dPlayer <= spookDist || (loudGunshot && dPlayer <= 480f)

            when {
                w.kind.isBird && (spookedByPlayer || nearZombieDist < 120f) -> {
                    w.aiState = WildlifeAiState.FLY_AWAY
                    val tx = if (spookedByPlayer) survivor.x else nearZombieX
                    val ty = if (spookedByPlayer) survivor.y else nearZombieY
                    w.facingAngle = atan2(w.y - ty, w.x - tx) + (Random.nextFloat() - 0.5f) * 0.6f
                    return@forEachActive
                }
                w.kind == WildlifeKind.DOG && nearZombieDist < 240f -> {
                    w.facingAngle = atan2(nearZombieY - w.y, nearZombieX - w.x)
                    if (w.barkCooldown <= 0f) {
                        w.aiState = WildlifeAiState.BARK_ALERT
                        w.barkCooldown = 4.5f
                        w.stateTimer = 1.6f
                        spawnFloatingText(w.x, w.y - 22f, "ГАВ!", 0xFFFFD56B)
                        zombieAi.alertZombiesNear(zombiePool, w.x, w.y, w.x, w.y, 520f, 0)
                    }
                }
                !w.kind.isBird && (spookedByPlayer || nearZombieDist < 160f) -> {
                    w.aiState = WildlifeAiState.FLEE
                    w.stateTimer = 2.6f
                    val tx = if (spookedByPlayer) survivor.x else nearZombieX
                    val ty = if (spookedByPlayer) survivor.y else nearZombieY
                    w.facingAngle = atan2(w.y - ty, w.x - tx)
                }
            }

            when (w.aiState) {
                WildlifeAiState.FLEE -> {
                    w.stateTimer -= dt
                    wildlifeMoveVec.set(
                        w.x + cos(w.facingAngle) * w.kind.speed * dt,
                        w.y + sin(w.facingAngle) * w.kind.speed * dt
                    )
                    Pathfinding.resolveCircleVsObstacles(wildlifeMoveVec, 10f, zone.obstacles, structures, 0, spatialGrid)
                    w.x = wildlifeMoveVec.x
                    w.y = wildlifeMoveVec.y
                    if (w.stateTimer <= 0f) {
                        w.aiState = WildlifeAiState.IDLE
                        w.stateTimer = 1.8f
                    }
                }
                WildlifeAiState.BARK_ALERT -> {
                    w.stateTimer -= dt
                    if (w.stateTimer <= 0f) {
                        w.aiState = WildlifeAiState.ROAM
                        w.stateTimer = 2.5f
                    }
                }
                WildlifeAiState.ROAM -> {
                    w.stateTimer -= dt
                    val spd = w.kind.speed * 0.28f
                    wildlifeMoveVec.set(w.x + cos(w.facingAngle) * spd * dt, w.y + sin(w.facingAngle) * spd * dt)
                    Pathfinding.resolveCircleVsObstacles(wildlifeMoveVec, 10f, zone.obstacles, structures, 0, spatialGrid)
                    w.x = wildlifeMoveVec.x
                    w.y = wildlifeMoveVec.y
                    if (w.stateTimer <= 0f) {
                        w.aiState = WildlifeAiState.IDLE
                        w.stateTimer = 1.5f + Random.nextFloat() * 2.5f
                    }
                }
                WildlifeAiState.IDLE -> {
                    w.stateTimer -= dt
                    if (w.stateTimer <= 0f) {
                        w.aiState = WildlifeAiState.ROAM
                        w.stateTimer = 2.0f + Random.nextFloat() * 2.5f
                        val distHome = hypot(w.homeX - w.x, w.homeY - w.y)
                        w.facingAngle = if (distHome > 260f) {
                            atan2(w.homeY - w.y, w.homeX - w.x)
                        } else {
                            Random.nextFloat() * 6.283f
                        }
                    }
                }
                WildlifeAiState.FLY_AWAY -> Unit
            }
        }
    }

    private fun maintainAmbientZombies(dt: Float) {
        if (survivor.currentLayer != 0) return
        ambientZombieTimer -= dt
        if (ambientZombieTimer > 0f) return
        ambientZombieTimer = 2.4f

        var nearbyCount = 0
        val totalActive = zombiePool.countActive()
        zombiePool.forEachActive { z ->
            if (z.layer != 0) return@forEachActive
            val d = hypot(z.x - survivor.x, z.y - survivor.y)
            if (d <= GameBalance.ACTIVE_SIM_RADIUS) {
                nearbyCount++
            } else if (totalActive > 90 && d > 2700f && z.aiState != ZombieAiState.CHASE) {
                zombiePool.release(z)
            }
        }

        if (nearbyCount < 14 && zombiePool.countActive() < 120) {
            val angle = Random.nextFloat() * (2f * PI.toFloat())
            val dist = 960f + Random.nextFloat() * 520f
            val sx = (survivor.x + cos(angle) * dist).coerceIn(120f, GameBalance.WORLD_WIDTH - 120f)
            val sy = (survivor.y + sin(angle) * dist).coerceIn(120f, GameBalance.WORLD_HEIGHT - 120f)
            if (hypot(sx - 760f, sy - 2650f) > 650f &&
                !Pathfinding.pointHitsObstacle(sx, sy, zone.obstacles, 0, spatialGrid)
            ) {
                val r = Random.nextFloat()
                val arch = when {
                    r < 0.62f -> ZombieArchetype.WALKER
                    r < 0.90f -> ZombieArchetype.RUNNER
                    r < 0.96f -> ZombieArchetype.SCREAMER
                    else -> ZombieArchetype.BRUTE
                }
                spawnZombie(sx, sy, arch, 0)
            }
        }
    }

    private fun updateBullets(dt: Float) {
        bulletPool.forEachActive { b ->
            if (b.distanceTraveled > 0f) {
                b.prevX = b.x
                b.prevY = b.y
            }
            val dx = b.vx * dt
            val dy = b.vy * dt
            b.x += dx
            b.y += dy
            b.distanceTraveled += hypot(dx, dy)

            val hitBarrel = barrels.firstOrNull {
                !it.exploded && it.layer == b.layer && hypot(it.x - b.x, it.y - b.y) <= it.radius + 5f
            }
            if (hitBarrel != null) {
                explodeBarrel(hitBarrel)
                bulletPool.release(b)
                return@forEachActive
            }

            var hitCar: WorldObstacle? = null
            spatialGrid.forEachAtPoint(b.x, b.y) { o ->
                if (hitCar == null && o.layer == b.layer && o.kind == ObstacleKind.CAR &&
                    b.x in o.x..(o.x + o.width) && b.y in o.y..(o.y + o.height)
                ) {
                    hitCar = o
                }
            }
            if (hitCar != null) {
                tryTriggerCarAlarm(hitCar!!.id)
                if (b.isMolotov) spawnFireZone(b.x, b.y, b.layer)
                bulletPool.release(b)
                return@forEachActive
            }

            if (Pathfinding.pointHitsObstacle(b.x, b.y, zone.obstacles, b.layer, spatialGrid) || b.distanceTraveled >= b.maxRange) {
                if (b.isMolotov) spawnFireZone(b.x, b.y, b.layer)
                bulletPool.release(b)
                return@forEachActive
            }

            if (b.isMolotov) return@forEachActive

            if (b.fromEnemy) {
                if (b.layer == survivor.currentLayer && !survivor.isDodging) {
                    if (survivor.drivingVehicleId != null) {
                        val v = vehicles.firstOrNull { it.id == survivor.drivingVehicleId && !it.isDestroyed && it.burnTimerSec < 0f }
                        if (v != null && Pathfinding.distanceToVehicleHull(
                                b.x, b.y, v.x, v.y, v.angle, v.vehicleType.lengthPx, v.vehicleType.widthPx
                            ) <= 8f
                        ) {
                            damageVehicleLocked(v, b.damage * 0.5f, b.x, b.y)
                            bulletPool.release(b)
                            return@forEachActive
                        }
                    } else if (hypot(survivor.x - b.x, survivor.y - b.y) <= GameBalance.PLAYER_RADIUS + 5f) {
                        applyDamageToPlayer(b.damage, "Застрелен мародёром", canBleed = true, canInfect = false)
                        bulletPool.release(b)
                        return@forEachActive
                    }
                }
                for (ally in npcs) {
                    if (ally.kind == NpcKind.ALLY_SURVIVOR && ally.hp > 0f && ally.ridingVehicleId == null && ally.layer == b.layer &&
                        hypot(ally.x - b.x, ally.y - b.y) <= 20f
                    ) {
                        ally.hp = (ally.hp - b.damage * 0.65f).coerceAtLeast(10f)
                        ally.hitFlashTimer = 0.08f
                        bulletPool.release(b)
                        return@forEachActive
                    }
                }
            } else {
                zombiePool.forEachActive { z ->
                    if (!b.active || z.layer != b.layer) return@forEachActive
                    val hitR = z.archetype.radius + 9f
                    if (distPointToSegmentSq(z.x, z.y, b.prevX, b.prevY, b.x, b.y) <= hitR * hitR) {
                        damageZombie(z, b.damage, atan2(b.vy, b.vx))
                        soundEngine.playHit()
                        bulletPool.release(b)
                    }
                }
                if (b.active) {
                    for (npc in npcs) {
                        if (npc.kind == NpcKind.MARAUDER && npc.hp > 0f && npc.layer == b.layer &&
                            distPointToSegmentSq(npc.x, npc.y, b.prevX, b.prevY, b.x, b.y) <= 24f * 24f
                        ) {
                            damageNpc(npc, b.damage, atan2(b.vy, b.vx))
                            soundEngine.playHit()
                            bulletPool.release(b)
                            break
                        }
                    }
                }
            }
        }
    }

    private fun distPointToSegmentSq(px: Float, py: Float, x1: Float, y1: Float, x2: Float, y2: Float): Float {
        val vx = x2 - x1
        val vy = y2 - y1
        val lenSq = vx * vx + vy * vy
        if (lenSq <= 0.0001f) {
            val dx = px - x1
            val dy = py - y1
            return dx * dx + dy * dy
        }
        val t = (((px - x1) * vx + (py - y1) * vy) / lenSq).coerceIn(0f, 1f)
        val cx = x1 + vx * t
        val cy = y1 + vy * t
        val dx = px - cx
        val dy = py - cy
        return dx * dx + dy * dy
    }

    private fun explodeBarrel(barrel: ExplosiveBarrel) {
        barrel.exploded = true
        soundEngine.playExplosion()
        haptics.pulseExplosion()
        screenShake = max(screenShake, 16f)
        emitNoise(920f, ripple = true)
        spawnFireZone(barrel.x, barrel.y, barrel.layer)

        zombiePool.forEachActive { z ->
            if (z.layer == barrel.layer) {
                val d = hypot(z.x - barrel.x, z.y - barrel.y)
                if (d <= 145f) {
                    damageZombie(z, 170f * (1f - d / 170f), atan2(z.y - barrel.y, z.x - barrel.x))
                }
            }
        }
        for (npc in npcs) {
            if (npc.kind == NpcKind.MARAUDER && npc.hp > 0f && npc.layer == barrel.layer) {
                val d = hypot(npc.x - barrel.x, npc.y - barrel.y)
                if (d <= 145f) {
                    damageNpc(npc, 150f * (1f - d / 170f), atan2(npc.y - barrel.y, npc.x - barrel.x))
                }
            }
        }
        if (survivor.currentLayer == barrel.layer && !survivor.isDodging) {
            val dPlayer = hypot(survivor.x - barrel.x, survivor.y - barrel.y)
            if (dPlayer <= 120f) {
                applyDamageToPlayer(65f * (1f - dPlayer / 140f), "Взрыв бочки", canBleed = true, canInfect = false)
            }
        }
        zombieAi.alertZombiesNear(zombiePool, barrel.x, barrel.y, barrel.x, barrel.y, 920f, barrel.layer)
    }

    private fun tryTriggerCarAlarm(carId: String?) {
        if (carId == null) return
        val alarm = carAlarms.firstOrNull { it.obstacleId == carId } ?: return
        if (alarm.canTrigger && !alarm.triggered) {
            alarm.triggered = true
            alarm.timer = 10f
            showBanner("Сработала автосигнализация! Зомби бегут к машине!")
        }
    }

    private fun updateCarAlarmsAndAirdrop(dt: Float) {
        for (alarm in carAlarms) {
            if (alarm.triggered && alarm.timer > 0f) {
                alarm.timer -= dt
                soundEngine.playCarAlarmPulse()
                zombieAi.alertZombiesNear(zombiePool, alarm.x, alarm.y, alarm.x, alarm.y, 800f, 0)
            }
        }

        if (airdrop.active) {
            airdropSmokeTimer -= dt
            if (airdropSmokeTimer <= 0f) {
                airdropSmokeTimer = 0.25f
                particlePool.acquire()?.let { p ->
                    p.x = airdrop.x + (Random.nextFloat() - 0.5f) * 10f
                    p.y = airdrop.y - 6f
                    p.vx = (Random.nextFloat() - 0.5f) * 18f
                    p.vy = -28f - Random.nextFloat() * 14f
                    p.radius = 6f + Random.nextFloat() * 4f
                    p.life = 1.2f
                    p.maxLife = 1.2f
                    p.colorHex = 0xFF6BCB5B
                }
            }
        }
    }

    private fun updateLootingAndTower(dt: Float) {
        val target = lootingContainer
        if (target != null) {
            if (target.layer != survivor.currentLayer || hypot(target.x - survivor.x, target.y - survivor.y) > 95f) {
                lootingContainer = null
                lootProgress = 0f
            } else {
                val speedMul = if (progression.hasPerk(PerkId.QUICK_HANDS)) 1.33f else 1.0f
                lootProgress += (dt * speedMul) / GameBalance.LOOT_SEARCH_SECONDS
                if (lootProgress >= 1f) {
                    lootProgress = 0f
                    if (!target.searched) {
                        target.searched = true
                        runStats.containersLooted++
                        progression.grantXp(survivor, 25)
                        tryTriggerCarAlarm(target.linkedCarId)
                        if (progression.hasPerk(PerkId.SCAVENGER) && Random.nextFloat() < 0.25f) {
                            target.items.add(WorldGenerator.slot(ItemId.BANDAGE, 1))
                        }
                        tutorial.onContainerLooted()
                    }
                    lootingContainer = null
                    onContainerOpened?.invoke(ContainerLootSnapshot(target.id, target.kind.title, target.items.toList()))
                }
            }
        }

        when (towerState.phase) {
            TowerPhase.REPAIRING -> {
                if (survivor.currentLayer != 0 || hypot(towerState.towerX - survivor.x, towerState.towerY - survivor.y) > 95f || !isInteractHeld) {
                    towerState.phase = TowerPhase.INACTIVE
                    towerState.repairProgress = 0f
                } else {
                    towerState.repairProgress += dt / GameBalance.TOWER_REPAIR_SECONDS
                    if (towerState.repairProgress >= 1f) {
                        activateRadioTower()
                    }
                }
            }

            TowerPhase.DEFENSE_HOLDOUT, TowerPhase.HELICOPTER_ARRIVING, TowerPhase.LANDED_BOARDING -> {
                towerState.heliRotorAngle += dt * 18f
                if (towerState.phase != TowerPhase.LANDED_BOARDING) {
                    towerState.holdoutRemainingSec = (towerState.holdoutRemainingSec - dt).coerceAtLeast(0f)
                    if (towerState.holdoutRemainingSec <= 15f) {
                        towerState.phase = TowerPhase.HELICOPTER_ARRIVING
                        val t = (1f - towerState.holdoutRemainingSec / 15f).coerceIn(0f, 1f)
                        towerState.heliOffsetY = -520f * (1f - t)
                        soundEngine.playHelicopterRotor(0.35f + t * 0.65f)
                    }
                    if (towerState.holdoutRemainingSec <= 0f) {
                        towerState.phase = TowerPhase.LANDED_BOARDING
                        towerState.heliOffsetY = 0f
                        showBanner("ВЕРТОЛЁТ СЕЛ! Зайдите в зелёную зону посадки на 2 сек!")
                    }
                } else {
                    soundEngine.playHelicopterRotor(1.0f)
                    val distToPad = hypot(survivor.x - towerState.helipadX, survivor.y - towerState.helipadY)
                    if (survivor.currentLayer == 0 && distToPad <= 85f) {
                        towerState.boardingProgressSec += dt
                        if (towerState.boardingProgressSec >= GameBalance.EVAC_BOARDING_SECONDS) {
                            towerState.phase = TowerPhase.EVACUATED
                            runStats.causeOfDeath = "Эвакуирован"
                            onEvacuationVictory?.invoke()
                        }
                    } else {
                        towerState.boardingProgressSec = (towerState.boardingProgressSec - dt * 0.5f).coerceAtLeast(0f)
                    }
                }

                towerWaveTimer -= dt
                if (towerWaveTimer <= 0f && zombiePool.countActive() < 78) {
                    towerWaveTimer = 13f
                    val waveTypes = listOf(ZombieArchetype.WALKER, ZombieArchetype.RUNNER, ZombieArchetype.SCREAMER, ZombieArchetype.BRUTE)
                    repeat(4) { idx ->
                        spawnZombiePerimeter(waveTypes[idx % waveTypes.size])
                    }
                }
            }
            else -> Unit
        }
    }

    fun hasAllThreeTowerParts(): Boolean =
        inventory.any { it.item == ItemId.QUEST_TRANSMITTER } &&
            inventory.any { it.item == ItemId.QUEST_BATTERY } &&
            inventory.any { it.item == ItemId.QUEST_ENCRYPTOR }

    fun countTowerParts(): Int = listOf(
        inventory.any { it.item == ItemId.QUEST_TRANSMITTER },
        inventory.any { it.item == ItemId.QUEST_BATTERY },
        inventory.any { it.item == ItemId.QUEST_ENCRYPTOR }
    ).count { it }

    fun activateRadioTower() {
        consumeItem(ItemId.QUEST_TRANSMITTER, 1)
        consumeItem(ItemId.QUEST_BATTERY, 1)
        consumeItem(ItemId.QUEST_ENCRYPTOR, 1)
        towerState.phase = TowerPhase.DEFENSE_HOLDOUT
        towerState.holdoutRemainingSec = GameBalance.EVAC_HOLDOUT_SECONDS
        towerState.boardingProgressSec = 0f
        towerWaveTimer = 2.5f
        soundEngine.playRadioSos()
        emitNoise(950f, ripple = true)
        showBanner("СИГНАЛ SOS ОТПРАВЛЕН! Держите оборону 90 сек!")
        progression.grantXp(survivor, 100)
    }

    fun enableEndlessModeAfterVictory() {
        towerState.endlessMode = true
        towerState.phase = TowerPhase.INACTIVE
        showBanner("Бесконечный режим: игра на рекорд!")
    }

    private fun updateZonesAndDecals(dt: Float) {
        casingPool.forEachActive { c ->
            c.x += c.vx * dt
            c.y += c.vy * dt
            c.vx *= 0.88f
            c.vy *= 0.88f
            c.life -= dt
            if (c.life <= 0f) casingPool.release(c)
        }
        particlePool.forEachActive { p ->
            p.x += p.vx * dt
            p.y += p.vy * dt
            p.vx *= 0.9f
            p.vy *= 0.9f
            p.life -= dt
            if (p.life <= 0f) particlePool.release(p)
        }
        floatingTextPool.forEachActive { t ->
            t.y -= 28f * dt
            t.life -= dt
            if (t.life <= 0f) floatingTextPool.release(t)
        }
        decalPool.forEachActive { d ->
            d.life -= dt
            if (d.life <= 0f) decalPool.release(d)
        }

        val fireIt = fireZones.iterator()
        while (fireIt.hasNext()) {
            val fz = fireIt.next()
            fz.life -= dt
            zombiePool.forEachActive { z ->
                if (z.layer == fz.layer && hypot(z.x - fz.x, z.y - fz.y) <= fz.radius) {
                    damageZombie(z, 28f * dt, 0f, showText = false)
                }
            }
            if (fz.life <= 0f) fireIt.remove()
        }

        val poisonIt = poisonClouds.iterator()
        while (poisonIt.hasNext()) {
            val pc = poisonIt.next()
            pc.life -= dt
            if (survivor.currentLayer == pc.layer && survivor.drivingVehicleId == null &&
                hypot(survivor.x - pc.x, survivor.y - pc.y) <= pc.radius
            ) {
                applyDamageToPlayer(12f * dt, "Ядовитое облако", canBleed = false, canInfect = false, silent = true)
            }
            if (pc.life <= 0f) poisonIt.remove()
        }
    }

    private fun updateRadarBlips() {
        radarBlips.clear()
        for (alarm in carAlarms) {
            if (alarm.triggered && alarm.timer > 0f) {
                radarBlips.add(NoiseRadarBlip(atan2(alarm.y - survivor.y, alarm.x - survivor.x), 1f, 0xFFFF5E5E))
            }
        }
        if (airdrop.active) {
            radarBlips.add(NoiseRadarBlip(atan2(airdrop.y - survivor.y, airdrop.x - survivor.x), 0.9f, 0xFF6BCB5B))
        }
        zombiePool.forEachActive { z ->
            if (z.layer != survivor.currentLayer) return@forEachActive
            if (z.aiState == ZombieAiState.SHRIEK) {
                radarBlips.add(NoiseRadarBlip(atan2(z.y - survivor.y, z.x - survivor.x), 1f, 0xFFFFB75E))
            } else if (z.aiState == ZombieAiState.CHASE && hypot(z.x - survivor.x, z.y - survivor.y) in 320f..950f) {
                radarBlips.add(NoiseRadarBlip(atan2(z.y - survivor.y, z.x - survivor.x), 0.55f, 0xFFD93B3B))
            }
        }
    }

    private fun triggerAirdropEvent() {
        val dropSpots = listOf(2100f to 2550f, 3300f to 2550f, 2625f to 1800f, 4700f to 2550f)
        val (dx, dy) = dropSpots.random()
        val cid = "airdrop_day_$dayNumber"
        spawnAirdropContainerAt(dx, dy, cid)
        airdrop.active = true
        airdrop.x = dx
        airdrop.y = dy
        airdrop.containerId = cid
        soundEngine.playRadioSos()
        showBanner("РАЦИЯ: Сброшен груз снабжения! Ищите зелёный дым")
        repeat(3) {
            spawnZombie(dx + (Random.nextFloat() - 0.5f) * 260f, dy + (Random.nextFloat() - 0.5f) * 260f, ZombieArchetype.RUNNER, 0)
        }
    }

    private fun spawnAirdropContainerAt(x: Float, y: Float, id: String) {
        containers.add(
            LootContainer(
                id = id,
                x = x,
                y = y,
                kind = ContainerKind.AIRDROP,
                items = mutableListOf(
                    WorldGenerator.slot(ItemId.RIFLE, 1),
                    WorldGenerator.slot(ItemId.AMMO_556, 30),
                    WorldGenerator.slot(ItemId.MEDKIT, 2),
                    WorldGenerator.slot(ItemId.CANNED_FOOD, 2),
                    WorldGenerator.slot(ItemId.MOLOTOV, 2)
                )
            )
        )
    }

    fun triggerDodgeRoll() {
        if (survivor.drivingVehicleId != null) return
        if (survivor.isDodging || survivor.dodgeCooldown > 0f) return
        if (survivor.stamina < GameBalance.DODGE_STAMINA_COST) {
            showBanner("Нет выносливости для переката")
            return
        }
        survivor.stamina -= GameBalance.DODGE_STAMINA_COST
        survivor.isDodging = true
        survivor.dodgeTimer = GameBalance.DODGE_DURATION
        survivor.dodgeCooldown = GameBalance.DODGE_COOLDOWN
        lootingContainer = null
        lootProgress = 0f
        tutorial.onStealthOrDodgePressed()

        val mag = hypot(moveInputX, moveInputY)
        if (mag > 0.1f) {
            survivor.dodgeDirX = moveInputX / mag
            survivor.dodgeDirY = moveInputY / mag
        } else {
            survivor.dodgeDirX = cos(survivor.aimAngle)
            survivor.dodgeDirY = sin(survivor.aimAngle)
        }
        haptics.pulseRoll()
    }

    fun toggleStealth() {
        if (survivor.drivingVehicleId != null) return
        survivor.isCrouching = !survivor.isCrouching
        tutorial.onStealthOrDodgePressed()
        soundEngine.playUiClick()
    }

    fun toggleFlashlight() {
        if (survivor.drivingVehicleId != null) {
            toggleVehicleHeadlightsLocked()
            return
        }
        if (survivor.battery <= 0f && !survivor.isFlashlightOn) {
            showBanner("Нет заряда батареи!")
            return
        }
        survivor.isFlashlightOn = !survivor.isFlashlightOn
        tutorial.onFlashlightToggledInDarkness(currentDayPhase())
        if (tutorial.globallyCompleted) onTutorialCompleted?.invoke()
        soundEngine.playUiClick()
    }

    private fun toggleVehicleHeadlightsLocked() {
        val v = vehicles.firstOrNull { it.id == survivor.drivingVehicleId } ?: return
        v.headlightsOn = !v.headlightsOn
        soundEngine.playUiClick()
        showBanner(if (v.headlightsOn) "Фары включены" else "Фары выключены")
    }

    private fun honkVehicleHornLocked() {
        val v = vehicles.firstOrNull { it.id == survivor.drivingVehicleId } ?: return
        soundEngine.playCarAlarmPulse()
        emitNoise(540f, ripple = true)
        zombieAi.alertZombiesNear(zombiePool, v.x, v.y, v.x, v.y, 560f, 0)
    }

    fun startReload() {
        if (survivor.isReloading) return
        val slot = activeEquippedSlot() ?: return
        if (slot.item.category != ItemCategory.WEAPON_RANGED) return
        val ammoItem = slot.item.ammoType ?: return
        if (slot.magAmmo >= slot.item.magSize) return
        if (countItem(ammoItem) <= 0) {
            showBanner("Нет патронов (${ammoItem.shortCode})!")
            return
        }
        survivor.isReloading = true
        val reloadMul = if (progression.hasPerk(PerkId.QUICK_HANDS)) 0.75f else 1.0f
        survivor.reloadTimer = slot.item.reloadSec * reloadMul
        soundEngine.playUiClick()
    }

    private fun completeReload() {
        survivor.isReloading = false
        val slot = activeEquippedSlot() ?: return
        val ammoItem = slot.item.ammoType ?: return
        val needed = slot.item.magSize - slot.magAmmo
        val available = countItem(ammoItem)
        val load = min(needed, available)
        if (load > 0) {
            consumeItem(ammoItem, load)
            val idx = inventory.indexOfFirst { it.id == slot.id }
            if (idx >= 0) inventory[idx] = inventory[idx].copy(magAmmo = inventory[idx].magAmmo + load)
        }
    }

    fun selectOrUseQuickSlot(index: Int) {
        if (index !in 0..3) return
        val id = quickSlotIds[index] ?: return
        val slot = inventory.firstOrNull { it.id == id } ?: return
        when (slot.item.category) {
            ItemCategory.WEAPON_MELEE, ItemCategory.WEAPON_RANGED, ItemCategory.THROWABLE -> {
                survivor.activeQuickSlot = index
                survivor.isReloading = false
                soundEngine.playUiClick()
            }
            ItemCategory.MEDICAL, ItemCategory.FOOD_WATER, ItemCategory.STRUCTURE_KIT, ItemCategory.ARMOR, ItemCategory.HEADGEAR -> {
                useInventorySlot(slot.id)
            }
            else -> Unit
        }
    }

    fun assignQuickSlot(slotId: String, quickIndex: Int) {
        if (quickIndex !in 0..3) return
        for (i in 0..3) if (quickSlotIds[i] == slotId) quickSlotIds[i] = null
        quickSlotIds[quickIndex] = slotId
    }

    fun useInventorySlot(slotId: String): Boolean {
        val slot = inventory.firstOrNull { it.id == slotId } ?: return false
        val medMul = if (progression.hasPerk(PerkId.FIELD_MEDIC)) 1.35f else 1f
        when (slot.item) {
            ItemId.BANDAGE -> {
                survivor.isBleeding = false
                survivor.hp = (survivor.hp + 18f * medMul).coerceAtMost(survivor.maxHpCap)
                consumeItemById(slotId, 1)
                showBanner("Кровотечение остановлено")
            }
            ItemId.MEDKIT -> {
                survivor.isBleeding = false
                survivor.hp = (survivor.hp + 60f * medMul).coerceAtMost(survivor.maxHpCap)
                consumeItemById(slotId, 1)
                showBanner("+${(60 * medMul).toInt()} HP")
            }
            ItemId.ANTIBIOTICS -> {
                survivor.isInfected = false
                survivor.maxHpCap = GameBalance.MAX_HP + survivor.bonusMaxHp
                consumeItemById(slotId, 1)
                showBanner("Заражение вылечено!")
            }
            ItemId.CANNED_FOOD -> {
                survivor.hunger = (survivor.hunger + 42f).coerceAtMost(GameBalance.MAX_HUNGER)
                consumeItemById(slotId, 1)
            }
            ItemId.BERRIES -> {
                survivor.hunger = (survivor.hunger + 16f).coerceAtMost(GameBalance.MAX_HUNGER)
                survivor.thirst = (survivor.thirst + 14f).coerceAtMost(GameBalance.MAX_THIRST)
                consumeItemById(slotId, 1)
            }
            ItemId.COOKED_MEAT -> {
                survivor.hunger = (survivor.hunger + 55f).coerceAtMost(GameBalance.MAX_HUNGER)
                survivor.hp = (survivor.hp + 10f).coerceAtMost(survivor.maxHpCap)
                consumeItemById(slotId, 1)
            }
            ItemId.RAW_MEAT -> {
                survivor.hunger = (survivor.hunger + 18f).coerceAtMost(GameBalance.MAX_HUNGER)
                if (Random.nextFloat() < 0.35f) survivor.isInfected = true
                consumeItemById(slotId, 1)
            }
            ItemId.WATER_BOTTLE -> {
                survivor.thirst = (survivor.thirst + 50f).coerceAtMost(GameBalance.MAX_THIRST)
                addItemToInventory(WorldGenerator.slot(ItemId.EMPTY_BOTTLE, 1))
                consumeItemById(slotId, 1)
            }
            ItemId.BATTERY -> {
                survivor.battery = GameBalance.MAX_BATTERY
                consumeItemById(slotId, 1)
                showBanner("Фонарик заряжен 100%")
            }
            ItemId.FUEL -> {
                val nearV = vehicles.firstOrNull {
                    !it.isDestroyed && it.burnTimerSec < 0f &&
                        (it.id == survivor.drivingVehicleId ||
                            (survivor.currentLayer == 0 && hypot(it.x - survivor.x, it.y - survivor.y) <= 105f))
                }
                if (nearV != null && nearV.fuel < nearV.maxFuel) {
                    nearV.fuel = (nearV.fuel + 50f).coerceAtMost(nearV.maxFuel)
                    consumeItemById(slotId, 1)
                    showBanner("${nearV.name} заправлен (${nearV.fuel.toInt()}%)")
                } else {
                    showBanner("Подойдите к целой машине для заправки")
                    return false
                }
            }
            ItemId.REPAIR_KIT -> {
                val nearV = vehicles.firstOrNull {
                    !it.isDestroyed && it.burnTimerSec < 0f &&
                        (it.id == survivor.drivingVehicleId || (survivor.currentLayer == 0 && hypot(it.x - survivor.x, it.y - survivor.y) <= 105f)) &&
                        it.hp < it.maxHp
                }
                val weapon = activeEquippedSlot()
                if (nearV != null && (weapon == null || weapon.durability >= weapon.item.maxDurability)) {
                    nearV.hp = (nearV.hp + 120f).coerceAtMost(nearV.maxHp)
                    consumeItemById(slotId, 1)
                    showBanner("${nearV.name} отремонтирован (${nearV.hp.toInt()} HP)")
                } else if (weapon != null && weapon.item.maxDurability > 0) {
                    val idx = inventory.indexOfFirst { it.id == weapon.id }
                    if (idx >= 0) inventory[idx] = inventory[idx].copy(durability = weapon.item.maxDurability)
                    consumeItemById(slotId, 1)
                    showBanner("${weapon.item.displayName} отремонтировано")
                } else {
                    showBanner("Выберите оружие или подойдите к авто для ремонта")
                    return false
                }
            }
            ItemId.CAMPFIRE_KIT -> placeStructure(StructureKind.CAMPFIRE, slotId)
            ItemId.BARRICADE_KIT -> placeStructure(StructureKind.BARRICADE, slotId)
            ItemId.CRATE_KIT -> placeStructure(StructureKind.STORAGE_CRATE, slotId)
            ItemId.BACKPACK_TRAVEL -> return equipBackpack(2, ItemId.BACKPACK_TRAVEL, slotId)
            ItemId.BACKPACK_TACTICAL -> return equipBackpack(3, ItemId.BACKPACK_TACTICAL, slotId)
            ItemId.BACKPACK_MILITARY -> return equipBackpack(4, ItemId.BACKPACK_MILITARY, slotId)
            ItemId.BODY_ARMOR -> return equipArmor(ArmorTier.LIGHT, ItemId.BODY_ARMOR, slotId)
            ItemId.MILITARY_ARMOR -> return equipArmor(ArmorTier.MILITARY, ItemId.MILITARY_ARMOR, slotId)
            ItemId.HAT_BEANIE -> return equipHelmet(HelmetTier.BEANIE, ItemId.HAT_BEANIE, slotId)
            ItemId.HAT_CAP -> return equipHelmet(HelmetTier.CAP, ItemId.HAT_CAP, slotId)
            ItemId.HELMET_MOTO -> return equipHelmet(HelmetTier.MOTO_HELMET, ItemId.HELMET_MOTO, slotId)
            ItemId.HELMET_MILITARY -> return equipHelmet(HelmetTier.MILITARY_HELMET, ItemId.HELMET_MILITARY, slotId)
            else -> return false
        }
        survivor.hp = survivor.hp.coerceIn(0f, survivor.maxHpCap)
        soundEngine.playUiClick()
        return true
    }

    private fun equipBackpack(newLevel: Int, newItem: ItemId, slotId: String): Boolean {
        if (survivor.equippedBackpackItem == newItem && survivor.backpackLevel == newLevel) {
            showBanner("${newItem.displayName} уже надет!")
            return false
        }
        val prevItem = survivor.equippedBackpackItem
        val projectedSlots = inventory.size - 1 + (if (prevItem != null) 1 else 0)
        val newCapSlots = GameBalance.maxSlotsForBackpack(newLevel)
        val newCapWeight = GameBalance.maxWeightForBackpack(newLevel)
        if (projectedSlots > newCapSlots || totalWeight() > newCapWeight) {
            showBanner("Сначала освободите место в рюкзаке ($newCapSlots сл. / ${newCapWeight.toInt()} кг)!")
            return false
        }
        consumeItemById(slotId, 1)
        survivor.backpackLevel = newLevel
        survivor.equippedBackpackItem = newItem
        if (prevItem != null) {
            addItemToInventory(WorldGenerator.slot(prevItem, 1))
        }
        soundEngine.playUiClick()
        showBanner("Надет: ${newItem.displayName} ($newCapSlots слотов, ${newCapWeight.toInt()} кг)")
        return true
    }

    private fun equipArmor(tier: ArmorTier, newItem: ItemId, slotId: String): Boolean {
        if (survivor.equippedArmorItem == newItem) {
            showBanner("${newItem.displayName} уже надет!")
            return false
        }
        val prevItem = survivor.equippedArmorItem
        consumeItemById(slotId, 1)
        survivor.armorTier = tier
        survivor.hasArmor = true
        survivor.equippedArmorItem = newItem
        if (prevItem != null) {
            addItemToInventory(WorldGenerator.slot(prevItem, 1))
        }
        val pct = (tier.damageReduction * 100f).toInt()
        soundEngine.playUiClick()
        showBanner("Надето: ${tier.title} (-$pct% урона)")
        return true
    }

    private fun equipHelmet(tier: HelmetTier, newItem: ItemId, slotId: String): Boolean {
        if (survivor.equippedHelmetItem == newItem) {
            showBanner("${newItem.displayName} уже надет!")
            return false
        }
        val prevItem = survivor.equippedHelmetItem
        consumeItemById(slotId, 1)
        survivor.helmetTier = tier
        survivor.equippedHelmetItem = newItem
        if (prevItem != null) {
            addItemToInventory(WorldGenerator.slot(prevItem, 1))
        }
        val pct = (tier.damageReduction * 100f).toInt()
        soundEngine.playUiClick()
        showBanner("Надето: ${tier.title} (-$pct% урона)")
        return true
    }

    private fun unequipSlotLocked(kind: EquipSlotKind): Boolean {
        when (kind) {
            EquipSlotKind.HEADGEAR -> {
                val cur = survivor.equippedHelmetItem ?: return false
                if (!addItemToInventory(WorldGenerator.slot(cur, 1))) return false
                survivor.helmetTier = HelmetTier.NONE
                survivor.equippedHelmetItem = null
                soundEngine.playUiClick()
                showBanner("Снято: ${cur.displayName}")
                return true
            }
            EquipSlotKind.ARMOR -> {
                val cur = survivor.equippedArmorItem ?: return false
                if (!addItemToInventory(WorldGenerator.slot(cur, 1))) return false
                survivor.armorTier = ArmorTier.NONE
                survivor.hasArmor = false
                survivor.equippedArmorItem = null
                soundEngine.playUiClick()
                showBanner("Снято: ${cur.displayName}")
                return true
            }
            EquipSlotKind.BACKPACK -> {
                val cur = survivor.equippedBackpackItem ?: return false
                val baseSlots = GameBalance.maxSlotsForBackpack(1)
                val baseWeight = GameBalance.maxWeightForBackpack(1)
                if (inventory.size + 1 > baseSlots || totalWeight() > baseWeight) {
                    showBanner("Освободите сумку до $baseSlots сл. / ${baseWeight.toInt()} кг!")
                    return false
                }
                survivor.backpackLevel = 1
                survivor.equippedBackpackItem = null
                addItemToInventory(WorldGenerator.slot(cur, 1))
                soundEngine.playUiClick()
                showBanner("Снято: ${cur.displayName} (базовый рюкзак 14 сл.)")
                return true
            }
        }
    }

    private fun placeStructure(kind: StructureKind, kitSlotId: String) {
        val px = survivor.x + cos(survivor.aimAngle) * 54f
        val py = survivor.y + sin(survivor.aimAngle) * 54f
        structures.add(
            BaseStructure(
                id = UUID.randomUUID().toString(),
                x = px.coerceIn(60f, GameBalance.WORLD_WIDTH - 60f),
                y = py.coerceIn(60f, GameBalance.WORLD_HEIGHT - 60f),
                kind = kind,
                layer = survivor.currentLayer
            )
        )
        consumeItemById(kitSlotId, 1)
        showBanner("Построено: ${kind.title}")
        onRequestAutoSave?.invoke()
    }

    fun craftRecipe(recipe: CraftRecipe): Boolean {
        if (recipe.requiresCampfire && !isNearCampfire()) {
            showBanner("Нужен костёр рядом!")
            return false
        }
        for (ing in recipe.ingredients) {
            if (countItem(ing.item) < ing.count) {
                showBanner("Не хватает: ${ing.item.displayName}")
                return false
            }
        }
        val crafted = WorldGenerator.slot(recipe.output, recipe.outputCount)
        if (!canAddWeight(crafted.item.weight * crafted.count)) {
            showBanner("Рюкзак перегружен!")
            return false
        }
        for (ing in recipe.ingredients) consumeItem(ing.item, ing.count)
        addItemToInventory(crafted)
        runStats.itemsCrafted++
        progression.grantXp(survivor, 15)
        tutorial.onCraftTabOrItemCrafted()
        soundEngine.playUiClick()
        showBanner("Создано: ${recipe.output.displayName}")
        return true
    }

    fun triggerNearbyInteraction() {
        val target = findNearbyInteraction() ?: return
        when (target) {
            is ActiveInteraction.VehicleTarget -> {
                val v = vehicles.firstOrNull { it.id == target.vehicleId } ?: return
                if (target.isExiting) {
                    val ejectDist = v.vehicleType.widthPx * 0.5f + 22f
                    val exitPos = Vec2(v.x + cos(v.angle + 1.57f) * ejectDist, v.y + sin(v.angle + 1.57f) * ejectDist)
                    Pathfinding.resolveCircleVsObstacles(exitPos, GameBalance.PLAYER_RADIUS, zone.obstacles, structures, 0, spatialGrid)
                    survivor.drivingVehicleId = null
                    survivor.x = exitPos.x
                    survivor.y = exitPos.y
                    v.speed *= 0.25f
                    ejectAlliesFromVehicleLocked(v)
                    soundEngine.playUiClick()
                    showBanner("Вы вышли из: ${v.name}")
                } else if (v.isDestroyed || v.burnTimerSec >= 0f) {
                    showBanner("Машина сгорела дотла!")
                } else if (v.hp <= 10f) {
                    showBanner("Машина разбита — используйте Ремкомплект!")
                } else {
                    survivor.drivingVehicleId = v.id
                    survivor.isCrouching = false
                    lootingContainer = null
                    lootProgress = 0f
                    soundEngine.playUiClick()
                    showBanner("За рулём: ${v.name} (Огонь — гудок, Свет — фары)")
                }
            }
            is ActiveInteraction.RefuelVehicleTarget -> {
                val v = vehicles.firstOrNull { it.id == target.vehicleId && !it.isDestroyed && it.burnTimerSec < 0f } ?: return
                if (countItem(ItemId.FUEL) > 0) {
                    consumeItem(ItemId.FUEL, 1)
                    v.fuel = (v.fuel + 50f).coerceAtMost(v.maxFuel)
                    soundEngine.playLootPickup()
                    showBanner("${v.name} заправлен (${v.fuel.toInt()}%)")
                }
            }
            is ActiveInteraction.StairTarget -> {
                val p = zone.portals.firstOrNull { it.id == target.portalId } ?: return
                transitionToLayer(p)
            }
            is ActiveInteraction.BunkerHatchTarget -> {
                val p = zone.portals.firstOrNull { it.id == target.portalId } ?: return
                transitionToLayer(p)
            }
            is ActiveInteraction.TraderTarget -> {
                if (!seenStoryIds.contains("main_bunker") && onDialogueUpdated != null) {
                    openStoryDialogueLocked("main_bunker", force = false)
                } else {
                    openTraderShop()
                }
            }
            is ActiveInteraction.NpcTalkTarget -> {
                val storyId = storyIdForNpc(target.npcId)
                if (storyId != null) {
                    openStoryDialogueLocked(storyId, force = true)
                }
            }
            is ActiveInteraction.LootTarget -> {
                val c = containers.firstOrNull { it.id == target.containerId } ?: return
                if (c.searched) {
                    onContainerOpened?.invoke(ContainerLootSnapshot(c.id, c.kind.title, c.items.toList()))
                } else {
                    lootingContainer = c
                    lootProgress = 0f
                }
            }
            is ActiveInteraction.StashTarget -> {
                val s = structures.firstOrNull { it.id == target.structureId } ?: return
                onStashOpened?.invoke(StashSnapshot(s.id, s.kind.title, s.storedItems.toList(), inventory.toList()))
            }
            is ActiveInteraction.SleepCotTarget -> sleepUntilMorning()
            is ActiveInteraction.CampfireTarget -> {
                survivor.hp = (survivor.hp + 15f).coerceAtMost(survivor.maxHpCap)
                showBanner("Вы согрелись у костра (+15 HP)")
            }
            is ActiveInteraction.RadioTowerTarget -> {
                if (hasAllThreeTowerParts()) {
                    if (towerState.phase == TowerPhase.INACTIVE) {
                        towerState.phase = TowerPhase.REPAIRING
                        towerState.repairProgress = 0f
                    }
                } else {
                    showBanner("Нужны все 3 детали (${countTowerParts()}/3)!")
                }
            }
        }
    }

    private fun transitionToLayer(portal: StairPortal) {
        lootingContainer = null
        lootProgress = 0f
        survivor.currentLayer = portal.toLayer
        survivor.x = portal.destX
        survivor.y = portal.destY
        cameraX = portal.destX
        cameraY = portal.destY
        layerTransitionTimer = 0.25f
        for (npc in npcs) {
            if (npc.kind == NpcKind.ALLY_SURVIVOR && npc.followTimerSec > 0f && npc.hp > 0f) {
                npc.ridingVehicleId = null
                npc.layer = portal.toLayer
                npc.x = portal.destX + 24f
                npc.y = portal.destY + 12f
            }
        }
        soundEngine.playUiClick()
        showBanner(portal.label)
        if (portal.toLayer == -1 && onDialogueUpdated != null) {
            openStoryDialogueLocked("main_bunker", force = false)
        }
        onRequestAutoSave?.invoke()
    }

    // Торговец Макс и контракты (Блок 4)
    fun buildTraderSnapshot(): TraderShopSnapshot {
        val syncedContract = activeContract?.let { c ->
            if (c.kind == TraderContractKind.DELIVER_MEDKITS) {
                c.copy(currentCount = countItem(ItemId.MEDKIT).coerceAtMost(c.targetCount))
            } else c
        }
        val offers = listOf(
            TraderOffer(ItemId.BANDAGE, 1, 14),
            TraderOffer(ItemId.MEDKIT, 1, 45),
            TraderOffer(ItemId.ANTIBIOTICS, 1, 38),
            TraderOffer(ItemId.CANNED_FOOD, 1, 18),
            TraderOffer(ItemId.WATER_BOTTLE, 1, 16),
            TraderOffer(ItemId.BATTERY, 1, 18),
            TraderOffer(ItemId.AMMO_9MM, 12, 34),
            TraderOffer(ItemId.AMMO_12G, 6, 34),
            TraderOffer(ItemId.AMMO_556, 12, 56),
            TraderOffer(ItemId.AMMO_BOLT, 10, 44),
            TraderOffer(ItemId.FUEL, 1, 26),
            TraderOffer(ItemId.REPAIR_KIT, 1, 40),
            TraderOffer(ItemId.MOLOTOV, 1, 28),
            TraderOffer(ItemId.CROWBAR, 1, 48),
            TraderOffer(ItemId.MACHETE, 1, 68),
            TraderOffer(ItemId.SHOTGUN, 1, 165),
            TraderOffer(ItemId.SMG, 1, 155),
            TraderOffer(ItemId.CROSSBOW, 1, 145),
            TraderOffer(ItemId.RIFLE, 1, 240),
            TraderOffer(ItemId.HAT_BEANIE, 1, 28),
            TraderOffer(ItemId.HAT_CAP, 1, 34),
            TraderOffer(ItemId.HELMET_MOTO, 1, 95),
            TraderOffer(ItemId.HELMET_MILITARY, 1, 190),
            TraderOffer(ItemId.BODY_ARMOR, 1, 150),
            TraderOffer(ItemId.MILITARY_ARMOR, 1, 260),
            TraderOffer(ItemId.BACKPACK_TRAVEL, 1, 65),
            TraderOffer(ItemId.BACKPACK_TACTICAL, 1, 115),
            TraderOffer(ItemId.BACKPACK_MILITARY, 1, 210)
        )
        val sellables = inventory.filter { it.item.category != ItemCategory.QUEST && it.item.basePriceCaps > 0 }.toList()
        return TraderShopSnapshot(
            caps = survivor.caps,
            activeContract = syncedContract,
            completedContracts = completedContractsCount,
            buyOffers = offers,
            sellableItems = sellables
        )
    }

    fun openTraderShop() {
        soundEngine.playUiClick()
        onTraderOpened?.invoke(buildTraderSnapshot())
    }

    private fun handleBuyFromTraderLocked(item: ItemId, count: Int, priceCaps: Int) {
        if (survivor.caps < priceCaps) {
            showBanner("Недостаточно крышек ($priceCaps кр.)!")
            onTraderUpdated?.invoke(buildTraderSnapshot())
            return
        }
        val slot = WorldGenerator.slot(item, count)
        if (!addItemToInventory(slot)) {
            onTraderUpdated?.invoke(buildTraderSnapshot())
            return
        }
        survivor.caps -= priceCaps
        soundEngine.playLootPickup()
        showBanner("Куплено: ${item.displayName} x$count")
        onTraderUpdated?.invoke(buildTraderSnapshot())
    }

    private fun handleSellToTraderLocked(slotId: String) {
        val slot = inventory.firstOrNull { it.id == slotId } ?: return
        if (slot.item.category == ItemCategory.QUEST || slot.item.basePriceCaps <= 0) return
        val unitPrice = (slot.item.basePriceCaps * 0.55f).toInt().coerceAtLeast(2)
        consumeItemById(slotId, 1)
        survivor.caps += unitPrice
        soundEngine.playLootPickup()
        showBanner("Продано: ${slot.item.displayName} (+$unitPrice кр.)")
        onTraderUpdated?.invoke(buildTraderSnapshot())
    }

    private fun handleAcceptTraderContractLocked() {
        if (activeContract != null) return
        activeContract = generateContractForIndex(completedContractsCount)
        soundEngine.playUiClick()
        showBanner("Контракт принят: ${activeContract?.title}")
        onTraderUpdated?.invoke(buildTraderSnapshot())
    }

    private fun handleClaimTraderContractLocked() {
        val c = activeContract ?: return
        val ready = if (c.kind == TraderContractKind.DELIVER_MEDKITS) {
            countItem(ItemId.MEDKIT) >= c.targetCount
        } else {
            c.currentCount >= c.targetCount
        }
        if (!ready) {
            showBanner("Контракт ещё не выполнен!")
            onTraderUpdated?.invoke(buildTraderSnapshot())
            return
        }
        if (c.kind == TraderContractKind.DELIVER_MEDKITS) {
            consumeItem(ItemId.MEDKIT, c.targetCount)
        }
        survivor.caps += c.rewardCaps
        progression.grantXp(survivor, 65)
        c.rewardItem?.let { addItemToInventory(WorldGenerator.slot(it, c.rewardItemCount)) }
        completedContractsCount++
        activeContract = null
        soundEngine.playLevelUp()
        showBanner("Контракт выполнен! +${c.rewardCaps} крышек")
        onTraderUpdated?.invoke(buildTraderSnapshot())
        onRequestAutoSave?.invoke()
    }

    private fun generateContractForIndex(index: Int): TraderContract {
        val bonus = index * 15
        return when (index % 5) {
            0 -> TraderContract(
                id = "c_$index",
                kind = TraderContractKind.KILL_ZOMBIES,
                title = "Зачистить улицы: убить 8 зомби",
                targetCount = 8,
                rewardCaps = 70 + bonus,
                rewardItem = ItemId.AMMO_9MM,
                rewardItemCount = 12
            )
            1 -> TraderContract(
                id = "c_$index",
                kind = TraderContractKind.DELIVER_MEDKITS,
                title = "Доставить Максу 2 полевые аптечки",
                targetCount = 2,
                rewardCaps = 130 + bonus,
                rewardItem = ItemId.AMMO_556,
                rewardItemCount = 15
            )
            2 -> TraderContract(
                id = "c_$index",
                kind = TraderContractKind.CLEAR_SCHOOL_2F,
                title = "Зачистить 2 этаж Школы (4 зомби)",
                targetCount = 4,
                rewardCaps = 115 + bonus,
                rewardItem = ItemId.MEDKIT,
                rewardItemCount = 1
            )
            3 -> TraderContract(
                id = "c_$index",
                kind = TraderContractKind.KILL_MARAUDERS,
                title = "Ликвидировать 3 мародёров",
                targetCount = 3,
                rewardCaps = 145 + bonus,
                rewardItem = ItemId.FUEL,
                rewardItemCount = 1
            )
            else -> TraderContract(
                id = "c_$index",
                kind = TraderContractKind.KILL_BRUTES,
                title = "Охота на Толстяков (убить 2)",
                targetCount = 2,
                rewardCaps = 160 + bonus,
                rewardItem = ItemId.MOLOTOV,
                rewardItemCount = 2
            )
        }
    }

    fun sleepUntilMorning() {
        dayNumber++
        runStats.daysSurvived = dayNumber
        timeOfDay = 0.28f
        survivor.hp = (survivor.hp + 45f).coerceAtMost(survivor.maxHpCap)
        survivor.stamina = GameBalance.MAX_STAMINA + if (progression.hasPerk(PerkId.ATHLETE)) 25f else 0f
        survivor.hunger = (survivor.hunger - 14f).coerceAtLeast(5f)
        survivor.thirst = (survivor.thirst - 18f).coerceAtLeast(5f)
        progression.grantXp(survivor, 35)
        showBanner("Сон до рассвета. День $dayNumber начался!")
        if (dayNumber % 2 == 0) triggerAirdropEvent()
        onRequestAutoSave?.invoke()
    }

    fun findNearbyInteraction(): ActiveInteraction? {
        val drivingId = survivor.drivingVehicleId
        if (drivingId != null) {
            val v = vehicles.firstOrNull { it.id == drivingId }
            if (v != null) {
                return ActiveInteraction.VehicleTarget(v.id, "Выйти из авто", isExiting = true)
            }
        }

        // Лестницы и люк бункера
        val nearestPortal = zone.portals.firstOrNull {
            it.fromLayer == survivor.currentLayer && hypot(it.x - survivor.x, it.y - survivor.y) <= 74f
        }
        if (nearestPortal != null) {
            return if (nearestPortal.isBunkerHatch) {
                ActiveInteraction.BunkerHatchTarget(nearestPortal.id, nearestPortal.label, nearestPortal.toLayer)
            } else {
                ActiveInteraction.StairTarget(nearestPortal.id, nearestPortal.label, nearestPortal.toLayer)
            }
        }

        // Торговец Макс
        val trader = npcs.firstOrNull {
            it.kind == NpcKind.TRADER_MAX && it.layer == survivor.currentLayer &&
                hypot(it.x - survivor.x, it.y - survivor.y) <= 84f
        }
        if (trader != null) {
            return ActiveInteraction.TraderTarget(trader.id, trader.name)
        }

        // Выжившие с побочными историями (Елена, Виктор, Док Маркус, Волков)
        val storyNpc = npcs.firstOrNull {
            it.kind == NpcKind.ALLY_SURVIVOR &&
                it.hp > 0f &&
                it.ridingVehicleId == null &&
                it.layer == survivor.currentLayer &&
                storyIdForNpc(it.id) != null &&
                hypot(it.x - survivor.x, it.y - survivor.y) <= 84f
        }
        if (storyNpc != null) {
            return ActiveInteraction.NpcTalkTarget(storyNpc.id, "Поговорить: ${storyNpc.name}")
        }

        // Радиовышка
        if (survivor.currentLayer == 0 && (towerState.phase == TowerPhase.INACTIVE || towerState.phase == TowerPhase.REPAIRING)) {
            if (hypot(towerState.towerX - survivor.x, towerState.towerY - survivor.y) <= 84f && !towerState.endlessMode) {
                return ActiveInteraction.RadioTowerTarget(countTowerParts())
            }
        }

        // Лежак в лагере
        if (survivor.currentLayer == 0 && hypot(zone.sleepCotX - survivor.x, zone.sleepCotY - survivor.y) <= 68f) {
            return ActiveInteraction.SleepCotTarget(zone.sleepCotX, zone.sleepCotY)
        }

        // Контейнеры текущего слоя
        val nearestContainer = containers
            .filter { it.layer == survivor.currentLayer }
            .minByOrNull { hypot(it.x - survivor.x, it.y - survivor.y) }
        if (nearestContainer != null && hypot(nearestContainer.x - survivor.x, nearestContainer.y - survivor.y) <= 78f) {
            return ActiveInteraction.LootTarget(nearestContainer.id, nearestContainer.kind.title)
        }

        // Постройки текущего слоя
        val nearestStruct = structures
            .filter { it.hp > 0f && it.layer == survivor.currentLayer }
            .minByOrNull { hypot(it.x - survivor.x, it.y - survivor.y) }
        if (nearestStruct != null && hypot(nearestStruct.x - survivor.x, nearestStruct.y - survivor.y) <= 78f) {
            when (nearestStruct.kind) {
                StructureKind.STORAGE_CRATE -> return ActiveInteraction.StashTarget(nearestStruct.id)
                StructureKind.CAMPFIRE -> return ActiveInteraction.CampfireTarget(nearestStruct.id)
                StructureKind.BARRICADE -> Unit
            }
        }

        // Автомобиль рядом (заправка или посадка; сгоревшие/горящие остовы недоступны)
        if (survivor.currentLayer == 0) {
            val nearestVehicle = vehicles
                .filter { !it.isDestroyed && it.burnTimerSec < 0f }
                .minByOrNull { hypot(it.x - survivor.x, it.y - survivor.y) }
            if (nearestVehicle != null && hypot(nearestVehicle.x - survivor.x, nearestVehicle.y - survivor.y) <= 95f) {
                if (nearestVehicle.fuel < 25f && countItem(ItemId.FUEL) > 0) {
                    return ActiveInteraction.RefuelVehicleTarget(nearestVehicle.id, nearestVehicle.name)
                }
                return ActiveInteraction.VehicleTarget(nearestVehicle.id, "Сесть в ${nearestVehicle.name}", isExiting = false)
            }
        }

        return null
    }

    fun isNearCampfire(): Boolean =
        survivor.currentLayer == -1 || structures.any {
            it.hp > 0f && it.kind == StructureKind.CAMPFIRE &&
                it.layer == survivor.currentLayer &&
                hypot(it.x - survivor.x, it.y - survivor.y) <= 135f
        }

    fun addItemToInventory(newSlot: InventorySlot): Boolean {
        val maxWeight = GameBalance.maxWeightForBackpack(survivor.backpackLevel)
        if (totalWeight() + newSlot.item.weight * newSlot.count > maxWeight) {
            showBanner("Нет места: превышен вес рюкзака!")
            return false
        }
        if (newSlot.item.maxStack > 1) {
            val idx = inventory.indexOfFirst { it.item == newSlot.item && it.count < it.item.maxStack }
            if (idx >= 0) {
                val ex = inventory[idx]
                val combined = ex.count + newSlot.count
                if (combined <= ex.item.maxStack) {
                    inventory[idx] = ex.copy(count = combined)
                    return true
                }
            }
        }
        if (inventory.size >= GameBalance.maxSlotsForBackpack(survivor.backpackLevel)) {
            showBanner("Нет места в рюкзаке!")
            return false
        }
        inventory.add(newSlot)
        return true
    }

    private fun tryAutoSwitchToMelee(): Boolean {
        for (i in 0..3) {
            val qid = quickSlotIds[i] ?: continue
            val slot = inventory.firstOrNull { it.id == qid } ?: continue
            if (slot.item.category == ItemCategory.WEAPON_MELEE) {
                survivor.activeQuickSlot = i
                survivor.isReloading = false
                soundEngine.playUiClick()
                showBanner("Патроны закончились — переключено на ${slot.item.shortCode}!")
                return true
            }
        }
        val meleeSlot = inventory
            .filter { it.item.category == ItemCategory.WEAPON_MELEE }
            .maxByOrNull { it.item.damage } ?: return false
        val targetQuickIdx = (0..3).firstOrNull { quickSlotIds[it] == null } ?: 1
        quickSlotIds[targetQuickIdx] = meleeSlot.id
        survivor.activeQuickSlot = targetQuickIdx
        survivor.isReloading = false
        soundEngine.playUiClick()
        showBanner("Патроны закончились — переключено на ${meleeSlot.item.shortCode}!")
        return true
    }

    fun dropItem(slotId: String) {
        inventory.removeAll { it.id == slotId }
        for (i in 0..3) if (quickSlotIds[i] == slotId) quickSlotIds[i] = null
    }

    private fun consumeItemById(slotId: String, amount: Int) {
        val idx = inventory.indexOfFirst { it.id == slotId }
        if (idx < 0) return
        val cur = inventory[idx]
        if (cur.count <= amount) {
            inventory.removeAt(idx)
            for (i in 0..3) if (quickSlotIds[i] == slotId) quickSlotIds[i] = null
        } else {
            inventory[idx] = cur.copy(count = cur.count - amount)
        }
    }

    private fun consumeItem(item: ItemId, amount: Int) {
        var rem = amount
        val it = inventory.listIterator()
        while (it.hasNext() && rem > 0) {
            val slot = it.next()
            if (slot.item == item) {
                if (slot.count <= rem) {
                    rem -= slot.count
                    it.remove()
                } else {
                    it.set(slot.copy(count = slot.count - rem))
                    rem = 0
                }
            }
        }
    }

    private fun degradeSlotDurability(slotId: String, amount: Int) {
        val idx = inventory.indexOfFirst { it.id == slotId }
        if (idx < 0) return
        val cur = inventory[idx]
        if (cur.durability > 0) inventory[idx] = cur.copy(durability = (cur.durability - amount).coerceAtLeast(0))
    }

    fun countItem(item: ItemId): Int = inventory.filter { it.item == item }.sumOf { it.count }
    fun totalWeight(): Float = inventory.sumOf { (it.item.weight * it.count).toDouble() }.toFloat()
    private fun canAddWeight(extra: Float): Boolean = totalWeight() + extra <= GameBalance.maxWeightForBackpack(survivor.backpackLevel)
    fun activeEquippedSlot(): InventorySlot? = quickSlotIds.getOrNull(survivor.activeQuickSlot)?.let { qid -> inventory.firstOrNull { it.id == qid } }

    private fun emitNoise(baseRadius: Float, ripple: Boolean) {
        val effective = if (weather == WeatherType.RAIN && survivor.currentLayer == 0) baseRadius * GameBalance.RAIN_NOISE_MULTIPLIER else baseRadius
        survivor.currentNoiseRadius = max(survivor.currentNoiseRadius, effective)
        if (ripple) {
            lastEmittedNoise = effective
            noiseRippleTimer = 0.45f
        }
    }

    private fun damageNpc(npc: NpcEntity, amount: Float, hitAngle: Float) {
        if (npc.hp <= 0f) return
        npc.hp = (npc.hp - amount).coerceAtLeast(0f)
        npc.hitFlashTimer = 0.10f
        spawnFloatingText(npc.x, npc.y - 26f, "-${amount.toInt()}", 0xFFFFD56B)
        repeat(5) { idx ->
            particlePool.acquire()?.let { p ->
                val a = hitAngle + (Random.nextFloat() - 0.5f) * 1.1f
                val spd = 80f + Random.nextFloat() * 100f
                p.x = npc.x; p.y = npc.y; p.vx = cos(a) * spd; p.vy = sin(a) * spd
                p.radius = 2.4f; p.life = 0.3f; p.maxLife = 0.3f
                p.colorHex = if (idx % 2 == 0) 0xFF7A1111 else 0xFF540A0A
            }
        }
        if (npc.hp <= 0f && npc.kind == NpcKind.MARAUDER && !npc.corpseSpawned) {
            npc.corpseSpawned = true
            addDecal(npc.x, npc.y, 16f, isBootprint = false, angle = 0f, layer = npc.layer)
            survivor.caps += 30
            progression.grantXp(survivor, 45)
            spawnFloatingText(npc.x, npc.y - 38f, "+30 КР.", 0xFFFFD54F)
            containers.add(
                LootContainer(
                    id = "corpse_npc_${npc.id}",
                    x = npc.x,
                    y = npc.y,
                    kind = ContainerKind.CORPSE,
                    items = mutableListOf(
                        WorldGenerator.slot(if (npc.weaponItem == ItemId.RIFLE) ItemId.AMMO_556 else ItemId.AMMO_9MM, 8),
                        WorldGenerator.slot(ItemId.BANDAGE, 1),
                        WorldGenerator.slot(ItemId.CANNED_FOOD, 1)
                    ),
                    layer = npc.layer
                )
            )
            activeContract?.let { c ->
                if (c.kind == TraderContractKind.KILL_MARAUDERS && c.currentCount < c.targetCount) {
                    c.currentCount++
                    if (c.currentCount >= c.targetCount) showBanner("Контракт Макса выполнен! Вернитесь в бункер")
                }
            }
        }
    }

    private fun damageZombie(z: ZombieEntity, amount: Float, hitAngle: Float, showText: Boolean = true) {
        z.hp -= amount
        z.hitFlashTimer = 0.07f
        z.aiState = ZombieAiState.CHASE
        z.targetX = survivor.x
        z.targetY = survivor.y

        val massScale = (z.archetype.radius / 18f).coerceAtLeast(0.8f)
        val kbImpulse = 195f / massScale
        z.knockbackVx += cos(hitAngle) * kbImpulse
        z.knockbackVy += sin(hitAngle) * kbImpulse

        if (showText) {
            spawnFloatingText(z.x, z.y - z.archetype.radius - 8f, "-${amount.toInt()}", 0xFFFFD56B)
            repeat(6) { idx ->
                particlePool.acquire()?.let { p ->
                    val a = hitAngle + (Random.nextFloat() - 0.5f) * 1.15f
                    val spd = 85f + Random.nextFloat() * 110f
                    p.x = z.x; p.y = z.y; p.vx = cos(a) * spd; p.vy = sin(a) * spd
                    p.radius = 2.4f + Random.nextFloat() * 2.6f
                    p.life = 0.32f + Random.nextFloat() * 0.14f
                    p.maxLife = p.life
                    p.colorHex = if (idx % 2 == 0) 0xFF7A1111 else 0xFF540A0A
                }
            }
        }

        if (z.hp <= 0f) {
            addDecal(z.x, z.y, z.archetype.radius * 1.15f, isBootprint = false, angle = 0f, layer = z.layer)
            if (z.archetype == ZombieArchetype.BRUTE) {
                poisonClouds.add(PoisonCloud(z.x, z.y, 95f, 8.5f, z.layer))
                screenShake = max(screenShake, 12f)
                spawnFloatingText(z.x, z.y - 26f, "ЯД!", 0xFF9C51B6)
            }
            if (Random.nextFloat() < 0.42f && containers.size < 160) {
                val drop = when {
                    Random.nextFloat() < 0.45f -> WorldGenerator.slot(ItemId.RAGS, 1)
                    Random.nextFloat() < 0.72f -> WorldGenerator.slot(ItemId.RAW_MEAT, 1)
                    else -> WorldGenerator.slot(ItemId.AMMO_9MM, 4)
                }
                containers.add(LootContainer("corpse_${z.id}", z.x, z.y, ContainerKind.CORPSE, mutableListOf(drop), layer = z.layer))
            }
            val capsGain = if (z.archetype == ZombieArchetype.BRUTE) 10 else 3
            survivor.caps += capsGain
            survivor.kills++
            runStats.zombiesKilled = survivor.kills
            progression.grantXp(survivor, z.archetype.xpReward)

            activeContract?.let { c ->
                when (c.kind) {
                    TraderContractKind.KILL_ZOMBIES -> if (c.currentCount < c.targetCount) c.currentCount++
                    TraderContractKind.KILL_BRUTES -> if (z.archetype == ZombieArchetype.BRUTE && c.currentCount < c.targetCount) c.currentCount++
                    TraderContractKind.CLEAR_SCHOOL_2F -> {
                        val sch = zone.buildings.firstOrNull { it.id == "b_school_2f" }
                        if (z.layer == 1 && sch != null && z.x in sch.x..(sch.x + sch.width) && z.y in sch.y..(sch.y + sch.height) && c.currentCount < c.targetCount) {
                            c.currentCount++
                        }
                    }
                    else -> Unit
                }
                if (c.currentCount >= c.targetCount && c.kind != TraderContractKind.DELIVER_MEDKITS) {
                    showBanner("Контракт выполнен! Заберите награду у Макса")
                }
            }

            zombiePool.release(z)
        }
    }

    private fun applyDamageToPlayer(
        damage: Float,
        cause: String,
        canBleed: Boolean,
        canInfect: Boolean,
        silent: Boolean = false
    ) {
        val armorRed = when {
            survivor.armorTier != ArmorTier.NONE -> survivor.armorTier.damageReduction
            survivor.hasArmor -> ArmorTier.LIGHT.damageReduction
            else -> 0f
        }
        val totalReduction = armorRed + survivor.helmetTier.damageReduction
        val mitigated = damage * (1f - totalReduction).coerceAtLeast(0.25f)
        survivor.hp = (survivor.hp - mitigated).coerceIn(0f, survivor.maxHpCap)
        if (!silent) {
            survivor.hitFlashTimer = 0.2f
            screenShake = max(screenShake, 9f)
            haptics.pulseDamage()
            spawnFloatingText(survivor.x, survivor.y - 28f, "-${mitigated.toInt()}", 0xFFD93B3B)
        }
        if (canBleed && Random.nextFloat() < 0.24f) {
            survivor.isBleeding = true
            showBanner("Кровотечение! Используйте бинт")
        }
        if (canInfect) {
            survivor.isInfected = true
            showBanner("Заражение! Нужны антибиотики")
        }
        if (survivor.hp <= 0f) {
            isFiring = false
            runStats.causeOfDeath = cause
            onRequestAutoSave?.invoke()
        }
    }

    private fun spawnZombiePerimeter(forcedArchetype: ZombieArchetype?) {
        val angle = Random.nextFloat() * (2f * PI.toFloat())
        val sx = (survivor.x + cos(angle) * 620f).coerceIn(80f, GameBalance.WORLD_WIDTH - 80f)
        val sy = (survivor.y + sin(angle) * 620f).coerceIn(80f, GameBalance.WORLD_HEIGHT - 80f)
        if (!Pathfinding.pointHitsObstacle(sx, sy, zone.obstacles, 0, spatialGrid)) {
            val arch = forcedArchetype ?: if (Random.nextFloat() < 0.45f) ZombieArchetype.RUNNER else ZombieArchetype.WALKER
            spawnZombie(sx, sy, arch, 0)
        }
    }

    private fun spawnZombie(x: Float, y: Float, archetype: ZombieArchetype, layer: Int = 0) {
        val z = zombiePool.acquire() ?: return
        z.id = nextZombieId++; z.archetype = archetype; z.x = x; z.y = y; z.layer = layer
        z.maxHp = archetype.maxHp; z.hp = archetype.maxHp
        z.aiState = ZombieAiState.IDLE; z.attackTimer = 0f; z.shriekCooldown = 0f; z.hitFlashTimer = 0f
        z.knockbackVx = 0f; z.knockbackVy = 0f
    }

    private fun spawnWildlife(id: String, kind: WildlifeKind, x: Float, y: Float) {
        val w = wildlifePool.acquire() ?: return
        w.id = id
        w.kind = kind
        w.x = x
        w.y = y
        w.homeX = x
        w.homeY = y
        w.vx = 0f
        w.vy = 0f
        w.facingAngle = Random.nextFloat() * 6.283f
        w.animPhase = Random.nextFloat() * 6.283f
        w.altitude = 0f
        w.aiState = WildlifeAiState.IDLE
        w.stateTimer = 1f + Random.nextFloat() * 2f
        w.barkCooldown = 0f
    }

    private fun spawnFireZone(x: Float, y: Float, layer: Int = 0) {
        fireZones.add(FireZone(x, y, 82f, 7.5f, layer))
        screenShake = max(screenShake, 8f)
        soundEngine.playGunshot(heavy = true)
    }

    private fun addDecal(x: Float, y: Float, radius: Float, isBootprint: Boolean, angle: Float, layer: Int = 0) {
        decalPool.acquire()?.let {
            it.x = x; it.y = y; it.radius = radius; it.life = 20f; it.maxLife = 20f
            it.isBootprint = isBootprint; it.angle = angle; it.layer = layer
        }
    }

    private fun spawnFloatingText(x: Float, y: Float, text: String, colorHex: Long) {
        floatingTextPool.acquire()?.let {
            it.x = x; it.y = y; it.text = text; it.colorHex = colorHex; it.life = 0.75f; it.maxLife = 0.75f
        }
    }

    fun showBanner(msg: String) {
        statusBanner = msg
        statusBannerTimer = 3.2f
    }

    private fun normalizeAngle(a: Float): Float {
        var res = a
        while (res > PI) res -= (2f * PI.toFloat())
        while (res < -PI) res += (2f * PI.toFloat())
        return res
    }

    private fun buildStaticPois(): List<MapPoi> {
        val list = mutableListOf<MapPoi>()
        list.add(MapPoi("poi_tower", "Радиовышка (Эвакуация)", MapPoiCategory.EVAC, zone.towerX, zone.towerY))
        list.add(MapPoi("poi_bunker", "Подземный бункер (Макс)", MapPoiCategory.BUNKER, zone.bunkerX, zone.bunkerY))
        list.add(MapPoi("poi_camp", "Лагерь выжившего", MapPoiCategory.LOOT, zone.sleepCotX, zone.sleepCotY))

        for (b in layer0Buildings) {
            val category = when {
                b.id.contains("hospital") -> MapPoiCategory.MEDICAL
                b.id.contains("bunker") || b.id.contains("kpp") || b.id.contains("shop_gun") -> MapPoiCategory.MILITARY
                b.id.contains("gas") -> MapPoiCategory.FUEL
                b.id.contains("school") || b.id.contains("mall") || b.id.contains("warehouse") ||
                    b.id.contains("shop_") -> MapPoiCategory.LOOT
                else -> continue
            }
            val cx = b.x + b.width * 0.5f
            val cy = b.y + b.height + 36f
            val cleanName = b.name.replace(" (1 эт.)", "")
            list.add(MapPoi("poi_${b.id}", cleanName, category, cx, cy))
        }
        return list
    }

    private fun setNavWaypointLocked(name: String, x: Float, y: Float, isCustomPin: Boolean) {
        val cx = x.coerceIn(48f, GameBalance.WORLD_WIDTH - 48f)
        val cy = y.coerceIn(48f, GameBalance.WORLD_HEIGHT - 48f)
        navWaypoint = NavWaypoint(name = name, x = cx, y = cy, isCustomPin = isCustomPin)
        recomputeNavRouteLocked()
        showBanner("Маршрут: $name")
    }

    private fun clearNavWaypointLocked() {
        navWaypoint = null
        navRoute.clear()
        navRouteDistanceMeters = 0f
    }

    private fun recomputeNavRouteLocked() {
        val wp = navWaypoint ?: run {
            navRoute.clear()
            navRouteDistanceMeters = 0f
            return
        }
        val pxLen = routePlanner.computeRoute(survivor.x, survivor.y, wp.x, wp.y, navRoute)
        navRouteDistanceMeters = pxLen / GameBalance.PIXELS_PER_METER
        navRouteRefreshTimer = 0.45f
        lastNavCalcX = survivor.x
        lastNavCalcY = survivor.y
    }

    private fun updateNavigatorLocked(dt: Float) {
        val wp = navWaypoint ?: return
        if (survivor.currentLayer == 0 && hypot(survivor.x - wp.x, survivor.y - wp.y) < 115f) {
            val arrivedName = wp.name
            clearNavWaypointLocked()
            soundEngine.playUiClick()
            showBanner("Вы прибыли: $arrivedName")
            return
        }
        navRouteRefreshTimer -= dt
        val moved = hypot(survivor.x - lastNavCalcX, survivor.y - lastNavCalcY)
        if (navRouteRefreshTimer <= 0f || moved > 75f || navRoute.isEmpty()) {
            recomputeNavRouteLocked()
        }
    }

    fun buildHudSnapshot(): HudSnapshot = synchronized(stateLock) {
        val quest = progression.computeActiveQuest(survivor, inventory, containers, towerState, airdrop)
        val compassAngle = atan2(quest.targetY - survivor.y, quest.targetX - survivor.x)
        val channelProgress = when {
            towerState.phase == TowerPhase.REPAIRING -> towerState.repairProgress
            else -> lootProgress
        }
        val transitionAlpha = if (layerTransitionTimer > 0f) {
            sin((layerTransitionTimer / 0.25f) * PI.toFloat()).coerceIn(0f, 1f)
        } else 0f
        val drivingV = survivor.drivingVehicleId?.let { id -> vehicles.firstOrNull { it.id == id }?.copy() }
        val passengers = if (drivingV != null) {
            npcs.filter { it.kind == NpcKind.ALLY_SURVIVOR && it.hp > 0f && it.ridingVehicleId == drivingV.id }
                .map { it.name }
        } else {
            emptyList()
        }
        val syncedContract = activeContract?.let { c ->
            if (c.kind == TraderContractKind.DELIVER_MEDKITS) {
                c.copy(currentCount = countItem(ItemId.MEDKIT).coerceAtMost(c.targetCount))
            } else c.copy()
        }
        val questEntries = progression.buildQuestEntries(
            survivor = survivor,
            inventory = inventory,
            containers = containers,
            towerState = towerState,
            airdrop = airdrop,
            zone = zone,
            activeContract = syncedContract
        )

        val maxBase = GameBalance.MAX_HP + survivor.bonusMaxHp
        val safeMaxCap = survivor.maxHpCap.coerceIn(GameBalance.MIN_INFECTED_MAX_HP, maxBase)
        val safeHp = survivor.hp.coerceIn(0f, safeMaxCap)
        val storyChapters = progression.buildStoryChapters(
            survivor = survivor,
            inventory = inventory,
            containers = containers,
            towerState = towerState,
            seenStoryIds = seenStoryIds,
            zone = zone
        )

        HudSnapshot(
            dayNumber = dayNumber,
            timeOfDayNormalized = timeOfDay,
            clockText = currentClockText(),
            dayPhase = currentDayPhase(),
            isBloodMoon = isBloodMoonNight(),
            weather = weather,
            currentLayer = survivor.currentLayer,
            layerTransitionAlpha = transitionAlpha,
            caps = survivor.caps,
            activeContract = syncedContract,
            drivingVehicle = drivingV,
            passengerNames = passengers,
            gender = survivor.gender,
            facingLeft = survivor.facingLeft,
            appearance = survivor.appearance,
            armorTier = survivor.armorTier,
            helmetTier = survivor.helmetTier,
            equippedArmorItem = survivor.equippedArmorItem,
            equippedHelmetItem = survivor.equippedHelmetItem,
            equippedBackpackItem = survivor.equippedBackpackItem,
            hp = safeHp,
            maxHpCap = safeMaxCap,
            effectiveMaxHp = maxBase,
            hasArmor = survivor.hasArmor || survivor.armorTier != ArmorTier.NONE,
            stamina = survivor.stamina,
            maxStamina = GameBalance.MAX_STAMINA + if (progression.hasPerk(PerkId.ATHLETE)) 25f else 0f,
            hunger = survivor.hunger,
            thirst = survivor.thirst,
            battery = survivor.battery,
            isBleeding = survivor.isBleeding,
            isInfected = survivor.isInfected,
            isExhausted = survivor.isExhausted,
            isCrouching = survivor.isCrouching,
            isInStealthBush = isPlayerInStealthBush(),
            isFlashlightOn = survivor.isFlashlightOn,
            isReloading = survivor.isReloading,
            reloadProgress = if (survivor.isReloading) {
                val total = (activeEquippedSlot()?.item?.reloadSec ?: 1.5f) * if (progression.hasPerk(PerkId.QUICK_HANDS)) 0.75f else 1f
                (1f - survivor.reloadTimer / total).coerceIn(0f, 1f)
            } else 0f,
            dodgeReady = survivor.dodgeCooldown <= 0f && !survivor.isDodging && survivor.drivingVehicleId == null,
            noiseRadius = survivor.currentNoiseRadius,
            level = survivor.level,
            xp = survivor.xp,
            xpForNext = GameBalance.xpForNextLevel(survivor.level),
            activePerks = progression.activePerks.toList(),
            quickSlots = quickSlotIds.map { id -> id?.let { qid -> inventory.firstOrNull { it.id == qid } } }.toList(),
            activeQuickSlot = survivor.activeQuickSlot,
            inventory = inventory.toList(),
            backpackLevel = survivor.backpackLevel,
            usedWeight = totalWeight(),
            maxWeight = GameBalance.maxWeightForBackpack(survivor.backpackLevel),
            maxSlots = GameBalance.maxSlotsForBackpack(survivor.backpackLevel),
            questPartsCount = countTowerParts(),
            nearbyInteraction = findNearbyInteraction(),
            lootProgress = channelProgress,
            isNearCampfire = isNearCampfire(),
            kills = survivor.kills,
            activeZombiesCount = zombiePool.countActive(),
            activeQuest = quest,
            questEntries = questEntries,
            storyChapters = storyChapters,
            compassAngleRad = compassAngle,
            towerPhase = towerState.phase,
            towerHoldoutSec = towerState.holdoutRemainingSec,
            boardingProgress = (towerState.boardingProgressSec / GameBalance.EVAC_BOARDING_SECONDS).coerceIn(0f, 1f),
            radarBlips = radarBlips.toList(),
            miniMap = run {
                val wp = navWaypoint
                var turnAngle: Float? = null
                if (wp != null) {
                    val lookAhead = navRoute.firstOrNull { hypot(it.x - survivor.x, it.y - survivor.y) >= 48f }
                    val tx = lookAhead?.x ?: wp.x
                    val ty = lookAhead?.y ?: wp.y
                    turnAngle = atan2(ty - survivor.y, tx - survivor.x)
                }
                val dynamicPois = buildList {
                    if (airdrop.active) {
                        add(MapPoi("poi_airdrop", "Аирдроп (Груз)", MapPoiCategory.AIRDROP, airdrop.x, airdrop.y))
                    }
                    val nearestCar = vehicles
                        .filter { !it.isDestroyed && it.burnTimerSec < 0f && it.fuel > 0f }
                        .minByOrNull { hypot(it.x - survivor.x, it.y - survivor.y) }
                    if (nearestCar != null) {
                        add(MapPoi("poi_nearest_car", "Авто: ${nearestCar.name}", MapPoiCategory.VEHICLE, nearestCar.x, nearestCar.y))
                    }
                    addAll(staticPois)
                }
                MiniMapSnapshot(
                    playerX = survivor.x,
                    playerY = survivor.y,
                    playerAimAngle = survivor.aimAngle,
                    currentLayer = survivor.currentLayer,
                    roads = zone.roads,
                    buildings = layer0BuildingRects,
                    namedBuildings = layer0Buildings,
                    campfires = structures
                        .filter { it.hp > 0f && it.kind == StructureKind.CAMPFIRE && it.layer == survivor.currentLayer }
                        .map { MiniMapPoint(it.x, it.y) },
                    unlootedContainers = containers
                        .filter { !it.searched && it.layer == survivor.currentLayer }
                        .map { MiniMapPoint(it.x, it.y) },
                    vehicles = vehicles.filter { !it.isDestroyed }.map { MiniMapPoint(it.x, it.y) },
                    allies = npcs.filter { it.kind == NpcKind.ALLY_SURVIVOR && it.hp > 0f }.map { MiniMapPoint(it.x, it.y) },
                    marauders = npcs.filter { it.kind == NpcKind.MARAUDER && it.hp > 0f }.map { MiniMapPoint(it.x, it.y) },
                    bunkerX = zone.bunkerX,
                    bunkerY = zone.bunkerY,
                    questTargetX = quest.targetX,
                    questTargetY = quest.targetY,
                    radioTowerX = zone.towerX,
                    radioTowerY = zone.towerY,
                    helipadX = zone.helipadX,
                    helipadY = zone.helipadY,
                    airdropPoint = if (airdrop.active) MiniMapPoint(airdrop.x, airdrop.y) else null,
                    quickPois = dynamicPois,
                    navWaypoint = wp?.copy(),
                    navRoute = navRoute.toList(),
                    navRouteDistanceMeters = navRouteDistanceMeters,
                    nextTurnAngleRad = turnAngle
                )
            },
            tutorialStep = tutorial.activeDisplayStep(),
            statusBanner = statusBanner,
            musicMotifName = soundEngine.currentMotifName(),
            runStats = runStats.copy(),
            isDead = safeHp <= 0f
        )
    }

    private fun storyIdForNpc(npcId: String): String? = when (npcId) {
        "npc_mechanic_viktor" -> "side_viktor"
        "npc_ally_park" -> "side_elena"
        "npc_ally_clinic" -> "side_markus"
        "npc_ally_east" -> "side_volkov"
        else -> null
    }

    fun openStoryDialogueLocked(storyId: String, force: Boolean = true) {
        if (!force && seenStoryIds.contains(storyId)) return
        val session = StoryCatalog.buildSession(storyId, if (survivor.gender == SurvivorGender.GIRL) "Лика" else "Алекс") ?: return
        seenStoryIds.add(storyId)
        isFiring = false
        moveInputX = 0f
        moveInputY = 0f
        aimInputX = 0f
        aimInputY = 0f
        activeDialogue = session
        onDialogueUpdated?.invoke(session)
    }

    private fun advanceDialogueLocked() {
        val cur = activeDialogue ?: return
        if (cur.currentLineIndex + 1 < cur.lines.size) {
            val next = cur.copy(currentLineIndex = cur.currentLineIndex + 1)
            activeDialogue = next
            onDialogueUpdated?.invoke(next)
        } else if (cur.choices.isEmpty()) {
            activeDialogue = null
            onDialogueUpdated?.invoke(null)
        }
    }

    private fun selectDialogueChoiceLocked(choiceId: String) {
        val cur = activeDialogue ?: return
        val choice = cur.choices.firstOrNull { it.id == choiceId }
        activeDialogue = null
        onDialogueUpdated?.invoke(null)
        if (choice == null) return

        when (val act = choice.action) {
            DialogueAction.None, DialogueAction.Close -> Unit
            is DialogueAction.SetWaypoint -> setNavWaypointLocked(act.name, act.x, act.y, isCustomPin = false)
            is DialogueAction.OpenTrader -> openTraderShop()
            is DialogueAction.RecruitAlly -> {
                val npc = npcs.firstOrNull { it.id == act.npcId }
                if (npc != null && npc.hp > 0f) {
                    npc.helped = true
                    npc.followTimerSec = 240f
                    showBanner("${npc.name} теперь в вашей команде (4 мин)!")
                    soundEngine.playLevelUp()
                }
            }
            is DialogueAction.GiveReward -> {
                if (act.caps > 0) survivor.caps += act.caps
                act.item?.let { addItemToInventory(WorldGenerator.slot(it, act.count)) }
                soundEngine.playLootPickup()
                showBanner("Получена награда!")
            }
            is DialogueAction.AcceptSideMission -> {
                val rewardKey = "reward_${act.storyId}"
                if (!seenStoryIds.contains(rewardKey)) {
                    seenStoryIds.add(rewardKey)
                    if (act.rewardCaps > 0) survivor.caps += act.rewardCaps
                    act.rewardItem?.let {
                        addItemToInventory(WorldGenerator.slot(it, act.rewardCount))
                    }
                    progression.grantXp(survivor, 35)
                    soundEngine.playLevelUp()
                    showBanner("История: награда получена (+${act.rewardCaps} кр.)")
                }
                if (act.waypointName != null) {
                    setNavWaypointLocked(act.waypointName, act.waypointX, act.waypointY, isCustomPin = false)
                }
            }
        }
    }
}
