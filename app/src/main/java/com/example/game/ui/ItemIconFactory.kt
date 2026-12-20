package com.example.game.ui

import android.graphics.Bitmap
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.example.game.data.ItemId

/**
 * Генератор чётких пиксель-арт иконок 24×24 с тёмным 1px контуром
 * для всех предметов в слотах быстрого доступа и инвентаре (FilterQuality.None).
 */
object ItemIconFactory {

    private const val OUTLINE = 0xFF101311.toInt()
    private const val METAL_DARK = 0xFF3E464D.toInt()
    private const val METAL_LIGHT = 0xFF8C98A1.toInt()
    private const val METAL_BRIGHT = 0xFFC2CCD4.toInt()
    private const val WOOD = 0xFF7A5130.toInt()
    private const val WOOD_DARK = 0xFF4D311B.toInt()
    private const val GRIP = 0xFF282422.toInt()
    private const val BRASS = 0xFFD9A641.toInt()

    private class Pix24 {
        val px = IntArray(24 * 24)
        fun p(x: Int, y: Int, c: Int) {
            if (x in 0 until 24 && y in 0 until 24) px[y * 24 + x] = c
        }
        fun rect(x: Int, y: Int, w: Int, h: Int, c: Int) {
            for (yy in y until (y + h)) for (xx in x until (x + w)) p(xx, yy, c)
        }
        fun diag(x0: Int, y0: Int, len: Int, dx: Int, dy: Int, c: Int, thick: Int = 1) {
            for (i in 0 until len) {
                val cx = x0 + i * dx
                val cy = y0 + i * dy
                for (tx in 0 until thick) for (ty in 0 until thick) p(cx + tx, cy + ty, c)
            }
        }
        fun finish(): ImageBitmap {
            val copy = px.copyOf()
            for (y in 0 until 24) {
                for (x in 0 until 24) {
                    if (copy[y * 24 + x] != 0) continue
                    val near = (y > 0 && copy[(y - 1) * 24 + x] != 0) ||
                        (y < 23 && copy[(y + 1) * 24 + x] != 0) ||
                        (x > 0 && copy[y * 24 + x - 1] != 0) ||
                        (x < 23 && copy[y * 24 + x + 1] != 0)
                    if (near) px[y * 24 + x] = OUTLINE
                }
            }
            val bmp = Bitmap.createBitmap(24, 24, Bitmap.Config.ARGB_8888)
            bmp.setPixels(px, 0, 24, 0, 0, 24, 24)
            return bmp.asImageBitmap()
        }
    }

    fun buildAll(): Map<ItemId, ImageBitmap> = ItemId.entries.associateWith { createIcon(it) }

    private fun createIcon(item: ItemId): ImageBitmap {
        val g = Pix24()
        when (item) {
            ItemId.PISTOL -> {
                g.rect(5, 7, 14, 4, METAL_LIGHT)
                g.rect(6, 7, 12, 1, METAL_BRIGHT)
                g.rect(5, 11, 10, 2, METAL_DARK)
                g.rect(6, 13, 4, 6, WOOD)
                g.rect(7, 13, 2, 5, WOOD_DARK)
                g.rect(11, 13, 3, 2, METAL_DARK)
                g.p(12, 13, 0) // Проём спусковой скобы
            }
            ItemId.SHOTGUN -> {
                g.rect(8, 8, 13, 2, METAL_LIGHT)
                g.rect(9, 10, 10, 2, METAL_DARK)
                g.rect(12, 11, 5, 2, WOOD)
                g.rect(3, 10, 6, 3, WOOD)
                g.rect(2, 12, 4, 4, WOOD_DARK)
            }
            ItemId.RIFLE -> {
                g.rect(8, 8, 13, 2, METAL_DARK)
                g.rect(10, 7, 4, 1, METAL_LIGHT)
                g.rect(8, 10, 9, 2, METAL_LIGHT)
                g.rect(3, 10, 5, 3, WOOD)
                g.rect(10, 12, 2, 4, GRIP)
                g.rect(14, 12, 2, 5, METAL_DARK)
                g.rect(15, 16, 2, 2, METAL_DARK)
            }
            ItemId.SMG -> {
                g.rect(7, 8, 12, 3, METAL_DARK)
                g.rect(17, 9, 4, 2, METAL_LIGHT)
                g.rect(8, 11, 2, 5, GRIP)
                g.rect(13, 11, 2, 7, METAL_LIGHT)
                g.rect(4, 9, 3, 2, METAL_LIGHT)
            }
            ItemId.CROSSBOW -> {
                g.rect(5, 11, 13, 2, WOOD)
                g.rect(14, 5, 2, 14, METAL_LIGHT)
                g.rect(16, 7, 2, 10, 0xFF546E7A.toInt())
                g.rect(10, 10, 10, 1, METAL_BRIGHT)
                g.rect(6, 13, 3, 5, WOOD_DARK)
            }
            ItemId.SNIPER -> {
                g.rect(7, 9, 15, 2, 0xFF2E3B32.toInt())
                g.rect(9, 6, 7, 2, METAL_LIGHT)
                g.rect(11, 8, 2, 1, METAL_DARK)
                g.rect(3, 10, 6, 3, 0xFF3E4E3E.toInt())
                g.rect(10, 11, 3, 4, METAL_DARK)
            }
            ItemId.KNIFE -> {
                g.diag(11, 12, 7, 1, -1, METAL_LIGHT, 2)
                g.diag(12, 11, 6, 1, -1, METAL_BRIGHT, 1)
                g.rect(9, 12, 3, 3, BRASS)
                g.diag(5, 18, 4, 1, -1, WOOD, 2)
            }
            ItemId.BAT -> {
                g.diag(5, 18, 5, 1, -1, GRIP, 2)
                g.diag(10, 13, 8, 1, -1, WOOD, 3)
                g.diag(12, 11, 6, 1, -1, 0xFF9C6D44.toInt(), 2)
            }
            ItemId.AXE -> {
                g.diag(5, 18, 12, 1, -1, WOOD, 2)
                g.rect(13, 5, 6, 5, 0xFFC62828.toInt())
                g.rect(17, 6, 3, 5, METAL_BRIGHT)
                g.rect(14, 7, 2, 2, METAL_DARK)
            }
            ItemId.CROWBAR -> {
                g.diag(5, 18, 11, 1, -1, 0xFFB71C1C.toInt(), 2)
                g.rect(15, 5, 4, 3, METAL_LIGHT)
                g.rect(17, 6, 3, 2, METAL_BRIGHT)
                g.rect(4, 17, 3, 3, METAL_LIGHT)
            }
            ItemId.MACHETE -> {
                g.diag(5, 18, 4, 1, -1, GRIP, 2)
                g.diag(9, 14, 9, 1, -1, METAL_DARK, 3)
                g.diag(10, 13, 9, 1, -1, METAL_BRIGHT, 2)
                g.rect(17, 4, 3, 3, METAL_LIGHT)
            }
            ItemId.KATANA -> {
                g.diag(4, 19, 4, 1, -1, 0xFF1A237E.toInt(), 2)
                g.rect(8, 14, 3, 3, BRASS)
                g.diag(10, 14, 10, 1, -1, METAL_BRIGHT, 2)
                g.diag(11, 13, 9, 1, -1, 0xFFE0F7FA.toInt(), 1)
            }
            ItemId.MOLOTOV -> {
                g.rect(8, 10, 8, 10, 0xFF3E6E46.toInt())
                g.rect(9, 14, 6, 5, 0xFFFF8C24.toInt())
                g.rect(10, 7, 4, 3, 0xFF538C5C.toInt())
                g.rect(11, 4, 2, 3, 0xFFD7D2C8.toInt())
                g.rect(11, 2, 3, 2, 0xFFFFD54F.toInt())
                g.p(12, 3, 0xFFFF5722.toInt())
            }
            ItemId.BANDAGE -> {
                g.rect(5, 8, 13, 8, 0xFFE6ECE8.toInt())
                g.rect(6, 9, 11, 2, 0xFFFFFFFF.toInt())
                g.rect(14, 10, 5, 6, 0xFFC2C9C4.toInt())
                g.rect(8, 12, 6, 1, 0xFF9EA6A0.toInt())
                g.rect(11, 10, 1, 4, 0xFFC62828.toInt())
                g.rect(10, 11, 3, 2, 0xFFC62828.toInt())
            }
            ItemId.MEDKIT -> {
                g.rect(9, 5, 6, 2, METAL_DARK)
                g.rect(4, 7, 16, 12, 0xFFE8ECE8.toInt())
                g.rect(5, 8, 14, 2, 0xFFFFFFFF.toInt())
                g.rect(11, 10, 2, 6, 0xFFC62828.toInt())
                g.rect(9, 12, 6, 2, 0xFFC62828.toInt())
            }
            ItemId.ANTIBIOTICS -> {
                g.rect(8, 5, 8, 3, 0xFFE53935.toInt())
                g.rect(7, 8, 10, 11, 0xFF4FC3F7.toInt())
                g.rect(8, 10, 8, 6, 0xFFE8F5E9.toInt())
                g.rect(10, 12, 4, 2, 0xFF2E7D32.toInt())
            }
            ItemId.CANNED_FOOD -> {
                g.rect(7, 6, 10, 2, METAL_BRIGHT)
                g.rect(7, 8, 10, 10, 0xFFD96528.toInt())
                g.rect(8, 10, 8, 5, 0xFFFFCC80.toInt())
                g.rect(7, 18, 10, 2, METAL_LIGHT)
            }
            ItemId.RAW_MEAT -> {
                g.rect(6, 8, 12, 9, 0xFFB83232.toInt())
                g.rect(8, 10, 7, 5, 0xFFE57373.toInt())
                g.rect(11, 12, 3, 3, 0xFFF5ECE6.toInt())
            }
            ItemId.COOKED_MEAT -> {
                g.rect(6, 8, 12, 9, 0xFF7A3E1D.toInt())
                g.rect(8, 10, 8, 5, 0xFFA65B2E.toInt())
                g.rect(11, 12, 3, 3, 0xFFE8DFD3.toInt())
            }
            ItemId.BERRIES -> {
                g.rect(8, 6, 8, 4, 0xFF3E7A38.toInt())
                g.rect(6, 10, 5, 5, 0xFFC62828.toInt())
                g.rect(12, 9, 5, 5, 0xFFE53935.toInt())
                g.rect(9, 14, 5, 5, 0xFFB71C1C.toInt())
            }
            ItemId.WATER_BOTTLE -> {
                g.rect(10, 4, 4, 3, 0xFF1E88E5.toInt())
                g.rect(8, 7, 8, 13, 0xFF81D4FA.toInt())
                g.rect(9, 9, 6, 9, 0xFF29B6F6.toInt())
                g.rect(10, 10, 1, 6, 0xFFE1F5FE.toInt())
            }
            ItemId.EMPTY_BOTTLE -> {
                g.rect(10, 4, 4, 3, METAL_LIGHT)
                g.rect(8, 7, 8, 13, 0xFF607D8B.toInt())
                g.rect(9, 9, 6, 9, 0xFF90A4AE.toInt())
            }
            ItemId.BATTERY -> {
                g.rect(10, 5, 4, 2, METAL_BRIGHT)
                g.rect(8, 7, 8, 5, 0xFFE8922D.toInt())
                g.rect(8, 12, 8, 7, 0xFF23282E.toInt())
                g.rect(11, 9, 2, 2, METAL_BRIGHT)
            }
            ItemId.AMMO_9MM -> {
                for (i in 0 until 3) {
                    val bx = 6 + i * 5
                    g.rect(bx, 7, 3, 4, BRASS)
                    g.rect(bx, 11, 3, 7, 0xFFA6782E.toInt())
                }
            }
            ItemId.AMMO_12G -> {
                for (i in 0 until 3) {
                    val bx = 6 + i * 5
                    g.rect(bx, 7, 3, 8, 0xFFC62828.toInt())
                    g.rect(bx, 15, 3, 4, BRASS)
                }
            }
            ItemId.AMMO_556 -> {
                for (i in 0 until 3) {
                    val bx = 6 + i * 5
                    g.rect(bx, 5, 3, 5, 0xFF8C6239.toInt())
                    g.rect(bx, 10, 3, 9, BRASS)
                }
            }
            ItemId.AMMO_BOLT -> {
                for (i in 0 until 3) {
                    val bx = 6 + i * 5
                    g.rect(bx, 6, 3, 3, METAL_BRIGHT)
                    g.rect(bx + 1, 9, 1, 8, WOOD)
                    g.rect(bx, 16, 3, 3, 0xFF2E7D32.toInt())
                }
            }
            ItemId.FUEL -> {
                g.rect(10, 4, 5, 3, 0xFFB71C1C.toInt())
                g.rect(6, 7, 12, 13, 0xFFD32F2F.toInt())
                g.rect(8, 9, 3, 3, 0) // Ручка
                g.rect(9, 13, 6, 5, 0xFF9A1818.toInt())
            }
            ItemId.REPAIR_KIT -> {
                g.rect(4, 9, 16, 10, 0xFF3E5C76.toInt())
                g.rect(9, 6, 6, 3, METAL_LIGHT)
                g.rect(7, 12, 10, 3, METAL_BRIGHT)
            }
            ItemId.RAGS -> {
                g.rect(6, 7, 11, 10, 0xFFC8C2B4.toInt())
                g.rect(8, 11, 10, 6, 0xFFA69F90.toInt())
            }
            ItemId.SCRAP_METAL -> {
                g.rect(5, 7, 12, 5, METAL_LIGHT)
                g.rect(7, 11, 11, 6, METAL_DARK)
                g.rect(10, 9, 4, 3, 0xFF8C5332.toInt())
            }
            ItemId.WOOD -> {
                g.rect(4, 11, 15, 4, WOOD)
                g.rect(6, 7, 14, 4, 0xFF8F613B.toInt())
                g.rect(17, 11, 3, 4, 0xFFC49A6C.toInt())
            }
            ItemId.CAMPFIRE_KIT -> {
                g.rect(5, 14, 14, 4, WOOD_DARK)
                g.rect(9, 6, 6, 9, 0xFFFF6D1F.toInt())
                g.rect(11, 9, 2, 5, 0xFFFFEA70.toInt())
            }
            ItemId.BARRICADE_KIT -> {
                g.rect(5, 10, 14, 8, WOOD)
                g.rect(7, 5, 2, 6, METAL_LIGHT)
                g.rect(15, 5, 2, 6, METAL_LIGHT)
            }
            ItemId.CRATE_KIT -> {
                g.rect(5, 5, 14, 14, WOOD)
                g.rect(7, 7, 10, 10, 0xFF9C6B43.toInt())
                g.rect(6, 11, 12, 2, WOOD_DARK)
            }
            ItemId.BACKPACK_TRAVEL -> {
                g.rect(7, 7, 10, 12, 0xFF6B5338.toInt())
                g.rect(9, 13, 6, 4, 0xFF4D3B26.toInt())
                g.rect(10, 5, 4, 2, 0xFF4D3B26.toInt())
            }
            ItemId.BACKPACK_TACTICAL -> {
                g.rect(6, 6, 12, 13, 0xFF47593F.toInt())
                g.rect(8, 12, 8, 5, 0xFF33402D.toInt())
                g.rect(9, 4, 6, 2, 0xFF33402D.toInt())
            }
            ItemId.BACKPACK_MILITARY -> {
                g.rect(5, 5, 14, 14, 0xFF35452F.toInt())
                g.rect(7, 12, 10, 6, 0xFF263321.toInt())
                g.rect(8, 9, 8, 2, 0xFF8C7754.toInt())
            }
            ItemId.BODY_ARMOR -> {
                g.rect(6, 6, 12, 13, 0xFF37474F.toInt())
                g.rect(9, 6, 6, 3, 0)
                g.rect(8, 11, 8, 5, 0xFF263238.toInt())
            }
            ItemId.MILITARY_ARMOR -> {
                g.rect(5, 5, 14, 14, 0xFF364531.toInt())
                g.rect(9, 5, 6, 3, 0)
                g.rect(7, 10, 10, 7, 0xFF232E1F.toInt())
            }
            ItemId.HAT_BEANIE -> {
                g.rect(6, 9, 12, 8, 0xFF6B3A35.toInt())
                g.rect(5, 14, 14, 3, 0xFF4A2521.toInt())
            }
            ItemId.HAT_CAP -> {
                g.rect(6, 9, 11, 6, 0xFF4B5B4A.toInt())
                g.rect(6, 14, 15, 3, 0xFF323D31.toInt())
            }
            ItemId.HELMET_MOTO -> {
                g.rect(6, 6, 12, 12, 0xFF37474F.toInt())
                g.rect(10, 10, 8, 5, 0xFF151A1C.toInt())
                g.rect(12, 11, 4, 2, 0xFF90CAF9.toInt())
            }
            ItemId.HELMET_MILITARY -> {
                g.rect(5, 7, 14, 10, 0xFF3A4A35.toInt())
                g.rect(6, 15, 12, 2, 0xFF263322.toInt())
            }
            ItemId.QUEST_TRANSMITTER -> {
                g.rect(5, 7, 14, 11, 0xFF2E6B3E.toInt())
                g.rect(8, 10, 5, 5, 0xFF1B1E20.toInt())
                g.rect(14, 9, 3, 7, BRASS)
            }
            ItemId.QUEST_BATTERY -> {
                g.rect(5, 8, 14, 11, 0xFF2B3036.toInt())
                g.rect(7, 6, 2, 2, 0xFFE53935.toInt())
                g.rect(15, 6, 2, 2, 0xFF4FC3F7.toInt())
                g.rect(10, 11, 4, 5, BRASS)
            }
            ItemId.QUEST_ENCRYPTOR -> {
                g.rect(15, 4, 2, 5, METAL_LIGHT)
                g.rect(7, 8, 10, 12, 0xFF455A64.toInt())
                g.rect(9, 10, 6, 4, 0xFF6BCB5B.toInt())
                g.rect(9, 16, 6, 2, METAL_DARK)
            }
        }
        return g.finish()
    }
}
