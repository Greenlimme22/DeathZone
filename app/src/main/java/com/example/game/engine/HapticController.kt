package com.example.game.engine

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

/**
 * Тактильная отдача (Haptic Feedback) для выстрелов, взрывов, получения урона и перекатов.
 */
class HapticController(context: Context) {
    private val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val manager = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
        manager?.defaultVibrator
    } else {
        @Suppress("DEPRECATION")
        context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    }

    fun pulseShot(heavy: Boolean = false) {
        vibrate(if (heavy) 36L else 16L, if (heavy) 185 else 95)
    }

    fun pulseDamage() {
        vibrate(55L, 220)
    }

    fun pulseExplosion() {
        vibrate(95L, 250)
    }

    fun pulseRoll() {
        vibrate(20L, 80)
    }

    private fun vibrate(ms: Long, amplitude: Int) {
        val vib = vibrator ?: return
        if (!vib.hasVibrator()) return
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vib.vibrate(VibrationEffect.createOneShot(ms, amplitude.coerceIn(1, 255)))
            } else {
                @Suppress("DEPRECATION")
                vib.vibrate(ms)
            }
        } catch (_: Throwable) {
        }
    }
}
