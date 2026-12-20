package com.example.game.engine

import com.example.game.data.*
import java.util.UUID
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.random.Random

data class GeneratedZone(
    val obstacles: List<WorldObstacle>,
    val buildings: List<BuildingZone>,
    val floorDecors: List<FloorDecorRect>,
    val roads: List<MiniMapRect>,
    val streetLamps: List<StreetLamp>,
    val containers: List<LootContainer>,
    val defaultStructures: List<BaseStructure>,
    val barrels: List<ExplosiveBarrel>,
    val carAlarms: List<CarAlarmState>,
    val stealthBushes: List<StealthBush>,
    val portals: List<StairPortal>,
    val defaultVehicles: List<DrivableVehicle>,
    val defaultNpcs: List<NpcEntity>,
    val defaultWildlife: List<Triple<Float, Float, WildlifeKind>>,
    val sleepCotX: Float,
    val sleepCotY: Float,
    val helicopterWreckX: Float,
    val helicopterWreckY: Float,
    val bunkerX: Float,
    val bunkerY: Float,
    val towerX: Float,
    val towerY: Float,
    val helipadX: Float,
    val helipadY: Float,
    val zombieSpawns: List<Triple<Float, Float, Pair<ZombieArchetype, Int>>>
)

/**
 * Генератор плотного живого постапокалиптического города 7200×5400 px:
 * - Плотный мегаполис с тротуарами, фонарями, заборами, скамейками, мусорными баками,
 *   лужами и 16 брошенными авто, окружённый ~500 px лесным поясом (~260 деревьев)
 * - Сохранены все ключевые здания и ID квестов/контрактов:
 *   Больница 2 эт. ("loot_med"), АЗС ("loot_gas"), КПП #1 ("loot_mil_1"),
 *   Склад ("loot_wh_1"), Школа 2 эт. ("b_school_1f"/"b_school_2f"), Особняк 2 эт.,
 *   ТРЦ «Горизонт», 3 магазина, 3 АЗС, 4 гаража, 2 КПП, Парк с прудом,
 *   Подземный бункер (layer = -1) с торговцем Максом, Радиовышка и Вертолётная площадка
 */
object WorldGenerator {

    fun generateZone(): GeneratedZone {
        val obstacles = mutableListOf<WorldObstacle>()
        val buildings = mutableListOf<BuildingZone>()
        val decors = mutableListOf<FloorDecorRect>()
        val containers = mutableListOf<LootContainer>()
        val barrels = mutableListOf<ExplosiveBarrel>()
        val stealthBushes = mutableListOf<StealthBush>()
        val portals = mutableListOf<StairPortal>()
        val spawns = mutableListOf<Triple<Float, Float, Pair<ZombieArchetype, Int>>>()
        val wildlife = mutableListOf<Triple<Float, Float, WildlifeKind>>()

        // 1. Городская сеть асфальтовых дорог (7200×5400)
        val roads = listOf(
            // Горизонтальные проспекты
            MiniMapRect(750f, 1080f, 5500f, 210f),   // Северный проспект (y = 1080..1290)
            MiniMapRect(960f, 2440f, 5090f, 220f),   // Центральный проспект (y = 2440..2660)
            MiniMapRect(750f, 3800f, 5200f, 210f),   // Южный проспект (y = 3800..4010)
            MiniMapRect(5220f, 760f, 940f, 190f),    // Подъезд к Радиовышке (y = 760..950)
            // Вертикальные бульвары
            MiniMapRect(1320f, 760f, 210f, 3800f),   // V1 Западный бульвар (x = 1320..1530)
            MiniMapRect(2520f, 760f, 210f, 3800f),   // V2 Школьно-больничный (x = 2520..2730)
            MiniMapRect(3940f, 760f, 210f, 3800f),   // V3 Торгово-промышленный (x = 3940..4150)
            MiniMapRect(5220f, 760f, 210f, 3800f)    // V4 Восточный бульвар (x = 5220..5430)
        )

        // Тротуары вдоль проспектов (плотный городской антураж)
        val vIntervals = listOf(1320f to 1530f, 2520f to 2730f, 3940f to 4150f, 5220f to 5430f)
        fun addHorizontalSidewalkSegments(rxStart: Float, rxEnd: Float, sy: Float, sh: Float) {
            var curX = rxStart
            for ((vx1, vx2) in vIntervals) {
                if (vx1 > curX && curX < rxEnd) {
                    val segEnd = vx1.coerceAtMost(rxEnd)
                    if (segEnd - curX > 24f) {
                        decors.add(FloorDecorRect(curX, sy, segEnd - curX, sh, 0xFF3A3F42, 0xFF282C2E))
                    }
                }
                if (vx2 > curX) curX = vx2
            }
            if (curX < rxEnd && rxEnd - curX > 24f) {
                decors.add(FloorDecorRect(curX, sy, rxEnd - curX, sh, 0xFF3A3F42, 0xFF282C2E))
            }
        }
        addHorizontalSidewalkSegments(750f, 6250f, 1046f, 34f)
        addHorizontalSidewalkSegments(750f, 6250f, 1290f, 34f)
        addHorizontalSidewalkSegments(960f, 6050f, 2406f, 34f)
        addHorizontalSidewalkSegments(960f, 6050f, 2660f, 34f)
        addHorizontalSidewalkSegments(750f, 5950f, 3766f, 34f)
        addHorizontalSidewalkSegments(750f, 5950f, 4010f, 34f)

        // Грунтовые лесные тропы на окраинах
        decors.addAll(
            listOf(
                FloorDecorRect(460f, 820f, 880f, 84f, 0xFF473A2C),
                FloorDecorRect(2560f, 380f, 96f, 420f, 0xFF473A2C),
                FloorDecorRect(500f, 4560f, 860f, 84f, 0xFF473A2C),
                FloorDecorRect(6160f, 2480f, 680f, 84f, 0xFF473A2C),
                FloorDecorRect(5380f, 4540f, 1140f, 84f, 0xFF473A2C)
            )
        )

        // Лужи дождевой воды на обочинах и переулках
        decors.addAll(
            listOf(
                FloorDecorRect(1680f, 1245f, 72f, 34f, 0x77294754),
                FloorDecorRect(2980f, 2610f, 84f, 38f, 0x77294754),
                FloorDecorRect(4420f, 2450f, 66f, 32f, 0x77294754),
                FloorDecorRect(2040f, 3960f, 78f, 36f, 0x77294754),
                FloorDecorRect(5620f, 2600f, 70f, 34f, 0x77294754),
                FloorDecorRect(1420f, 3260f, 44f, 68f, 0x77294754),
                FloorDecorRect(3990f, 1840f, 42f, 66f, 0x77294754)
            )
        )

        // Частые уличные фонари вдоль всех проспектов (~каждые 420 px)
        val streetLamps = mutableListOf<StreetLamp>()
        val hLampRows = listOf(1062f, 1306f, 2422f, 2676f, 3782f, 4026f)
        val vRoadCenters = listOf(1425f, 2625f, 4045f, 5325f)
        for ((rowIdx, ry) in hLampRows.withIndex()) {
            var lx = 1040f + (rowIdx % 2) * 180f
            while (lx <= 5920f) {
                if (vRoadCenters.none { abs(lx - it) < 165f }) {
                    streetLamps.add(StreetLamp(lx, ry))
                    obstacles.add(WorldObstacle("lamp_${rowIdx}_${lx.toInt()}", lx - 6f, ry - 6f, 12f, 12f, ObstacleKind.LAMP_POST))
                }
                lx += 420f
            }
        }
        for ((colIdx, vx) in listOf(1308f, 2508f, 3928f, 5208f).withIndex()) {
            var ly = 920f + (colIdx % 2) * 200f
            while (ly <= 4420f) {
                if (abs(ly - 1185f) > 150f && abs(ly - 2550f) > 160f && abs(ly - 3905f) > 150f) {
                    streetLamps.add(StreetLamp(vx, ly))
                    obstacles.add(WorldObstacle("vlamp_${colIdx}_${ly.toInt()}", vx - 6f, ly - 6f, 12f, 12f, ObstacleKind.LAMP_POST))
                }
                ly += 440f
            }
        }

        // 2. Стартовый лагерь выжившего (Запад: 620..940, 2500..2820)
        obstacles.addAll(
            listOf(
                WorldObstacle("base_w1", 620f, 2500f, 320f, 24f, ObstacleKind.WALL),
                WorldObstacle("base_w2", 620f, 2524f, 24f, 296f, ObstacleKind.WALL),
                WorldObstacle("base_w3", 620f, 2820f, 180f, 24f, ObstacleKind.WALL),
                WorldObstacle("base_fence_w", 520f, 2500f, 16f, 380f, ObstacleKind.FENCE),
                WorldObstacle("base_fence_s", 520f, 2880f, 440f, 16f, ObstacleKind.FENCE)
            )
        )
        decors.add(FloorDecorRect(644f, 2524f, 296f, 296f, 0xFF30352E, 0xFF42473E))

        val sleepCotX = 690f
        val sleepCotY = 2740f
        val helicopterWreckX = 1110f
        val helicopterWreckY = 2720f

        containers.add(
            LootContainer(
                id = "loot_heli_wreck",
                x = 1185f,
                y = 2755f,
                kind = ContainerKind.CRATE,
                items = mutableListOf(
                    slot(ItemId.BANDAGE, 2),
                    slot(ItemId.AMMO_9MM, 16),
                    slot(ItemId.MACHETE, 1),
                    slot(ItemId.RAGS, 4),
                    slot(ItemId.WOOD, 2),
                    slot(ItemId.CANNED_FOOD, 1),
                    slot(ItemId.WATER_BOTTLE, 1),
                    slot(ItemId.HAT_CAP, 1)
                )
            )
        )

        // Вспомогательная функция создания жилого дома/магазина с мебелью и лутом
        fun addHouse(
            id: String,
            name: String,
            x: Float,
            y: Float,
            w: Float,
            h: Float,
            roofColor: Long,
            floorColor: Long,
            rugColor: Long,
            lootItems: MutableList<InventorySlot>,
            lootKind: ContainerKind = ContainerKind.CRATE,
            layer: Int = 0
        ) {
            val wallT = 22f
            val doorW = 96f
            val leftSeg = (w - doorW) * 0.45f
            obstacles.add(WorldObstacle("${id}_n", x, y, w, wallT, ObstacleKind.WALL, layer))
            obstacles.add(WorldObstacle("${id}_w", x, y + wallT, wallT, h - wallT * 2f, ObstacleKind.WALL, layer))
            obstacles.add(WorldObstacle("${id}_e", x + w - wallT, y + wallT, wallT, h - wallT * 2f, ObstacleKind.WALL, layer))
            obstacles.add(WorldObstacle("${id}_s1", x, y + h - wallT, leftSeg, wallT, ObstacleKind.WALL, layer))
            obstacles.add(WorldObstacle("${id}_s2", x + leftSeg + doorW, y + h - wallT, w - leftSeg - doorW, wallT, ObstacleKind.WALL, layer))

            obstacles.add(WorldObstacle("${id}_in", x + w * 0.48f, y + wallT, 16f, h * 0.40f, ObstacleKind.WALL, layer))
            obstacles.add(WorldObstacle("${id}_bed", x + 36f, y + 40f, 62f, 34f, ObstacleKind.FURNITURE, layer))
            obstacles.add(WorldObstacle("${id}_tbl", x + w - 108f, y + 44f, 60f, 34f, ObstacleKind.FURNITURE, layer))

            buildings.add(BuildingZone("b_$id", x, y, w, h, roofColor, name, layer, floorColor))
            decors.add(FloorDecorRect(x + wallT, y + wallT, w - wallT * 2f, h - wallT * 2f, floorColor, 0xFF261F18, layer))
            decors.add(FloorDecorRect(x + w * 0.56f, y + h * 0.42f, w * 0.28f, h * 0.34f, rugColor, null, layer))

            containers.add(
                LootContainer(
                    id = "loot_$id",
                    x = x + w - 68f,
                    y = y + 118f,
                    kind = lootKind,
                    items = lootItems,
                    layer = layer
                )
            )
        }

        // 3. Плотные городские жилые кварталы (22 дома + 2-этажный особняк)
        data class HouseSpec(
            val id: String,
            val name: String,
            val x: Float,
            val y: Float,
            val w: Float,
            val h: Float,
            val roof: Long,
            val floor: Long,
            val rug: Long,
            val loot: MutableList<InventorySlot>
        )

        val residentialList = listOf(
            // Северо-запад и западный пригород
            HouseSpec("res_1", "Дом #1", 1580f, 640f, 380f, 280f, 0xFF473A32, 0xFF40342A, 0xFF47574B,
                mutableListOf(slot(ItemId.CANNED_FOOD, 2), slot(ItemId.BANDAGE, 2), slot(ItemId.HAT_BEANIE, 1), slot(ItemId.BACKPACK_TRAVEL, 1))),
            HouseSpec("res_2", "Дом #2", 2040f, 640f, 390f, 280f, 0xFF3A4247, 0xFF3B322A, 0xFF5E3F39,
                mutableListOf(slot(ItemId.WATER_BOTTLE, 2), slot(ItemId.BATTERY, 2), slot(ItemId.AMMO_9MM, 14), slot(ItemId.BODY_ARMOR, 1))),
            HouseSpec("res_3", "Дом #3", 1980f, 2000f, 420f, 290f, 0xFF4A3D34, 0xFF3C3128, 0xFF524436,
                mutableListOf(slot(ItemId.CANNED_FOOD, 2), slot(ItemId.MEDKIT, 1), slot(ItemId.EMPTY_BOTTLE, 2))),
            HouseSpec("res_22", "Дом #22", 800f, 1440f, 410f, 290f, 0xFF3E4539, 0xFF3E332B, 0xFF435449,
                mutableListOf(slot(ItemId.PISTOL, 1), slot(ItemId.AMMO_9MM, 16), slot(ItemId.HAT_CAP, 1))),
            // Блок Col 1 южнее Центрального проспекта
            HouseSpec("diner", "Придорожный мотель", 2070f, 2730f, 410f, 310f, 0xFF3E3530, 0xFF3D3127, 0xFF593832,
                mutableListOf(slot(ItemId.CANNED_FOOD, 2), slot(ItemId.WATER_BOTTLE, 2), slot(ItemId.BAT, 1), slot(ItemId.WOOD, 4))),
            HouseSpec("res_4", "Дом #4", 1580f, 3220f, 400f, 290f, 0xFF3E4539, 0xFF3E332B, 0xFF435449,
                mutableListOf(slot(ItemId.SHOTGUN, 1), slot(ItemId.AMMO_12G, 10), slot(ItemId.BACKPACK_TACTICAL, 1))),
            HouseSpec("res_5", "Дом #5", 2040f, 3220f, 400f, 290f, 0xFF443934, 0xFF3C322A, 0xFF5E3B36,
                mutableListOf(slot(ItemId.ANTIBIOTICS, 1), slot(ItemId.WATER_BOTTLE, 2), slot(ItemId.SCRAP_METAL, 4))),
            HouseSpec("res_6", "Дом #6", 2110f, 4110f, 380f, 290f, 0xFF39414A, 0xFF3B3028, 0xFF45525C,
                mutableListOf(slot(ItemId.MEDKIT, 1), slot(ItemId.AMMO_556, 18), slot(ItemId.HELMET_MOTO, 1))),
            // Блок Col 2 (Север и вокруг Школы/Парка)
            HouseSpec("res_7", "Дом #7", 2790f, 640f, 400f, 280f, 0xFF4B3D30, 0xFF3D3228, 0xFF544237,
                mutableListOf(slot(ItemId.RAGS, 4), slot(ItemId.BANDAGE, 2), slot(ItemId.CANNED_FOOD, 2))),
            HouseSpec("res_8", "Дом #8", 3320f, 640f, 400f, 280f, 0xFF3C4742, 0xFF38312A, 0xFF43594D,
                mutableListOf(slot(ItemId.PISTOL, 1), slot(ItemId.AMMO_9MM, 16), slot(ItemId.HAT_CAP, 1))),
            HouseSpec("res_9", "Дом #9", 2810f, 2070f, 420f, 280f, 0xFF4A3838, 0xFF3C3028, 0xFF613D3A,
                mutableListOf(slot(ItemId.WATER_BOTTLE, 2), slot(ItemId.BATTERY, 2), slot(ItemId.RAW_MEAT, 2))),
            HouseSpec("res_10", "Дом #10", 3340f, 2070f, 420f, 280f, 0xFF3E424A, 0xFF3A322B, 0xFF47545E,
                mutableListOf(slot(ItemId.REPAIR_KIT, 1), slot(ItemId.SCRAP_METAL, 4), slot(ItemId.BANDAGE, 2))),
            HouseSpec("res_11", "Дом #11", 3160f, 4090f, 390f, 290f, 0xFF4A4035, 0xFF3E332A, 0xFF5C4B3B,
                mutableListOf(slot(ItemId.CANNED_FOOD, 2), slot(ItemId.MOLOTOV, 1), slot(ItemId.EMPTY_BOTTLE, 2))),
            HouseSpec("res_12", "Дом #12", 3600f, 4090f, 310f, 280f, 0xFF443934, 0xFF3C322A, 0xFF4A594D,
                mutableListOf(slot(ItemId.BACKPACK_TACTICAL, 1), slot(ItemId.WATER_BOTTLE, 2), slot(ItemId.AMMO_9MM, 15))),
            // Блок Col 3 (ТРЦ / Оружейная / кварталы)
            HouseSpec("res_13", "Дом #13", 4740f, 640f, 400f, 280f, 0xFF3A444D, 0xFF3B322A, 0xFF543C38,
                mutableListOf(slot(ItemId.MEDKIT, 1), slot(ItemId.CANNED_FOOD, 2), slot(ItemId.HAT_BEANIE, 1))),
            HouseSpec("res_14", "Дом #14", 4220f, 1380f, 420f, 290f, 0xFF4A3D34, 0xFF3E332B, 0xFF435449,
                mutableListOf(slot(ItemId.SHOTGUN, 1), slot(ItemId.AMMO_12G, 12), slot(ItemId.RAGS, 3))),
            HouseSpec("res_15", "Дом #15", 4720f, 1380f, 420f, 290f, 0xFF403A46, 0xFF3B3028, 0xFF54435C,
                mutableListOf(slot(ItemId.ANTIBIOTICS, 1), slot(ItemId.BANDAGE, 3), slot(ItemId.BATTERY, 2))),
            HouseSpec("res_16", "Дом #16", 4220f, 1940f, 420f, 290f, 0xFF3D473B, 0xFF3A3229, 0xFF4D5E47,
                mutableListOf(slot(ItemId.AMMO_556, 20), slot(ItemId.WATER_BOTTLE, 2), slot(ItemId.BODY_ARMOR, 1))),
            HouseSpec("res_17", "Дом #17", 4720f, 3420f, 420f, 300f, 0xFF483834, 0xFF3C3128, 0xFF5E3F39,
                mutableListOf(slot(ItemId.CANNED_FOOD, 3), slot(ItemId.WOOD, 5), slot(ItemId.KNIFE, 1))),
            // Блок Col 4 (Восточный пригород и коттеджи)
            HouseSpec("res_18", "Коттедж #18", 6070f, 1440f, 410f, 290f, 0xFF394247, 0xFF3A312A, 0xFF45525C,
                mutableListOf(slot(ItemId.REPAIR_KIT, 1), slot(ItemId.FUEL, 1), slot(ItemId.HAT_CAP, 1))),
            HouseSpec("res_19", "Коттедж #19", 5520f, 1980f, 420f, 290f, 0xFF473B32, 0xFF40342A, 0xFF593832,
                mutableListOf(slot(ItemId.RIFLE, 1), slot(ItemId.AMMO_556, 24), slot(ItemId.MEDKIT, 1))),
            HouseSpec("res_20", "Коттедж #20", 6040f, 1980f, 420f, 290f, 0xFF3D4540, 0xFF3B322A, 0xFF47574B,
                mutableListOf(slot(ItemId.HELMET_MOTO, 1), slot(ItemId.WATER_BOTTLE, 2), slot(ItemId.AMMO_12G, 10))),
            HouseSpec("res_21", "Дом #21", 6040f, 4080f, 420f, 300f, 0xFF423A36, 0xFF3C3128, 0xFF524436,
                mutableListOf(slot(ItemId.MOLOTOV, 2), slot(ItemId.CANNED_FOOD, 2), slot(ItemId.MILITARY_ARMOR, 1)))
        )
        for (h in residentialList) {
            addHouse(h.id, h.name, h.x, h.y, h.w, h.h, h.roof, h.floor, h.rug, h.loot)
        }

        // Двухэтажный Особняк (Центр: 3240..3820, 2730..3140)
        addHouse(
            id = "mansion_1f", name = "Особняк (1 эт.)",
            x = 3240f, y = 2730f, w = 580f, h = 410f,
            roofColor = 0xFF4D3B32, floorColor = 0xFF44362B, rugColor = 0xFF6B3A35,
            lootItems = mutableListOf(slot(ItemId.CANNED_FOOD, 2), slot(ItemId.MOLOTOV, 2), slot(ItemId.HAT_CAP, 1)),
            layer = 0
        )
        addHouse(
            id = "mansion_2f", name = "Особняк (2 эт.)",
            x = 3240f, y = 2730f, w = 580f, h = 410f,
            roofColor = 0xFF4D3B32, floorColor = 0xFF4B3D30, rugColor = 0xFF3D524A,
            lootItems = mutableListOf(
                slot(ItemId.RIFLE, 1), slot(ItemId.AMMO_556, 30),
                slot(ItemId.MILITARY_ARMOR, 1), slot(ItemId.HELMET_MILITARY, 1), slot(ItemId.MEDKIT, 2)
            ),
            lootKind = ContainerKind.MILITARY_CRATE,
            layer = 1
        )
        portals.add(StairPortal("mansion_up", 3340f, 3050f, 0, 1, 3400f, 3050f, "Подняться на 2 этаж"))
        portals.add(StairPortal("mansion_down", 3340f, 3050f, 1, 0, 3400f, 3050f, "Спуститься на 1 этаж"))
        spawns.add(Triple(3640f, 2940f, ZombieArchetype.WALKER to 1))
        spawns.add(Triple(3520f, 2840f, ZombieArchetype.RUNNER to 1))

        // 4. Двухэтажная Школа (2790..3830, 1390..2010)
        val schX = 2790f
        val schY = 1390f
        val schW = 1040f
        val schH = 620f
        fun buildSchoolFloor(layer: Int, suffix: String, floorHex: Long) {
            obstacles.add(WorldObstacle("sch_n_$suffix", schX, schY, schW, 24f, ObstacleKind.WALL, layer))
            obstacles.add(WorldObstacle("sch_w_$suffix", schX, schY + 24f, 24f, schH - 48f, ObstacleKind.WALL, layer))
            obstacles.add(WorldObstacle("sch_e_$suffix", schX + schW - 24f, schY + 24f, 24f, schH - 48f, ObstacleKind.WALL, layer))
            if (layer == 0) {
                obstacles.add(WorldObstacle("sch_s1_$suffix", schX, schY + schH - 24f, 430f, 24f, ObstacleKind.WALL, layer))
                obstacles.add(WorldObstacle("sch_s2_$suffix", schX + 580f, schY + schH - 24f, schW - 580f, 24f, ObstacleKind.WALL, layer))
            } else {
                obstacles.add(WorldObstacle("sch_s_$suffix", schX, schY + schH - 24f, schW, 24f, ObstacleKind.WALL, layer))
            }
            obstacles.add(WorldObstacle("sch_c1_$suffix", schX + 24f, schY + 240f, 210f, 20f, ObstacleKind.WALL, layer))
            obstacles.add(WorldObstacle("sch_c2_$suffix", schX + 310f, schY + 240f, 230f, 20f, ObstacleKind.WALL, layer))
            obstacles.add(WorldObstacle("sch_c3_$suffix", schX + 630f, schY + 240f, 386f, 20f, ObstacleKind.WALL, layer))
            obstacles.add(WorldObstacle("sch_gym_$suffix", schX + 730f, schY + 24f, 20f, 216f, ObstacleKind.WALL, layer))
            obstacles.add(WorldObstacle("sch_d1_$suffix", schX + 105f, schY + 100f, 64f, 30f, ObstacleKind.FURNITURE, layer))
            obstacles.add(WorldObstacle("sch_d2_$suffix", schX + 390f, schY + 100f, 64f, 30f, ObstacleKind.FURNITURE, layer))
            obstacles.add(WorldObstacle("sch_d3_$suffix", schX + 130f, schY + 420f, 70f, 30f, ObstacleKind.FURNITURE, layer))

            buildings.add(
                BuildingZone(
                    id = "b_school_$suffix", x = schX, y = schY, width = schW, height = schH,
                    roofColorHex = 0xFF453A36, name = if (layer == 0) "Школа (1 эт.)" else "Школа (2 эт.)",
                    layer = layer, floorColorHex = floorHex
                )
            )
            decors.add(FloorDecorRect(schX + 24f, schY + 24f, schW - 48f, schH - 48f, floorHex, 0xFF282C30, layer))
            decors.add(FloorDecorRect(schX + 28f, schY + 266f, schW - 56f, 92f, 0xFF4B4F54, null, layer))
            decors.add(FloorDecorRect(schX + 754f, schY + 28f, 258f, 208f, 0xFF4F3E2D, 0xFFB89E68, layer))
        }
        buildSchoolFloor(0, "1f", 0xFF3E4247)
        buildSchoolFloor(1, "2f", 0xFF464A50)
        // Лестница ровно в (3310, 1720)
        portals.add(StairPortal("school_up", 3310f, 1720f, 0, 1, 3310f, 1775f, "Подняться на 2 этаж"))
        portals.add(StairPortal("school_down", 3310f, 1720f, 1, 0, 3310f, 1775f, "Спуститься на 1 этаж"))

        containers.add(
            LootContainer(
                id = "loot_school_1f", x = schX + 165f, y = schY + 185f,
                kind = ContainerKind.CRATE,
                items = mutableListOf(slot(ItemId.BACKPACK_TACTICAL, 1), slot(ItemId.BANDAGE, 3), slot(ItemId.WATER_BOTTLE, 2), slot(ItemId.AMMO_9MM, 18)),
                layer = 0
            )
        )
        containers.add(
            LootContainer(
                id = "loot_school_2f_1", x = schX + 890f, y = schY + 135f,
                kind = ContainerKind.MILITARY_CRATE,
                items = mutableListOf(slot(ItemId.BACKPACK_MILITARY, 1), slot(ItemId.RIFLE, 1), slot(ItemId.AMMO_556, 36), slot(ItemId.HELMET_MILITARY, 1)),
                layer = 1
            )
        )
        containers.add(
            LootContainer(
                id = "loot_school_2f_2", x = schX + 185f, y = schY + 165f,
                kind = ContainerKind.MED_CABINET,
                items = mutableListOf(slot(ItemId.BODY_ARMOR, 1), slot(ItemId.ANTIBIOTICS, 2), slot(ItemId.MEDKIT, 2), slot(ItemId.SHOTGUN, 1), slot(ItemId.AMMO_12G, 14)),
                layer = 1
            )
        )
        spawns.add(Triple(schX + 380f, schY + 460f, ZombieArchetype.WALKER to 0))
        spawns.add(Triple(schX + 820f, schY + 440f, ZombieArchetype.RUNNER to 0))
        spawns.add(Triple(schX + 190f, schY + 150f, ZombieArchetype.WALKER to 1))
        spawns.add(Triple(schX + 430f, schY + 150f, ZombieArchetype.RUNNER to 1))
        spawns.add(Triple(schX + 850f, schY + 130f, ZombieArchetype.BRUTE to 1))
        spawns.add(Triple(schX + 820f, schY + 460f, ZombieArchetype.SCREAMER to 1))
        spawns.add(Triple(schX + 610f, schY + 450f, ZombieArchetype.RUNNER to 1))

        // 5. Двухэтажная Больница (1580..2420, 1360..1900) — "loot_med" на (1780, 1620)
        val hspX = 1580f
        val hspY = 1360f
        val hspW = 840f
        val hspH = 540f
        fun buildHospitalFloor(layer: Int, suffix: String, floorHex: Long) {
            obstacles.add(WorldObstacle("hosp_n_$suffix", hspX, hspY, hspW, 24f, ObstacleKind.WALL, layer))
            obstacles.add(WorldObstacle("hosp_w_$suffix", hspX, hspY + 24f, 24f, hspH - 48f, ObstacleKind.WALL, layer))
            obstacles.add(WorldObstacle("hosp_e_$suffix", hspX + hspW - 24f, hspY + 24f, 24f, hspH - 48f, ObstacleKind.WALL, layer))
            if (layer == 0) {
                obstacles.add(WorldObstacle("hosp_s1_$suffix", hspX, hspY + hspH - 24f, 340f, 24f, ObstacleKind.WALL, layer))
                obstacles.add(WorldObstacle("hosp_s2_$suffix", hspX + 480f, hspY + hspH - 24f, hspW - 480f, 24f, ObstacleKind.WALL, layer))
            } else {
                obstacles.add(WorldObstacle("hosp_s_$suffix", hspX, hspY + hspH - 24f, hspW, 24f, ObstacleKind.WALL, layer))
            }
            obstacles.add(WorldObstacle("hosp_div_$suffix", hspX + 400f, hspY + 24f, 20f, 260f, ObstacleKind.WALL, layer))
            obstacles.add(WorldObstacle("hosp_desk_$suffix", hspX + 120f, hspY + 90f, 96f, 32f, ObstacleKind.FURNITURE, layer))
            obstacles.add(WorldObstacle("hosp_bed1_$suffix", hspX + 510f, hspY + 86f, 68f, 36f, ObstacleKind.FURNITURE, layer))
            obstacles.add(WorldObstacle("hosp_bed2_$suffix", hspX + 670f, hspY + 86f, 68f, 36f, ObstacleKind.FURNITURE, layer))

            buildings.add(
                BuildingZone(
                    id = "b_hospital_$suffix", x = hspX, y = hspY, width = hspW, height = hspH,
                    roofColorHex = 0xFF364245, name = if (layer == 0) "Больница (1 эт.)" else "Больница (2 эт.)",
                    layer = layer, floorColorHex = floorHex
                )
            )
            decors.add(FloorDecorRect(hspX + 24f, hspY + 24f, hspW - 48f, hspH - 48f, floorHex, 0xFF2A3234, layer))
        }
        buildHospitalFloor(0, "1f", 0xFF394446)
        buildHospitalFloor(1, "2f", 0xFF424E50)
        portals.add(StairPortal("hosp_up", hspX + 410f, hspY + 380f, 0, 1, hspX + 470f, hspY + 380f, "Подняться на 2 эт. больницы"))
        portals.add(StairPortal("hosp_down", hspX + 410f, hspY + 380f, 1, 0, hspX + 470f, hspY + 380f, "Спуститься на 1 эт. больницы"))

        containers.add(
            LootContainer(
                id = "loot_med",
                x = 1780f,
                y = 1620f,
                kind = ContainerKind.MED_CABINET,
                items = mutableListOf(
                    slot(ItemId.QUEST_TRANSMITTER, 1),
                    slot(ItemId.MEDKIT, 2),
                    slot(ItemId.BANDAGE, 3),
                    slot(ItemId.ANTIBIOTICS, 2),
                    slot(ItemId.BATTERY, 2)
                ),
                layer = 0
            )
        )
        containers.add(
            LootContainer(
                id = "loot_hosp_2f",
                x = hspX + 640f,
                y = hspY + 190f,
                kind = ContainerKind.MED_CABINET,
                items = mutableListOf(
                    slot(ItemId.MEDKIT, 3),
                    slot(ItemId.ANTIBIOTICS, 3),
                    slot(ItemId.HELMET_MOTO, 1),
                    slot(ItemId.BODY_ARMOR, 1)
                ),
                layer = 1
            )
        )

        // 6. ТРЦ «Горизонт» (4220..5140, 2740..3360)
        val mallX = 4220f
        val mallY = 2740f
        val mallW = 920f
        val mallH = 620f
        obstacles.addAll(
            listOf(
                WorldObstacle("mall_n", mallX, mallY, mallW, 26f, ObstacleKind.WALL),
                WorldObstacle("mall_w", mallX, mallY + 26f, 26f, mallH - 52f, ObstacleKind.WALL),
                WorldObstacle("mall_e", mallX + mallW - 26f, mallY + 26f, 26f, mallH - 52f, ObstacleKind.WALL),
                WorldObstacle("mall_s1", mallX, mallY + mallH - 26f, 380f, 26f, ObstacleKind.WALL),
                WorldObstacle("mall_s2", mallX + 520f, mallY + mallH - 26f, mallW - 520f, 26f, ObstacleKind.WALL),
                WorldObstacle("mall_shop1", mallX + 26f, mallY + 210f, 250f, 20f, ObstacleKind.WALL),
                WorldObstacle("mall_shop2", mallX + 644f, mallY + 210f, 250f, 20f, ObstacleKind.WALL),
                WorldObstacle("mall_cnt1", mallX + 360f, mallY + 140f, 200f, 36f, ObstacleKind.FURNITURE),
                WorldObstacle("mall_cnt2", mallX + 370f, mallY + 370f, 180f, 36f, ObstacleKind.FURNITURE)
            )
        )
        buildings.add(BuildingZone("b_mall", mallX, mallY, mallW, mallH, 0xFF3B434A, "ТРЦ «Горизонт»", 0, 0xFF42474C))
        decors.add(FloorDecorRect(mallX + 26f, mallY + 26f, mallW - 52f, mallH - 52f, 0xFF42474C, 0xFF282D30))
        decors.add(FloorDecorRect(mallX + 300f, mallY + 56f, 320f, 510f, 0xFF4E5459, null))
        containers.addAll(
            listOf(
                LootContainer(
                    id = "loot_mall_gun", x = mallX + 135f, y = mallY + 125f, kind = ContainerKind.MILITARY_CRATE,
                    items = mutableListOf(slot(ItemId.SMG, 1), slot(ItemId.AMMO_9MM, 24), slot(ItemId.SHOTGUN, 1), slot(ItemId.AMMO_12G, 18), slot(ItemId.HELMET_MOTO, 1), slot(ItemId.BACKPACK_TACTICAL, 1))
                ),
                LootContainer(
                    id = "loot_mall_food", x = mallX + 780f, y = mallY + 125f, kind = ContainerKind.CRATE,
                    items = mutableListOf(slot(ItemId.CANNED_FOOD, 4), slot(ItemId.WATER_BOTTLE, 4), slot(ItemId.HAT_CAP, 1), slot(ItemId.BATTERY, 2))
                ),
                LootContainer(
                    id = "loot_mall_tech", x = mallX + 770f, y = mallY + 480f, kind = ContainerKind.CRATE,
                    items = mutableListOf(slot(ItemId.REPAIR_KIT, 2), slot(ItemId.BATTERY, 3), slot(ItemId.MILITARY_ARMOR, 1))
                )
            )
        )

        // 7. 3 городских магазина
        addHouse(
            id = "shop_food", name = "Магазин «Продукты»",
            x = 1580f, y = 2730f, w = 440f, h = 310f,
            roofColor = 0xFF3E4A3E, floorColor = 0xFF3D403A, rugColor = 0xFF4C5949,
            lootItems = mutableListOf(slot(ItemId.CANNED_FOOD, 4), slot(ItemId.WATER_BOTTLE, 4), slot(ItemId.EMPTY_BOTTLE, 3))
        )
        addHouse(
            id = "shop_gun", name = "Оружейная «Охотник»",
            x = 4220f, y = 3420f, w = 440f, h = 310f,
            roofColor = 0xFF473732, floorColor = 0xFF39332E, rugColor = 0xFF5C3530,
            lootItems = mutableListOf(slot(ItemId.CROSSBOW, 1), slot(ItemId.AMMO_BOLT, 16), slot(ItemId.RIFLE, 1), slot(ItemId.AMMO_556, 24), slot(ItemId.HELMET_MOTO, 1)),
            lootKind = ContainerKind.MILITARY_CRATE
        )
        addHouse(
            id = "shop_tools", name = "Хозмаг «Стройбаза»",
            x = 5530f, y = 3360f, w = 460f, h = 320f,
            roofColor = 0xFF404447, floorColor = 0xFF383A3C, rugColor = 0xFF4E5459,
            lootItems = mutableListOf(slot(ItemId.AXE, 1), slot(ItemId.WOOD, 8), slot(ItemId.SCRAP_METAL, 8), slot(ItemId.REPAIR_KIT, 2))
        )

        // 8. 3 Заправки (Главная АЗС с "loot_gas" на (1840, 4225))
        fun addGasStation(id: String, name: String, x: Float, y: Float, crateId: String, hasQuestBattery: Boolean) {
            obstacles.addAll(
                listOf(
                    WorldObstacle("${id}_n", x, y, 440f, 24f, ObstacleKind.WALL),
                    WorldObstacle("${id}_w", x, y + 24f, 24f, 244f, ObstacleKind.WALL),
                    WorldObstacle("${id}_e", x + 416f, y + 24f, 24f, 244f, ObstacleKind.WALL),
                    WorldObstacle("${id}_p1", x + 110f, y + 320f, 64f, 34f, ObstacleKind.FUEL_PUMP),
                    WorldObstacle("${id}_p2", x + 265f, y + 320f, 64f, 34f, ObstacleKind.FUEL_PUMP)
                )
            )
            buildings.add(BuildingZone("b_$id", x, y, 440f, 268f, 0xFF423D36, name))
            decors.add(FloorDecorRect(x + 24f, y + 24f, 392f, 368f, 0xFF36383B, 0xFF26282B))
            val items = mutableListOf(
                slot(ItemId.FUEL, 4), slot(ItemId.CANNED_FOOD, 2),
                slot(ItemId.WATER_BOTTLE, 2), slot(ItemId.BATTERY, 2), slot(ItemId.EMPTY_BOTTLE, 2)
            )
            if (hasQuestBattery) items.add(0, slot(ItemId.QUEST_BATTERY, 1))
            containers.add(LootContainer(id = crateId, x = x + 220f, y = y + 145f, kind = ContainerKind.CRATE, items = items))
        }

        addGasStation("gas_main", "Заправка (Юг)", 1620f, 4080f, "loot_gas", hasQuestBattery = true)
        addGasStation("gas_north", "АЗС Северная", 4240f, 640f, "loot_gas_north", hasQuestBattery = false)
        addGasStation("gas_east", "АЗС Восточная", 5520f, 4080f, "loot_gas_east", hasQuestBattery = false)

        // 9. 4 заброшенных гаража
        val garageSpots = listOf(
            Triple("gar_1", "Гараж #1", 1590f to 2040f),
            Triple("gar_2", "Гараж #2", 2800f to 4120f),
            Triple("gar_3", "Гараж #3", 4760f to 1980f),
            Triple("gar_4", "Гараж #4", 6080f to 3380f)
        )
        for ((gid, gname, pos) in garageSpots) {
            val (gx, gy) = pos
            obstacles.addAll(
                listOf(
                    WorldObstacle("${gid}_n", gx, gy, 300f, 22f, ObstacleKind.WALL),
                    WorldObstacle("${gid}_w", gx, gy + 22f, 22f, 198f, ObstacleKind.WALL),
                    WorldObstacle("${gid}_e", gx + 278f, gy + 22f, 22f, 198f, ObstacleKind.WALL)
                )
            )
            buildings.add(BuildingZone("b_$gid", gx, gy, 300f, 220f, 0xFF36393D, gname))
            decors.add(FloorDecorRect(gx + 22f, gy + 22f, 256f, 198f, 0xFF2B2E30, 0xFF1F2224))
            containers.add(
                LootContainer(
                    id = "loot_$gid", x = gx + 150f, y = gy + 108f, kind = ContainerKind.CRATE,
                    items = if (gid == "gar_1") {
                        mutableListOf(slot(ItemId.CROWBAR, 1), slot(ItemId.BACKPACK_TRAVEL, 1), slot(ItemId.SCRAP_METAL, 5), slot(ItemId.FUEL, 2), slot(ItemId.REPAIR_KIT, 1))
                    } else {
                        mutableListOf(slot(ItemId.SCRAP_METAL, 5), slot(ItemId.FUEL, 2), slot(ItemId.REPAIR_KIT, 1), slot(ItemId.HELMET_MOTO, 1))
                    }
                )
            )
        }

        // 10. Промзона и Склад (4230..5090, 4090..4630) — "loot_wh_1"
        val whX = 4230f
        val whY = 4090f
        val whW = 860f
        val whH = 540f
        obstacles.addAll(
            listOf(
                WorldObstacle("wh_n1", whX, whY, 320f, 26f, ObstacleKind.WALL),
                WorldObstacle("wh_n2", whX + 480f, whY, whW - 480f, 26f, ObstacleKind.WALL),
                WorldObstacle("wh_w", whX, whY + 26f, 26f, whH - 52f, ObstacleKind.WALL),
                WorldObstacle("wh_e", whX + whW - 26f, whY + 26f, 26f, whH - 52f, ObstacleKind.WALL),
                WorldObstacle("wh_s", whX, whY + whH - 26f, whW, 26f, ObstacleKind.WALL)
            )
        )
        buildings.add(BuildingZone("b_warehouse", whX, whY, whW, whH, 0xFF353B40, "Промсклад"))
        decors.add(FloorDecorRect(whX + 26f, whY + 26f, whW - 52f, whH - 52f, 0xFF2E3133, 0x669E8A44))
        containers.add(
            LootContainer(
                id = "loot_wh_1",
                x = whX + 430f,
                y = whY + 270f,
                kind = ContainerKind.CRATE,
                items = mutableListOf(
                    slot(ItemId.AXE, 1), slot(ItemId.SCRAP_METAL, 6), slot(ItemId.WOOD, 6),
                    slot(ItemId.REPAIR_KIT, 2), slot(ItemId.BARRICADE_KIT, 2), slot(ItemId.FUEL, 2)
                )
            )
        )

        // 11. 2 Военных КПП (КПП #1 с "loot_mil_1" на (5810, 3020) и КПП «Восток»)
        val milX = 5530f
        val milY = 2780f
        obstacles.addAll(
            listOf(
                WorldObstacle("mil_sb1", milX, milY, 190f, 28f, ObstacleKind.SANDBAG),
                WorldObstacle("mil_sb2", milX + 350f, milY, 210f, 28f, ObstacleKind.SANDBAG),
                WorldObstacle("mil_sb3", milX, milY + 452f, 200f, 28f, ObstacleKind.SANDBAG),
                WorldObstacle("mil_sb4", milX + 360f, milY + 452f, 200f, 28f, ObstacleKind.SANDBAG),
                WorldObstacle("mil_bunker_w", milX + 115f, milY + 120f, 24f, 210f, ObstacleKind.WALL),
                WorldObstacle("mil_bunker_n", milX + 115f, milY + 120f, 330f, 24f, ObstacleKind.WALL),
                WorldObstacle("mil_bunker_e", milX + 421f, milY + 120f, 24f, 140f, ObstacleKind.WALL)
            )
        )
        buildings.add(BuildingZone("b_bunker", milX + 115f, milY + 120f, 330f, 210f, 0xFF394035, "Военный КПП #1"))
        decors.add(FloorDecorRect(milX, milY, 560f, 480f, 0xFF333830, 0xFF232721))
        containers.add(
            LootContainer(
                id = "loot_mil_1",
                x = 5810f,
                y = 3020f,
                kind = ContainerKind.MILITARY_CRATE,
                items = mutableListOf(
                    slot(ItemId.QUEST_ENCRYPTOR, 1), slot(ItemId.RIFLE, 1), slot(ItemId.AMMO_556, 36),
                    slot(ItemId.MILITARY_ARMOR, 1), slot(ItemId.HELMET_MILITARY, 1),
                    slot(ItemId.BACKPACK_MILITARY, 1), slot(ItemId.MEDKIT, 1)
                )
            )
        )

        val mil2X = 5500f
        val mil2Y = 1440f
        obstacles.addAll(
            listOf(
                WorldObstacle("mil2_sb1", mil2X, mil2Y, 180f, 28f, ObstacleKind.SANDBAG),
                WorldObstacle("mil2_sb2", mil2X + 320f, mil2Y, 180f, 28f, ObstacleKind.SANDBAG),
                WorldObstacle("mil2_w", mil2X + 100f, mil2Y + 96f, 24f, 190f, ObstacleKind.WALL),
                WorldObstacle("mil2_n", mil2X + 100f, mil2Y + 96f, 290f, 24f, ObstacleKind.WALL),
                WorldObstacle("mil2_e", mil2X + 366f, mil2Y + 96f, 24f, 130f, ObstacleKind.WALL)
            )
        )
        buildings.add(BuildingZone("b_kpp_east", mil2X + 100f, mil2Y + 96f, 290f, 190f, 0xFF394035, "КПП «Восток»"))
        decors.add(FloorDecorRect(mil2X, mil2Y, 500f, 400f, 0xFF333830, 0xFF232721))
        containers.add(
            LootContainer(
                id = "loot_mil_2", x = mil2X + 245f, y = mil2Y + 190f, kind = ContainerKind.MILITARY_CRATE,
                items = mutableListOf(slot(ItemId.SNIPER, 1), slot(ItemId.AMMO_556, 36), slot(ItemId.MEDKIT, 2), slot(ItemId.MOLOTOV, 2), slot(ItemId.HELMET_MILITARY, 1))
            )
        )

        // 12. Городской парк с прудом (Центр: 2800..3880, 3200..3730)
        val pkX = 2800f
        val pkY = 3200f
        val pkW = 1080f
        val pkH = 530f
        decors.add(FloorDecorRect(pkX, pkY, pkW, pkH, 0xFF283426, 0xFF3A4A36))
        decors.add(FloorDecorRect(pkX + pkW * 0.46f, pkY + 16f, 82f, pkH - 32f, 0xFF424542, null))
        decors.add(FloorDecorRect(pkX + 16f, pkY + pkH * 0.46f, pkW - 32f, 76f, 0xFF424542, null))
        obstacles.add(WorldObstacle("park_fountain", pkX + pkW * 0.46f + 12f, pkY + pkH * 0.46f + 10f, 58f, 58f, ObstacleKind.ROCK))
        obstacles.add(WorldObstacle("park_pond", pkX + 700f, pkY + 60f, 290f, 180f, ObstacleKind.POND))
        obstacles.add(WorldObstacle("park_fn1", pkX, pkY, 440f, 16f, ObstacleKind.FENCE))
        obstacles.add(WorldObstacle("park_fn2", pkX + 600f, pkY, pkW - 600f, 16f, ObstacleKind.FENCE))
        obstacles.add(WorldObstacle("park_fs1", pkX, pkY + pkH - 16f, 440f, 16f, ObstacleKind.FENCE))
        obstacles.add(WorldObstacle("park_fs2", pkX + 600f, pkY + pkH - 16f, pkW - 600f, 16f, ObstacleKind.FENCE))
        obstacles.add(WorldObstacle("park_b1", pkX + 380f, pkY + 205f, 68f, 24f, ObstacleKind.BENCH))
        obstacles.add(WorldObstacle("park_b2", pkX + 620f, pkY + 320f, 68f, 24f, ObstacleKind.BENCH))
        obstacles.add(WorldObstacle("park_b3", pkX + 260f, pkY + 320f, 68f, 24f, ObstacleKind.BENCH))

        // Городские мусорные баки, ящики и дворовая застройка для живой плотности
        val urbanProps = listOf(
            WorldObstacle("urb_bin1", 1555f, 1345f, 34f, 24f, ObstacleKind.FURNITURE),
            WorldObstacle("urb_bin2", 2435f, 2365f, 34f, 24f, ObstacleKind.FURNITURE),
            WorldObstacle("urb_bin3", 2755f, 2700f, 36f, 24f, ObstacleKind.FURNITURE),
            WorldObstacle("urb_bin4", 3860f, 2365f, 36f, 24f, ObstacleKind.FURNITURE),
            WorldObstacle("urb_bin5", 4185f, 2700f, 36f, 24f, ObstacleKind.FURNITURE),
            WorldObstacle("urb_bin6", 5155f, 3330f, 36f, 24f, ObstacleKind.FURNITURE),
            WorldObstacle("urb_bin7", 5455f, 2690f, 36f, 24f, ObstacleKind.FURNITURE),
            WorldObstacle("urb_bin8", 1255f, 2690f, 36f, 24f, ObstacleKind.FURNITURE),
            WorldObstacle("urb_bench1", 1740f, 2365f, 68f, 24f, ObstacleKind.BENCH),
            WorldObstacle("urb_bench2", 3420f, 2365f, 68f, 24f, ObstacleKind.BENCH),
            WorldObstacle("urb_bench3", 4560f, 2695f, 68f, 24f, ObstacleKind.BENCH),
            WorldObstacle("urb_fence1", 1580f, 3530f, 320f, 14f, ObstacleKind.FENCE),
            WorldObstacle("urb_fence2", 2040f, 3530f, 320f, 14f, ObstacleKind.FENCE),
            WorldObstacle("urb_fence3", 4220f, 1700f, 260f, 14f, ObstacleKind.FENCE),
            WorldObstacle("urb_fence4", 5520f, 2300f, 360f, 14f, ObstacleKind.FENCE)
        )
        obstacles.addAll(urbanProps)

        // 13. Подземный бункер выживших (Вход 2930, 2850 -> Интерьер layer = -1)
        val bunkerX = 2930f
        val bunkerY = 2850f
        obstacles.add(WorldObstacle("bk_surf_w", bunkerX - 95f, bunkerY - 95f, 20f, 170f, ObstacleKind.SANDBAG, 0))
        obstacles.add(WorldObstacle("bk_surf_n", bunkerX - 95f, bunkerY - 95f, 190f, 20f, ObstacleKind.SANDBAG, 0))
        obstacles.add(WorldObstacle("bk_surf_e", bunkerX + 75f, bunkerY - 95f, 20f, 170f, ObstacleKind.SANDBAG, 0))

        val bkLeft = bunkerX - 300f
        val bkTop = bunkerY - 240f
        val bkW = 620f
        val bkH = 500f
        obstacles.add(WorldObstacle("bk_n", bkLeft, bkTop, bkW, 28f, ObstacleKind.WALL, -1))
        obstacles.add(WorldObstacle("bk_s", bkLeft, bkTop + bkH - 28f, bkW, 28f, ObstacleKind.WALL, -1))
        obstacles.add(WorldObstacle("bk_w", bkLeft, bkTop + 28f, 28f, bkH - 56f, ObstacleKind.WALL, -1))
        obstacles.add(WorldObstacle("bk_e", bkLeft + bkW - 28f, bkTop + 28f, 28f, bkH - 56f, ObstacleKind.WALL, -1))
        obstacles.add(WorldObstacle("bk_counter", bunkerX + 60f, bunkerY - 120f, 140f, 34f, ObstacleKind.FURNITURE, -1))
        obstacles.add(WorldObstacle("bk_gen", bunkerX - 240f, bunkerY + 100f, 74f, 54f, ObstacleKind.FUEL_PUMP, -1))

        decors.add(FloorDecorRect(bkLeft + 28f, bkTop + 28f, bkW - 56f, bkH - 56f, 0xFF282D30, 0xFF4C5559, -1))
        decors.add(FloorDecorRect(bunkerX + 40f, bunkerY - 180f, 200f, 140f, 0xFF303833, 0xFFE8922D, -1))

        portals.add(StairPortal("bunker_in", bunkerX, bunkerY, 0, -1, bunkerX, bunkerY + 62f, "Войти в Бункер", isBunkerHatch = true))
        portals.add(StairPortal("bunker_out", bunkerX, bunkerY, -1, 0, bunkerX, bunkerY + 68f, "Выйти наружу", isBunkerHatch = true))

        // 14. Радиовышка и вертолётная площадка (Северо-Восток: 6360, 820)
        val towerX = 6360f
        val towerY = 820f
        val helipadX = 6560f
        val helipadY = 920f
        obstacles.addAll(
            listOf(
                WorldObstacle("tw_f1", 6160f, 620f, 560f, 18f, ObstacleKind.TOWER_FENCE),
                WorldObstacle("tw_f2", 6160f, 638f, 18f, 420f, ObstacleKind.TOWER_FENCE),
                WorldObstacle("tw_f3", 6702f, 638f, 18f, 420f, ObstacleKind.TOWER_FENCE),
                WorldObstacle("tw_f4", 6160f, 1058f, 180f, 18f, ObstacleKind.TOWER_FENCE),
                WorldObstacle("tw_f5", 6480f, 1058f, 240f, 18f, ObstacleKind.TOWER_FENCE)
            )
        )

        // 15. Лесные локации по периметру (4 охотничьих домика и 3 палаточных лагеря)
        addHouse(
            id = "cabin_nw", name = "Охотничья хижина (СЗ)",
            x = 340f, y = 420f, w = 360f, h = 260f,
            roofColor = 0xFF4A3728, floorColor = 0xFF3E3024, rugColor = 0xFF593E30,
            lootItems = mutableListOf(slot(ItemId.SHOTGUN, 1), slot(ItemId.AMMO_12G, 10), slot(ItemId.RAW_MEAT, 3), slot(ItemId.HAT_BEANIE, 1))
        )
        addHouse(
            id = "cabin_nc", name = "Лесничий дом (Север)",
            x = 2960f, y = 180f, w = 380f, h = 260f,
            roofColor = 0xFF443628, floorColor = 0xFF3A2E22, rugColor = 0xFF4A573B,
            lootItems = mutableListOf(slot(ItemId.AXE, 1), slot(ItemId.WOOD, 8), slot(ItemId.CANNED_FOOD, 2), slot(ItemId.BANDAGE, 3))
        )
        addHouse(
            id = "cabin_sw", name = "Зимовка охотника (ЮЗ)",
            x = 360f, y = 4720f, w = 370f, h = 270f,
            roofColor = 0xFF4C3A2C, floorColor = 0xFF3E3126, rugColor = 0xFF5E3F39,
            lootItems = mutableListOf(slot(ItemId.RIFLE, 1), slot(ItemId.AMMO_556, 20), slot(ItemId.BERRIES, 5), slot(ItemId.BODY_ARMOR, 1))
        )
        addHouse(
            id = "cabin_se", name = "Заимка в чаще (ЮВ)",
            x = 6420f, y = 4700f, w = 380f, h = 270f,
            roofColor = 0xFF43372A, floorColor = 0xFF392E23, rugColor = 0xFF435449,
            lootItems = mutableListOf(slot(ItemId.BACKPACK_TACTICAL, 1), slot(ItemId.MEDKIT, 2), slot(ItemId.MOLOTOV, 2), slot(ItemId.FUEL, 2))
        )

        val tentCampSpots = listOf(
            Triple("camp_forest_w", 380f, 3440f),
            Triple("camp_forest_n", 4880f, 290f),
            Triple("camp_forest_e", 6740f, 2520f)
        )
        for ((cid, tx, ty) in tentCampSpots) {
            decors.add(FloorDecorRect(tx - 130f, ty - 100f, 260f, 200f, 0xFF3B362C, 0xFF28241E))
            containers.add(
                LootContainer(
                    id = "loot_$cid", x = tx + 58f, y = ty - 30f, kind = ContainerKind.CRATE,
                    items = mutableListOf(slot(ItemId.CANNED_FOOD, 2), slot(ItemId.WATER_BOTTLE, 2), slot(ItemId.BANDAGE, 2), slot(ItemId.HAT_BEANIE, 1))
                )
            )
        }

        // 16. 16 брошенных остовов автомобилей на дорогах города (~160×80 px)
        obstacles.addAll(
            listOf(
                WorldObstacle("car_1", 1740f, 2465f, 164f, 78f, ObstacleKind.CAR),
                WorldObstacle("car_2", 1365f, 1980f, 78f, 164f, ObstacleKind.CAR),
                WorldObstacle("car_3", 2960f, 2560f, 168f, 80f, ObstacleKind.CAR),
                WorldObstacle("car_4", 2580f, 3380f, 78f, 164f, ObstacleKind.CAR),
                WorldObstacle("car_5", 3420f, 2465f, 164f, 78f, ObstacleKind.CAR),
                WorldObstacle("car_6", 4460f, 2565f, 168f, 80f, ObstacleKind.CAR),
                WorldObstacle("car_7", 3995f, 1680f, 78f, 164f, ObstacleKind.CAR),
                WorldObstacle("car_8", 2980f, 1110f, 164f, 78f, ObstacleKind.CAR),
                WorldObstacle("car_9", 3995f, 3140f, 78f, 164f, ObstacleKind.CAR),
                WorldObstacle("car_10", 3420f, 3830f, 166f, 80f, ObstacleKind.CAR),
                WorldObstacle("car_11", 5280f, 1860f, 78f, 164f, ObstacleKind.CAR),
                WorldObstacle("car_12", 5620f, 2465f, 164f, 78f, ObstacleKind.CAR),
                WorldObstacle("car_13", 5280f, 3260f, 78f, 164f, ObstacleKind.CAR),
                WorldObstacle("car_14", 4940f, 1110f, 166f, 78f, ObstacleKind.CAR),
                WorldObstacle("car_15", 1780f, 3830f, 164f, 78f, ObstacleKind.CAR),
                WorldObstacle("car_16", 5740f, 810f, 164f, 78f, ObstacleKind.CAR)
            )
        )

        // 17. Защищённые зоны для лесной и городской растительности
        fun isClearOfRoadsAndStructures(px: Float, py: Float, pad: Float): Boolean {
            for (r in roads) {
                if (px in (r.x - pad)..(r.x + r.width + pad) && py in (r.y - pad)..(r.y + r.height + pad)) return false
            }
            for (b in buildings) {
                if (px in (b.x - pad - 36f)..(b.x + b.width + pad + 36f) && py in (b.y - pad - 36f)..(b.y + b.height + pad + 36f)) return false
            }
            if (hypot(px - 760f, py - 2650f) < 340f) return false
            if (hypot(px - helicopterWreckX, py - helicopterWreckY) < 250f) return false
            if (hypot(px - bunkerX, py - bunkerY) < 230f) return false
            if (hypot(px - towerX, py - towerY) < 420f) return false
            if (px in (pkX + 620f)..(pkX + 1040f) && py in (pkY + 20f)..(pkY + 280f)) return false
            for (d in decors) {
                if (d.layer == 0 && d.colorHex == 0xFF473A2C) {
                    if (px in (d.x - 36f)..(d.x + d.width + 36f) && py in (d.y - 36f)..(d.y + d.height + 36f)) return false
                }
            }
            return true
        }

        // Деревья и кусты в городском парке
        val parkTrees = listOf(
            pkX + 110f to pkY + 110f, pkX + 260f to pkY + 95f, pkX + 410f to pkY + 120f,
            pkX + 120f to pkY + 410f, pkX + 340f to pkY + 430f, pkX + 680f to pkY + 410f,
            pkX + 940f to pkY + 390f, pkX + 860f to pkY + 460f
        )
        parkTrees.forEachIndexed { idx, (tx, ty) ->
            val kind = if (idx % 3 == 0) ObstacleKind.TREE_BIRCH else ObstacleKind.TREE_PINE
            obstacles.add(WorldObstacle("park_tree_$idx", tx, ty, 58f, 58f, kind))
        }

        // Густой лесной пояс (~500 px по периметру, ~260 деревьев, брёвна, валуны, кусты)
        val forestRnd = Random(20260417L)
        var treeId = 0
        var logId = 0
        var rockId = 0
        var bushCount = 0
        var berryCount = 0
        var attempts = 0
        while (treeId < 260 && attempts < 3600) {
            attempts++
            val tx = 140f + forestRnd.nextFloat() * (GameBalance.WORLD_WIDTH - 280f)
            val ty = 140f + forestRnd.nextFloat() * (GameBalance.WORLD_HEIGHT - 280f)
            val inCityCore = tx in 660f..6460f && ty in 560f..4680f
            if (inCityCore && forestRnd.nextFloat() < 0.86f) continue
            if (!isClearOfRoadsAndStructures(tx, ty, 82f)) continue

            val roll = forestRnd.nextFloat()
            val kind = when {
                roll < 0.64f -> ObstacleKind.TREE_PINE
                roll < 0.90f -> ObstacleKind.TREE_BIRCH
                else -> ObstacleKind.TREE
            }
            obstacles.add(WorldObstacle("ftree_${treeId++}", tx, ty, 60f, 60f, kind))

            if (logId < 28 && forestRnd.nextFloat() < 0.11f) {
                val horiz = forestRnd.nextBoolean()
                obstacles.add(
                    WorldObstacle(
                        "flog_${logId++}", tx + 74f, ty + 20f,
                        if (horiz) 88f else 26f, if (horiz) 26f else 88f, ObstacleKind.FALLEN_LOG
                    )
                )
            }
            if (rockId < 26 && forestRnd.nextFloat() < 0.10f) {
                obstacles.add(WorldObstacle("frock_${rockId++}", tx - 68f, ty + 40f, 68f, 54f, ObstacleKind.ROCK))
            }
            if (bushCount < 38 && forestRnd.nextFloat() < 0.14f) {
                stealthBushes.add(StealthBush(tx + 46f, ty + 54f, 40f))
                bushCount++
            }
            if (berryCount < 18 && forestRnd.nextFloat() < 0.08f) {
                containers.add(
                    LootContainer(
                        id = "loot_berry_${berryCount++}", x = tx + 54f, y = ty - 38f,
                        kind = ContainerKind.BERRY_BUSH,
                        items = mutableListOf(slot(ItemId.BERRIES, 3 + forestRnd.nextInt(3)), slot(ItemId.WOOD, 3))
                    )
                )
            }
        }

        stealthBushes.addAll(
            listOf(
                StealthBush(pkX + 200f, pkY + 180f, 42f),
                StealthBush(pkX + 410f, pkY + 380f, 42f),
                StealthBush(pkX + 780f, pkY + 360f, 42f),
                StealthBush(1080f, 2320f, 40f),
                StealthBush(2780f, 2760f, 40f),
                StealthBush(6050f, 1140f, 42f)
            )
        )

        // Дополнительный лут (багажники, трупы, военные ящики)
        containers.addAll(
            listOf(
                LootContainer(
                    id = "loot_car_1", x = 1820f, y = 2570f, kind = ContainerKind.CAR_TRUNK,
                    items = mutableListOf(slot(ItemId.FUEL, 2), slot(ItemId.RAGS, 3), slot(ItemId.AMMO_9MM, 14), slot(ItemId.EMPTY_BOTTLE, 2)),
                    linkedCarId = "car_1"
                ),
                LootContainer(
                    id = "loot_corpse_1", x = 1230f, y = 2690f, kind = ContainerKind.CORPSE,
                    items = mutableListOf(slot(ItemId.SHOTGUN, 1), slot(ItemId.AMMO_12G, 12), slot(ItemId.BACKPACK_TACTICAL, 1), slot(ItemId.BANDAGE, 2))
                ),
                LootContainer(
                    id = "loot_car_3", x = 3040f, y = 2665f, kind = ContainerKind.CAR_TRUNK,
                    items = mutableListOf(slot(ItemId.REPAIR_KIT, 1), slot(ItemId.BATTERY, 2), slot(ItemId.WATER_BOTTLE, 1), slot(ItemId.SCRAP_METAL, 3)),
                    linkedCarId = "car_3"
                ),
                LootContainer(
                    id = "loot_forest_1", x = pkX + 210f, y = pkY + 310f, kind = ContainerKind.BERRY_BUSH,
                    items = mutableListOf(slot(ItemId.BERRIES, 4), slot(ItemId.WOOD, 4))
                ),
                LootContainer(
                    id = "loot_forest_2", x = pkX + 860f, y = pkY + 320f, kind = ContainerKind.BERRY_BUSH,
                    items = mutableListOf(slot(ItemId.BERRIES, 4), slot(ItemId.WOOD, 5))
                ),
                LootContainer(
                    id = "loot_east_supply", x = 5940f, y = 2540f, kind = ContainerKind.MILITARY_CRATE,
                    items = mutableListOf(slot(ItemId.KATANA, 1), slot(ItemId.AMMO_556, 30), slot(ItemId.MEDKIT, 2), slot(ItemId.MOLOTOV, 2), slot(ItemId.FUEL, 2))
                )
            )
        )

        val defaultStructures = mutableListOf(
            BaseStructure("home_campfire", 810f, 2700f, StructureKind.CAMPFIRE),
            BaseStructure(
                id = "home_stash", x = 700f, y = 2590f, kind = StructureKind.STORAGE_CRATE,
                storedItems = mutableListOf(slot(ItemId.WOOD, 5), slot(ItemId.RAGS, 3), slot(ItemId.CANNED_FOOD, 1))
            ),
            BaseStructure(
                id = "bunker_stash", x = bunkerX - 200f, y = bunkerY - 120f, kind = StructureKind.STORAGE_CRATE,
                storedItems = mutableListOf(slot(ItemId.AMMO_9MM, 18), slot(ItemId.MEDKIT, 1), slot(ItemId.WATER_BOTTLE, 2)),
                layer = -1
            )
        )
        for ((cid, tx, ty) in tentCampSpots) {
            defaultStructures.add(BaseStructure("cf_$cid", tx, ty, StructureKind.CAMPFIRE))
        }

        barrels.addAll(
            listOf(
                ExplosiveBarrel("barrel_gas_1", 1740f, 4410f),
                ExplosiveBarrel("barrel_gas_2", 1910f, 4390f),
                ExplosiveBarrel("barrel_wh_1", whX + 240f, whY + 190f),
                ExplosiveBarrel("barrel_wh_2", whX + 610f, whY + 340f),
                ExplosiveBarrel("barrel_mil_1", milX + 490f, milY + 260f),
                ExplosiveBarrel("barrel_east_1", mil2X + 450f, mil2Y + 320f)
            )
        )

        val carAlarms = obstacles.filter { it.kind == ObstacleKind.CAR }.mapIndexed { idx, car ->
            CarAlarmState(
                obstacleId = car.id,
                x = car.x + car.width / 2f,
                y = car.y + car.height / 2f,
                canTrigger = idx % 4 == 0
            )
        }

        // 18. 6 управляемых автомобилей (парковка на свободных участках дорог)
        val defaultVehicles = listOf(
            DrivableVehicle(
                id = "veh_sedan_1", name = "Седан выжившего", vehicleType = VehicleType.SEDAN,
                x = 1120f, y = 2550f, angle = 0f, hp = 240f, fuel = 74f, bodyColorHex = 0xFF476359
            ),
            DrivableVehicle(
                id = "veh_pickup_2", name = "Пикап АЗС", vehicleType = VehicleType.PICKUP,
                x = 2240f, y = 3905f, angle = 0f, hp = 300f, fuel = 52f, bodyColorHex = 0xFF704235
            ),
            DrivableVehicle(
                id = "veh_amb_3", name = "Скорая помощь", vehicleType = VehicleType.AMBULANCE,
                x = 2060f, y = 1185f, angle = 0f, hp = 320f, fuel = 58f, bodyColorHex = 0xFFD9DED8
            ),
            DrivableVehicle(
                id = "veh_suv_4", name = "Школьный внедорожник", vehicleType = VehicleType.SUV,
                x = 3560f, y = 1185f, angle = 3.14f, hp = 290f, fuel = 60f, bodyColorHex = 0xFF3E4E5E
            ),
            DrivableVehicle(
                id = "veh_police_5", name = "Полицейский перехватчик", vehicleType = VehicleType.POLICE,
                x = 5680f, y = 2550f, angle = 0f, hp = 270f, fuel = 65f, bodyColorHex = 0xFF283442
            ),
            DrivableVehicle(
                id = "veh_van_6", name = "Грузовой фургон", vehicleType = VehicleType.VAN,
                x = 4680f, y = 3905f, angle = 0f, hp = 310f, fuel = 54f, bodyColorHex = 0xFF5D615B
            )
        )

        // 19. Живые NPC
        val defaultNpcs = listOf(
            NpcEntity(
                id = "npc_trader_max", kind = NpcKind.TRADER_MAX, name = "Торговец Макс",
                x = bunkerX + 120f, y = bunkerY - 145f, layer = -1, hp = 500f, maxHp = 500f,
                facingAngle = 1.57f, helped = true
            ),
            NpcEntity(
                id = "npc_bunker_guard", kind = NpcKind.ALLY_SURVIVOR, name = "Страж Громов",
                x = bunkerX - 120f, y = bunkerY + 20f, layer = -1, hp = 180f, maxHp = 180f,
                facingAngle = 0f, helped = true, weaponItem = ItemId.RIFLE
            ),
            NpcEntity(
                id = "npc_ally_park", kind = NpcKind.ALLY_SURVIVOR, name = "Елена (Выжившая)",
                x = pkX + 490f, y = pkY + 240f, layer = 0, hp = 140f, maxHp = 140f, weaponItem = ItemId.CROSSBOW
            ),
            NpcEntity(
                id = "npc_mechanic_viktor", kind = NpcKind.ALLY_SURVIVOR, name = "Механик Виктор",
                x = 1545f, y = 2280f, layer = 0, hp = 150f, maxHp = 150f, weaponItem = ItemId.SHOTGUN
            ),
            NpcEntity(
                id = "npc_ally_clinic", kind = NpcKind.ALLY_SURVIVOR, name = "Док Маркус",
                x = hspX + 340f, y = hspY + 620f, layer = 0, hp = 140f, maxHp = 140f, weaponItem = ItemId.PISTOL
            ),
            NpcEntity(
                id = "npc_ally_east", kind = NpcKind.ALLY_SURVIVOR, name = "Сержант Волков",
                x = mallX - 140f, y = mallY + 310f, layer = 0, hp = 160f, maxHp = 160f, weaponItem = ItemId.SMG
            ),
            NpcEntity(id = "npc_mar_wh1", kind = NpcKind.MARAUDER, name = "Мародёр", x = whX + 260f, y = whY + 130f, layer = 0, hp = 95f, maxHp = 95f, weaponItem = ItemId.PISTOL),
            NpcEntity(id = "npc_mar_wh2", kind = NpcKind.MARAUDER, name = "Мародёр", x = whX + 580f, y = whY + 370f, layer = 0, hp = 95f, maxHp = 95f, weaponItem = ItemId.PISTOL),
            NpcEntity(id = "npc_mar_mil1", kind = NpcKind.MARAUDER, name = "Бандит КПП", x = milX + 160f, y = milY + 95f, layer = 0, hp = 115f, maxHp = 115f, weaponItem = ItemId.PISTOL),
            NpcEntity(id = "npc_mar_mil2", kind = NpcKind.MARAUDER, name = "Бандит КПП", x = milX + 460f, y = milY + 370f, layer = 0, hp = 115f, maxHp = 115f, weaponItem = ItemId.PISTOL),
            NpcEntity(id = "npc_mar_east1", kind = NpcKind.MARAUDER, name = "Рейдер", x = mil2X + 240f, y = mil2Y + 310f, layer = 0, hp = 120f, maxHp = 120f, weaponItem = ItemId.RIFLE)
        )

        // 20. Живая фауна по городу и лесам
        val pigeonSpots = listOf(
            1240f to 2480f, 1275f to 2515f, 1290f to 2460f,
            1980f to 3070f, 2020f to 3095f,
            pkX + 510f to pkY + 260f, pkX + 550f to pkY + 285f, pkX + 485f to pkY + 305f,
            mallX + 440f to mallY + 670f, mallX + 480f to mallY + 690f,
            schX + 490f to schY + 690f, schX + 540f to schY + 710f
        )
        for ((wx, wy) in pigeonSpots) wildlife.add(Triple(wx, wy, WildlifeKind.PIGEON))

        val crowSpots = listOf(
            1160f to 2810f, 1220f to 2670f,
            hspX + 860f to hspY + 260f, hspX - 40f to hspY + 220f,
            whX + 900f to whY + 220f, milX - 50f to milY + 200f,
            520f to 740f, 3140f to 520f, 6520f to 4620f, 6080f to 1040f
        )
        for ((wx, wy) in crowSpots) wildlife.add(Triple(wx, wy, WildlifeKind.CROW))

        val dogSpots = listOf(
            1620f to 2690f, 2240f to 3120f, 3020f to 2370f,
            4560f to 2680f, 4720f to 3980f, 5760f to 2380f
        )
        for ((wx, wy) in dogSpots) wildlife.add(Triple(wx, wy, WildlifeKind.DOG))

        val catSpots = listOf(
            1780f to 960f, 2220f to 3540f, 3360f to 2360f,
            4480f to 1710f, 6160f to 1760f, 6220f to 4410f
        )
        for ((wx, wy) in catSpots) wildlife.add(Triple(wx, wy, WildlifeKind.CAT))

        val deerAndSquirrelSpots = listOf(
            Triple(360f, 1200f, WildlifeKind.DEER), Triple(380f, 2100f, WildlifeKind.DEER),
            Triple(420f, 4100f, WildlifeKind.DEER), Triple(2200f, 340f, WildlifeKind.DEER),
            Triple(4300f, 320f, WildlifeKind.DEER), Triple(6820f, 1900f, WildlifeKind.DEER),
            Triple(6840f, 3800f, WildlifeKind.DEER), Triple(3500f, 5020f, WildlifeKind.DEER),
            Triple(5600f, 4960f, WildlifeKind.DEER), Triple(1600f, 5000f, WildlifeKind.DEER),
            Triple(pkX + 180f, pkY + 190f, WildlifeKind.SQUIRREL),
            Triple(pkX + 760f, pkY + 340f, WildlifeKind.SQUIRREL),
            Triple(540f, 620f, WildlifeKind.SQUIRREL), Triple(3180f, 480f, WildlifeKind.SQUIRREL),
            Triple(580f, 4640f, WildlifeKind.SQUIRREL), Triple(6560f, 4620f, WildlifeKind.SQUIRREL),
            Triple(6760f, 1460f, WildlifeKind.SQUIRREL), Triple(5020f, 480f, WildlifeKind.SQUIRREL)
        )
        wildlife.addAll(deerAndSquirrelSpots)

        // 21. Зомби на каждом перекрёстке, площади и в зданиях (держат >= 650 px от старта 760,2650)
        spawns.addAll(
            listOf(
                // Улицы западного сектора (безопасная дистанция от старта)
                Triple(1425f, 2240f, ZombieArchetype.WALKER to 0),
                Triple(1425f, 3120f, ZombieArchetype.WALKER to 0),
                Triple(1950f, 2550f, ZombieArchetype.RUNNER to 0),
                Triple(2260f, 2600f, ZombieArchetype.WALKER to 0),
                Triple(1820f, 3120f, ZombieArchetype.RUNNER to 0),
                Triple(1860f, 1185f, ZombieArchetype.WALKER to 0),
                // Больница
                Triple(hspX + 260f, hspY + 210f, ZombieArchetype.WALKER to 0),
                Triple(hspX + 620f, hspY + 340f, ZombieArchetype.SCREAMER to 0),
                Triple(hspX + 410f, hspY + 600f, ZombieArchetype.RUNNER to 0),
                Triple(hspX + 580f, hspY + 230f, ZombieArchetype.WALKER to 1),
                // Центр и проспект
                Triple(2625f, 2120f, ZombieArchetype.WALKER to 0),
                Triple(2625f, 3050f, ZombieArchetype.RUNNER to 0),
                Triple(3380f, 2560f, ZombieArchetype.WALKER to 0),
                Triple(3720f, 2540f, ZombieArchetype.RUNNER to 0),
                Triple(3340f, 1185f, ZombieArchetype.WALKER to 0),
                // Городской парк
                Triple(pkX + 340f, pkY + 250f, ZombieArchetype.WALKER to 0),
                Triple(pkX + 520f, pkY + 280f, ZombieArchetype.RUNNER to 0),
                Triple(pkX + 260f, pkY + 380f, ZombieArchetype.WALKER to 0),
                Triple(pkX + 680f, pkY + 380f, ZombieArchetype.BRUTE to 0),
                Triple(pkX + 860f, pkY + 290f, ZombieArchetype.SCREAMER to 0),
                // Бункер и Особняк
                Triple(bunkerX - 180f, bunkerY + 190f, ZombieArchetype.WALKER to 0),
                Triple(bunkerX + 190f, bunkerY + 210f, ZombieArchetype.RUNNER to 0),
                Triple(3520f, 3170f, ZombieArchetype.WALKER to 0),
                // Главная Заправка и Южный проспект
                Triple(1780f, 4440f, ZombieArchetype.WALKER to 0),
                Triple(2020f, 4420f, ZombieArchetype.RUNNER to 0),
                Triple(2060f, 3900f, ZombieArchetype.BRUTE to 0),
                Triple(2940f, 3900f, ZombieArchetype.WALKER to 0),
                Triple(3820f, 3900f, ZombieArchetype.RUNNER to 0),
                // Промсклад и Восточный проспект
                Triple(whX + 320f, whY + 590f, ZombieArchetype.WALKER to 0),
                Triple(whX + 660f, whY + 340f, ZombieArchetype.RUNNER to 0),
                Triple(whX + 740f, whY + 580f, ZombieArchetype.SCREAMER to 0),
                Triple(4660f, 2550f, ZombieArchetype.WALKER to 0),
                Triple(4960f, 2550f, ZombieArchetype.RUNNER to 0),
                // ТРЦ «Горизонт»
                Triple(mallX + 440f, mallY + 320f, ZombieArchetype.WALKER to 0),
                Triple(mallX + 690f, mallY + 380f, ZombieArchetype.RUNNER to 0),
                Triple(mallX + 240f, mallY + 460f, ZombieArchetype.BRUTE to 0),
                Triple(mallX + 460f, mallY + 660f, ZombieArchetype.SCREAMER to 0),
                // Военные КПП
                Triple(milX + 280f, milY + 280f, ZombieArchetype.BRUTE to 0),
                Triple(milX + 580f, milY + 220f, ZombieArchetype.RUNNER to 0),
                Triple(milX + 90f, milY - 90f, ZombieArchetype.SCREAMER to 0),
                Triple(mil2X + 250f, mil2Y + 340f, ZombieArchetype.BRUTE to 0),
                Triple(5325f, 1940f, ZombieArchetype.WALKER to 0),
                // Радиовышка
                Triple(6020f, 855f, ZombieArchetype.RUNNER to 0),
                Triple(6310f, 1130f, ZombieArchetype.WALKER to 0),
                Triple(6540f, 1140f, ZombieArchetype.BRUTE to 0)
            )
        )

        return GeneratedZone(
            obstacles = obstacles,
            buildings = buildings,
            floorDecors = decors,
            roads = roads,
            streetLamps = streetLamps,
            containers = containers,
            defaultStructures = defaultStructures,
            barrels = barrels,
            carAlarms = carAlarms,
            stealthBushes = stealthBushes,
            portals = portals,
            defaultVehicles = defaultVehicles,
            defaultNpcs = defaultNpcs,
            defaultWildlife = wildlife,
            sleepCotX = sleepCotX,
            sleepCotY = sleepCotY,
            helicopterWreckX = helicopterWreckX,
            helicopterWreckY = helicopterWreckY,
            bunkerX = bunkerX,
            bunkerY = bunkerY,
            towerX = towerX,
            towerY = towerY,
            helipadX = helipadX,
            helipadY = helipadY,
            zombieSpawns = spawns
        )
    }

    fun slot(item: ItemId, count: Int) = InventorySlot(
        id = UUID.randomUUID().toString(),
        item = item,
        count = count,
        durability = item.maxDurability,
        magAmmo = item.magSize
    )
}
