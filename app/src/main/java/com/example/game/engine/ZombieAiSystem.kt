package com.example.game.engine

import com.example.game.data.*
import kotlin.math.*
import kotlin.random.Random

/**
 * Система ИИ зомби:
 * - Навигация по 64px NavGrid Flow Field (пересчёт раз в 0.35с) + контекстный обход углов
 * - 4 архетипа (Ходок, Бегун, Толстяк с ядовитым взрывом, Крикун с тревожной волной)
 * - Кровавая ночь (Blood Moon) каждые 3 суток
 * - Волны обороны у Радиовышки
 */
class ZombieAiSystem(
    private val navGrid: NavGrid,
    private val spatialGrid: SpatialObstacleGrid? = null
) {
    private val steerVec = Vec2()
    private val posVec = Vec2()

    fun updateZombies(
        dt: Float,
        zombiePool: ObjectPool<ZombieEntity>,
        survivor: SurvivorState,
        obstacles: List<WorldObstacle>,
        structures: List<BaseStructure>,
        carAlarms: List<CarAlarmState>,
        isNight: Boolean,
        isBloodMoon: Boolean,
        isFog: Boolean,
        isInStealthBush: Boolean,
        hasShadowPerk: Boolean,
        towerState: RadioTowerState,
        activeVehicle: DrivableVehicle? = null,
        onDamagePlayer: (damage: Float, source: ZombieArchetype) -> Unit,
        onZombieDamaged: (z: ZombieEntity, dmg: Float, angle: Float, showText: Boolean) -> Unit,
        onScreamerShriek: (x: Float, y: Float) -> Unit,
        onDodgedText: (x: Float, y: Float) -> Unit,
        onZombieAggro: (ZombieArchetype) -> Unit = {}
    ) {
        if (survivor.currentLayer == 0) {
            navGrid.updateFlowFieldIfNeeded(dt, survivor.x, survivor.y)
        }

        val fogFactor = if (isFog) 0.62f else 1f
        val shadowFactor = if (hasShadowPerk) 0.75f else 1f
        val bushFactor = if (isInStealthBush) 0.48f else 1f
        val activeAlarm = carAlarms.firstOrNull { it.triggered && it.timer > 0f }

        zombiePool.forEachActive { z ->
            val distToPlayer = hypot(survivor.x - z.x, survivor.y - z.y)

            // Кровожадная охота во время Кровавой ночи или обороны вышки (только если игрок не в подземном бункере)
            val forcedHordeHunt = (survivor.currentLayer >= 0 && z.layer == survivor.currentLayer) && (
                isBloodMoon ||
                    towerState.phase == TowerPhase.DEFENSE_HOLDOUT ||
                    towerState.phase == TowerPhase.HELICOPTER_ARRIVING ||
                    towerState.phase == TowerPhase.LANDED_BOARDING
                )

            // Culling симуляции зомби за пределами ~1650 px для стабильных 60 FPS в огромном мире
            if (distToPlayer > GameBalance.ACTIVE_SIM_RADIUS && !forcedHordeHunt) {
                return@forEachActive
            }

            if (z.hitFlashTimer > 0f) z.hitFlashTimer -= dt
            if (z.attackTimer > 0f) z.attackTimer -= dt
            if (z.shriekCooldown > 0f) z.shriekCooldown -= dt

            if (abs(z.knockbackVx) > 2f || abs(z.knockbackVy) > 2f) {
                posVec.set(z.x + z.knockbackVx * dt, z.y + z.knockbackVy * dt)
                Pathfinding.resolveCircleVsObstacles(posVec, z.archetype.radius, obstacles, structures, z.layer, spatialGrid)
                z.x = posVec.x
                z.y = posVec.y
                val kbDecay = exp(-12f * dt)
                z.knockbackVx *= kbDecay
                z.knockbackVy *= kbDecay
            } else {
                z.knockbackVx = 0f
                z.knockbackVy = 0f
            }

            val sameLayer = z.layer == survivor.currentLayer && survivor.currentLayer >= 0
            val drivingCar = if (sameLayer && z.layer == 0) activeVehicle else null
            val targetDist = if (drivingCar != null) {
                Pathfinding.distanceToVehicleHull(
                    z.x, z.y, drivingCar.x, drivingCar.y, drivingCar.angle,
                    drivingCar.vehicleType.lengthPx, drivingCar.vehicleType.widthPx
                )
            } else {
                distToPlayer
            }
            val attackReach = if (drivingCar != null) z.archetype.radius + 18f else z.archetype.radius + GameBalance.PLAYER_RADIUS + 14f
            val attackBreakDist = if (drivingCar != null) z.archetype.radius + 26f else z.archetype.radius + GameBalance.PLAYER_RADIUS + 20f

            val baseVisRange = z.archetype.visionRange * fogFactor * shadowFactor * bushFactor *
                (if (isNight) 1.15f else 1.0f) * (if (survivor.isCrouching) 0.65f else 1.0f)
            val visRange = if (drivingCar != null && (drivingCar.headlightsOn || abs(drivingCar.speed) > 15f)) {
                max(baseVisRange, 360f * fogFactor)
            } else {
                baseVisRange
            }

            val seesPlayer = sameLayer && distToPlayer <= visRange &&
                Pathfinding.hasLineOfSight(z.x, z.y, survivor.x, survivor.y, obstacles, z.layer, spatialGrid)

            val heardPlayer = sameLayer && distToPlayer <= survivor.currentNoiseRadius * z.archetype.hearingMultiplier

            val prevAiState = z.aiState
            when {
                seesPlayer -> {
                    z.targetX = survivor.x
                    z.targetY = survivor.y
                    if (z.archetype == ZombieArchetype.SCREAMER && z.shriekCooldown <= 0f) {
                        z.aiState = ZombieAiState.SHRIEK
                        z.shriekCooldown = 9f
                        z.stateTimer = 0.6f
                        onScreamerShriek(z.x, z.y)
                        alertZombiesNear(zombiePool, z.x, z.y, survivor.x, survivor.y, 720f, z.layer)
                    } else if (targetDist <= attackReach) {
                        z.aiState = ZombieAiState.ATTACK
                    } else {
                        z.aiState = ZombieAiState.CHASE
                    }
                }

                z.layer == 0 && activeAlarm != null && hypot(activeAlarm.x - z.x, activeAlarm.y - z.y) <= 820f -> {
                    z.aiState = ZombieAiState.INVESTIGATE
                    z.targetX = activeAlarm.x
                    z.targetY = activeAlarm.y
                }

                forcedHordeHunt && z.aiState != ZombieAiState.ATTACK -> {
                    z.aiState = ZombieAiState.CHASE
                    z.targetX = survivor.x
                    z.targetY = survivor.y
                }

                heardPlayer && z.aiState != ZombieAiState.CHASE -> {
                    z.aiState = ZombieAiState.INVESTIGATE
                    z.targetX = survivor.x
                    z.targetY = survivor.y
                }
            }

            if ((prevAiState == ZombieAiState.IDLE || prevAiState == ZombieAiState.INVESTIGATE) &&
                (z.aiState == ZombieAiState.CHASE || z.aiState == ZombieAiState.ATTACK) &&
                sameLayer && distToPlayer <= 720f
            ) {
                onZombieAggro(z.archetype)
            }

            if (!sameLayer && (z.aiState == ZombieAiState.ATTACK || z.aiState == ZombieAiState.CHASE)) {
                z.aiState = ZombieAiState.IDLE
            }

            when (z.aiState) {
                ZombieAiState.SHRIEK -> {
                    z.stateTimer -= dt
                    if (z.stateTimer <= 0f) z.aiState = ZombieAiState.CHASE
                }

                ZombieAiState.ATTACK -> {
                    if (!sameLayer || targetDist > attackBreakDist) {
                        z.aiState = if (sameLayer) ZombieAiState.CHASE else ZombieAiState.IDLE
                    } else {
                        z.facingAngle = atan2(survivor.y - z.y, survivor.x - z.x)
                        if (z.attackTimer <= 0f && z.archetype != ZombieArchetype.SCREAMER) {
                            z.attackTimer = z.archetype.attackCooldown
                            if (!survivor.isDodging || drivingCar != null) {
                                onDamagePlayer(z.archetype.damage, z.archetype)
                            } else {
                                onDodgedText(survivor.x, survivor.y - 24f)
                            }
                        }
                    }
                }

                ZombieAiState.CHASE, ZombieAiState.INVESTIGATE -> {
                    val speed = (if (isNight) z.archetype.nightSpeed else z.archetype.daySpeed) *
                        (if (isBloodMoon) 1.12f else 1.0f)

                    val targetingPlayer = sameLayer && hypot(z.targetX - survivor.x, z.targetY - survivor.y) < 90f
                    val useFlow = z.layer == 0 && targetingPlayer &&
                        !Pathfinding.hasLineOfSight(z.x, z.y, survivor.x, survivor.y, obstacles, z.layer, spatialGrid) &&
                        navGrid.sampleDirection(z.x, z.y, steerVec)

                    if (!useFlow) {
                        Pathfinding.steerAroundObstacles(
                            z.x, z.y, z.archetype.radius, z.targetX, z.targetY, obstacles, steerVec, z.layer, spatialGrid
                        )
                    }

                    z.facingAngle = atan2(steerVec.y, steerVec.x)
                    z.walkPhase += speed * dt * 0.08f
                    posVec.set(z.x + steerVec.x * speed * dt, z.y + steerVec.y * speed * dt)

                    val hitBarricade = structures.firstOrNull {
                        it.layer == z.layer && it.hp > 0f && it.kind == StructureKind.BARRICADE &&
                            hypot(it.x - posVec.x, it.y - posVec.y) < z.archetype.radius + 32f
                    }
                    if (hitBarricade != null && z.attackTimer <= 0f) {
                        z.attackTimer = z.archetype.attackCooldown
                        val dmg = if (z.archetype == ZombieArchetype.BRUTE) 65f else 20f
                        hitBarricade.hp = (hitBarricade.hp - dmg).coerceAtLeast(0f)
                        onZombieDamaged(z, 12f, z.facingAngle + PI.toFloat(), false)
                    }

                    Pathfinding.resolveCircleVsObstacles(posVec, z.archetype.radius, obstacles, structures, z.layer, spatialGrid)
                    if (drivingCar != null) {
                        Pathfinding.pushOutFromVehicleHull(
                            posVec, z.archetype.radius + 1f,
                            drivingCar.x, drivingCar.y, drivingCar.angle,
                            drivingCar.vehicleType.lengthPx, drivingCar.vehicleType.widthPx
                        )
                        val newHullDist = Pathfinding.distanceToVehicleHull(
                            posVec.x, posVec.y,
                            drivingCar.x, drivingCar.y, drivingCar.angle,
                            drivingCar.vehicleType.lengthPx, drivingCar.vehicleType.widthPx
                        )
                        if (newHullDist <= attackReach && z.archetype != ZombieArchetype.SCREAMER) {
                            z.aiState = ZombieAiState.ATTACK
                        }
                    }
                    z.x = posVec.x
                    z.y = posVec.y

                    if (z.aiState == ZombieAiState.INVESTIGATE && hypot(z.targetX - z.x, z.targetY - z.y) < 36f) {
                        z.aiState = ZombieAiState.IDLE
                    }
                }

                ZombieAiState.IDLE -> {
                    z.wanderTimer -= dt
                    if (z.wanderTimer <= 0f) {
                        z.wanderTimer = Random.nextFloat() * 3.5f + 2f
                        z.wanderAngle = Random.nextFloat() * 6.28f
                    }
                    val speed = z.archetype.daySpeed * 0.25f
                    z.walkPhase += speed * dt * 0.08f
                    posVec.set(
                        z.x + cos(z.wanderAngle) * speed * dt,
                        z.y + sin(z.wanderAngle) * speed * dt
                    )
                    Pathfinding.resolveCircleVsObstacles(posVec, z.archetype.radius, obstacles, structures, z.layer, spatialGrid)
                    z.x = posVec.x
                    z.y = posVec.y
                    z.facingAngle = z.wanderAngle
                }
            }
        }
    }

    fun alertZombiesNear(
        zombiePool: ObjectPool<ZombieEntity>,
        originX: Float,
        originY: Float,
        targetX: Float,
        targetY: Float,
        radius: Float,
        layer: Int = 0
    ) {
        zombiePool.forEachActive { z ->
            if (z.layer == layer && hypot(z.x - originX, z.y - originY) <= radius) {
                z.aiState = ZombieAiState.CHASE
                z.targetX = targetX
                z.targetY = targetY
            }
        }
    }

    fun isBackstabAngle(playerX: Float, playerY: Float, z: ZombieEntity): Boolean {
        // Вектор от зомби к игроку должен быть противоположен взгляду зомби (в секторе ±45° сзади)
        val angleZombieToPlayer = atan2(playerY - z.y, playerX - z.x)
        var diff = angleZombieToPlayer - (z.facingAngle + PI.toFloat())
        while (diff > PI) diff -= (2f * PI.toFloat())
        while (diff < -PI) diff += (2f * PI.toFloat())
        return abs(diff) <= (PI.toFloat() / 4f) // 90-градусный сектор за спиной
    }
}
