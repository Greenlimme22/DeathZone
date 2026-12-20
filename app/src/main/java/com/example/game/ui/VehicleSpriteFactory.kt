package com.example.game.ui

import android.graphics.Bitmap
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.example.game.data.VehicleType

data class VehicleAngleSprites(
    val sideRight: ImageBitmap,
    val front: ImageBitmap,
    val back: ImageBitmap
)

/**
 * Генератор пиксель-арт спрайтов автомобилей в едином стиле Mini DayZ (вид 3/4)
 * для всех 3 ракурсов (боковой, вид спереди, вид сзади) и сгоревшего остова.
 */
object VehicleSpriteFactory {

    private data class VehiclePalette(
        val body: Int,
        val roof: Int,
        val shade: Int,
        val trim: Int,
        val accent: Int
    )

    private const val OUTLINE = 0xFF101311.toInt()
    private const val TIRE = 0xFF171A1C.toInt()
    private const val RIM = 0xFF5D666D.toInt()
    private const val GLASS = 0xFF1D2930.toInt()
    private const val GLINT = 0xFF7CA4B5.toInt()
    private const val BUMPER = 0xFF282D30.toInt()
    private const val HEADLIGHT = 0xFFFFEA92.toInt()
    private const val TAILLIGHT = 0xFFC62828.toInt()
    private const val CHROME = 0xFFA2ABB0.toInt()

    private class PixelBuf(val w: Int, val h: Int) {
        val pixels = IntArray(w * h)

        fun set(x: Int, y: Int, color: Int) {
            if (x in 0 until w && y in 0 until h) {
                pixels[y * w + x] = color
            }
        }

        fun rect(x: Int, y: Int, rw: Int, rh: Int, color: Int) {
            for (py in y until (y + rh)) {
                for (px in x until (x + rw)) {
                    set(px, py, color)
                }
            }
        }

        fun frame(x: Int, y: Int, rw: Int, rh: Int, color: Int) {
            for (px in x until (x + rw)) {
                set(px, y, color)
                set(px, y + rh - 1, color)
            }
            for (py in y until (y + rh)) {
                set(x, py, color)
                set(x + rw - 1, py, color)
            }
        }

        fun addOutline(outlineColor: Int) {
            val copy = pixels.copyOf()
            for (y in 0 until h) {
                for (x in 0 until w) {
                    if (copy[y * w + x] != 0) continue
                    val n = (y > 0 && copy[(y - 1) * w + x] != 0) ||
                        (y + 1 < h && copy[(y + 1) * w + x] != 0) ||
                        (x > 0 && copy[y * w + (x - 1)] != 0) ||
                        (x + 1 < w && copy[y * w + (x + 1)] != 0)
                    if (n) pixels[y * w + x] = outlineColor
                }
            }
        }

        fun toImageBitmap(): ImageBitmap {
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            bmp.setPixels(pixels, 0, w, 0, 0, w, h)
            return bmp.asImageBitmap()
        }
    }

    fun buildForType(type: VehicleType, destroyed: Boolean): VehicleAngleSprites {
        val pal = if (destroyed) {
            VehiclePalette(
                body = 0xFF211F1E.toInt(),
                roof = 0xFF2B2725.toInt(),
                shade = 0xFF161413.toInt(),
                trim = 0xFF3E291E.toInt(),
                accent = 0xFF523322.toInt()
            )
        } else {
            when (type) {
                VehicleType.SEDAN -> VehiclePalette(0xFF476359.toInt(), 0xFF597A6E.toInt(), 0xFF31473F.toInt(), 0xFF222826.toInt(), 0xFF7D998E.toInt())
                VehicleType.PICKUP -> VehiclePalette(0xFF7D5A3C.toInt(), 0xFF946D4B.toInt(), 0xFF593E28.toInt(), 0xFF2C231D.toInt(), 0xFF473322.toInt())
                VehicleType.AMBULANCE -> VehiclePalette(0xFFE3E7E3.toInt(), 0xFFF2F5F2.toInt(), 0xFFB0B7B0.toInt(), 0xFFC62828.toInt(), 0xFF29B6F6.toInt())
                VehicleType.SUV -> VehiclePalette(0xFF3E4A3D.toInt(), 0xFF4D5C4C.toInt(), 0xFF2A3329.toInt(), 0xFF1E241E.toInt(), 0xFF6B7869.toInt())
                VehicleType.POLICE -> VehiclePalette(0xFF23282E.toInt(), 0xFFE6ECEF.toInt(), 0xFF15181C.toInt(), 0xFFECEFF1.toInt(), 0xFFD93B3B.toInt())
                VehicleType.VAN -> VehiclePalette(0xFF4C5661.toInt(), 0xFF5D6975.toInt(), 0xFF353D45.toInt(), 0xFF242A30.toInt(), 0xFF7C8A96.toInt())
            }
        }
        return VehicleAngleSprites(
            sideRight = drawSideRight(type, pal, destroyed),
            front = drawFront(type, pal, destroyed),
            back = drawBack(type, pal, destroyed)
        )
    }

    fun buildParkedVariant(variant: Int): VehicleAngleSprites {
        val pal = when (variant % 4) {
            0 -> VehiclePalette(0xFF6E352C.toInt(), 0xFF824238.toInt(), 0xFF4C241E.toInt(), 0xFF3D2820.toInt(), 0xFF5C3422.toInt())
            1 -> VehiclePalette(0xFF3B4E5E.toInt(), 0xFF4A6073.toInt(), 0xFF293642.toInt(), 0xFF222A30.toInt(), 0xFF5A6E7E.toInt())
            2 -> VehiclePalette(0xFF747770.toInt(), 0xFF888B84.toInt(), 0xFF52544F.toInt(), 0xFF30332E.toInt(), 0xFF666960.toInt())
            else -> VehiclePalette(0xFF4B543E.toInt(), 0xFF59634A.toInt(), 0xFF353B2C.toInt(), 0xFF24291E.toInt(), 0xFF677355.toInt())
        }
        val pseudoType = if (variant % 3 == 1) VehicleType.PICKUP else VehicleType.SEDAN
        return VehicleAngleSprites(
            sideRight = drawSideRight(pseudoType, pal, destroyed = false, weathered = true),
            front = drawFront(pseudoType, pal, destroyed = false, weathered = true),
            back = drawBack(pseudoType, pal, destroyed = false, weathered = true)
        )
    }

    private fun drawSideRight(
        type: VehicleType,
        pal: VehiclePalette,
        destroyed: Boolean,
        weathered: Boolean = false
    ): ImageBitmap {
        val g = PixelBuf(54, 28)
        // Нижняя часть кузова + пороги
        g.rect(4, 14, 46, 8, pal.body)
        g.rect(4, 20, 46, 2, pal.shade)
        g.rect(3, 19, 48, 2, BUMPER)

        when (type) {
            VehicleType.SEDAN, VehicleType.POLICE -> {
                // Капот и багажник + салон
                g.rect(12, 7, 24, 7, pal.body)
                g.rect(13, 6, 22, 2, pal.roof)
                g.rect(14, 8, 7, 5, GLASS)
                g.rect(23, 8, 10, 5, GLASS)
                if (!destroyed) {
                    g.set(24, 9, GLINT); g.set(25, 10, GLINT)
                }
                if (type == VehicleType.POLICE && !destroyed) {
                    g.rect(18, 14, 14, 7, pal.trim) // Белые двери
                    g.rect(21, 4, 4, 2, 0xFFE53935.toInt())
                    g.rect(25, 4, 4, 2, 0xFF29B6F6.toInt())
                    g.rect(23, 16, 4, 2, 0xFFFFD54F.toInt())
                }
            }
            VehicleType.PICKUP -> {
                // Открытый кузов сзади (x=4..22) + кабина (x=23..37)
                g.rect(5, 11, 18, 3, pal.shade)
                g.rect(6, 12, 16, 2, pal.trim) // Борт кузова
                g.rect(23, 6, 14, 8, pal.body)
                g.rect(24, 5, 12, 2, pal.roof)
                g.rect(26, 8, 9, 5, GLASS)
                if (!destroyed) g.set(32, 9, GLINT)
            }
            VehicleType.AMBULANCE -> {
                // Высокий белый медицинский фургон
                g.rect(4, 5, 34, 10, pal.body)
                g.rect(5, 4, 32, 2, pal.roof)
                g.rect(35, 8, 9, 6, pal.body)
                g.rect(36, 9, 7, 4, GLASS)
                if (!destroyed) {
                    g.set(41, 10, GLINT)
                    g.rect(4, 15, 45, 2, pal.trim) // Красная полоса
                    // Красный крест на боку
                    g.rect(17, 7, 2, 6, pal.trim)
                    g.rect(15, 9, 6, 2, pal.trim)
                    g.rect(32, 2, 4, 2, pal.accent) // Синий маячок
                }
            }
            VehicleType.SUV -> {
                g.rect(7, 6, 30, 8, pal.body)
                g.rect(8, 5, 28, 2, pal.roof)
                g.rect(9, 8, 8, 5, GLASS)
                g.rect(19, 8, 7, 5, GLASS)
                g.rect(28, 8, 8, 5, GLASS)
                if (!destroyed) {
                    g.set(33, 9, GLINT)
                    g.rect(10, 4, 22, 1, BUMPER) // Багажник на крыше
                }
                g.rect(2, 12, 2, 6, TIRE) // Запаска сзади
            }
            VehicleType.VAN -> {
                g.rect(4, 5, 38, 9, pal.body)
                g.rect(5, 4, 36, 2, pal.roof)
                g.rect(34, 8, 8, 5, GLASS)
                g.rect(12, 14, 1, 6, pal.shade)
                g.rect(24, 14, 1, 6, pal.shade)
                if (!destroyed) g.set(39, 9, GLINT)
            }
        }

        // Фары и фонари
        if (!destroyed) {
            g.rect(48, 15, 2, 3, HEADLIGHT)
            g.rect(4, 15, 2, 3, TAILLIGHT)
            g.rect(34, 14, 2, 2, CHROME) // Зеркало
        }
        if (destroyed || weathered) {
            g.rect(40, 15, 4, 2, pal.accent)
            g.rect(10, 16, 3, 2, pal.accent)
        }

        // Колёса с дисками (всегда снизу)
        val wheelH = if (destroyed) 3 else 5
        val wheelY = if (destroyed) 21 else 20
        g.rect(9, wheelY, 8, wheelH, TIRE)
        g.rect(37, wheelY, 8, wheelH, TIRE)
        if (!destroyed) {
            g.rect(11, wheelY + 1, 4, 3, RIM)
            g.rect(39, wheelY + 1, 4, 3, RIM)
        }

        g.addOutline(OUTLINE)
        return g.toImageBitmap()
    }

    private fun drawFront(
        type: VehicleType,
        pal: VehiclePalette,
        destroyed: Boolean,
        weathered: Boolean = false
    ): ImageBitmap {
        val g = PixelBuf(30, 32)
        val roofTop = if (type == VehicleType.AMBULANCE || type == VehicleType.VAN) 3 else 5
        val roofW = if (type == VehicleType.AMBULANCE || type == VehicleType.VAN) 20 else 18
        val roofX = (30 - roofW) / 2

        // Крыша
        g.rect(roofX, roofTop, roofW, 7, pal.roof)
        // Лобовое стекло
        g.rect(roofX - 1, roofTop + 6, roofW + 2, 6, GLASS)
        if (!destroyed) {
            g.set(roofX + 2, roofTop + 7, GLINT)
            g.set(roofX + 3, roofTop + 8, GLINT)
            g.set(roofX + 4, roofTop + 9, GLINT)
        }

        // Капот и крылья
        g.rect(4, roofTop + 11, 22, 9, pal.body)
        g.rect(5, roofTop + 12, 20, 4, pal.roof)
        // Зеркала
        g.rect(2, roofTop + 8, 2, 3, pal.shade)
        g.rect(26, roofTop + 8, 2, 3, pal.shade)

        // Бампер и решётка радиатора
        g.rect(3, 23, 24, 4, BUMPER)
        g.rect(9, 20, 12, 4, pal.shade)
        g.rect(10, 21, 10, 2, 0xFF16191B.toInt())

        if (!destroyed) {
            // Передние фары
            g.rect(4, 20, 4, 3, HEADLIGHT)
            g.rect(22, 20, 4, 3, HEADLIGHT)

            when (type) {
                VehicleType.AMBULANCE -> {
                    g.rect(11, 2, 8, 2, pal.accent) // Маячок
                    g.rect(14, 15, 2, 4, pal.trim)
                    g.rect(12, 16, 6, 2, pal.trim)
                }
                VehicleType.POLICE -> {
                    g.rect(9, 3, 6, 2, 0xFFE53935.toInt())
                    g.rect(15, 3, 6, 2, 0xFF29B6F6.toInt())
                    g.rect(7, roofTop + 12, 16, 5, 0xFF1C2024.toInt())
                }
                VehicleType.SUV -> {
                    g.rect(6, roofTop - 1, 18, 2, BUMPER) // Рейлинги
                    g.rect(8, 23, 14, 2, CHROME) // Кенгурятник
                }
                VehicleType.PICKUP -> {
                    g.rect(9, 23, 12, 2, CHROME)
                }
                else -> Unit
            }
        } else if (weathered || destroyed) {
            g.rect(10, 17, 5, 2, pal.accent)
        }

        // Передние колёса внизу слева и справа
        val wh = if (destroyed) 3 else 5
        g.rect(4, 26, 5, wh, TIRE)
        g.rect(21, 26, 5, wh, TIRE)

        g.addOutline(OUTLINE)
        return g.toImageBitmap()
    }

    private fun drawBack(
        type: VehicleType,
        pal: VehiclePalette,
        destroyed: Boolean,
        weathered: Boolean = false
    ): ImageBitmap {
        val g = PixelBuf(30, 32)
        val roofTop = if (type == VehicleType.AMBULANCE || type == VehicleType.VAN) 3 else 5
        val roofW = if (type == VehicleType.AMBULANCE || type == VehicleType.VAN) 20 else 18
        val roofX = (30 - roofW) / 2

        // Крыша / капот сверху
        g.rect(roofX, roofTop, roofW, 7, pal.roof)

        if (type == VehicleType.PICKUP) {
            // Заднее стекло кабины + открытый деревянный кузов
            g.rect(roofX + 1, roofTop + 6, roofW - 2, 3, GLASS)
            g.rect(4, roofTop + 9, 22, 11, pal.body)
            g.rect(6, roofTop + 10, 18, 7, pal.trim)
            g.rect(6, roofTop + 12, 18, 1, pal.shade)
        } else if (type == VehicleType.AMBULANCE || type == VehicleType.VAN) {
            // Двойные задние двери фургона
            g.rect(4, roofTop + 6, 22, 14, pal.body)
            g.rect(14, roofTop + 7, 2, 13, pal.shade)
            g.rect(6, roofTop + 8, 7, 4, GLASS)
            g.rect(17, roofTop + 8, 7, 4, GLASS)
        } else {
            // Заднее стекло и багажник
            g.rect(roofX, roofTop + 6, roofW, 5, GLASS)
            g.rect(4, roofTop + 10, 22, 10, pal.body)
            g.rect(6, roofTop + 12, 18, 5, pal.shade)
        }

        // Бампер и номер
        g.rect(3, 23, 24, 4, BUMPER)
        g.rect(12, 21, 6, 2, CHROME)

        if (!destroyed) {
            // Красные задние фонари
            g.rect(4, 20, 4, 3, TAILLIGHT)
            g.rect(22, 20, 4, 3, TAILLIGHT)

            when (type) {
                VehicleType.AMBULANCE -> {
                    g.rect(11, 2, 8, 2, pal.accent)
                    g.rect(14, 15, 2, 4, pal.trim)
                    g.rect(12, 16, 6, 2, pal.trim)
                }
                VehicleType.POLICE -> {
                    g.rect(9, 3, 6, 2, 0xFFE53935.toInt())
                    g.rect(15, 3, 6, 2, 0xFF29B6F6.toInt())
                }
                VehicleType.SUV -> {
                    g.rect(6, roofTop - 1, 18, 2, BUMPER)
                    g.rect(11, 16, 8, 7, TIRE) // Запасное колесо сзади
                    g.rect(13, 18, 4, 3, RIM)
                }
                else -> Unit
            }
        } else if (weathered || destroyed) {
            g.rect(9, 17, 6, 2, pal.accent)
        }

        // Задние колёса
        val wh = if (destroyed) 3 else 5
        g.rect(4, 26, 5, wh, TIRE)
        g.rect(21, 26, 5, wh, TIRE)

        g.addOutline(OUTLINE)
        return g.toImageBitmap()
    }
}
