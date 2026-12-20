package com.example.game.engine

import com.example.game.data.DayPhase
import com.example.game.data.TutorialStep

/**
 * Ненавязчивое обучение в первый день:
 * 5 последовательных шагов по реальным действиям игрока без блокировки экрана.
 */
class TutorialManager {
    var currentStep: TutorialStep = TutorialStep.MOVE_AND_AIM
        private set

    var enabled: Boolean = true
    var globallyCompleted: Boolean = false
        private set

    private var startDistanceMeters: Float = 0f
    private var initialAimAngle: Float = 0f
    private var aimMoved: Boolean = false

    fun resetForRun(completedGlobally: Boolean, settingEnabled: Boolean, aimAngle: Float) {
        globallyCompleted = completedGlobally
        enabled = settingEnabled
        startDistanceMeters = 0f
        initialAimAngle = aimAngle
        aimMoved = false
        currentStep = if (completedGlobally || !settingEnabled) {
            TutorialStep.COMPLETED
        } else {
            TutorialStep.MOVE_AND_AIM
        }
    }

    fun activeDisplayStep(): TutorialStep =
        if (!enabled || globallyCompleted) TutorialStep.COMPLETED else currentStep

    fun skipAll() {
        currentStep = TutorialStep.COMPLETED
        globallyCompleted = true
    }

    fun onPlayerMovedAndAimed(totalDistanceMeters: Float, currentAimAngle: Float) {
        if (activeDisplayStep() != TutorialStep.MOVE_AND_AIM) return
        if (kotlin.math.abs(currentAimAngle - initialAimAngle) > 0.45f) {
            aimMoved = true
        }
        if (totalDistanceMeters - startDistanceMeters >= 3.2f && aimMoved) {
            currentStep = TutorialStep.LOOT_CONTAINER
        }
    }

    fun onContainerLooted() {
        if (activeDisplayStep() == TutorialStep.LOOT_CONTAINER) {
            currentStep = TutorialStep.STEALTH_AND_DODGE
        }
    }

    fun onStealthOrDodgePressed() {
        if (activeDisplayStep() == TutorialStep.STEALTH_AND_DODGE) {
            currentStep = TutorialStep.OPEN_CRAFT
        }
    }

    fun onCraftTabOrItemCrafted() {
        if (activeDisplayStep() == TutorialStep.OPEN_CRAFT) {
            currentStep = TutorialStep.PREPARE_FOR_NIGHT
        }
    }

    fun onNightOrDuskReached(phase: DayPhase, flashlightToggled: Boolean) {
        if (activeDisplayStep() == TutorialStep.PREPARE_FOR_NIGHT &&
            (phase == DayPhase.NIGHT || (phase == DayPhase.DUSK && flashlightToggled))
        ) {
            if (phase == DayPhase.NIGHT && flashlightToggled) {
                currentStep = TutorialStep.COMPLETED
                globallyCompleted = true
            }
        }
    }

    fun onFlashlightToggledInDarkness(phase: DayPhase) {
        if (activeDisplayStep() == TutorialStep.PREPARE_FOR_NIGHT && phase != DayPhase.DAY) {
            currentStep = TutorialStep.COMPLETED
            globallyCompleted = true
        }
    }
}
