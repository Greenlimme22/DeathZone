package com.example.game.data

/**
 * Центральная таблица баланса, предметов, перков и рецептов DeadZone.
 */
object GameBalance {
    // Плотный бесшовный город + лес 7200 x 5400 (каждая улица живая, 30-45 сек езды, бункер и лес)
    const val WORLD_WIDTH = 7200f
    const val WORLD_HEIGHT = 5400f
    const val NAV_CELL_SIZE = 80f
    const val ACTIVE_SIM_RADIUS = 1450f
    const val PLAYER_RADIUS = 18f
    const val PIXELS_PER_METER = 32f

    // Базовые параметры выжившего
    const val MAX_HP = 100f
    const val MAX_STAMINA = 100f
    const val MAX_HUNGER = 100f
    const val MAX_THIRST = 100f
    const val MAX_BATTERY = 100f

    const val WALK_SPEED = 180f
    const val SPRINT_SPEED = 285f
    const val CROUCH_SPEED = 108f
    const val DODGE_SPEED = 495f
    const val DODGE_DURATION = 0.28f
    const val DODGE_STAMINA_COST = 24f
    const val DODGE_COOLDOWN = 0.65f

    // Транспорт
    const val VEHICLE_MAX_SPEED = 560f
    const val VEHICLE_ACCEL = 460f
    const val VEHICLE_DRAG = 2.4f
    const val VEHICLE_TURN_RATE = 3.2f
    const val VEHICLE_FUEL_DRAIN_PER_SEC = 1.15f
    const val VEHICLE_RAM_MIN_SPEED = 125f
    const val VEHICLE_RAM_DAMAGE = 185f

    const val SPRINT_STAMINA_DRAIN = 18f
    const val STAMINA_REGEN_PER_SEC = 19f
    const val HUNGER_DRAIN_PER_SEC = 0.14f
    const val THIRST_DRAIN_PER_SEC = 0.19f
    const val BATTERY_DRAIN_PER_SEC = 0.55f

    const val CRITICAL_NEED_THRESHOLD = 20f
    const val STARVATION_HP_DRAIN = 1.6f
    const val BLEED_HP_DRAIN = 2.2f
    const val INFECTION_MAX_HP_PENALTY_PER_SEC = 0.22f
    const val MIN_INFECTED_MAX_HP = 35f

    // 22 реальные минуты на полные сутки: День ~11м, Сумерки ~3м, Ночь ~5м, Рассвет ~3м
    const val DAY_CYCLE_SECONDS = 1320f
    const val LOOT_SEARCH_SECONDS = 1.45f
    const val TOWER_REPAIR_SECONDS = 3.0f
    const val EVAC_HOLDOUT_SECONDS = 90f
    const val EVAC_BOARDING_SECONDS = 2.0f

    // Радиусы шума
    const val NOISE_CROUCH = 45f
    const val NOISE_WALK = 135f
    const val NOISE_SPRINT = 290f
    const val RAIN_NOISE_MULTIPLIER = 0.58f

    // Опыт на уровень
    fun xpForNextLevel(level: Int): Int = 80 + (level - 1) * 55

    fun maxSlotsForBackpack(level: Int): Int = when (level) {
        1 -> 14
        2 -> 18
        3 -> 22
        else -> 28
    }

    fun maxWeightForBackpack(level: Int): Float = when (level) {
        1 -> 20f
        2 -> 28f
        3 -> 35f
        else -> 48f
    }
}

enum class ArmorTier(val title: String, val damageReduction: Float) {
    NONE("Нет", 0f),
    LIGHT("Лёгкий бронежилет", 0.25f),
    MILITARY("Военный бронежилет", 0.42f)
}

enum class HelmetTier(val title: String, val damageReduction: Float) {
    NONE("Нет", 0f),
    BEANIE("Шапка", 0.04f),
    CAP("Кепка", 0.05f),
    MOTO_HELMET("Мотошлем", 0.16f),
    MILITARY_HELMET("Военная каска", 0.26f)
}

enum class ItemCategory {
    WEAPON_MELEE,
    WEAPON_RANGED,
    THROWABLE,
    AMMO,
    MEDICAL,
    FOOD_WATER,
    RESOURCE,
    STRUCTURE_KIT,
    BACKPACK,
    ARMOR,
    HEADGEAR,
    QUEST
}

enum class ItemId(
    val displayName: String,
    val shortCode: String,
    val category: ItemCategory,
    val weight: Float,
    val maxStack: Int,
    val maxDurability: Int = 0,
    val damage: Float = 0f,
    val range: Float = 0f,
    val fireRateSec: Float = 0.4f,
    val reloadSec: Float = 1.5f,
    val magSize: Int = 0,
    val spreadRad: Float = 0f,
    val noiseRadius: Float = 60f,
    val staminaCost: Float = 0f,
    val pellets: Int = 1,
    val ammoType: ItemId? = null,
    val basePriceCaps: Int = 12
) {
    // Ближний бой
    KNIFE(
        displayName = "Нож выжившего",
        shortCode = "НОЖ",
        category = ItemCategory.WEAPON_MELEE,
        weight = 0.6f,
        maxStack = 1,
        maxDurability = 70,
        damage = 24f,
        range = 64f,
        fireRateSec = 0.34f,
        noiseRadius = 52f,
        staminaCost = 10f,
        basePriceCaps = 24
    ),
    BAT(
        displayName = "Бейсбольная бита",
        shortCode = "БИТА",
        category = ItemCategory.WEAPON_MELEE,
        weight = 1.4f,
        maxStack = 1,
        maxDurability = 50,
        damage = 36f,
        range = 78f,
        fireRateSec = 0.50f,
        noiseRadius = 85f,
        staminaCost = 16f,
        basePriceCaps = 40
    ),
    AXE(
        displayName = "Пожарный топор",
        shortCode = "ТОПОР",
        category = ItemCategory.WEAPON_MELEE,
        weight = 2.2f,
        maxStack = 1,
        maxDurability = 60,
        damage = 55f,
        range = 86f,
        fireRateSec = 0.70f,
        noiseRadius = 110f,
        staminaCost = 24f,
        basePriceCaps = 75
    ),
    CROWBAR(
        displayName = "Монтировка",
        shortCode = "ЛОМ",
        category = ItemCategory.WEAPON_MELEE,
        weight = 1.5f,
        maxStack = 1,
        maxDurability = 95,
        damage = 42f,
        range = 76f,
        fireRateSec = 0.44f,
        noiseRadius = 70f,
        staminaCost = 14f,
        basePriceCaps = 48
    ),
    MACHETE(
        displayName = "Мачете",
        shortCode = "МАЧ",
        category = ItemCategory.WEAPON_MELEE,
        weight = 1.1f,
        maxStack = 1,
        maxDurability = 85,
        damage = 48f,
        range = 82f,
        fireRateSec = 0.40f,
        noiseRadius = 58f,
        staminaCost = 13f,
        basePriceCaps = 68
    ),
    KATANA(
        displayName = "Катана",
        shortCode = "КАТ",
        category = ItemCategory.WEAPON_MELEE,
        weight = 1.3f,
        maxStack = 1,
        maxDurability = 115,
        damage = 68f,
        range = 98f,
        fireRateSec = 0.35f,
        noiseRadius = 42f,
        staminaCost = 15f,
        basePriceCaps = 195
    ),

    // Боеприпасы
    AMMO_9MM("Патроны 9мм", "9MM", ItemCategory.AMMO, 0.03f, 60, basePriceCaps = 3),
    AMMO_12G("Дробь 12к", "12G", ItemCategory.AMMO, 0.06f, 32, basePriceCaps = 6),
    AMMO_556("Патроны 5.56", "5.56", ItemCategory.AMMO, 0.04f, 60, basePriceCaps = 5),
    AMMO_BOLT("Арбалетные болты", "БОЛТ", ItemCategory.AMMO, 0.04f, 30, basePriceCaps = 5),

    // Огнестрельное
    PISTOL(
        displayName = "Пистолет 9мм",
        shortCode = "ПМ-9",
        category = ItemCategory.WEAPON_RANGED,
        weight = 1.2f,
        maxStack = 1,
        maxDurability = 130,
        damage = 34f,
        range = 540f,
        fireRateSec = 0.28f,
        reloadSec = 1.4f,
        magSize = 12,
        spreadRad = 0.055f,
        noiseRadius = 480f,
        ammoType = AMMO_9MM,
        basePriceCaps = 85
    ),
    SHOTGUN(
        displayName = "Дробовик 12к",
        shortCode = "ДРОБ",
        category = ItemCategory.WEAPON_RANGED,
        weight = 3.2f,
        maxStack = 1,
        maxDurability = 100,
        damage = 22f,
        range = 380f,
        fireRateSec = 0.82f,
        reloadSec = 2.2f,
        magSize = 6,
        spreadRad = 0.22f,
        noiseRadius = 780f,
        pellets = 6,
        ammoType = AMMO_12G,
        basePriceCaps = 165
    ),
    RIFLE(
        displayName = "Штурм. винтовка",
        shortCode = "АК-5",
        category = ItemCategory.WEAPON_RANGED,
        weight = 3.5f,
        maxStack = 1,
        maxDurability = 160,
        damage = 44f,
        range = 700f,
        fireRateSec = 0.14f,
        reloadSec = 1.9f,
        magSize = 24,
        spreadRad = 0.075f,
        noiseRadius = 640f,
        ammoType = AMMO_556,
        basePriceCaps = 240
    ),
    SMG(
        displayName = "ПП «Витязь»",
        shortCode = "ПП-9",
        category = ItemCategory.WEAPON_RANGED,
        weight = 2.4f,
        maxStack = 1,
        maxDurability = 150,
        damage = 27f,
        range = 520f,
        fireRateSec = 0.095f,
        reloadSec = 1.6f,
        magSize = 28,
        spreadRad = 0.085f,
        noiseRadius = 430f,
        ammoType = AMMO_9MM,
        basePriceCaps = 155
    ),
    CROSSBOW(
        displayName = "Охотничий арбалет",
        shortCode = "АРБ",
        category = ItemCategory.WEAPON_RANGED,
        weight = 2.6f,
        maxStack = 1,
        maxDurability = 120,
        damage = 82f,
        range = 680f,
        fireRateSec = 0.88f,
        reloadSec = 1.45f,
        magSize = 1,
        spreadRad = 0.015f,
        noiseRadius = 46f,
        ammoType = AMMO_BOLT,
        basePriceCaps = 145
    ),
    SNIPER(
        displayName = "Снайперская винтовка",
        shortCode = "СНП",
        category = ItemCategory.WEAPON_RANGED,
        weight = 4.1f,
        maxStack = 1,
        maxDurability = 115,
        damage = 135f,
        range = 860f,
        fireRateSec = 1.05f,
        reloadSec = 2.25f,
        magSize = 5,
        spreadRad = 0.01f,
        noiseRadius = 740f,
        ammoType = AMMO_556,
        basePriceCaps = 295
    ),

    // Метательное
    MOLOTOV(
        displayName = "Коктейль Молотова",
        shortCode = "МОЛ",
        category = ItemCategory.THROWABLE,
        weight = 0.7f,
        maxStack = 5,
        damage = 30f,
        range = 360f,
        fireRateSec = 0.8f,
        noiseRadius = 350f,
        basePriceCaps = 28
    ),

    // Медицина
    BANDAGE("Бинт", "БИНТ", ItemCategory.MEDICAL, 0.2f, 8, basePriceCaps = 14),
    MEDKIT("Полевая аптечка", "АПТ", ItemCategory.MEDICAL, 0.7f, 4, basePriceCaps = 45),
    ANTIBIOTICS("Антибиотики", "АНТ", ItemCategory.MEDICAL, 0.25f, 6, basePriceCaps = 38),

    // Еда, вода, батарейки
    CANNED_FOOD("Консервы", "ЕДА", ItemCategory.FOOD_WATER, 0.5f, 6, basePriceCaps = 18),
    RAW_MEAT("Сырое мясо", "МЯСО", ItemCategory.FOOD_WATER, 0.4f, 6, basePriceCaps = 10),
    COOKED_MEAT("Жареное мясо", "СТЕЙК", ItemCategory.FOOD_WATER, 0.4f, 6, basePriceCaps = 22),
    BERRIES("Лесные ягоды", "ЯГОД", ItemCategory.FOOD_WATER, 0.2f, 10, basePriceCaps = 6),
    WATER_BOTTLE("Чистая вода", "ВОДА", ItemCategory.FOOD_WATER, 0.5f, 6, basePriceCaps = 16),
    BATTERY("Батарейка", "БАТ", ItemCategory.MEDICAL, 0.15f, 8, basePriceCaps = 18),

    // Ресурсы
    RAGS("Тряпки", "ТРЯП", ItemCategory.RESOURCE, 0.15f, 15, basePriceCaps = 5),
    SCRAP_METAL("Металлолом", "ЛОМ", ItemCategory.RESOURCE, 0.45f, 15, basePriceCaps = 8),
    WOOD("Древесина", "ДРЕВ", ItemCategory.RESOURCE, 0.6f, 15, basePriceCaps = 6),
    FUEL("Топливо", "ТОПЛ", ItemCategory.RESOURCE, 0.6f, 8, basePriceCaps = 26),
    EMPTY_BOTTLE("Пустая бутылка", "БУТ", ItemCategory.RESOURCE, 0.2f, 8, basePriceCaps = 4),

    // Ремкомплект и постройки
    REPAIR_KIT("Ремкомплект", "РЕМ", ItemCategory.MEDICAL, 0.7f, 4, basePriceCaps = 40),
    CAMPFIRE_KIT("Набор: Костёр", "КОСТ", ItemCategory.STRUCTURE_KIT, 1.5f, 3, basePriceCaps = 30),
    BARRICADE_KIT("Набор: Баррикада", "БАРР", ItemCategory.STRUCTURE_KIT, 2.0f, 5, basePriceCaps = 35),
    CRATE_KIT("Набор: Ящик базы", "ЯЩИК", ItemCategory.STRUCTURE_KIT, 1.8f, 3, basePriceCaps = 32),

    // Экипировка (PUBG-Style)
    BACKPACK_TRAVEL("Походный рюкзак (18 сл.)", "РЮК2", ItemCategory.BACKPACK, 0f, 1, basePriceCaps = 65),
    BACKPACK_TACTICAL("Тактический рюкзак (22 сл.)", "РЮК3", ItemCategory.BACKPACK, 0f, 1, basePriceCaps = 115),
    BACKPACK_MILITARY("Военный рюкзак (28 сл.)", "РЮК4", ItemCategory.BACKPACK, 0f, 1, basePriceCaps = 210),
    BODY_ARMOR("Лёгкий бронежилет (-25% урон)", "БРН1", ItemCategory.ARMOR, 0.5f, 1, basePriceCaps = 150),
    MILITARY_ARMOR("Военный бронежилет (-42% урон)", "БРН2", ItemCategory.ARMOR, 0.8f, 1, basePriceCaps = 260),
    HAT_BEANIE("Тёплая шапка", "ШАПК", ItemCategory.HEADGEAR, 0.15f, 1, basePriceCaps = 28),
    HAT_CAP("Тактическая кепка", "КЕПК", ItemCategory.HEADGEAR, 0.15f, 1, basePriceCaps = 34),
    HELMET_MOTO("Мотошлем (-16% урон)", "МОТО", ItemCategory.HEADGEAR, 0.45f, 1, basePriceCaps = 95),
    HELMET_MILITARY("Военная каска (-26% урон)", "КАСК", ItemCategory.HEADGEAR, 0.6f, 1, basePriceCaps = 190),

    // Квестовые детали для починки радиовышки
    QUEST_TRANSMITTER("Плата передатчика", "ПЛАТ", ItemCategory.QUEST, 0.2f, 1, basePriceCaps = 0),
    QUEST_BATTERY("Тяговый аккумулятор", "АККМ", ItemCategory.QUEST, 0.4f, 1, basePriceCaps = 0),
    QUEST_ENCRYPTOR("Военный шифратор", "ШИФР", ItemCategory.QUEST, 0.2f, 1, basePriceCaps = 0)
}

enum class ZombieArchetype(
    val title: String,
    val deathCause: String,
    val maxHp: Float,
    val daySpeed: Float,
    val nightSpeed: Float,
    val damage: Float,
    val radius: Float,
    val visionRange: Float,
    val hearingMultiplier: Float,
    val attackCooldown: Float,
    val xpReward: Int
) {
    WALKER(
        title = "Ходок",
        deathCause = "Растерзан Ходоком",
        maxHp = 75f,
        daySpeed = 62f,
        nightSpeed = 98f,
        damage = 14f,
        radius = 18f,
        visionRange = 240f,
        hearingMultiplier = 1.0f,
        attackCooldown = 1.15f,
        xpReward = 20
    ),
    RUNNER(
        title = "Бегун",
        deathCause = "Растерзан Бегуном",
        maxHp = 50f,
        daySpeed = 148f,
        nightSpeed = 194f,
        damage = 11f,
        radius = 15f,
        visionRange = 280f,
        hearingMultiplier = 1.45f,
        attackCooldown = 0.75f,
        xpReward = 28
    ),
    BRUTE(
        title = "Толстяк",
        deathCause = "Погиб от Танка",
        maxHp = 240f,
        daySpeed = 48f,
        nightSpeed = 74f,
        damage = 28f,
        radius = 27f,
        visionRange = 210f,
        hearingMultiplier = 0.9f,
        attackCooldown = 1.55f,
        xpReward = 65
    ),
    SCREAMER(
        title = "Крикун",
        deathCause = "Растерзан стаей Крикуна",
        maxHp = 55f,
        daySpeed = 78f,
        nightSpeed = 112f,
        damage = 6f,
        radius = 17f,
        visionRange = 310f,
        hearingMultiplier = 1.25f,
        attackCooldown = 3.0f,
        xpReward = 35
    )
}

enum class PerkId(val title: String, val description: String) {
    SILENT_STEP("Тихая поступь", "-30% радиуса шума при ходьбе и беге"),
    QUICK_HANDS("Быстрые руки", "-25% времени перезарядки и обыска"),
    BUTCHER("Мясник", "+25% урона в ближнем бою и -20% траты стамины"),
    SCAVENGER("Мародёр", "+20% шанс доп. патронов и медицины при обыске"),
    HARDENED("Закалённый", "+20 к макс. HP и -20% расхода еды/воды"),
    SHARPSHOOTER("Снайпер", "+20% урона огнестрела и -30% разброс"),
    ATHLETE("Атлет", "+25 к макс. выносливости и +25% регенерации"),
    SHADOW("Тень", "-25% дальность зрения зомби на игрока"),
    HEADHUNTER("Бронебой", "18% шанс критического выстрела (×1.8 урона)"),
    POWER_SAVER("Экономный", "-35% расхода батареи фонарика"),
    FIELD_MEDIC("Полевой медик", "+35% эффективности лечения бинтов и аптечек")
}

data class CraftIngredient(val item: ItemId, val count: Int)

data class CraftRecipe(
    val id: String,
    val output: ItemId,
    val outputCount: Int,
    val ingredients: List<CraftIngredient>,
    val requiresCampfire: Boolean = false
)

object CraftingCatalog {
    val recipes = listOf(
        CraftRecipe(
            id = "bandage",
            output = ItemId.BANDAGE,
            outputCount = 1,
            ingredients = listOf(CraftIngredient(ItemId.RAGS, 2))
        ),
        CraftRecipe(
            id = "molotov",
            output = ItemId.MOLOTOV,
            outputCount = 1,
            ingredients = listOf(
                CraftIngredient(ItemId.EMPTY_BOTTLE, 1),
                CraftIngredient(ItemId.RAGS, 1),
                CraftIngredient(ItemId.FUEL, 1)
            )
        ),
        CraftRecipe(
            id = "repair_kit",
            output = ItemId.REPAIR_KIT,
            outputCount = 1,
            ingredients = listOf(
                CraftIngredient(ItemId.SCRAP_METAL, 2),
                CraftIngredient(ItemId.RAGS, 1)
            )
        ),
        CraftRecipe(
            id = "cooked_meat",
            output = ItemId.COOKED_MEAT,
            outputCount = 1,
            ingredients = listOf(CraftIngredient(ItemId.RAW_MEAT, 1)),
            requiresCampfire = true
        ),
        CraftRecipe(
            id = "campfire",
            output = ItemId.CAMPFIRE_KIT,
            outputCount = 1,
            ingredients = listOf(
                CraftIngredient(ItemId.WOOD, 4),
                CraftIngredient(ItemId.RAGS, 1)
            )
        ),
        CraftRecipe(
            id = "barricade",
            output = ItemId.BARRICADE_KIT,
            outputCount = 1,
            ingredients = listOf(
                CraftIngredient(ItemId.WOOD, 3),
                CraftIngredient(ItemId.SCRAP_METAL, 2)
            )
        ),
        CraftRecipe(
            id = "backpack_travel",
            output = ItemId.BACKPACK_TRAVEL,
            outputCount = 1,
            ingredients = listOf(
                CraftIngredient(ItemId.RAGS, 4),
                CraftIngredient(ItemId.WOOD, 2),
                CraftIngredient(ItemId.SCRAP_METAL, 1)
            )
        ),
        CraftRecipe(
            id = "machete",
            output = ItemId.MACHETE,
            outputCount = 1,
            ingredients = listOf(
                CraftIngredient(ItemId.SCRAP_METAL, 3),
                CraftIngredient(ItemId.RAGS, 2)
            )
        ),
        CraftRecipe(
            id = "ammo_bolt",
            output = ItemId.AMMO_BOLT,
            outputCount = 6,
            ingredients = listOf(
                CraftIngredient(ItemId.WOOD, 2),
                CraftIngredient(ItemId.SCRAP_METAL, 1)
            )
        ),
        CraftRecipe(
            id = "crate",
            output = ItemId.CRATE_KIT,
            outputCount = 1,
            ingredients = listOf(
                CraftIngredient(ItemId.WOOD, 4),
                CraftIngredient(ItemId.SCRAP_METAL, 1)
            )
        )
    )
}
