package com.example.game.engine

import com.example.game.data.*
import kotlin.math.*
import kotlin.random.Random

/**
 * Изолированный движок аркадно-тактического режима «Заражение 5 на 5»:
 * - Компактная симметричная карантинная арена 2000×1500 с укрытиями и припасами
 * - Случайное распределение 5 Людей и 5 Зомби перед боем
 * - Вакцинация и заражение за 2–3 попадания с переходом самого игрока в другую команду
 * - Завершение по таймеру (3 минуты = 180с) или досрочно при счёте 10:0
 */
class ArenaMatchEngine(
    private val soundEngine: SoundEngine,
    private val haptics: HapticController
) {
    companion object {
        const val ARENA_W = 2000f
        const val ARENA_H = 1500f
        const val MATCH_DURATION_SEC = 180f
        const val INTRO_DURATION_SEC = 2.4f
        const val PARTICIPANT_RADIUS = 18f

        private val BOT_CALLSIGNS = listOf(
            "Волк", "Искра", "Док", "Грач", "Вектор",
            "Тень", "Шторм", "Лиса", "Беркут"
        )
    }

    val stateLock = Any()

    val covers: List<ArenaCover> = buildArenaCovers()
    val pickups = mutableListOf<ArenaPickup>()
    val participants = mutableListOf<ArenaParticipant>()
    val dartPool = List(80) { ArenaDart() }
    val particlePool = List(140) { ArenaParticle() }
    val floatingTextPool = List(48) { ArenaFloatingText() }

    var phase: ArenaMatchPhase = ArenaMatchPhase.ROULETTE_INTRO
    var introRemainingSec: Float = INTRO_DURATION_SEC
    var remainingTimeSec: Float = MATCH_DURATION_SEC
    var cameraX: Float = ARENA_W * 0.5f
    var cameraY: Float = ARENA_H * 0.5f
    var screenShake: Float = 0f

    private var eventBanner: String? = null
    private var eventBannerTimer: Float = 0f
    private var winnerTeam: ArenaTeam? = null
    private var finishReason: String = ""

    // Локальный Twin-Stick и кнопочный ввод (для игрока)
    var moveInputX: Float = 0f
    var moveInputY: Float = 0f
    var aimInputX: Float = 0f
    var aimInputY: Float = 0f
    var isFiring: Boolean = false
    var triggerSpecialQueued: Boolean = false

    fun clearInputs() {
        moveInputX = 0f
        moveInputY = 0f
        aimInputX = 0f
        aimInputY = 0f
        isFiring = false
        triggerSpecialQueued = false
    }

    fun startNewMatch(
        playerAppearance: CharacterAppearance = CharacterAppearance(),
        random: Random = Random.Default,
        forcedPlayerTeam: ArenaTeam? = null
    ) {
        synchronized(stateLock) {
            clearInputs()
            participants.clear()
            dartPool.forEach { it.active = false }
            particlePool.forEach { it.active = false }
            floatingTextPool.forEach { it.active = false }

            resetPickups()

            // Перемешиваем 10 слотов: ровно 5 HUMAN и 5 ZOMBIE
            val teams = MutableList(10) { idx -> if (idx < 5) ArenaTeam.HUMAN else ArenaTeam.ZOMBIE }
            teams.shuffle(random)
            if (forcedPlayerTeam != null && teams[0] != forcedPlayerTeam) {
                val swapIdx = teams.indexOfFirst { it == forcedPlayerTeam }
                if (swapIdx >= 0) {
                    val tmp = teams[0]
                    teams[0] = teams[swapIdx]
                    teams[swapIdx] = tmp
                }
            }

            var humanSpawnIdx = 0
            var zombieSpawnIdx = 0
            val botNames = BOT_CALLSIGNS.shuffled(random)
            val archetypes = listOf(
                ZombieArchetype.WALKER,
                ZombieArchetype.RUNNER,
                ZombieArchetype.WALKER,
                ZombieArchetype.BRUTE,
                ZombieArchetype.RUNNER
            )

            for (i in 0 until 10) {
                val isLocal = i == 0
                val team = teams[i]
                val spawn = if (team == ArenaTeam.HUMAN) {
                    val idx = humanSpawnIdx++
                    Pair(185f + (idx % 2) * 85f, 290f + idx * 225f)
                } else {
                    val idx = zombieSpawnIdx++
                    Pair(ARENA_W - 185f - (idx % 2) * 85f, 290f + idx * 225f)
                }

                val gender = if (isLocal) {
                    playerAppearance.gender
                } else if (i % 2 == 0) {
                    SurvivorGender.BOY
                } else {
                    SurvivorGender.GIRL
                }
                val appearance = if (isLocal) {
                    playerAppearance
                } else {
                    CharacterAppearance(
                        gender = gender,
                        skinToneIndex = i % AppearancePalette.skinToneHex.size,
                        hairStyle = HairStyle.entries[i % HairStyle.entries.size],
                        hairColorIndex = (i * 2) % AppearancePalette.hairColorHex.size,
                        beardStyle = if (gender == SurvivorGender.BOY && i % 3 == 0) BeardStyle.STUBBLE else BeardStyle.NONE,
                        eyeColorIndex = i % AppearancePalette.eyeColorHex.size,
                        jacketColorIndex = (i + 1) % AppearancePalette.jacketColorHex.size
                    )
                }

                participants += ArenaParticipant(
                    id = if (isLocal) "local_player" else "bot_$i",
                    displayName = if (isLocal) "Вы" else botNames[i - 1],
                    isLocalPlayer = isLocal,
                    controllerKind = if (isLocal) ArenaControllerKind.LOCAL_PLAYER else ArenaControllerKind.BOT_AI,
                    team = team,
                    startingTeam = team,
                    appearance = appearance,
                    zombieArchetype = archetypes[i % archetypes.size],
                    x = spawn.first,
                    y = spawn.second,
                    aimAngle = if (team == ArenaTeam.HUMAN) 0f else PI.toFloat(),
                    facingLeft = team == ArenaTeam.ZOMBIE
                )
            }

            phase = ArenaMatchPhase.ROULETTE_INTRO
            introRemainingSec = INTRO_DURATION_SEC
            remainingTimeSec = MATCH_DURATION_SEC
            winnerTeam = null
            finishReason = ""
            screenShake = 0f

            val local = localParticipant()
            if (local != null) {
                cameraX = local.x
                cameraY = local.y
                showBanner(
                    if (local.team == ArenaTeam.HUMAN) {
                        "ЖЕРЕБЬЁВКА: ВЫ — ЧЕЛОВЕК! ВАКЦИНИРУЙТЕ ЗОМБИ!"
                    } else {
                        "ЖЕРЕБЬЁВКА: ВЫ — ЗОМБИ! ЗАРАЖАЙТЕ ЛЮДЕЙ!"
                    },
                    2.6f
                )
            }
        }
    }

    private fun resetPickups() {
        pickups.clear()
        pickups += ArenaPickup("p_mid_cure", ARENA_W * 0.5f, ARENA_H * 0.5f - 170f, ArenaPickupKind.ANTIDOTE_BOOST)
        pickups += ArenaPickup("p_mid_rage", ARENA_W * 0.5f, ARENA_H * 0.5f + 170f, ArenaPickupKind.MUTAGEN_RAGE)
        pickups += ArenaPickup("p_top_cure", ARENA_W * 0.34f, 220f, ArenaPickupKind.ANTIDOTE_BOOST)
        pickups += ArenaPickup("p_bot_rage", ARENA_W * 0.66f, ARENA_H - 220f, ArenaPickupKind.MUTAGEN_RAGE)
    }

    private fun buildArenaCovers(): List<ArenaCover> {
        val list = mutableListOf<ArenaCover>()
        val t = 44f
        // Периметр карантинного сектора
        list += ArenaCover("wall_top", 0f, 0f, ARENA_W, t, ArenaCoverKind.LAB_WALL)
        list += ArenaCover("wall_bot", 0f, ARENA_H - t, ARENA_W, t, ArenaCoverKind.LAB_WALL)
        list += ArenaCover("wall_left", 0f, t, t, ARENA_H - t * 2f, ArenaCoverKind.LAB_WALL)
        list += ArenaCover("wall_right", ARENA_W - t, t, t, ARENA_H - t * 2f, ArenaCoverKind.LAB_WALL)

        // Левая и правая линии укрытий (скорые помощи и мешки с песком)
        list += ArenaCover("amb_nw", 460f, 320f, 196f, 84f, ArenaCoverKind.AMBULANCE)
        list += ArenaCover("amb_se", ARENA_W - 656f, ARENA_H - 404f, 196f, 84f, ArenaCoverKind.AMBULANCE)

        list += ArenaCover("sand_sw", 480f, ARENA_H - 420f, 150f, 52f, ArenaCoverKind.SANDBAGS)
        list += ArenaCover("sand_ne", ARENA_W - 630f, 368f, 150f, 52f, ArenaCoverKind.SANDBAGS)

        // Центральный карантинный узел с обходными проходами
        list += ArenaCover("box_c1", ARENA_W * 0.5f - 210f, ARENA_H * 0.5f - 105f, 110f, 76f, ArenaCoverKind.BIO_CONTAINER)
        list += ArenaCover("box_c2", ARENA_W * 0.5f + 100f, ARENA_H * 0.5f + 29f, 110f, 76f, ArenaCoverKind.BIO_CONTAINER)
        list += ArenaCover("wall_mid_n", ARENA_W * 0.5f - 45f, 250f, 90f, 130f, ArenaCoverKind.LAB_WALL)
        list += ArenaCover("wall_mid_s", ARENA_W * 0.5f - 45f, ARENA_H - 380f, 90f, 130f, ArenaCoverKind.LAB_WALL)

        // Баррикады перед базами
        list += ArenaCover("sand_w_base", 340f, ARENA_H * 0.5f - 75f, 44f, 150f, ArenaCoverKind.SANDBAGS)
        list += ArenaCover("sand_e_base", ARENA_W - 384f, ARENA_H * 0.5f - 75f, 44f, 150f, ArenaCoverKind.SANDBAGS)
        return list
    }

    fun localParticipant(): ArenaParticipant? = participants.firstOrNull { it.isLocalPlayer }

    fun step(dtRaw: Float) {
        val dt = dtRaw.coerceIn(0.001f, 0.05f)
        synchronized(stateLock) {
            if (eventBannerTimer > 0f) {
                eventBannerTimer -= dt
                if (eventBannerTimer <= 0f) eventBanner = null
            }
            screenShake = (screenShake - 24f * dt).coerceAtLeast(0f)
            updateParticlesAndTexts(dt)

            when (phase) {
                ArenaMatchPhase.ROULETTE_INTRO -> {
                    introRemainingSec -= dt
                    localParticipant()?.let { local ->
                        cameraX += (local.x - cameraX) * (1f - exp(-7f * dt))
                        cameraY += (local.y - cameraY) * (1f - exp(-7f * dt))
                    }
                    if (introRemainingSec <= 0f) {
                        introRemainingSec = 0f
                        phase = ArenaMatchPhase.ACTIVE
                        showBanner("БОЙ НАЧАЛСЯ! 3 МИНУТЫ ИЛИ 10:0", 2.0f)
                    }
                    return
                }

                ArenaMatchPhase.FINISHED -> return

                ArenaMatchPhase.ACTIVE -> {
                    remainingTimeSec -= dt
                    updatePickups(dt)
                    stepParticipants(dt)
                    stepDarts(dt)
                    checkEndConditions()
                    localParticipant()?.let { local ->
                        cameraX += (local.x - cameraX) * (1f - exp(-10f * dt))
                        cameraY += (local.y - cameraY) * (1f - exp(-10f * dt))
                    }
                }
            }
        }
    }

    private fun stepParticipants(dt: Float) {
        val intents = ArrayList<ArenaIntent>(participants.size)
        for (p in participants) {
            p.immunityTimer = (p.immunityTimer - dt).coerceAtLeast(0f)
            p.primaryCooldown = (p.primaryCooldown - dt).coerceAtLeast(0f)
            p.specialCooldown = (p.specialCooldown - dt).coerceAtLeast(0f)
            p.boostTimer = (p.boostTimer - dt).coerceAtLeast(0f)
            p.hitFlashTimer = (p.hitFlashTimer - dt).coerceAtLeast(0f)
            p.attackVisualTimer = (p.attackVisualTimer - dt).coerceAtLeast(0f)
            p.recoilOffset = (p.recoilOffset - 28f * dt).coerceAtLeast(0f)

            val intent = when (p.controllerKind) {
                ArenaControllerKind.LOCAL_PLAYER -> buildLocalIntent(p)
                ArenaControllerKind.BOT_AI -> ArenaBotController.computeIntent(
                    bot = p,
                    participants = participants,
                    pickups = pickups,
                    covers = covers,
                    arenaW = ARENA_W,
                    arenaH = ARENA_H,
                    dt = dt,
                    hasLineOfSight = ::hasLineOfSight
                )
                ArenaControllerKind.REMOTE_NETWORK -> ArenaIntent(aimAngle = p.aimAngle)
            }
            intents.add(intent)
        }
        triggerSpecialQueued = false

        for (i in participants.indices) {
            val p = participants[i]
            val intent = intents[i]

            if (p.dashTimer > 0f) {
                p.dashTimer = (p.dashTimer - dt).coerceAtLeast(0f)
                val dashSpeed = if (p.team == ArenaTeam.ZOMBIE) 620f else 480f
                moveWithCollisions(p, p.dashDirX * dashSpeed * dt, p.dashDirY * dashSpeed * dt)
                p.isMoving = true
                p.walkPhase += dt * 16f
            } else {
                val speed = when (p.team) {
                    ArenaTeam.HUMAN -> if (p.boostTimer > 0f) 265f else 235f
                    ArenaTeam.ZOMBIE -> if (p.boostTimer > 0f) 292f else 262f
                }
                val mag = hypot(intent.moveX, intent.moveY)
                if (mag > 0.05f) {
                    val nx = intent.moveX / max(1f, mag)
                    val ny = intent.moveY / max(1f, mag)
                    moveWithCollisions(p, nx * speed * dt, ny * speed * dt)
                    p.isMoving = true
                    p.walkPhase += dt * 11f * mag.coerceAtMost(1f)
                } else {
                    p.isMoving = false
                }
            }

            p.aimAngle = intent.aimAngle
            p.facingLeft = cos(p.aimAngle) < 0f

            // Подбор припасов на арене
            for (pk in pickups) {
                if (!pk.active) continue
                if (p.distTo(pk.x, pk.y) <= 32f) {
                    val compatible = (p.team == ArenaTeam.HUMAN && pk.kind == ArenaPickupKind.ANTIDOTE_BOOST) ||
                        (p.team == ArenaTeam.ZOMBIE && pk.kind == ArenaPickupKind.MUTAGEN_RAGE)
                    if (compatible) {
                        pk.active = false
                        pk.respawnTimer = 14f
                        p.boostTimer = 8f
                        p.formIntegrity = (p.formIntegrity + 25f).coerceAtMost(100f)
                        if (p.isLocalPlayer) {
                            soundEngine.playLootPickup()
                            spawnFloatingText(p.x, p.y - 34f, "+БУСТ: 2 ПОПАДАНИЯ", 0xFFFFD54F)
                        }
                    }
                }
            }

            // Спецспособность
            if (intent.triggerSpecial && p.specialCooldown <= 0f) {
                executeSpecial(p)
            }

            // Основная атака (дротик вакцины или укус)
            if (intent.triggerPrimary && p.primaryCooldown <= 0f) {
                executePrimaryAttack(p)
            }
        }
    }

    private fun buildLocalIntent(local: ArenaParticipant): ArenaIntent {
        val aimMag = hypot(aimInputX, aimInputY)
        var resolvedAim = local.aimAngle
        if (aimMag > 0.14f) {
            val rawAim = atan2(aimInputY, aimInputX)
            resolvedAim = applySoftAutoAim(local, rawAim)
        } else if (hypot(moveInputX, moveInputY) > 0.18f) {
            resolvedAim = atan2(moveInputY, moveInputX)
        }
        return ArenaIntent(
            moveX = moveInputX,
            moveY = moveInputY,
            aimAngle = resolvedAim,
            triggerPrimary = isFiring,
            triggerSpecial = triggerSpecialQueued
        )
    }

    private fun applySoftAutoAim(shooter: ArenaParticipant, rawAngle: Float): Float {
        val maxDist = if (shooter.team == ArenaTeam.HUMAN) 440f else 130f
        var bestAngle = rawAngle
        var bestScore = Float.MAX_VALUE
        for (other in participants) {
            if (other.team == shooter.team || other.immunityTimer > 0.15f) continue
            val d = shooter.distTo(other.x, other.y)
            if (d > maxDist) continue
            val toTarget = shooter.angleTo(other.x, other.y)
            val diff = abs(normalizeAngle(toTarget - rawAngle))
            if (diff < 0.45f && hasLineOfSight(shooter.x, shooter.y, other.x, other.y)) {
                val score = d + diff * 260f
                if (score < bestScore) {
                    bestScore = score
                    bestAngle = toTarget
                }
            }
        }
        return bestAngle
    }

    private fun executePrimaryAttack(p: ArenaParticipant) {
        if (p.team == ArenaTeam.HUMAN) {
            p.primaryCooldown = 0.42f
            p.recoilOffset = 6f
            p.attackVisualTimer = 0.12f
            val power = if (p.boostTimer > 0f) 54f else 38f
            spawnDart(p, p.aimAngle, power, p.boostTimer > 0f)
            if (p.isLocalPlayer || distToLocal(p) < 420f) {
                soundEngine.playVaccineShot()
            }
        } else {
            p.primaryCooldown = 0.56f
            p.attackVisualTimer = 0.20f
            val bitePower = if (p.boostTimer > 0f) 55f else 40f
            performZombieBite(p, bitePower, reach = 60f)
            if (p.isLocalPlayer || distToLocal(p) < 380f) {
                soundEngine.playMeleeSwing()
            }
        }
    }

    private fun executeSpecial(p: ArenaParticipant) {
        if (p.team == ArenaTeam.HUMAN) {
            // Залп двойного антидота + короткий тактический отскок назад
            p.specialCooldown = 5.0f
            p.recoilOffset = 9f
            p.attackVisualTimer = 0.16f
            val power = if (p.boostTimer > 0f) 52f else 36f
            spawnDart(p, p.aimAngle - 0.08f, power, true)
            spawnDart(p, p.aimAngle + 0.08f, power, true)
            p.dashDirX = -cos(p.aimAngle)
            p.dashDirY = -sin(p.aimAngle)
            p.dashTimer = 0.16f
            if (p.isLocalPlayer) {
                soundEngine.playVaccineShot()
                haptics.pulseShot(heavy = false)
            }
        } else {
            // Рывок-бросок зомби вперёд + мощный укус при контакте
            p.specialCooldown = 4.2f
            p.dashDirX = cos(p.aimAngle)
            p.dashDirY = sin(p.aimAngle)
            p.dashTimer = 0.24f
            p.attackVisualTimer = 0.24f
            performZombieBite(p, if (p.boostTimer > 0f) 55f else 42f, reach = 74f)
            if (p.isLocalPlayer) {
                soundEngine.playZombieGrowl(ZombieArchetype.RUNNER)
                haptics.pulseDamage()
            }
        }
    }

    private fun spawnDart(shooter: ArenaParticipant, angle: Float, power: Float, boosted: Boolean) {
        val dart = dartPool.firstOrNull { !it.active } ?: return
        val speed = if (boosted) 940f else 840f
        dart.active = true
        dart.x = shooter.x + cos(angle) * 20f
        dart.y = shooter.y - 12f + sin(angle) * 20f
        dart.vx = cos(angle) * speed
        dart.vy = sin(angle) * speed
        dart.shooterId = shooter.id
        dart.power = power
        dart.life = 0.72f
        dart.isBoosted = boosted
    }

    private fun performZombieBite(attacker: ArenaParticipant, power: Float, reach: Float) {
        val targets = participants.filter { it.team == ArenaTeam.HUMAN && it.immunityTimer <= 0f }
        var bitSomeone = false
        for (target in targets) {
            val d = attacker.distTo(target.x, target.y)
            if (d > reach) continue
            val angleDiff = abs(normalizeAngle(attacker.angleTo(target.x, target.y) - attacker.aimAngle))
            if (angleDiff <= 1.05f || d < 32f) {
                applyConversionHit(attacker, target, power, toZombie = true)
                bitSomeone = true
            }
        }
        if (bitSomeone && (attacker.isLocalPlayer || distToLocal(attacker) < 360f)) {
            soundEngine.playHit()
        }
    }

    private fun stepDarts(dt: Float) {
        for (dart in dartPool) {
            if (!dart.active) continue
            dart.life -= dt
            if (dart.life <= 0f) {
                dart.active = false
                continue
            }
            val nx = dart.x + dart.vx * dt
            val ny = dart.y + dart.vy * dt

            // Проверка попадания в укрытие
            if (pointHitsCover(nx, ny + 12f)) {
                spawnBurstParticles(nx, ny, 0xFF3FA7D6, 5)
                dart.active = false
                continue
            }
            dart.x = nx
            dart.y = ny

            // Проверка попадания по зомби
            val shooter = participants.firstOrNull { it.id == dart.shooterId }
            val hitZombie = participants.firstOrNull { target ->
                target.team == ArenaTeam.ZOMBIE &&
                    target.immunityTimer <= 0f &&
                    hypot(target.x - dart.x, (target.y - 12f) - dart.y) <= (PARTICIPANT_RADIUS + 8f)
            }
            if (hitZombie != null) {
                dart.active = false
                applyConversionHit(shooter, hitZombie, dart.power, toZombie = false)
            }
        }
    }

    fun applyConversionHit(
        attacker: ArenaParticipant?,
        target: ArenaParticipant,
        power: Float,
        toZombie: Boolean
    ) {
        if (target.immunityTimer > 0f || phase != ArenaMatchPhase.ACTIVE) return
        target.formIntegrity = (target.formIntegrity - power).coerceAtLeast(0f)
        target.hitFlashTimer = 0.16f

        val particleColor = if (toZombie) 0xFFD93B3B else 0xFF6BCB5B
        spawnBurstParticles(target.x, target.y - 12f, particleColor, 8)
        spawnFloatingText(
            target.x,
            target.y - 34f,
            if (toZombie) "-${power.roundToInt()} ВИРУС" else "+${power.roundToInt()} ВАКЦИНА",
            particleColor
        )

        if (target.isLocalPlayer) {
            screenShake = 6f
            haptics.pulseDamage()
        } else if (attacker?.isLocalPlayer == true) {
            soundEngine.playHit()
        }

        if (target.formIntegrity <= 0f) {
            convertParticipant(attacker, target, toZombie)
        }
    }

    private fun convertParticipant(
        attacker: ArenaParticipant?,
        target: ArenaParticipant,
        toZombie: Boolean
    ) {
        target.team = if (toZombie) ArenaTeam.ZOMBIE else ArenaTeam.HUMAN
        target.formIntegrity = 100f
        target.immunityTimer = 1.25f
        target.boostTimer = 0f
        target.dashTimer = 0f
        target.primaryCooldown = 0.35f
        target.timesConverted++
        if (attacker != null && attacker.id != target.id) {
            attacker.conversionsDone++
        }

        val bannerColor = if (toZombie) 0xFF9C51B6 else 0xFF6BCB5B
        spawnBurstParticles(target.x, target.y - 14f, bannerColor, 18)
        spawnFloatingText(
            target.x,
            target.y - 44f,
            if (toZombie) "ЗАРАЖЁН!" else "ВЫЛЕЧЕН!",
            bannerColor
        )

        if (target.isLocalPlayer || attacker?.isLocalPlayer == true) {
            soundEngine.playConversionChime(toZombie = toZombie)
        }

        if (target.isLocalPlayer) {
            screenShake = 12f
            haptics.pulseExplosion()
            showBanner(
                if (toZombie) {
                    "ВЫ ЗАРАЖЕНЫ! Вы теперь ЗОМБИ — кусайте людей!"
                } else {
                    "ВЫ ВАКЦИНИРОВАНЫ! Вы снова ЧЕЛОВЕК — лечите отряд!"
                },
                2.8f
            )
        } else if (attacker?.isLocalPlayer == true) {
            showBanner(
                if (toZombie) "${target.displayName} заражён!" else "${target.displayName} вылечен!",
                1.6f
            )
        }
    }

    private fun checkEndConditions() {
        val humans = participants.count { it.team == ArenaTeam.HUMAN }
        val zombies = participants.count { it.team == ArenaTeam.ZOMBIE }
        when {
            humans == 10 -> {
                winnerTeam = ArenaTeam.HUMAN
                finishReason = "10 : 0 — ВСЕ ЗОМБИ ВАКЦИНИРОВАНЫ!"
                phase = ArenaMatchPhase.FINISHED
            }
            zombies == 10 -> {
                winnerTeam = ArenaTeam.ZOMBIE
                finishReason = "10 : 0 — ВСЕ ЛЮДИ ЗАРАЖЕНЫ!"
                phase = ArenaMatchPhase.FINISHED
            }
            remainingTimeSec <= 0f -> {
                remainingTimeSec = 0f
                winnerTeam = when {
                    humans > zombies -> ArenaTeam.HUMAN
                    zombies > humans -> ArenaTeam.ZOMBIE
                    else -> {
                        val hConv = participants.filter { it.team == ArenaTeam.HUMAN }.sumOf { it.conversionsDone }
                        val zConv = participants.filter { it.team == ArenaTeam.ZOMBIE }.sumOf { it.conversionsDone }
                        when {
                            hConv > zConv -> ArenaTeam.HUMAN
                            zConv > hConv -> ArenaTeam.ZOMBIE
                            else -> null
                        }
                    }
                }
                finishReason = if (humans == zombies) {
                    "ВРЕМЯ ВЫШЛО (5 : 5 — ПО ОБРАЩЕНИЯМ)"
                } else {
                    "ВРЕМЯ ВЫШЛО — СЧЁТ $humans : $zombies"
                }
                phase = ArenaMatchPhase.FINISHED
            }
        }
    }

    private fun updatePickups(dt: Float) {
        for (pk in pickups) {
            if (!pk.active) {
                pk.respawnTimer -= dt
                if (pk.respawnTimer <= 0f) {
                    pk.active = true
                    pk.respawnTimer = 0f
                }
            }
        }
    }

    private fun updateParticlesAndTexts(dt: Float) {
        for (pt in particlePool) {
            if (!pt.active) continue
            pt.life -= dt
            if (pt.life <= 0f) {
                pt.active = false
            } else {
                pt.x += pt.vx * dt
                pt.y += pt.vy * dt
                pt.vx *= (1f - 3.5f * dt).coerceAtLeast(0f)
                pt.vy *= (1f - 3.5f * dt).coerceAtLeast(0f)
            }
        }
        for (ft in floatingTextPool) {
            if (!ft.active) continue
            ft.life -= dt
            if (ft.life <= 0f) {
                ft.active = false
            } else {
                ft.y -= 26f * dt
            }
        }
    }

    private fun moveWithCollisions(p: ArenaParticipant, dx: Float, dy: Float) {
        val tryX = (p.x + dx).coerceIn(58f, ARENA_W - 58f)
        if (!circleHitsCover(tryX, p.y, PARTICIPANT_RADIUS)) {
            p.x = tryX
        }
        val tryY = (p.y + dy).coerceIn(58f, ARENA_H - 58f)
        if (!circleHitsCover(p.x, tryY, PARTICIPANT_RADIUS)) {
            p.y = tryY
        }
    }

    private fun circleHitsCover(cx: Float, cy: Float, r: Float): Boolean {
        for (c in covers) {
            val closestX = cx.coerceIn(c.x, c.x + c.width)
            val closestY = cy.coerceIn(c.y, c.y + c.height)
            val dx = cx - closestX
            val dy = cy - closestY
            if (dx * dx + dy * dy < r * r) return true
        }
        return false
    }

    private fun pointHitsCover(px: Float, py: Float): Boolean {
        for (c in covers) {
            if (px in c.x..(c.x + c.width) && py in c.y..(c.y + c.height)) return true
        }
        return false
    }

    fun hasLineOfSight(x1: Float, y1: Float, x2: Float, y2: Float): Boolean {
        val dist = hypot(x2 - x1, y2 - y1)
        val steps = (dist / 24f).toInt().coerceIn(2, 26)
        for (s in 1 until steps) {
            val t = s.toFloat() / steps.toFloat()
            val px = x1 + (x2 - x1) * t
            val py = y1 + (y2 - y1) * t
            if (pointHitsCover(px, py)) return false
        }
        return true
    }

    private fun spawnBurstParticles(x: Float, y: Float, colorHex: Long, count: Int) {
        var left = count
        for (pt in particlePool) {
            if (pt.active) continue
            val ang = Random.nextFloat() * 6.283f
            val spd = 45f + Random.nextFloat() * 140f
            pt.active = true
            pt.x = x
            pt.y = y
            pt.vx = cos(ang) * spd
            pt.vy = sin(ang) * spd
            pt.radius = 2.5f + Random.nextFloat() * 2.5f
            pt.maxLife = 0.28f + Random.nextFloat() * 0.2f
            pt.life = pt.maxLife
            pt.colorHex = colorHex
            left--
            if (left <= 0) break
        }
    }

    private fun spawnFloatingText(x: Float, y: Float, text: String, colorHex: Long) {
        val ft = floatingTextPool.firstOrNull { !it.active } ?: return
        ft.active = true
        ft.x = x
        ft.y = y
        ft.text = text
        ft.colorHex = colorHex
        ft.maxLife = 0.85f
        ft.life = ft.maxLife
    }

    private fun showBanner(text: String, durationSec: Float) {
        eventBanner = text
        eventBannerTimer = durationSec
    }

    private fun distToLocal(p: ArenaParticipant): Float {
        val local = localParticipant() ?: return Float.MAX_VALUE
        return p.distTo(local.x, local.y)
    }

    private fun normalizeAngle(a: Float): Float {
        var r = a
        while (r > PI.toFloat()) r -= (2.0 * PI).toFloat()
        while (r < -PI.toFloat()) r += (2.0 * PI).toFloat()
        return r
    }

    fun buildSnapshot(): ArenaHudSnapshot = synchronized(stateLock) {
        val humans = participants.count { it.team == ArenaTeam.HUMAN }
        val zombies = participants.count { it.team == ArenaTeam.ZOMBIE }
        val local = localParticipant()
        val mvp = participants.maxByOrNull { it.conversionsDone }

        val summaries = participants
            .sortedWith(compareByDescending<ArenaParticipant> { it.conversionsDone }.thenBy { it.timesConverted })
            .map {
                ArenaParticipantSummary(
                    id = it.id,
                    displayName = it.displayName,
                    isLocalPlayer = it.isLocalPlayer,
                    currentTeam = it.team,
                    startingTeam = it.startingTeam,
                    formIntegrity = it.formIntegrity,
                    conversionsDone = it.conversionsDone,
                    timesConverted = it.timesConverted
                )
            }

        val radar = participants.map {
            ArenaRadarDot(
                xNorm = (it.x / ARENA_W).coerceIn(0f, 1f),
                yNorm = (it.y / ARENA_H).coerceIn(0f, 1f),
                team = it.team,
                isLocalPlayer = it.isLocalPlayer
            )
        }

        val pkRadar = pickups.filter { it.active }.map {
            ArenaPickupRadarDot(
                xNorm = (it.x / ARENA_W).coerceIn(0f, 1f),
                yNorm = (it.y / ARENA_H).coerceIn(0f, 1f),
                kind = it.kind
            )
        }

        ArenaHudSnapshot(
            phase = phase,
            introRemainingSec = introRemainingSec,
            remainingTimeSec = remainingTimeSec,
            totalTimeSec = MATCH_DURATION_SEC,
            humanCount = humans,
            zombieCount = zombies,
            localTeam = local?.team ?: ArenaTeam.HUMAN,
            localIntegrity = local?.formIntegrity ?: 100f,
            localImmunityTimer = local?.immunityTimer ?: 0f,
            localSpecialCooldown = local?.specialCooldown ?: 0f,
            localSpecialMaxCooldown = if (local?.team == ArenaTeam.ZOMBIE) 4.2f else 5.0f,
            localBoostTimer = local?.boostTimer ?: 0f,
            localConversionsDone = local?.conversionsDone ?: 0,
            localTimesConverted = local?.timesConverted ?: 0,
            eventBanner = eventBanner,
            winnerTeam = winnerTeam,
            finishReason = finishReason,
            mvpName = mvp?.displayName ?: "",
            mvpConversions = mvp?.conversionsDone ?: 0,
            scoreboard = summaries,
            radarDots = radar,
            pickupDots = pkRadar
        )
    }
}
