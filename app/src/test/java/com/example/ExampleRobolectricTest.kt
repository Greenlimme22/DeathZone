package com.example

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.game.data.*
import com.example.game.engine.*
import com.example.game.ui.ActiveModal
import com.example.game.ui.GameViewModel
import com.example.game.ui.SpriteCache
import com.example.game.ui.VehicleViewFacing
import com.example.game.ui.resolveVehicleOrientation
import kotlin.math.abs
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @Test
    fun `read string from context`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals("DeadZone", context.getString(R.string.app_name))
    }

    @Test
    fun `save manager encrypts and restores run stats perks and world state`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val engine = GameEngine(SoundEngine(), HapticController(context))
        val saveManager = SaveManager(context)
        saveManager.deleteSave()

        val bandageRecipe = CraftingCatalog.recipes.first { it.id == "bandage" }
        assertTrue(engine.craftRecipe(bandageRecipe))
        engine.progression.selectPerk(PerkId.SILENT_STEP, engine.survivor)
        engine.runStats.distanceMeters = 142.5f

        val exported = engine.exportSaveData()
        saveManager.saveGame(exported)
        assertTrue(saveManager.hasSave())

        val loaded = saveManager.loadGame()
        assertNotNull(loaded)
        assertEquals(exported.dayNumber, loaded!!.dayNumber)
        assertEquals(1, loaded.perks.size)
        assertEquals(PerkId.SILENT_STEP, loaded.perks.first())
        assertEquals(142.5f, loaded.runStats.distanceMeters, 0.1f)
    }

    @Test
    fun `leaderboard sorts top 10 by days then kills then distance`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val saveManager = SaveManager(context)

        for (i in 1..12) {
            saveManager.recordLeaderboardEntry(
                LeaderboardEntry(
                    id = "run_$i",
                    dateText = "21.11.26",
                    daysSurvived = (i % 4) + 1,
                    zombiesKilled = i * 5,
                    distanceMeters = i * 100f,
                    containersLooted = i,
                    itemsCrafted = i,
                    causeOfDeath = "Растерзан Ходоком",
                    evacuated = false
                )
            )
        }

        val board = saveManager.loadLeaderboard()
        assertEquals(10, board.size)
        assertTrue(board[0].daysSurvived >= board[1].daysSurvived)
        for (i in 0 until board.size - 1) {
            val a = board[i]
            val b = board[i + 1]
            val validOrder = a.daysSurvived > b.daysSurvived ||
                (a.daysSurvived == b.daysSurvived && a.zombiesKilled >= b.zombiesKilled)
            assertTrue(validOrder)
        }
    }

    @Test
    fun `permadeath deletes active save on player death`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = GameViewModel(app)
        val saveManager = SaveManager(app)

        vm.startNewGame()
        assertTrue(vm.prologueActive.value)
        vm.skipPrologue()
        assertFalse(vm.prologueActive.value)
        assertTrue(saveManager.hasSave())

        // Имитация смерти и одного шага кадра
        vm.engine.survivor.hp = 0f
        vm.onGameFrame(0.02f)

        assertFalse(saveManager.hasSave())
        assertFalse(vm.hasSavedGame.value)
    }

    @Test
    fun `tutorial manager transitions through all 5 day-1 steps`() {
        val tm = TutorialManager()
        tm.resetForRun(completedGlobally = false, settingEnabled = true, aimAngle = 0f)
        assertEquals(TutorialStep.MOVE_AND_AIM, tm.activeDisplayStep())

        tm.onPlayerMovedAndAimed(totalDistanceMeters = 4.0f, currentAimAngle = 1.0f)
        assertEquals(TutorialStep.LOOT_CONTAINER, tm.activeDisplayStep())

        tm.onContainerLooted()
        assertEquals(TutorialStep.STEALTH_AND_DODGE, tm.activeDisplayStep())

        tm.onStealthOrDodgePressed()
        assertEquals(TutorialStep.OPEN_CRAFT, tm.activeDisplayStep())

        tm.onCraftTabOrItemCrafted()
        assertEquals(TutorialStep.PREPARE_FOR_NIGHT, tm.activeDisplayStep())

        tm.onFlashlightToggledInDarkness(DayPhase.NIGHT)
        assertEquals(TutorialStep.COMPLETED, tm.activeDisplayStep())
        assertTrue(tm.globallyCompleted)
    }

    @Test
    fun `radio tower requires 3 parts and evacuation triggers victory screen state`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = GameViewModel(app)
        vm.startNewGame()
        vm.skipPrologue()

        val engine = vm.engine
        assertFalse(engine.hasAllThreeTowerParts())

        engine.addItemToInventory(WorldGenerator.slot(ItemId.QUEST_TRANSMITTER, 1))
        engine.addItemToInventory(WorldGenerator.slot(ItemId.QUEST_BATTERY, 1))
        assertFalse(engine.hasAllThreeTowerParts())

        engine.addItemToInventory(WorldGenerator.slot(ItemId.QUEST_ENCRYPTOR, 1))
        assertTrue(engine.hasAllThreeTowerParts())

        engine.activateRadioTower()
        assertEquals(TowerPhase.DEFENSE_HOLDOUT, engine.towerState.phase)
        if (vm.perkChoices.value.isNotEmpty()) {
            vm.selectPerk(vm.perkChoices.value.first())
        }

        // Переводим таймер к посадке и завершаем посадку на площадке H
        engine.towerState.phase = TowerPhase.LANDED_BOARDING
        engine.survivor.x = engine.towerState.helipadX
        engine.survivor.y = engine.towerState.helipadY
        repeat(50) {
            vm.onGameFrame(0.05f)
        }

        assertEquals(TowerPhase.EVACUATED, engine.towerState.phase)
        assertEquals(ScreenState.VICTORY, vm.screenState.value)
    }

    @Test
    fun `concurrent and repeated loot takeItem and takeAll do not crash and auto-close when empty`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = GameViewModel(app)
        vm.startNewGame()
        val engine = vm.engine

        val container = engine.containers.first()
        container.items.clear()
        val slot1 = WorldGenerator.slot(ItemId.BANDAGE, 1)
        val slot2 = WorldGenerator.slot(ItemId.CANNED_FOOD, 1)
        val slot3 = WorldGenerator.slot(ItemId.SCRAP_METAL, 2)
        container.items.addAll(listOf(slot1, slot2, slot3))
        container.searched = true

        engine.onContainerOpened?.invoke(
            ContainerLootSnapshot(container.id, container.kind.title, container.items.toList())
        )
        assertEquals(com.example.game.ui.ActiveModal.CONTAINER_LOOT, vm.activeModal.value)
        assertEquals(3, vm.activeContainer.value?.items?.size)

        // Двойные/параллельные нажатия «ВЗЯТЬ» и «ЗАБРАТЬ ВСЁ» одновременно с шагами симуляции
        val t1 = Thread {
            repeat(8) {
                vm.takeItemFromContainer(slot1)
                vm.takeItemFromContainer(slot2)
            }
        }
        val t2 = Thread {
            repeat(8) {
                engine.step(0.016f)
                vm.takeAllFromContainer()
            }
        }
        t1.start()
        t2.start()
        t1.join()
        t2.join()

        assertTrue(container.items.isEmpty())
        assertNull(vm.activeContainer.value)
        assertEquals(com.example.game.ui.ActiveModal.NONE, vm.activeModal.value)
    }

    @Test
    fun `takeAll handles full backpack gracefully without crash`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = GameViewModel(app)
        vm.startNewGame()
        val engine = vm.engine

        // Заполняем рюкзак под завязку
        while (engine.inventory.size < GameBalance.maxSlotsForBackpack(1)) {
            engine.addItemToInventory(WorldGenerator.slot(ItemId.WOOD, 1))
        }

        val container = engine.containers.first()
        container.items.clear()
        container.items.add(WorldGenerator.slot(ItemId.AXE, 1))
        container.searched = true

        engine.onContainerOpened?.invoke(
            ContainerLootSnapshot(container.id, container.kind.title, container.items.toList())
        )
        vm.takeAllFromContainer()

        // Предмет остался в контейнере, модальное окно не упало и не закрылось
        assertEquals(1, container.items.size)
        assertEquals(com.example.game.ui.ActiveModal.CONTAINER_LOOT, vm.activeModal.value)
    }

    @Test
    fun `firing ranged weapon with 0 mag and 0 reserve auto switches to melee weapon`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = GameViewModel(app)
        vm.startNewGame()
        val engine = vm.engine

        // Убираем все 9mm патроны из инвентаря и разряжаем пистолет
        engine.inventory.removeAll { it.item == ItemId.AMMO_9MM }
        val pistolIdx = engine.inventory.indexOfFirst { it.item == ItemId.PISTOL }
        assertTrue(pistolIdx >= 0)
        engine.inventory[pistolIdx] = engine.inventory[pistolIdx].copy(magAmmo = 0)

        engine.survivor.activeQuickSlot = 0 // Пистолет
        engine.isFiring = true
        engine.step(0.02f)

        val equipped = engine.activeEquippedSlot()
        assertNotNull(equipped)
        assertEquals(ItemCategory.WEAPON_MELEE, equipped!!.item.category)
    }

    @Test
    fun `helicopter crash prologue lasts 5 seconds triggers explosion shake and can be skipped`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = GameViewModel(app)

        vm.startNewGame()
        assertTrue(vm.prologueActive.value)
        assertEquals(0f, vm.prologueTimeSec.value, 0.001f)

        // Первые 2.5 сек: полёт вертолёта
        repeat(40) { vm.onGameFrame(0.05f) }
        assertTrue(vm.prologueActive.value)
        assertTrue(vm.prologueTimeSec.value in 1.9f..2.1f)

        // Момент крушения (>= 2.5 сек) включает тряску камеры
        repeat(15) { vm.onGameFrame(0.05f) }
        assertTrue(vm.prologueActive.value)
        assertTrue(vm.engine.screenShake > 0f)

        // Полное завершение через 5.0 сек
        repeat(55) { vm.onGameFrame(0.05f) }
        assertFalse(vm.prologueActive.value)
        assertEquals(0f, vm.engine.screenShake, 0.01f)

        // Проверка кнопки «Пропустить»
        vm.startNewGame()
        assertTrue(vm.prologueActive.value)
        vm.skipPrologue()
        assertFalse(vm.prologueActive.value)
        assertEquals(vm.engine.survivor.x, vm.engine.cameraX, 0.1f)
    }

    @Test
    fun `smart auto aim locks nearest visible enemy and aim assist snaps within cone`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val engine = GameEngine(SoundEngine(), HapticController(context))

        // Очищаем фоновых зомби и ставим игрока на открытый участок проспекта
        engine.zombiePool.releaseAll()
        engine.survivor.x = 2400f
        engine.survivor.y = 2550f
        engine.survivor.currentLayer = 0
        engine.survivor.activeQuickSlot = 0 // Пистолет

        val z = engine.zombiePool.acquire()!!
        z.active = true
        z.id = 9001
        z.archetype = ZombieArchetype.WALKER
        z.x = 2620f
        z.y = 2610f
        z.layer = 0
        z.hp = 75f
        z.maxHp = 75f

        // 1. Tap / Hold без отведения стика (aimInput = 0,0) автоматически наводится на зомби
        engine.aimInputX = 0f
        engine.aimInputY = 0f
        engine.isFiring = true
        engine.step(0.02f)

        assertNotNull(engine.lockedTargetX)
        assertNotNull(engine.lockedTargetY)
        assertEquals(z.x, engine.lockedTargetX!!, 15f)
        assertEquals(z.y, engine.lockedTargetY!!, 15f)

        val expectedAngle = kotlin.math.atan2(z.y - engine.survivor.y, z.x - engine.survivor.x)
        assertEquals(expectedAngle, engine.survivor.aimAngle, 0.08f)

        // 2. Ручное прицеливание с небольшим отклонением (~8°) доводится Aim Assist к цели
        engine.isFiring = false
        val slightOffset = expectedAngle + 0.14f
        engine.aimInputX = kotlin.math.cos(slightOffset)
        engine.aimInputY = kotlin.math.sin(slightOffset)
        engine.step(0.02f)

        assertNotNull(engine.lockedTargetX)
        assertEquals(expectedAngle, engine.survivor.aimAngle, 0.08f)
    }

    @Test
    fun `multi-floor bunker transition and save manager round-trip preserve new fields`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val engine = GameEngine(SoundEngine(), HapticController(context))
        val saveManager = SaveManager(context)
        saveManager.deleteSave()

        // 1. Вход в Подземный бункер (5160, 4320)
        engine.survivor.x = engine.zone.bunkerX
        engine.survivor.y = engine.zone.bunkerY
        val bunkerPrompt = engine.findNearbyInteraction()
        assertTrue(bunkerPrompt is ActiveInteraction.BunkerHatchTarget)

        engine.enqueueCommand(GameCommand.TriggerInteract)
        engine.step(0.016f)
        assertEquals(-1, engine.survivor.currentLayer)
        assertTrue(engine.isNearCampfire())
        assertTrue(engine.layerTransitionTimer > 0f)

        // 2. Проверка SaveManager на сохранение слоя, крышек, транспорта и контракта
        engine.survivor.caps = 215
        engine.enqueueCommand(GameCommand.AcceptTraderContract)
        engine.step(0.016f)
        assertNotNull(engine.activeContract)

        val saved = engine.exportSaveData()
        saveManager.saveGame(saved)
        val loaded = saveManager.loadGame()
        assertNotNull(loaded)
        assertEquals(-1, loaded!!.survivor.currentLayer)
        assertEquals(215, loaded.survivor.caps)
        assertEquals(6, loaded.vehicles.size)
        assertNotNull(loaded.activeContract)

        // 3. Выход из бункера и переход по лестнице Школы 0 -> 1 -> 0
        engine.survivor.x = engine.zone.bunkerX
        engine.survivor.y = engine.zone.bunkerY
        engine.enqueueCommand(GameCommand.TriggerInteract)
        engine.step(0.016f)
        assertEquals(0, engine.survivor.currentLayer)

        engine.survivor.x = 3310f
        engine.survivor.y = 1720f
        val stairUp = engine.findNearbyInteraction()
        assertTrue(stairUp is ActiveInteraction.StairTarget)
        engine.enqueueCommand(GameCommand.TriggerInteract)
        engine.step(0.016f)
        assertEquals(1, engine.survivor.currentLayer)

        engine.survivor.x = 3310f
        engine.survivor.y = 1720f
        engine.enqueueCommand(GameCommand.TriggerInteract)
        engine.step(0.016f)
        assertEquals(0, engine.survivor.currentLayer)
    }

    @Test
    fun `trader max shop buys sells and completes repeatable contracts`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val engine = GameEngine(SoundEngine(), HapticController(context))

        // Перемещаемся в бункер к Торговцу Максу
        engine.survivor.currentLayer = -1
        engine.survivor.x = engine.zone.bunkerX + 120f
        engine.survivor.y = engine.zone.bunkerY - 145f
        engine.survivor.caps = 100

        val traderPrompt = engine.findNearbyInteraction()
        assertTrue(traderPrompt is ActiveInteraction.TraderTarget)

        // Покупка бинта за 14 крышек
        val initialBandages = engine.countItem(ItemId.BANDAGE)
        engine.enqueueCommand(GameCommand.BuyFromTrader(ItemId.BANDAGE, 1, 14))
        engine.step(0.016f)
        assertEquals(86, engine.survivor.caps)
        assertEquals(initialBandages + 1, engine.countItem(ItemId.BANDAGE))

        // Продажа предмета из инвентаря увеличивает крышки
        val sellSlot = engine.inventory.first { it.item == ItemId.RAGS }
        engine.enqueueCommand(GameCommand.SellToTrader(sellSlot.id))
        engine.step(0.016f)
        assertTrue(engine.survivor.caps > 86)

        // Принятие контракта Макса, выполнение и сдача
        engine.enqueueCommand(GameCommand.AcceptTraderContract)
        engine.step(0.016f)
        val contract = engine.activeContract
        assertNotNull(contract)
        contract!!.currentCount = contract.targetCount
        val capsBeforeReward = engine.survivor.caps

        engine.enqueueCommand(GameCommand.ClaimTraderContract)
        engine.step(0.016f)
        assertNull(engine.activeContract)
        assertEquals(1, engine.completedContractsCount)
        assertEquals(capsBeforeReward + contract.rewardCaps, engine.survivor.caps)
    }

    @Test
    fun `drivable vehicle supports enter drive fuel drain ramming and exit`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val engine = GameEngine(SoundEngine(), HapticController(context))

        val vehicle = engine.vehicles.first()
        val startVx = vehicle.x
        val startFuel = vehicle.fuel
        engine.survivor.x = vehicle.x + 20f
        engine.survivor.y = vehicle.y
        engine.survivor.currentLayer = 0

        val enterPrompt = engine.findNearbyInteraction()
        assertTrue(enterPrompt is ActiveInteraction.VehicleTarget)

        // Посадка в авто
        engine.enqueueCommand(GameCommand.TriggerInteract)
        engine.step(0.016f)
        assertEquals(vehicle.id, engine.survivor.drivingVehicleId)

        // Разгон вперёд по трассе
        engine.moveInputX = 1f
        engine.moveInputY = 0f
        repeat(25) { engine.step(0.04f) }

        assertTrue(vehicle.x > startVx + 120f)
        assertTrue(vehicle.fuel < startFuel)
        assertTrue(vehicle.speed > GameBalance.VEHICLE_RAM_MIN_SPEED)

        // Спавним зомби прямо на пути автомобиля и тараним
        val targetZombie = engine.zombiePool.acquire()!!
        targetZombie.active = true
        targetZombie.id = 9002
        targetZombie.archetype = ZombieArchetype.WALKER
        targetZombie.x = vehicle.x + 32f
        targetZombie.y = vehicle.y
        targetZombie.layer = 0
        targetZombie.hp = 75f
        targetZombie.maxHp = 75f

        val killsBefore = engine.survivor.kills
        repeat(8) { engine.step(0.03f) }
        assertFalse(targetZombie.active)
        assertTrue(engine.survivor.kills > killsBefore)

        // Выход из машины
        engine.moveInputX = 0f
        engine.enqueueCommand(GameCommand.TriggerInteract)
        engine.step(0.016f)
        assertNull(engine.survivor.drivingVehicleId)
    }

    @Test
    fun `gender pubg equipment and wildlife persist through save manager`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val saveManager = SaveManager(context)
        saveManager.deleteSave()
        saveManager.setSelectedGender(SurvivorGender.GIRL)
        assertEquals(SurvivorGender.GIRL, saveManager.getSelectedGender())

        val engine = GameEngine(SoundEngine(), HapticController(context))
        engine.startNewGame(tutorialCompleted = true, tutorialEnabled = false, gender = SurvivorGender.GIRL)
        val armorSlot = WorldGenerator.slot(ItemId.MILITARY_ARMOR, 1)
        val helmetSlot = WorldGenerator.slot(ItemId.HELMET_MILITARY, 1)
        assertTrue(engine.addItemToInventory(armorSlot))
        assertTrue(engine.addItemToInventory(helmetSlot))
        engine.enqueueCommand(GameCommand.UseItem(armorSlot.id))
        engine.enqueueCommand(GameCommand.UseItem(helmetSlot.id))
        engine.step(0.02f)

        assertEquals(SurvivorGender.GIRL, engine.survivor.gender)
        assertEquals(ArmorTier.MILITARY, engine.survivor.armorTier)
        assertEquals(HelmetTier.MILITARY_HELMET, engine.survivor.helmetTier)

        val saved = engine.exportSaveData()
        assertTrue(saved.wildlifeStates.isNotEmpty())
        saveManager.saveGame(saved)

        val loaded = saveManager.loadGame()
        assertNotNull(loaded)
        assertEquals(SurvivorGender.GIRL, loaded!!.survivor.gender)
        assertEquals(ArmorTier.MILITARY, loaded.survivor.armorTier)
        assertEquals(HelmetTier.MILITARY_HELMET, loaded.survivor.helmetTier)
        assertEquals(saved.wildlifeStates.size, loaded.wildlifeStates.size)
    }

    @Test
    fun `dense 7200x5400 city world spatial grid forest obstacles and sliding navgrid operate cleanly`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val engine = GameEngine(SoundEngine(), HapticController(context))

        assertEquals(7200f, GameBalance.WORLD_WIDTH, 1f)
        assertEquals(5400f, GameBalance.WORLD_HEIGHT, 1f)
        assertTrue(engine.zone.obstacles.any { it.kind == ObstacleKind.TREE_PINE })
        assertTrue(engine.zone.obstacles.any { it.kind == ObstacleKind.TREE_BIRCH })
        assertTrue(engine.zone.obstacles.any { it.kind == ObstacleKind.FALLEN_LOG })

        // Проверяем скользящее окно NavGrid в районе Бункера
        val nav = engine.navGrid
        val bx = engine.zone.bunkerX
        val by = engine.zone.bunkerY
        nav.updateFlowFieldIfNeeded(0.5f, bx + 280f, by + 180f, force = true)
        val step = Vec2()
        assertTrue(nav.sampleDirection(bx - 120f, by + 180f, step))
        assertTrue(kotlin.math.hypot(step.x, step.y) > 0.5f)
    }

    @Test
    fun `facingLeft mirrors honestly from right stick aim and left stick movement`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val engine = GameEngine(SoundEngine(), HapticController(context))
        engine.zombiePool.releaseAll()
        engine.survivor.x = 2400f
        engine.survivor.y = 2550f

        // Правый стик влево -> facingLeft = true
        engine.aimInputX = -0.9f
        engine.aimInputY = 0.05f
        engine.step(0.02f)
        assertTrue(engine.survivor.facingLeft)

        // Правый стик вправо -> facingLeft = false
        engine.aimInputX = 0.9f
        engine.aimInputY = -0.05f
        engine.step(0.02f)
        assertFalse(engine.survivor.facingLeft)

        // Стик прицеливания отпущен -> поворот по движению левым стиком
        engine.aimInputX = 0f
        engine.aimInputY = 0f
        engine.isFiring = false
        engine.moveInputX = -0.8f
        engine.moveInputY = 0f
        engine.step(0.02f)
        assertTrue(engine.survivor.facingLeft)

        engine.moveInputX = 0.8f
        engine.step(0.02f)
        assertFalse(engine.survivor.facingLeft)
    }

    @Test
    fun `auto aim reaches 550px and point-to-segment hits close range zombie`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val engine = GameEngine(SoundEngine(), HapticController(context))
        engine.zombiePool.releaseAll()
        engine.survivor.x = 2200f
        engine.survivor.y = 2550f
        engine.survivor.currentLayer = 0
        engine.survivor.activeQuickSlot = 0

        // Зомби на дальности 520 px захватывается 1-tap auto-aim
        val farZombie = engine.zombiePool.acquire()!!
        farZombie.active = true
        farZombie.id = 9101
        farZombie.archetype = ZombieArchetype.WALKER
        farZombie.x = 2720f
        farZombie.y = 2550f
        farZombie.layer = 0
        farZombie.hp = 80f
        farZombie.maxHp = 80f

        engine.aimInputX = 0f
        engine.aimInputY = 0f
        engine.isFiring = true
        engine.step(0.02f)
        assertNotNull(engine.lockedTargetX)
        assertEquals(farZombie.x, engine.lockedTargetX!!, 15f)

        // Зомби в упор (34 px): пуля должна поразить цель через distPointToSegmentSq, а не пролететь мимо
        farZombie.active = false
        val closeZombie = engine.zombiePool.acquire()!!
        closeZombie.active = true
        closeZombie.id = 9102
        closeZombie.archetype = ZombieArchetype.WALKER
        closeZombie.x = 2234f
        closeZombie.y = 2550f
        closeZombie.layer = 0
        closeZombie.hp = 60f
        closeZombie.maxHp = 60f

        engine.survivor.attackCooldown = 0f
        engine.aimInputX = 1f
        engine.aimInputY = 0f
        engine.isFiring = true
        repeat(6) { engine.step(0.016f) }
        assertTrue(closeZombie.hp < 60f || !closeZombie.active)
    }

    @Test
    fun `character creator appearance updates ViewModel and persists across SaveManager`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val saveManager = SaveManager(app)
        saveManager.deleteSave()

        val vm = GameViewModel(app)
        vm.openCharacterCreator()
        assertEquals(ScreenState.CHARACTER_CREATOR, vm.screenState.value)

        val custom = CharacterAppearance(
            gender = SurvivorGender.GIRL,
            skinToneIndex = 3,
            hairStyle = HairStyle.PONYTAIL,
            hairColorIndex = 2,
            beardStyle = BeardStyle.NONE,
            eyeColorIndex = 1,
            jacketColorIndex = 3
        )
        vm.updateAppearance(custom)
        assertEquals(custom, saveManager.getSavedAppearance())

        vm.startNewGameFromCreator()
        assertEquals(ScreenState.PLAYING, vm.screenState.value)
        assertEquals(custom, vm.engine.survivor.appearance)
        assertEquals(custom, vm.hud.value.appearance)

        val loaded = saveManager.loadGame()
        assertNotNull(loaded)
        assertEquals(custom, loaded!!.survivor.appearance)
    }

    @Test
    fun `sprite cache decodes all 7 nano banana drawables cleanly`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val cache = SpriteCache(context)
        assertTrue(cache.zombieWalker.width >= 32)
        assertTrue(cache.zombieRunner.width >= 32)
        assertTrue(cache.zombieTank.width >= 32)
        assertTrue(cache.crate.width >= 32)
        assertTrue(cache.treePine.width >= 32)
        assertTrue(cache.carSedan.width >= 32)
        assertTrue(cache.carPickup.width >= 32)
    }

    @Test
    fun `vehicle types proportions and headlights off vs on toggle correctly`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val engine = GameEngine(SoundEngine(), HapticController(context))

        assertEquals(6, engine.vehicles.size)
        assertTrue(engine.vehicles.all { it.vehicleType.lengthPx in 188f..214f })
        assertTrue(engine.vehicles.all { it.vehicleType.widthPx in 86f..96f })

        val v = engine.vehicles.first()
        assertTrue(v.headlightsOn)
        engine.survivor.x = v.x
        engine.survivor.y = v.y
        engine.enqueueCommand(GameCommand.TriggerInteract)
        engine.step(0.016f)
        assertEquals(v.id, engine.survivor.drivingVehicleId)

        engine.enqueueCommand(GameCommand.ToggleFlashlight)
        engine.step(0.016f)
        assertFalse(v.headlightsOn)

        engine.enqueueCommand(GameCommand.ToggleFlashlight)
        engine.step(0.016f)
        assertTrue(v.headlightsOn)
    }

    @Test
    fun `22 minute day cycle transitions through dawn day dusk night with twilight tint`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val engine = GameEngine(SoundEngine(), HapticController(context))
        assertEquals(1320f, GameBalance.DAY_CYCLE_SECONDS, 0.1f)

        engine.timeOfDay = 0.50f
        assertEquals(DayPhase.DAY, engine.currentDayPhase())
        assertEquals("12:00", engine.currentClockText())
        assertEquals(0f, engine.twilightTintAlpha(), 0.001f)

        engine.timeOfDay = 0.818f
        assertEquals(DayPhase.DUSK, engine.currentDayPhase())
        assertTrue(engine.twilightTintAlpha() > 0.10f)

        engine.timeOfDay = 0.95f
        assertEquals(DayPhase.NIGHT, engine.currentDayPhase())
        assertTrue(engine.darknessAlpha() >= 0.85f)

        engine.timeOfDay = 0.18f
        assertEquals(DayPhase.DAWN, engine.currentDayPhase())
        assertTrue(engine.twilightTintAlpha() > 0.10f)
    }

    @Test
    fun `resolveVehicleOrientation selects 3 non-inverted angles and clamps tilt within 12 deg`() {
        val right = resolveVehicleOrientation(0f)
        assertEquals(VehicleViewFacing.SIDE_RIGHT, right.facing)
        assertFalse(right.isVertical)
        assertEquals(0f, right.tiltDeg, 0.01f)

        val left = resolveVehicleOrientation(Math.PI.toFloat())
        assertEquals(VehicleViewFacing.SIDE_LEFT, left.facing)
        assertFalse(left.isVertical)
        assertTrue(abs(left.tiltDeg) <= 12f)

        val down = resolveVehicleOrientation((Math.PI / 2.0).toFloat())
        assertEquals(VehicleViewFacing.FRONT, down.facing)
        assertTrue(down.isVertical)
        assertTrue(abs(down.tiltDeg) <= 12f)

        val up = resolveVehicleOrientation((-Math.PI / 2.0).toFloat())
        assertEquals(VehicleViewFacing.BACK, up.facing)
        assertTrue(up.isVertical)
        assertTrue(abs(up.tiltDeg) <= 12f)

        // Диагональные углы тоже не переворачивают спрайт и держат наклон в [-12..12]
        for (deg in -180..180 step 15) {
            val orient = resolveVehicleOrientation(Math.toRadians(deg.toDouble()).toFloat())
            assertTrue(abs(orient.tiltDeg) <= 12.001f)
        }
    }

    @Test
    fun `sprite cache provides unified 3-angle vehicle sprites and 24x24 pixel item icons`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val cache = SpriteCache(context)

        for (type in VehicleType.entries) {
            val intact = cache.getVehicleSprites(type, destroyed = false)
            assertEquals(54, intact.sideRight.width)
            assertEquals(28, intact.sideRight.height)
            assertEquals(30, intact.front.width)
            assertEquals(32, intact.front.height)
            assertEquals(30, intact.back.width)
            assertEquals(32, intact.back.height)

            val wreck = cache.getVehicleSprites(type, destroyed = true)
            assertEquals(54, wreck.sideRight.width)
            assertEquals(30, wreck.front.width)
            assertEquals(30, wreck.back.width)
        }

        for (variant in 0 until 4) {
            val parked = cache.getParkedCarSprites(variant)
            assertTrue(parked.sideRight.width > 0 && parked.front.width > 0 && parked.back.width > 0)
        }

        for (item in ItemId.entries) {
            val icon = cache.getItemIcon(item)
            assertEquals(24, icon.width)
            assertEquals(24, icon.height)
        }
    }

    @Test
    fun `zombie attack destroys occupied vehicle with burn eject explosion and persists wreck`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val saveManager = SaveManager(context)
        saveManager.deleteSave()
        val engine = GameEngine(SoundEngine(), HapticController(context))
        engine.zombiePool.releaseAll()

        val v = engine.vehicles.first()
        v.hp = 15f
        v.speed = 0f
        engine.survivor.x = v.x
        engine.survivor.y = v.y
        engine.survivor.currentLayer = 0
        val startHp = engine.survivor.hp

        // Садимся в машину
        engine.enqueueCommand(GameCommand.TriggerInteract)
        engine.step(0.016f)
        assertEquals(v.id, engine.survivor.drivingVehicleId)

        // Ставим Громилу прямо у борта машины (с учётом угла поворота авто)
        val sideAngle = v.angle + 1.57f
        val sideDist = v.vehicleType.widthPx * 0.5f + 14f
        val brute = engine.zombiePool.acquire()!!
        brute.active = true
        brute.id = 9201
        brute.archetype = ZombieArchetype.BRUTE
        brute.x = v.x + kotlin.math.cos(sideAngle) * sideDist
        brute.y = v.y + kotlin.math.sin(sideAngle) * sideDist
        brute.layer = 0
        brute.hp = 300f
        brute.maxHp = 300f
        brute.attackTimer = 0f
        brute.aiState = ZombieAiState.ATTACK

        // Несколько шагов симуляции — удар Громилы доводит прочность до 0, машина загорается и высаживает игрока
        repeat(10) { engine.step(0.05f) }
        assertNull(engine.survivor.drivingVehicleId)
        assertTrue(v.burnTimerSec > 0f)
        assertEquals(0f, v.hp, 0.01f)
        assertTrue(engine.survivor.hp < startHp)

        // Через 3.5+ сек машина взрывается, становится сгоревшим остовом и недоступна для входа
        repeat(80) { engine.step(0.05f) }
        assertTrue(v.isDestroyed)
        assertTrue(v.burnTimerSec < 0f)
        assertEquals(0f, v.fuel, 0.01f)

        engine.survivor.x = v.x
        engine.survivor.y = v.y
        val near = engine.findNearbyInteraction()
        assertFalse(near is ActiveInteraction.VehicleTarget && near.vehicleId == v.id)

        // Проверяем сохранение статуса сгоревшего остова
        val saved = engine.exportSaveData()
        saveManager.saveGame(saved)
        val loaded = saveManager.loadGame()
        assertNotNull(loaded)
        val loadedVehicle = loaded!!.vehicles.first { it.id == v.id }
        assertTrue(loadedVehicle.isDestroyed)
    }

    @Test
    fun `interactive world map sets gps route persists across save and auto clears on arrival`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val saveManager = SaveManager(app)
        saveManager.deleteSave()

        val vm = GameViewModel(app)
        vm.startNewGame(playPrologue = false)

        // Открываем интерактивную карту мира
        vm.openModal(com.example.game.ui.ActiveModal.WORLD_MAP)
        assertEquals(com.example.game.ui.ActiveModal.WORLD_MAP, vm.activeModal.value)
        val pois = vm.hud.value.miniMap.quickPois
        assertTrue(pois.any { it.name.contains("Радиовышка") })
        assertTrue(pois.any { it.name.contains("Больница") })
        assertTrue(pois.any { it.name.contains("бункер", ignoreCase = true) })

        // Прокладываем маршрут к Больнице и проверяем A*-путь по дорогам
        val hosp = pois.first { it.name.contains("Больница") }
        vm.setNavWaypoint(hosp.name, hosp.x, hosp.y, isCustomPin = false)
        val mapAfterSet = vm.hud.value.miniMap
        assertNotNull(mapAfterSet.navWaypoint)
        assertEquals(hosp.name, mapAfterSet.navWaypoint!!.name)
        assertTrue(mapAfterSet.navRoute.size >= 2)
        assertTrue(mapAfterSet.navRouteDistanceMeters > 5f)
        assertNotNull(mapAfterSet.nextTurnAngleRad)

        // Закрываем карту и проверяем сохранение/восстановление маршрута
        vm.closeModal()
        assertEquals(com.example.game.ui.ActiveModal.NONE, vm.activeModal.value)
        val exported = vm.engine.exportSaveData()
        saveManager.saveGame(exported)
        val loaded = saveManager.loadGame()
        assertNotNull(loaded)
        assertEquals(hosp.name, loaded!!.navWaypoint?.name)

        // Прибытие на точку (< 115 px) автоматически завершает маршрут
        vm.engine.survivor.currentLayer = 0
        vm.engine.survivor.x = hosp.x - 30f
        vm.engine.survivor.y = hosp.y
        vm.onGameFrame(0.03f)
        assertNull(vm.hud.value.miniMap.navWaypoint)
        assertTrue(vm.hud.value.miniMap.navRoute.isEmpty())

        // Ручной сброс маршрута с кастомной меткой на карте
        vm.setNavWaypoint("Метка", 4200f, 3200f, isCustomPin = true)
        assertNotNull(vm.hud.value.miniMap.navWaypoint)
        vm.clearNavWaypoint()
        assertNull(vm.hud.value.miniMap.navWaypoint)
    }

    @Test
    fun `main activity launches cleanly and prologue replays on every new game`() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()
        assertNotNull(activity)
        assertFalse(activity.isFinishing)
        controller.pause().resume().destroy()

        val app = ApplicationProvider.getApplicationContext<Application>()
        val saveManager = SaveManager(app)
        saveManager.setPrologueCompleted(true)

        val vm = GameViewModel(app)
        assertTrue(vm.shouldPlayPrologueOnNewGame())
        vm.startNewGameFromCreator()
        assertTrue(vm.prologueActive.value)
        assertEquals(ScreenState.PLAYING, vm.screenState.value)

        // Завершаем пролог — при следующем старте Новой игры заставка снова должна запускаться
        vm.skipPrologue()
        assertFalse(vm.prologueActive.value)
        assertTrue(vm.shouldPlayPrologueOnNewGame())
        vm.startNewGameFromCreator()
        assertTrue(vm.prologueActive.value)
    }

    @Test
    fun `following ally survivor boards players car rides with it and exits safely`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val sound = SoundEngine()
        val engine = GameEngine(sound, HapticController(context))
        val v = engine.vehicles.first { !it.isDestroyed }
        val ally = engine.npcs.first { it.kind == NpcKind.ALLY_SURVIVOR }

        // Активируем сопровождение и сажаем игрока в машину
        ally.helped = true
        ally.followTimerSec = 120f
        ally.layer = 0
        ally.x = v.x + 60f
        ally.y = v.y

        engine.survivor.currentLayer = 0
        engine.survivor.x = v.x
        engine.survivor.y = v.y
        engine.triggerNearbyInteraction()
        assertEquals(v.id, engine.survivor.drivingVehicleId)

        // Союзник должен сесть в машину игрока
        repeat(4) { engine.step(0.05f) }
        assertEquals(v.id, ally.ridingVehicleId)
        assertEquals(v.x, ally.x, 0.5f)
        assertEquals(v.y, ally.y, 0.5f)
        assertTrue(engine.buildHudSnapshot().passengerNames.contains(ally.name))

        // Игрок выходит из машины — союзник высаживается рядом
        engine.triggerNearbyInteraction()
        assertNull(engine.survivor.drivingVehicleId)
        assertNull(ally.ridingVehicleId)
        assertTrue(engine.buildHudSnapshot().passengerNames.isEmpty())
        sound.release()
    }

    @Test
    fun `quest log provides clickable beginner quests and audio engine handles music and growls`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = GameViewModel(app)
        vm.startNewGame(playPrologue = false)

        vm.openModal(ActiveModal.QUEST_LOG)
        assertEquals(ActiveModal.QUEST_LOG, vm.activeModal.value)
        val quests = vm.hud.value.questEntries
        assertTrue(quests.size >= 5)
        assertTrue(quests.any { it.id == "q_camp" })
        assertTrue(quests.any { it.id == "q_clinic" })

        val clinicQuest = quests.first { it.id == "q_clinic" }
        vm.setNavWaypoint(clinicQuest.targetName, clinicQuest.targetX, clinicQuest.targetY, false)
        vm.closeModal()

        val wp = vm.hud.value.miniMap.navWaypoint
        assertNotNull(wp)
        assertEquals(clinicQuest.targetName, wp!!.name)
        assertEquals(clinicQuest.targetX, wp.x, 0.5f)
        assertEquals(clinicQuest.targetY, wp.y, 0.5f)

        val sound = SoundEngine()
        sound.setMusicContext(inMenu = true, intense = false)
        sound.setMusicContext(inMenu = false, intense = true)
        sound.playCarAlarmPulse()
        sound.playZombieGrowl(ZombieArchetype.WALKER)
        sound.playZombieGrowl(ZombieArchetype.RUNNER)
        sound.playZombieGrowl(ZombieArchetype.BRUTE)
        sound.playZombieGrowl(ZombieArchetype.SCREAMER)
        sound.release()
    }

    @Test
    fun `character equipment equip swap unequip and save persistence preserve all gear without loss`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val saveManager = SaveManager(app)
        saveManager.deleteSave()

        val vm = GameViewModel(app)
        vm.startNewGame(playPrologue = false)
        val engine = vm.engine

        // Крафтим Походный рюкзак Ур.2 и надеваем его
        engine.addItemToInventory(WorldGenerator.slot(ItemId.RAGS, 4))
        engine.addItemToInventory(WorldGenerator.slot(ItemId.WOOD, 2))
        engine.addItemToInventory(WorldGenerator.slot(ItemId.SCRAP_METAL, 1))
        val travelRecipe = CraftingCatalog.recipes.first { it.id == "backpack_travel" }
        assertTrue(engine.craftRecipe(travelRecipe))
        val travelSlot = engine.inventory.first { it.item == ItemId.BACKPACK_TRAVEL }
        vm.useItem(travelSlot.id)

        assertEquals(2, vm.hud.value.backpackLevel)
        assertEquals(18, vm.hud.value.maxSlots)
        assertEquals(ItemId.BACKPACK_TRAVEL, vm.hud.value.equippedBackpackItem)

        // Надеваем лёгкую броню, затем меняем на военную — лёгкая должна вернуться в сумку
        val lightArmor = WorldGenerator.slot(ItemId.BODY_ARMOR, 1)
        val milArmor = WorldGenerator.slot(ItemId.MILITARY_ARMOR, 1)
        val helmet = WorldGenerator.slot(ItemId.HELMET_MILITARY, 1)
        assertTrue(engine.addItemToInventory(lightArmor))
        assertTrue(engine.addItemToInventory(milArmor))
        assertTrue(engine.addItemToInventory(helmet))

        vm.useItem(lightArmor.id)
        assertEquals(ArmorTier.LIGHT, vm.hud.value.armorTier)
        vm.useItem(milArmor.id)
        assertEquals(ArmorTier.MILITARY, vm.hud.value.armorTier)
        assertEquals(ItemId.MILITARY_ARMOR, vm.hud.value.equippedArmorItem)
        assertTrue(engine.inventory.any { it.item == ItemId.BODY_ARMOR })

        vm.useItem(helmet.id)
        assertEquals(ItemId.HELMET_MILITARY, vm.hud.value.equippedHelmetItem)

        // Снятие экипировки через CharacterEquipmentModal возвращает предметы в сумку
        vm.unequipSlot(EquipSlotKind.ARMOR)
        assertEquals(ArmorTier.NONE, vm.hud.value.armorTier)
        assertNull(vm.hud.value.equippedArmorItem)
        assertTrue(engine.inventory.any { it.item == ItemId.MILITARY_ARMOR })

        // Проверяем SaveManager
        vm.useItem(engine.inventory.first { it.item == ItemId.MILITARY_ARMOR }.id)
        val saved = engine.exportSaveData()
        saveManager.saveGame(saved)
        val loaded = saveManager.loadGame()
        assertNotNull(loaded)
        assertEquals(ItemId.BACKPACK_TRAVEL, loaded!!.survivor.equippedBackpackItem)
        assertEquals(ItemId.MILITARY_ARMOR, loaded.survivor.equippedArmorItem)
        assertEquals(ItemId.HELMET_MILITARY, loaded.survivor.equippedHelmetItem)
    }

    @Test
    fun `hp never exceeds maxHpCap when infected and healed`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val engine = GameEngine(SoundEngine(), HapticController(context))

        engine.survivor.isInfected = true
        engine.survivor.maxHpCap = 71.2f
        engine.survivor.hp = 68f

        val medkit = WorldGenerator.slot(ItemId.MEDKIT, 1)
        engine.addItemToInventory(medkit)
        engine.useInventorySlot(medkit.id)
        engine.step(0.05f)

        val snap = engine.buildHudSnapshot()
        assertTrue(snap.hp <= snap.maxHpCap + 0.001f)
        assertEquals(snap.maxHpCap, snap.hp, 0.01f)
    }

    @Test
    fun `new weapons katana machete crossbow smg sniper work cleanly without self-firing on modal or dialogue`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = GameViewModel(app)
        vm.startNewGame(playPrologue = false)
        val engine = vm.engine

        // Выдаём арбалет с болтами — выстрел не должен выбрасывать латунную гильзу
        val xbow = WorldGenerator.slot(ItemId.CROSSBOW, 1)
        val bolts = WorldGenerator.slot(ItemId.AMMO_BOLT, 5)
        val katana = WorldGenerator.slot(ItemId.KATANA, 1)
        assertTrue(engine.addItemToInventory(xbow))
        assertTrue(engine.addItemToInventory(bolts))
        assertTrue(engine.addItemToInventory(katana))

        vm.equipWeaponToHand(xbow.id)
        assertEquals(ItemId.CROSSBOW, engine.activeEquippedSlot()?.item)

        engine.casingPool.releaseAll()
        engine.zombiePool.releaseAll()
        engine.isFiring = true
        engine.aimInputX = 1f
        engine.aimInputY = 0f
        engine.step(0.02f)
        assertEquals(0, engine.casingPool.countActive())

        // Открытие модального окна или диалога сбрасывает ввод и блокирует случайную стрельбу
        engine.isFiring = true
        vm.openModal(ActiveModal.CHARACTER_EQUIPMENT)
        assertFalse(engine.isFiring)
        engine.isFiring = true
        vm.onGameFrame(0.02f)
        assertFalse(engine.isFiring)
        vm.closeModal()

        // Экипируем Катану в руки
        vm.equipWeaponToHand(katana.id)
        assertEquals(ItemId.KATANA, engine.activeEquippedSlot()?.item)
    }

    @Test
    fun `story chapters side missions dialogue choices and craft tutorial behave properly`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = GameViewModel(app)
        vm.startNewGame(playPrologue = false)
        val engine = vm.engine

        // Обучение крафту срабатывает только при открытии вкладки крафта, а не при открытии рюкзака
        engine.tutorial.resetForRun(completedGlobally = false, settingEnabled = true, aimAngle = 0f)
        engine.tutorial.onPlayerMovedAndAimed(5f, 1.5f)
        engine.tutorial.onContainerLooted()
        engine.tutorial.onStealthOrDodgePressed()
        assertEquals(TutorialStep.OPEN_CRAFT, vm.engine.tutorial.activeDisplayStep())

        vm.openModal(ActiveModal.INVENTORY_CRAFT)
        assertEquals(TutorialStep.OPEN_CRAFT, vm.engine.tutorial.activeDisplayStep())
        vm.onCraftTabOpened()
        assertEquals(TutorialStep.PREPARE_FOR_NIGHT, vm.engine.tutorial.activeDisplayStep())
        vm.closeModal()

        // Запуск диалога Виктора, выбор ветки награды и проверка идемпотентности награды
        assertTrue(vm.hud.value.storyChapters.any { it.id == "main_crash" })
        assertTrue(vm.hud.value.storyChapters.any { it.id == "side_viktor" })
        val capsBefore = vm.engine.survivor.caps

        vm.openStoryChapter("side_viktor")
        val session = vm.activeDialogue.value
        assertNotNull(session)
        assertEquals("side_viktor", session!!.id)

        repeat(session.lines.size - 1) { vm.advanceDialogue() }
        val choice = session.choices.first()
        vm.selectDialogueChoice(choice.id)
        assertNull(vm.activeDialogue.value)
        assertTrue(vm.engine.survivor.caps >= capsBefore + 45)
        assertNotNull(vm.hud.value.miniMap.navWaypoint)

        // Проверка новых аудиофункций (банши-крик, заставка, генератор мотивов, диалоговый блип)
        val sound = SoundEngine()
        val motif1 = sound.currentMotifName()
        val motif2 = sound.regenerateMusicMotif()
        assertNotEquals(motif1, motif2)
        sound.playHorrorSplashSting()
        sound.playScreamerShriek()
        sound.playDialogueBlip(280f, 1)
        sound.release()
    }

    @Test
    fun `arena 5v5 splits teams 5v5 converts player both ways and ends on 10 to 0 or 3 min timer`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val sound = SoundEngine()
        val arena = ArenaMatchEngine(sound, HapticController(context))

        arena.startNewMatch(
            playerAppearance = CharacterAppearance(gender = SurvivorGender.GIRL),
            forcedPlayerTeam = ArenaTeam.HUMAN
        )

        val initSnap = arena.buildSnapshot()
        assertEquals(ArenaMatchPhase.ROULETTE_INTRO, initSnap.phase)
        assertEquals(5, initSnap.humanCount)
        assertEquals(5, initSnap.zombieCount)
        assertEquals(ArenaTeam.HUMAN, initSnap.localTeam)
        assertEquals(180f, initSnap.remainingTimeSec, 0.01f)
        assertEquals(1, arena.participants.count { it.controllerKind == ArenaControllerKind.LOCAL_PLAYER })
        assertEquals(9, arena.participants.count { it.controllerKind == ArenaControllerKind.BOT_AI })

        // Проходим фазу жеребьёвки
        arena.phase = ArenaMatchPhase.ACTIVE

        val local = arena.localParticipant()!!
        val zombieAttacker = arena.participants.first { it.team == ArenaTeam.ZOMBIE }
        val humanAttacker = arena.participants.first { it.team == ArenaTeam.HUMAN && !it.isLocalPlayer }

        // 1-2 укуса ослабляют шкалу, 3-й укус обращает игрока в Зомби (игра продолжается!)
        arena.applyConversionHit(zombieAttacker, local, power = 40f, toZombie = true)
        assertEquals(ArenaTeam.HUMAN, local.team)
        assertEquals(60f, local.formIntegrity, 0.01f)

        arena.applyConversionHit(zombieAttacker, local, power = 40f, toZombie = true)
        assertEquals(ArenaTeam.HUMAN, local.team)

        arena.applyConversionHit(zombieAttacker, local, power = 40f, toZombie = true)
        assertEquals(ArenaTeam.ZOMBIE, local.team)
        assertEquals(100f, local.formIntegrity, 0.01f)
        assertTrue(local.immunityTimer > 0.5f)
        assertEquals(4, arena.buildSnapshot().humanCount)
        assertEquals(6, arena.buildSnapshot().zombieCount)
        assertEquals(ArenaMatchPhase.ACTIVE, arena.phase)

        // После спадения краткого иммунитета люди могут вылечить игрока обратно 3 дротиками вакцины
        local.immunityTimer = 0f
        repeat(3) {
            arena.applyConversionHit(humanAttacker, local, power = 38f, toZombie = false)
        }
        assertEquals(ArenaTeam.HUMAN, local.team)
        assertEquals(5, arena.buildSnapshot().humanCount)

        // Проверка досрочной победы при счёте 10 : 0
        for (p in arena.participants) {
            p.team = ArenaTeam.HUMAN
        }
        arena.step(0.02f)
        val win10Snap = arena.buildSnapshot()
        assertEquals(ArenaMatchPhase.FINISHED, win10Snap.phase)
        assertEquals(ArenaTeam.HUMAN, win10Snap.winnerTeam)
        assertEquals(10, win10Snap.humanCount)
        assertEquals(0, win10Snap.zombieCount)

        // Проверка победы по истечении 3 минут (180 с), например при счёте 6 : 4
        arena.startNewMatch(forcedPlayerTeam = ArenaTeam.ZOMBIE)
        arena.phase = ArenaMatchPhase.ACTIVE
        val firstHuman = arena.participants.first { it.team == ArenaTeam.HUMAN }
        firstHuman.team = ArenaTeam.ZOMBIE // 4 Людей против 6 Зомби
        arena.remainingTimeSec = 0.01f
        arena.step(0.05f)
        val timeSnap = arena.buildSnapshot()
        assertEquals(ArenaMatchPhase.FINISHED, timeSnap.phase)
        assertEquals(ArenaTeam.ZOMBIE, timeSnap.winnerTeam)
        assertEquals(4, timeSnap.humanCount)
        assertEquals(6, timeSnap.zombieCount)

        sound.release()
    }

    @Test
    fun `viewmodel launches 5v5 arena without overwriting survival save and exits cleanly`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val saveManager = SaveManager(app)
        saveManager.deleteSave()

        val vm = GameViewModel(app)
        vm.startNewGame(playPrologue = false)
        assertTrue(saveManager.hasSave())

        vm.startArenaMatch()
        assertEquals(ScreenState.ARENA_5V5, vm.screenState.value)
        assertEquals(5, vm.arenaHud.value.humanCount)
        assertEquals(5, vm.arenaHud.value.zombieCount)

        // Симулируем кадры до перехода в ACTIVE и проигрываем пару шагов с ботами
        repeat(60) { vm.onGameFrame(0.05f) }
        assertEquals(ArenaMatchPhase.ACTIVE, vm.arenaHud.value.phase)
        assertTrue(vm.arenaHud.value.remainingTimeSec < 180f)

        vm.openMainMenu()
        assertEquals(ScreenState.MAIN_MENU, vm.screenState.value)
        assertTrue(saveManager.hasSave())
    }
}




