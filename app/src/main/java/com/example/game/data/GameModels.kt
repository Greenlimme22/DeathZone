package com.example.game.data

import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

data class Vec2(var x: Float = 0f, var y: Float = 0f) {
    fun set(nx: Float, ny: Float) {
        x = nx
        y = ny
    }

    fun distTo(ox: Float, oy: Float): Float = hypot(x - ox, y - oy)

    fun angleTo(ox: Float, oy: Float): Float = atan2(oy - y, ox - x)

    companion object {
        fun fromAngle(angle: Float, length: Float = 1f): Vec2 =
            Vec2(cos(angle) * length, sin(angle) * length)
    }
}

enum class ScreenState {
    MAIN_MENU,
    CHARACTER_CREATOR,
    PLAYING,
    ARENA_5V5,
    GAME_OVER,
    VICTORY,
    LEADERBOARD
}

data class InventorySlot(
    val id: String,
    val item: ItemId,
    val count: Int,
    val durability: Int = item.maxDurability,
    val magAmmo: Int = item.magSize
)

enum class WeatherType(val title: String) {
    CLEAR("Ясно"),
    RAIN("Дождь"),
    FOG("Туман")
}

enum class DayPhase(val title: String) {
    DAY("День"),
    DUSK("Сумерки"),
    NIGHT("Ночь"),
    DAWN("Рассвет")
}

data class RunStats(
    var daysSurvived: Int = 1,
    var zombiesKilled: Int = 0,
    var distanceMeters: Float = 0f,
    var containersLooted: Int = 0,
    var itemsCrafted: Int = 0,
    var causeOfDeath: String = "Выжил"
)

data class LeaderboardEntry(
    val id: String,
    val dateText: String,
    val daysSurvived: Int,
    val zombiesKilled: Int,
    val distanceMeters: Float,
    val containersLooted: Int,
    val itemsCrafted: Int,
    val causeOfDeath: String,
    val evacuated: Boolean
)

enum class SurvivorGender(val title: String, val subtitle: String) {
    BOY("Парень", "Куртка, такт. брюки, короткая стрижка"),
    GIRL("Девушка", "Парка с капюшоном, собранные волосы")
}

enum class HairStyle(val title: String) {
    SHORT("Короткая"),
    BUZZ("Ёжик"),
    MOHAWK("Ирокез"),
    BOB("Каре"),
    PONYTAIL("Хвост")
}

enum class BeardStyle(val title: String) {
    NONE("Нет"),
    STUBBLE("Щетина"),
    BEARD("Борода"),
    MUSTACHE("Усы")
}

object AppearancePalette {
    val skinToneHex = longArrayOf(0xFFE8BFA2L, 0xFFC99874L, 0xFFA67856L, 0xFF6E4730L)
    val hairColorHex = longArrayOf(0xFF1B1E20L, 0xFF4A2E20L, 0xFFD4AC5BL, 0xFFA84A28L, 0xFF7D858AL)
    val eyeColorHex = longArrayOf(0xFF3E271EL, 0xFF3A7CA5L, 0xFF3E7A48L, 0xFF6B777DL)
    val jacketColorHex = longArrayOf(0xFF4C6E5BL, 0xFF262B2EL, 0xFF345270L, 0xFF6E353EL, 0xFF8C7754L)
}

data class CharacterAppearance(
    val gender: SurvivorGender = SurvivorGender.BOY,
    val skinToneIndex: Int = 1,
    val hairStyle: HairStyle = HairStyle.SHORT,
    val hairColorIndex: Int = 0,
    val beardStyle: BeardStyle = BeardStyle.NONE,
    val eyeColorIndex: Int = 0,
    val jacketColorIndex: Int = 0
)

data class SurvivorState(
    var x: Float = 720f,
    var y: Float = 2650f,
    var aimAngle: Float = 0f,
    var facingLeft: Boolean = false,
    var walkPhase: Float = 0f,
    var isMoving: Boolean = false,
    var recoilOffset: Float = 0f,
    var muzzleFlashTimer: Float = 0f,
    var hp: Float = GameBalance.MAX_HP,
    var maxHpCap: Float = GameBalance.MAX_HP,
    var bonusMaxHp: Float = 0f,
    var hasArmor: Boolean = false,
    var armorTier: ArmorTier = ArmorTier.NONE,
    var helmetTier: HelmetTier = HelmetTier.NONE,
    var equippedArmorItem: ItemId? = null,
    var equippedHelmetItem: ItemId? = null,
    var equippedBackpackItem: ItemId? = null,
    var gender: SurvivorGender = SurvivorGender.BOY,
    var appearance: CharacterAppearance = CharacterAppearance(),
    var stamina: Float = GameBalance.MAX_STAMINA,
    var hunger: Float = 90f,
    var thirst: Float = 88f,
    var battery: Float = 95f,
    var isBleeding: Boolean = false,
    var isInfected: Boolean = false,
    var isExhausted: Boolean = false,
    var isCrouching: Boolean = false,
    var isFlashlightOn: Boolean = true,
    var isDodging: Boolean = false,
    var dodgeTimer: Float = 0f,
    var dodgeCooldown: Float = 0f,
    var dodgeDirX: Float = 1f,
    var dodgeDirY: Float = 0f,
    var attackCooldown: Float = 0f,
    var reloadTimer: Float = 0f,
    var isReloading: Boolean = false,
    var currentNoiseRadius: Float = 0f,
    var backpackLevel: Int = 1,
    var activeQuickSlot: Int = 0,
    var kills: Int = 0,
    var level: Int = 1,
    var xp: Int = 0,
    var meleeSwingVisualTimer: Float = 0f,
    var hitFlashTimer: Float = 0f,
    var currentLayer: Int = 0, // 0 = город/лес/1 этаж, 1 = 2 этаж, -1 = Подземный бункер
    var caps: Int = 55,
    var drivingVehicleId: String? = null
)

enum class ZombieAiState {
    IDLE,
    INVESTIGATE,
    CHASE,
    ATTACK,
    SHRIEK
}

class ZombieEntity {
    var active: Boolean = false
    var id: Int = 0
    var archetype: ZombieArchetype = ZombieArchetype.WALKER
    var x: Float = 0f
    var y: Float = 0f
    var layer: Int = 0
    var facingAngle: Float = 0f
    var walkPhase: Float = 0f
    var hp: Float = 0f
    var maxHp: Float = 0f
    var aiState: ZombieAiState = ZombieAiState.IDLE
    var targetX: Float = 0f
    var targetY: Float = 0f
    var attackTimer: Float = 0f
    var shriekCooldown: Float = 0f
    var wanderTimer: Float = 0f
    var wanderAngle: Float = 0f
    var hitFlashTimer: Float = 0f
    var stateTimer: Float = 0f
    var knockbackVx: Float = 0f
    var knockbackVy: Float = 0f
}

class BulletEntity {
    var active: Boolean = false
    var x: Float = 0f
    var y: Float = 0f
    var prevX: Float = 0f
    var prevY: Float = 0f
    var vx: Float = 0f
    var vy: Float = 0f
    var damage: Float = 0f
    var distanceTraveled: Float = 0f
    var maxRange: Float = 400f
    var isMolotov: Boolean = false
    var layer: Int = 0
    var fromEnemy: Boolean = false
    var fromAlly: Boolean = false
}

class ShellCasingEntity {
    var active: Boolean = false
    var x: Float = 0f
    var y: Float = 0f
    var vx: Float = 0f
    var vy: Float = 0f
    var angle: Float = 0f
    var life: Float = 0f
}

class ParticleEntity {
    var active: Boolean = false
    var x: Float = 0f
    var y: Float = 0f
    var vx: Float = 0f
    var vy: Float = 0f
    var radius: Float = 3f
    var life: Float = 0f
    var maxLife: Float = 0.5f
    var colorHex: Long = 0xFFD93B3B
}

class FloatingTextEntity {
    var active: Boolean = false
    var x: Float = 0f
    var y: Float = 0f
    var text: String = ""
    var colorHex: Long = 0xFFFFFFFF
    var life: Float = 0f
    var maxLife: Float = 0.8f
}

class BloodDecalEntity {
    var active: Boolean = false
    var x: Float = 0f
    var y: Float = 0f
    var radius: Float = 10f
    var life: Float = 20f
    var maxLife: Float = 20f
    var isBootprint: Boolean = false
    var angle: Float = 0f
    var layer: Int = 0
}

data class FireZone(
    val x: Float,
    val y: Float,
    val radius: Float,
    var life: Float,
    val layer: Int = 0
)

data class PoisonCloud(
    val x: Float,
    val y: Float,
    val radius: Float,
    var life: Float,
    val layer: Int = 0
)

enum class ObstacleKind {
    WALL,
    CAR,
    TREE,
    TREE_PINE,
    TREE_BIRCH,
    FALLEN_LOG,
    ROCK,
    SANDBAG,
    FUEL_PUMP,
    TOWER_FENCE,
    FENCE,
    LAMP_POST,
    POND,
    BENCH,
    FURNITURE
}

data class WorldObstacle(
    val id: String,
    val x: Float,
    val y: Float,
    val width: Float,
    val height: Float,
    val kind: ObstacleKind,
    val layer: Int = 0
)

data class StealthBush(
    val x: Float,
    val y: Float,
    val radius: Float,
    val layer: Int = 0
)

data class ExplosiveBarrel(
    val id: String,
    val x: Float,
    val y: Float,
    val radius: Float = 16f,
    var exploded: Boolean = false,
    val layer: Int = 0
)

data class CarAlarmState(
    val obstacleId: String,
    val x: Float,
    val y: Float,
    val canTrigger: Boolean,
    var triggered: Boolean = false,
    var timer: Float = 0f
)

enum class ContainerKind(val title: String) {
    CRATE("Ящик с припасами"),
    CAR_TRUNK("Багажник авто"),
    MED_CABINET("Аптечный шкаф"),
    CORPSE("Тело выжившего"),
    MILITARY_CRATE("Военный контейнер"),
    AIRDROP("Аирдроп снабжения"),
    BERRY_BUSH("Ягодный куст")
}

data class LootContainer(
    val id: String,
    val x: Float,
    val y: Float,
    val kind: ContainerKind,
    val items: MutableList<InventorySlot>,
    var searched: Boolean = false,
    val linkedCarId: String? = null,
    val layer: Int = 0
)

enum class StructureKind(val title: String, val maxHp: Float) {
    CAMPFIRE("Костёр", 120f),
    BARRICADE("Баррикада с шипами", 180f),
    STORAGE_CRATE("Ящик хранения", 160f)
}

data class BaseStructure(
    val id: String,
    val x: Float,
    val y: Float,
    val kind: StructureKind,
    var hp: Float = kind.maxHp,
    val storedItems: MutableList<InventorySlot> = mutableListOf(),
    val layer: Int = 0
)

data class StairPortal(
    val id: String,
    val x: Float,
    val y: Float,
    val fromLayer: Int,
    val toLayer: Int,
    val destX: Float,
    val destY: Float,
    val label: String,
    val isBunkerHatch: Boolean = false
)

enum class VehicleType(
    val title: String,
    val lengthPx: Float,
    val widthPx: Float,
    val maxHp: Float,
    val maxSpeed: Float
) {
    SEDAN("Седан", 188f, 86f, 240f, 560f),
    PICKUP("Пикап", 198f, 92f, 300f, 520f),
    AMBULANCE("Скорая помощь", 214f, 96f, 320f, 510f),
    SUV("Внедорожник", 194f, 92f, 290f, 540f),
    POLICE("Полиция", 190f, 86f, 270f, 595f),
    VAN("Фургон", 210f, 94f, 310f, 495f)
}

data class DrivableVehicle(
    val id: String,
    val name: String,
    val vehicleType: VehicleType = VehicleType.SEDAN,
    var x: Float,
    var y: Float,
    var angle: Float = 0f,
    var speed: Float = 0f,
    var hp: Float = vehicleType.maxHp,
    val maxHp: Float = vehicleType.maxHp,
    var fuel: Float = 65f,
    val maxFuel: Float = 100f,
    var headlightsOn: Boolean = true,
    val bodyColorHex: Long = 0xFF476359,
    var burnTimerSec: Float = -1f,
    var isDestroyed: Boolean = false
)

enum class WildlifeKind(val speed: Float, val fleeRadius: Float, val isBird: Boolean) {
    PIGEON(speed = 165f, fleeRadius = 155f, isBird = true),
    CROW(speed = 185f, fleeRadius = 175f, isBird = true),
    DOG(speed = 170f, fleeRadius = 210f, isBird = false),
    CAT(speed = 195f, fleeRadius = 185f, isBird = false),
    DEER(speed = 265f, fleeRadius = 260f, isBird = false),
    SQUIRREL(speed = 215f, fleeRadius = 165f, isBird = false)
}

enum class WildlifeAiState {
    IDLE,
    ROAM,
    FLEE,
    FLY_AWAY,
    BARK_ALERT
}

class WildlifeEntity {
    var active: Boolean = false
    var id: String = ""
    var kind: WildlifeKind = WildlifeKind.PIGEON
    var x: Float = 0f
    var y: Float = 0f
    var homeX: Float = 0f
    var homeY: Float = 0f
    var vx: Float = 0f
    var vy: Float = 0f
    var facingAngle: Float = 0f
    var animPhase: Float = 0f
    var altitude: Float = 0f
    var aiState: WildlifeAiState = WildlifeAiState.IDLE
    var stateTimer: Float = 0f
    var barkCooldown: Float = 0f
}

enum class NpcKind {
    TRADER_MAX,
    ALLY_SURVIVOR,
    MARAUDER
}

data class NpcEntity(
    val id: String,
    val kind: NpcKind,
    val name: String,
    var x: Float,
    var y: Float,
    var layer: Int = 0,
    var hp: Float = 120f,
    val maxHp: Float = 120f,
    var facingAngle: Float = 0f,
    var walkPhase: Float = 0f,
    var followTimerSec: Float = 0f,
    var helped: Boolean = false,
    var shootCooldown: Float = 0f,
    var hitFlashTimer: Float = 0f,
    val weaponItem: ItemId = ItemId.PISTOL,
    val homeX: Float = x,
    val homeY: Float = y,
    var patrolAngle: Float = 0f,
    var patrolTimer: Float = 0f,
    var corpseSpawned: Boolean = false,
    var ridingVehicleId: String? = null
)

enum class TraderContractKind {
    DELIVER_MEDKITS,
    CLEAR_SCHOOL_2F,
    KILL_BRUTES,
    KILL_MARAUDERS,
    KILL_ZOMBIES
}

data class TraderContract(
    val id: String,
    val kind: TraderContractKind,
    val title: String,
    val targetCount: Int,
    var currentCount: Int = 0,
    val rewardCaps: Int,
    val rewardItem: ItemId? = null,
    val rewardItemCount: Int = 1
)

data class TraderOffer(
    val item: ItemId,
    val count: Int,
    val priceCaps: Int
)

data class TraderShopSnapshot(
    val caps: Int,
    val activeContract: TraderContract?,
    val completedContracts: Int,
    val buyOffers: List<TraderOffer>,
    val sellableItems: List<InventorySlot>
)

data class FloorDecorRect(
    val x: Float,
    val y: Float,
    val width: Float,
    val height: Float,
    val colorHex: Long,
    val borderColorHex: Long? = null,
    val layer: Int = 0
)

data class StreetLamp(
    val x: Float,
    val y: Float
)

enum class TowerPhase {
    INACTIVE,
    REPAIRING,
    DEFENSE_HOLDOUT,
    HELICOPTER_ARRIVING,
    LANDED_BOARDING,
    EVACUATED
}

data class RadioTowerState(
    val towerX: Float = 6360f,
    val towerY: Float = 820f,
    val helipadX: Float = 6560f,
    val helipadY: Float = 920f,
    var phase: TowerPhase = TowerPhase.INACTIVE,
    var repairProgress: Float = 0f,
    var holdoutRemainingSec: Float = GameBalance.EVAC_HOLDOUT_SECONDS,
    var boardingProgressSec: Float = 0f,
    var heliOffsetY: Float = -520f,
    var heliRotorAngle: Float = 0f,
    var endlessMode: Boolean = false
)

data class AirdropState(
    var active: Boolean = false,
    var x: Float = 0f,
    var y: Float = 0f,
    var containerId: String = ""
)

data class NoiseRadarBlip(
    val angleRad: Float,
    val intensity: Float,
    val colorHex: Long
)

enum class QuestType {
    CLEAR_CLINIC,
    LOOT_GAS_STATION,
    REACH_CHECKPOINT,
    COLLECT_TOWER_PARTS,
    ACTIVATE_AND_EVACUATE
}

data class ActiveQuest(
    val type: QuestType,
    val title: String,
    val targetX: Float,
    val targetY: Float,
    val progressText: String
)

data class QuestEntry(
    val id: String,
    val title: String,
    val description: String,
    val targetName: String,
    val targetX: Float,
    val targetY: Float,
    val isCompleted: Boolean,
    val isPrimary: Boolean = true,
    val progressText: String
)

enum class TutorialStep(val message: String, val highlightTarget: String) {
    MOVE_AND_AIM("Левый стик — движение, правый — авто-прицел и огонь", "sticks"),
    LOOT_CONTAINER("Подойди к ящику и нажми ДЕЙСТВИЕ для обыска", "interact"),
    STEALTH_AND_DODGE("СТЕЛС снижает шум, РЫВОК даёт неуязвимость", "dodge_stealth"),
    OPEN_CRAFT("Открой РЮКЗАК и создай бинт или выбери быстрый слот", "inventory"),
    PREPARE_FOR_NIGHT("Ночью зомби быстрее. Включи СВЕТ или держись у костра", "flashlight"),
    COMPLETED("", "")
}

data class GameSettings(
    val targetFps: Int = 60,
    val highQualityLighting: Boolean = true,
    val musicVolume: Float = 0.55f,
    val sfxVolume: Float = 0.8f,
    val showTutorial: Boolean = true
)

sealed interface ActiveInteraction {
    data class LootTarget(val containerId: String, val title: String) : ActiveInteraction
    data class CampfireTarget(val structureId: String) : ActiveInteraction
    data class StashTarget(val structureId: String) : ActiveInteraction
    data class SleepCotTarget(val x: Float, val y: Float) : ActiveInteraction
    data class RadioTowerTarget(val partsCollected: Int) : ActiveInteraction
    data class StairTarget(val portalId: String, val label: String, val toLayer: Int) : ActiveInteraction
    data class BunkerHatchTarget(val portalId: String, val label: String, val toLayer: Int) : ActiveInteraction
    data class TraderTarget(val npcId: String, val name: String) : ActiveInteraction
    data class NpcTalkTarget(val npcId: String, val name: String) : ActiveInteraction
    data class VehicleTarget(val vehicleId: String, val label: String, val isExiting: Boolean) : ActiveInteraction
    data class RefuelVehicleTarget(val vehicleId: String, val vehicleName: String) : ActiveInteraction
}

enum class EquipSlotKind {
    HEADGEAR,
    ARMOR,
    BACKPACK
}

data class BuildingZone(
    val id: String,
    val x: Float,
    val y: Float,
    val width: Float,
    val height: Float,
    val roofColorHex: Long,
    val name: String,
    val layer: Int = 0,
    val floorColorHex: Long = 0xFF3A352E
)

data class MiniMapPoint(
    val x: Float,
    val y: Float
)

data class MiniMapRect(
    val x: Float,
    val y: Float,
    val width: Float,
    val height: Float
)

enum class MapPoiCategory(val label: String, val colorHex: Long) {
    EVAC("ЭВАКУАЦИЯ", 0xFF6BCB5B),
    BUNKER("БУНКЕР", 0xFF4FC3F7),
    MEDICAL("МЕДИЦИНА", 0xFFE57373),
    LOOT("ЛУТ / ТОРГОВЛЯ", 0xFFE8C547),
    MILITARY("ВОЕННЫЕ", 0xFFFF9800),
    FUEL("ТОПЛИВО", 0xFFFFB74D),
    VEHICLE("ТРАНСПОРТ", 0xFF81C784),
    AIRDROP("АИРДРОП", 0xFF29B6F6)
}

data class MapPoi(
    val id: String,
    val name: String,
    val category: MapPoiCategory,
    val x: Float,
    val y: Float
)

data class NavWaypoint(
    val name: String,
    val x: Float,
    val y: Float,
    val isCustomPin: Boolean = false
)

data class MiniMapSnapshot(
    val playerX: Float = 720f,
    val playerY: Float = 2650f,
    val playerAimAngle: Float = 0f,
    val currentLayer: Int = 0,
    val roads: List<MiniMapRect> = emptyList(),
    val buildings: List<MiniMapRect> = emptyList(),
    val namedBuildings: List<BuildingZone> = emptyList(),
    val campfires: List<MiniMapPoint> = emptyList(),
    val unlootedContainers: List<MiniMapPoint> = emptyList(),
    val vehicles: List<MiniMapPoint> = emptyList(),
    val allies: List<MiniMapPoint> = emptyList(),
    val marauders: List<MiniMapPoint> = emptyList(),
    val bunkerX: Float = 2760f,
    val bunkerY: Float = 2640f,
    val questTargetX: Float = 6360f,
    val questTargetY: Float = 820f,
    val radioTowerX: Float = 6360f,
    val radioTowerY: Float = 820f,
    val helipadX: Float = 6680f,
    val helipadY: Float = 860f,
    val airdropPoint: MiniMapPoint? = null,
    val quickPois: List<MapPoi> = emptyList(),
    val navWaypoint: NavWaypoint? = null,
    val navRoute: List<MiniMapPoint> = emptyList(),
    val navRouteDistanceMeters: Float = 0f,
    val nextTurnAngleRad: Float? = null
)

data class HudSnapshot(
    val dayNumber: Int = 1,
    val timeOfDayNormalized: Float = 0.30f,
    val clockText: String = "07:12",
    val dayPhase: DayPhase = DayPhase.DAY,
    val isBloodMoon: Boolean = false,
    val weather: WeatherType = WeatherType.CLEAR,
    val currentLayer: Int = 0,
    val layerTransitionAlpha: Float = 0f,
    val caps: Int = 55,
    val activeContract: TraderContract? = null,
    val drivingVehicle: DrivableVehicle? = null,
    val passengerNames: List<String> = emptyList(),
    val gender: SurvivorGender = SurvivorGender.BOY,
    val facingLeft: Boolean = false,
    val appearance: CharacterAppearance = CharacterAppearance(),
    val armorTier: ArmorTier = ArmorTier.NONE,
    val helmetTier: HelmetTier = HelmetTier.NONE,
    val equippedArmorItem: ItemId? = null,
    val equippedHelmetItem: ItemId? = null,
    val equippedBackpackItem: ItemId? = null,
    val hp: Float = 100f,
    val maxHpCap: Float = 100f,
    val effectiveMaxHp: Float = 100f,
    val hasArmor: Boolean = false,
    val stamina: Float = 100f,
    val maxStamina: Float = 100f,
    val hunger: Float = 88f,
    val thirst: Float = 85f,
    val battery: Float = 92f,
    val isBleeding: Boolean = false,
    val isInfected: Boolean = false,
    val isExhausted: Boolean = false,
    val isCrouching: Boolean = false,
    val isInStealthBush: Boolean = false,
    val isFlashlightOn: Boolean = true,
    val isReloading: Boolean = false,
    val reloadProgress: Float = 0f,
    val dodgeReady: Boolean = true,
    val noiseRadius: Float = 0f,
    val level: Int = 1,
    val xp: Int = 0,
    val xpForNext: Int = 80,
    val activePerks: List<PerkId> = emptyList(),
    val quickSlots: List<InventorySlot?> = listOf(null, null, null, null),
    val activeQuickSlot: Int = 0,
    val inventory: List<InventorySlot> = emptyList(),
    val backpackLevel: Int = 1,
    val usedWeight: Float = 0f,
    val maxWeight: Float = 20f,
    val maxSlots: Int = 14,
    val questPartsCount: Int = 0,
    val nearbyInteraction: ActiveInteraction? = null,
    val lootProgress: Float = 0f,
    val isNearCampfire: Boolean = false,
    val kills: Int = 0,
    val activeZombiesCount: Int = 0,
    val activeQuest: ActiveQuest? = null,
    val questEntries: List<QuestEntry> = emptyList(),
    val storyChapters: List<StoryChapterInfo> = emptyList(),
    val compassAngleRad: Float = 0f,
    val towerPhase: TowerPhase = TowerPhase.INACTIVE,
    val towerHoldoutSec: Float = 90f,
    val boardingProgress: Float = 0f,
    val radarBlips: List<NoiseRadarBlip> = emptyList(),
    val miniMap: MiniMapSnapshot = MiniMapSnapshot(),
    val tutorialStep: TutorialStep = TutorialStep.COMPLETED,
    val statusBanner: String? = null,
    val musicMotifName: String = "Пепельный реквием",
    val runStats: RunStats = RunStats(),
    val isDead: Boolean = false
)

data class ContainerLootSnapshot(
    val containerId: String,
    val title: String,
    val items: List<InventorySlot>
)

data class StashSnapshot(
    val structureId: String,
    val title: String,
    val storedItems: List<InventorySlot>,
    val inventoryItems: List<InventorySlot>
)


