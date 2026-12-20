package com.example.game.engine

import com.example.game.data.*
import kotlin.math.*
import kotlin.random.Random

/**
 * Тактический ИИ-контроллер для ботов в режиме 5 на 5 («Люди против Зомби»).
 * Выдаёт только стандартный ArenaIntent — в будущем на том же контракте подключаются реальные игроки.
 */
object ArenaBotController {

    fun computeIntent(
        bot: ArenaParticipant,
        participants: List<ArenaParticipant>,
        pickups: List<ArenaPickup>,
        covers: List<ArenaCover>,
        arenaW: Float,
        arenaH: Float,
        dt: Float,
        hasLineOfSight: (Float, Float, Float, Float) -> Boolean
    ): ArenaIntent {
        bot.aiDecisionTimer -= dt
        if (bot.aiDecisionTimer <= 0f) {
            bot.aiDecisionTimer = 0.45f + Random.nextFloat() * 0.45f
            if (Random.nextFloat() < 0.35f) {
                bot.aiStrafeSign = -bot.aiStrafeSign
            }
        }

        val enemies = participants.filter { it.team != bot.team }
        if (enemies.isEmpty()) {
            return ArenaIntent(aimAngle = bot.aimAngle)
        }

        // Приоритет цели: ближайшая, но с бонусом за уже ослабленную шкалу (почти обращённую)
        val bestTarget = enemies.minByOrNull { e ->
            val d = bot.distTo(e.x, e.y)
            val finishBonus = (100f - e.formIntegrity) * 2.2f
            val immunityPenalty = if (e.immunityTimer > 0.1f) 320f else 0f
            d - finishBonus + immunityPenalty
        } ?: enemies.first()

        val targetDist = bot.distTo(bestTarget.x, bestTarget.y)
        val targetAngle = bot.angleTo(bestTarget.x, bestTarget.y)
        val clearLos = hasLineOfSight(bot.x, bot.y, bestTarget.x, bestTarget.y)

        // Проверка ближайшего полезного буста
        val desiredKind = if (bot.team == ArenaTeam.HUMAN) ArenaPickupKind.ANTIDOTE_BOOST else ArenaPickupKind.MUTAGEN_RAGE
        val nearbyPickup = pickups
            .filter { it.active && it.kind == desiredKind }
            .minByOrNull { bot.distTo(it.x, it.y) }
            ?.takeIf { bot.distTo(it.x, it.y) < 340f && targetDist > 180f }

        var rawMoveX = 0f
        var rawMoveY = 0f
        var triggerPrimary = false
        var triggerSpecial = false

        if (bot.team == ArenaTeam.HUMAN) {
            // Человек держит оптимальную дистанцию 210..330px, кайтит и ищет линию огня
            val preferredDist = 250f
            if (nearbyPickup != null && bot.boostTimer <= 0.5f) {
                val pa = bot.angleTo(nearbyPickup.x, nearbyPickup.y)
                rawMoveX = cos(pa)
                rawMoveY = sin(pa)
            } else {
                when {
                    targetDist < 165f -> {
                        // Отступление назад + лёгкий стрейф от укуса
                        val away = targetAngle + PI.toFloat()
                        val strafe = targetAngle + (PI.toFloat() * 0.5f) * bot.aiStrafeSign
                        rawMoveX = cos(away) * 0.85f + cos(strafe) * 0.45f
                        rawMoveY = sin(away) * 0.85f + sin(strafe) * 0.45f
                        if (bot.specialCooldown <= 0f && targetDist < 140f) {
                            triggerSpecial = true
                        }
                    }
                    targetDist > 360f || !clearLos -> {
                        // Сближение или обход укрытия с фланга
                        val flank = targetAngle + if (clearLos) 0f else (0.62f * bot.aiStrafeSign)
                        rawMoveX = cos(flank)
                        rawMoveY = sin(flank)
                    }
                    else -> {
                        // Боевое маневрирование (стрейф на средней дистанции)
                        val strafe = targetAngle + (PI.toFloat() * 0.5f) * bot.aiStrafeSign
                        val radialPull = if (targetDist > preferredDist) 0.25f else -0.25f
                        rawMoveX = cos(strafe) * 0.8f + cos(targetAngle) * radialPull
                        rawMoveY = sin(strafe) * 0.8f + sin(targetAngle) * radialPull
                    }
                }
            }

            if (clearLos && targetDist < 480f && bestTarget.immunityTimer <= 0.05f) {
                triggerPrimary = true
                if (bot.specialCooldown <= 0f && targetDist < 310f && bestTarget.formIntegrity <= 68f) {
                    triggerSpecial = true
                }
            }
        } else {
            // Зомби активно сближается, обходит препятствия с фланга и делает рывок на 115..230px
            if (nearbyPickup != null && bot.boostTimer <= 0.5f && targetDist > 210f) {
                val pa = bot.angleTo(nearbyPickup.x, nearbyPickup.y)
                rawMoveX = cos(pa)
                rawMoveY = sin(pa)
            } else {
                val approachAngle = if (clearLos || targetDist < 110f) {
                    targetAngle + sin(bot.aiDecisionTimer * 3.1f) * 0.22f * bot.aiStrafeSign
                } else {
                    targetAngle + 0.72f * bot.aiStrafeSign
                }
                rawMoveX = cos(approachAngle)
                rawMoveY = sin(approachAngle)
            }

            if (targetDist < 72f && bestTarget.immunityTimer <= 0.05f) {
                triggerPrimary = true
            }
            if (clearLos && bot.specialCooldown <= 0f && targetDist in 105f..255f) {
                triggerSpecial = true
            }
        }

        // Отталкивание от стен и препятствий, чтобы боты плавно огибали укрытия
        val margin = 76f
        if (bot.x < margin) rawMoveX += 0.9f
        if (bot.x > arenaW - margin) rawMoveX -= 0.9f
        if (bot.y < margin) rawMoveY += 0.9f
        if (bot.y > arenaH - margin) rawMoveY -= 0.9f

        for (c in covers) {
            val cx = c.x + c.width * 0.5f
            val cy = c.y + c.height * 0.5f
            val rx = c.width * 0.5f + 34f
            val ry = c.height * 0.5f + 34f
            val dx = bot.x - cx
            val dy = bot.y - cy
            if (abs(dx) < rx && abs(dy) < ry) {
                val pushAngle = atan2(dy, dx)
                rawMoveX += cos(pushAngle) * 0.85f + (-sin(pushAngle)) * 0.45f * bot.aiStrafeSign
                rawMoveY += sin(pushAngle) * 0.85f + cos(pushAngle) * 0.45f * bot.aiStrafeSign
            }
        }

        // Лёгкое разведение ботов друг от друга, чтобы не слипались в одну точку
        for (other in participants) {
            if (other.id == bot.id) continue
            val d = bot.distTo(other.x, other.y)
            if (d in 0.5f..42f) {
                val push = (42f - d) / 42f
                val ang = atan2(bot.y - other.y, bot.x - other.x)
                rawMoveX += cos(ang) * push * 0.6f
                rawMoveY += sin(ang) * push * 0.6f
            }
        }

        val norm = hypot(rawMoveX, rawMoveY)
        val finalMx = if (norm > 0.01f) (rawMoveX / norm).coerceIn(-1f, 1f) else 0f
        val finalMy = if (norm > 0.01f) (rawMoveY / norm).coerceIn(-1f, 1f) else 0f
        val aimJitter = (Random.nextFloat() - 0.5f) * 0.14f

        return ArenaIntent(
            moveX = finalMx,
            moveY = finalMy,
            aimAngle = targetAngle + aimJitter,
            triggerPrimary = triggerPrimary,
            triggerSpecial = triggerSpecial
        )
    }
}
