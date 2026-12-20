package com.example.game.data

import kotlin.math.atan2
import kotlin.math.hypot

enum class ArenaTeam(val title: String) {
    HUMAN("Люди"),
    ZOMBIE("Зомби")
}

enum class ArenaControllerKind {
    LOCAL_PLAYER,
    BOT_AI,
    REMOTE_NETWORK // Резерв под будущий онлайн-мультиплеер с реальными игроками
}

enum class ArenaMatchPhase {
    ROULETTE_INTRO,
    ACTIVE,
    FINISHED
}

enum class ArenaCoverKind {
    LAB_WALL,
    AMBULANCE,
    SANDBAGS,
    BIO_CONTAINER
}

data class ArenaCover(
    val id: String,
    val x: Float,
    val y: Float,
    val width: Float,
    val height: Float,
    val kind: ArenaCoverKind
)

enum class ArenaPickupKind(val title: String) {
    ANTIDOTE_BOOST("Усиленная вакцина"),
    MUTAGEN_RAGE("Мутаген ярости")
}

data class ArenaPickup(
    val id: String,
    val x: Float,
    val y: Float,
    val kind: ArenaPickupKind,
    var active: Boolean = true,
    var respawnTimer: Float = 0f
)

/**
 * Единый контракт намерений участника за кадр:
 * его одинаково формируют локальный TwinStick-ввод, BotController и будущий сетевой транспорт.
 */
data class ArenaIntent(
    val moveX: Float = 0f,
    val moveY: Float = 0f,
    val aimAngle: Float = 0f,
    val triggerPrimary: Boolean = false,
    val triggerSpecial: Boolean = false
)

data class ArenaParticipant(
    val id: String,
    val displayName: String,
    val isLocalPlayer: Boolean,
    val controllerKind: ArenaControllerKind,
    var team: ArenaTeam,
    val startingTeam: ArenaTeam,
    val appearance: CharacterAppearance,
    val zombieArchetype: ZombieArchetype,
    var x: Float,
    var y: Float,
    var aimAngle: Float = 0f,
    var facingLeft: Boolean = false,
    var walkPhase: Float = 0f,
    var isMoving: Boolean = false,
    var formIntegrity: Float = 100f,
    var immunityTimer: Float = 0f,
    var primaryCooldown: Float = 0f,
    var specialCooldown: Float = 0f,
    var boostTimer: Float = 0f,
    var dashTimer: Float = 0f,
    var dashDirX: Float = 0f,
    var dashDirY: Float = 0f,
    var hitFlashTimer: Float = 0f,
    var attackVisualTimer: Float = 0f,
    var recoilOffset: Float = 0f,
    var conversionsDone: Int = 0,
    var timesConverted: Int = 0,
    var aiDecisionTimer: Float = 0f,
    var aiStrafeSign: Float = 1f,
    var aiTargetX: Float = x,
    var aiTargetY: Float = y
) {
    fun distTo(ox: Float, oy: Float): Float = hypot(x - ox, y - oy)
    fun angleTo(ox: Float, oy: Float): Float = atan2(oy - y, ox - x)
}

class ArenaDart {
    var active: Boolean = false
    var x: Float = 0f
    var y: Float = 0f
    var vx: Float = 0f
    var vy: Float = 0f
    var shooterId: String = ""
    var power: Float = 38f
    var life: Float = 0f
    var isBoosted: Boolean = false
}

class ArenaParticle {
    var active: Boolean = false
    var x: Float = 0f
    var y: Float = 0f
    var vx: Float = 0f
    var vy: Float = 0f
    var radius: Float = 3f
    var life: Float = 0f
    var maxLife: Float = 0.4f
    var colorHex: Long = 0xFF3FA7D6
}

class ArenaFloatingText {
    var active: Boolean = false
    var x: Float = 0f
    var y: Float = 0f
    var text: String = ""
    var colorHex: Long = 0xFFFFFFFF
    var life: Float = 0f
    var maxLife: Float = 0.9f
}

data class ArenaParticipantSummary(
    val id: String,
    val displayName: String,
    val isLocalPlayer: Boolean,
    val currentTeam: ArenaTeam,
    val startingTeam: ArenaTeam,
    val formIntegrity: Float,
    val conversionsDone: Int,
    val timesConverted: Int
)

data class ArenaRadarDot(
    val xNorm: Float,
    val yNorm: Float,
    val team: ArenaTeam,
    val isLocalPlayer: Boolean
)

data class ArenaPickupRadarDot(
    val xNorm: Float,
    val yNorm: Float,
    val kind: ArenaPickupKind
)

data class ArenaHudSnapshot(
    val phase: ArenaMatchPhase = ArenaMatchPhase.ROULETTE_INTRO,
    val introRemainingSec: Float = 0f,
    val remainingTimeSec: Float = 180f,
    val totalTimeSec: Float = 180f,
    val humanCount: Int = 5,
    val zombieCount: Int = 5,
    val localTeam: ArenaTeam = ArenaTeam.HUMAN,
    val localIntegrity: Float = 100f,
    val localImmunityTimer: Float = 0f,
    val localSpecialCooldown: Float = 0f,
    val localSpecialMaxCooldown: Float = 5f,
    val localBoostTimer: Float = 0f,
    val localConversionsDone: Int = 0,
    val localTimesConverted: Int = 0,
    val eventBanner: String? = null,
    val winnerTeam: ArenaTeam? = null,
    val finishReason: String = "",
    val mvpName: String = "",
    val mvpConversions: Int = 0,
    val scoreboard: List<ArenaParticipantSummary> = emptyList(),
    val radarDots: List<ArenaRadarDot> = emptyList(),
    val pickupDots: List<ArenaPickupRadarDot> = emptyList()
)
