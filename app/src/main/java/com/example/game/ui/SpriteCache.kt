package com.example.game.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.example.R
import com.example.game.data.ItemId
import com.example.game.data.VehicleType
import kotlin.random.Random

/**
 * Кэш спрайтов Nano Banana (res/drawable/sprite_*.png), единых 3-ракурсных авто,
 * пиксель-иконок предметов и бесшовных процедурных текстур,
 * загружаемых один раз при инициализации для стабильных 60 FPS.
 */
class SpriteCache(private val context: Context) {
    val zombieWalker: ImageBitmap = loadPixelSprite(R.drawable.sprite_zombie_walker)
    val zombieRunner: ImageBitmap = loadPixelSprite(R.drawable.sprite_zombie_runner)
    val zombieTank: ImageBitmap = loadPixelSprite(R.drawable.sprite_zombie_tank)
    val crate: ImageBitmap = loadPixelSprite(R.drawable.sprite_crate)
    val treePine: ImageBitmap = loadPixelSprite(R.drawable.sprite_tree_pine)
    val carSedan: ImageBitmap = loadPixelSprite(R.drawable.sprite_car_sedan)
    val carPickup: ImageBitmap = loadPixelSprite(R.drawable.sprite_car_pickup)

    private val vehicleSprites: Map<VehicleType, VehicleAngleSprites> =
        VehicleType.entries.associateWith { VehicleSpriteFactory.buildForType(it, destroyed = false) }
    private val destroyedVehicleSprites: Map<VehicleType, VehicleAngleSprites> =
        VehicleType.entries.associateWith { VehicleSpriteFactory.buildForType(it, destroyed = true) }
    private val parkedCarVariants: List<VehicleAngleSprites> =
        (0 until 4).map { VehicleSpriteFactory.buildParkedVariant(it) }
    private val itemIcons: Map<ItemId, ImageBitmap> = ItemIconFactory.buildAll()

    fun getVehicleSprites(type: VehicleType, destroyed: Boolean = false): VehicleAngleSprites =
        if (destroyed) {
            destroyedVehicleSprites.getValue(type)
        } else {
            vehicleSprites.getValue(type)
        }

    fun getParkedCarSprites(variantIndex: Int): VehicleAngleSprites =
        parkedCarVariants[kotlin.math.abs(variantIndex) % parkedCarVariants.size]

    fun getItemIcon(item: ItemId): ImageBitmap = itemIcons.getValue(item)

    val groundTile: ImageBitmap = createGroundTile()
    val asphaltTile: ImageBitmap = createAsphaltTile()
    val carSprites: List<ImageBitmap> = listOf(
        createCarSprite(bodyColor = 0xFF6E352C.toInt(), roofColor = 0xFF824238.toInt()), // Ржавый красный
        createCarSprite(bodyColor = 0xFF3B4E5E.toInt(), roofColor = 0xFF4A6073.toInt()), // Выцветший синий
        createCarSprite(bodyColor = 0xFF747770.toInt(), roofColor = 0xFF888B84.toInt()), // Грязно-белый
        createCarSprite(bodyColor = 0xFF4B543E.toInt(), roofColor = 0xFF59634A.toInt())  // Оливковый хаки
    )
    val crateSprite: ImageBitmap = createCrateSprite(0xFF5C4735.toInt(), 0xFF735A43.toInt(), 0xFF423326.toInt())
    val militaryCrateSprite: ImageBitmap = createCrateSprite(0xFF3E4B38.toInt(), 0xFF516149.toInt(), 0xFF283024.toInt())
    val medCabinetSprite: ImageBitmap = createMedSprite()
    val barrelSprite: ImageBitmap = createBarrelSprite()

    private fun loadPixelSprite(resId: Int): ImageBitmap {
        val opts = BitmapFactory.Options().apply {
            inScaled = false
            inPreferredConfig = Bitmap.Config.ARGB_8888
            inMutable = true
        }
        val bmp = BitmapFactory.decodeResource(context.resources, resId, opts)
            ?: return Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888).asImageBitmap()
        val mutable = if (bmp.isMutable) bmp else bmp.copy(Bitmap.Config.ARGB_8888, true)
        val w = mutable.width
        val h = mutable.height
        val pixels = IntArray(w * h)
        mutable.getPixels(pixels, 0, w, 0, 0, w, h)
        for (i in pixels.indices) {
            val c = pixels[i]
            val a = (c ushr 24) and 0xFF
            if (a > 0) {
                val r = (c ushr 16) and 0xFF
                val g = (c ushr 8) and 0xFF
                val b = c and 0xFF
                if (r > 180 && b > 180 && g < 95) {
                    pixels[i] = 0
                }
            }
        }
        mutable.setPixels(pixels, 0, w, 0, 0, w, h)
        return mutable.asImageBitmap()
    }

    private fun createGroundTile(): ImageBitmap {
        val size = 256
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(0xFF2B3328.toInt())

        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val rnd = Random(1337)

        // Пятна почвы и мха
        for (i in 0 until 90) {
            p.color = if (i % 2 == 0) 0x33363D2E else 0x33232922
            val rx = rnd.nextFloat() * size
            val ry = rnd.nextFloat() * size
            val rad = 8f + rnd.nextFloat() * 18f
            c.drawCircle(rx, ry, rad, p)
            // Бесшовный перенос по краям тайла
            if (rx < rad) c.drawCircle(rx + size, ry, rad, p)
            if (rx > size - rad) c.drawCircle(rx - size, ry, rad, p)
            if (ry < rad) c.drawCircle(rx, ry + size, rad, p)
            if (ry > size - rad) c.drawCircle(rx, ry - size, rad, p)
        }

        // Пучки сухой травы и камешки
        p.strokeWidth = 1.6f
        for (i in 0 until 75) {
            val gx = rnd.nextFloat() * size
            val gy = rnd.nextFloat() * size
            p.color = if (i % 3 == 0) 0xFF3B4532.toInt() else 0xFF21261E.toInt()
            c.drawLine(gx, gy, gx - 3f, gy - 6f, p)
            c.drawLine(gx, gy, gx + 2f, gy - 7f, p)
        }
        for (i in 0 until 32) {
            p.color = 0xFF3E4039.toInt()
            c.drawCircle(rnd.nextFloat() * size, rnd.nextFloat() * size, 1.5f + rnd.nextFloat() * 1.5f, p)
        }
        return bmp.asImageBitmap()
    }

    private fun createAsphaltTile(): ImageBitmap {
        val w = 256
        val h = 190
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(0xFF2A2E33.toInt())

        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val rnd = Random(4242)

        // Обочины из гравия
        p.color = 0xFF383A35.toInt()
        c.drawRect(0f, 0f, w.toFloat(), 10f, p)
        c.drawRect(0f, h - 10f, w.toFloat(), h.toFloat(), p)

        // Зернистость асфальта и масляные пятна
        for (i in 0 until 120) {
            p.color = if (i % 2 == 0) 0x221E2125 else 0x223A3F45
            c.drawCircle(rnd.nextFloat() * w, 12f + rnd.nextFloat() * (h - 24f), 1.5f + rnd.nextFloat() * 2.5f, p)
        }
        p.color = 0x3316181A
        c.drawOval(RectF(48f, 44f, 94f, 70f), p)
        c.drawOval(RectF(172f, 118f, 214f, 146f), p)

        // Трещины в асфальте
        p.color = 0xFF1A1D20.toInt()
        p.strokeWidth = 1.5f
        p.style = Paint.Style.STROKE
        c.drawLine(24f, 28f, 46f, 42f, p)
        c.drawLine(46f, 42f, 52f, 64f, p)
        c.drawLine(160f, 120f, 195f, 134f, p)

        // Потертая грязно-желтая разметка по центру
        p.style = Paint.Style.FILL
        p.color = 0xFF9E8A44.toInt()
        c.drawRect(18f, h / 2f - 4f, 76f, h / 2f + 4f, p)
        c.drawRect(144f, h / 2f - 4f, 202f, h / 2f + 4f, p)

        return bmp.asImageBitmap()
    }

    private fun createCarSprite(bodyColor: Int, roofColor: Int): ImageBitmap {
        val w = 128
        val h = 68
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)

        // Колёса
        p.color = 0xFF17191A.toInt()
        c.drawRoundRect(RectF(18f, 2f, 38f, 10f), 3f, 3f, p)
        c.drawRoundRect(RectF(86f, 2f, 106f, 10f), 3f, 3f, p)
        c.drawRoundRect(RectF(18f, h - 10f, 38f, h - 2f), 3f, 3f, p)
        c.drawRoundRect(RectF(86f, h - 10f, 106f, h - 2f), 3f, 3f, p)

        // Основной кузов
        p.color = bodyColor
        c.drawRoundRect(RectF(6f, 6f, w - 6f, h - 6f), 14f, 14f, p)

        // Боковые зеркала
        c.drawRect(82f, 3f, 88f, 8f, p)
        c.drawRect(82f, h - 8f, 88f, h - 3f, p)

        // Следы ржавчины на капоте
        p.color = 0x555E3422
        c.drawCircle(98f, 24f, 9f, p)
        c.drawCircle(24f, 44f, 7f, p)

        // Тёмные стёкла (лобовое и заднее)
        p.color = 0xFF1C2327.toInt()
        c.drawRoundRect(RectF(24f, 12f, 92f, h - 12f), 8f, 8f, p)

        // Светлый диагональный блик на лобовом стекле
        p.color = 0x44B8CAD4
        p.strokeWidth = 3f
        c.drawLine(76f, 16f, 88f, 34f, p)

        // Крыша с градиентным акцентом
        p.color = roofColor
        c.drawRoundRect(RectF(36f, 13f, 76f, h - 13f), 6f, 6f, p)

        // Задние темно-красные фонари
        p.color = 0xFF7A1818.toInt()
        c.drawRect(6f, 12f, 10f, 22f, p)
        c.drawRect(6f, h - 22f, 10f, h - 12f, p)

        // Передние фары (мутно-жёлтые)
        p.color = 0xFFB8A65E.toInt()
        c.drawRect(w - 10f, 12f, w - 6f, 22f, p)
        c.drawRect(w - 10f, h - 22f, w - 6f, h - 12f, p)

        // Контур кузова
        p.style = Paint.Style.STROKE
        p.strokeWidth = 2f
        p.color = 0xFF171A18.toInt()
        c.drawRoundRect(RectF(6f, 6f, w - 6f, h - 6f), 14f, 14f, p)

        return bmp.asImageBitmap()
    }

    private fun createCrateSprite(base: Int, plank: Int, dark: Int): ImageBitmap {
        val s = 40
        val bmp = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.color = base
        c.drawRoundRect(RectF(2f, 2f, s - 2f, s - 2f), 5f, 5f, p)

        p.color = plank
        c.drawRect(6f, 6f, s - 6f, s - 6f, p)

        // Доски и диагональная перекладина
        p.color = dark
        p.strokeWidth = 2.2f
        c.drawLine(6f, 15f, s - 6f, 15f, p)
        c.drawLine(6f, 25f, s - 6f, 25f, p)
        c.drawLine(6f, 6f, s - 6f, s - 6f, p)

        // Металлические уголки
        p.color = 0xFF4A5056.toInt()
        c.drawRect(3f, 3f, 9f, 9f, p)
        c.drawRect(s - 9f, 3f, s - 3f, 9f, p)
        c.drawRect(3f, s - 9f, 9f, s - 3f, p)
        c.drawRect(s - 9f, s - 9f, s - 3f, s - 3f, p)

        return bmp.asImageBitmap()
    }

    private fun createMedSprite(): ImageBitmap {
        val s = 40
        val bmp = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.color = 0xFFB8C0BD.toInt()
        c.drawRoundRect(RectF(2f, 2f, s - 2f, s - 2f), 6f, 6f, p)
        p.color = 0xFF8C1C1C.toInt()
        c.drawRect(17f, 10f, 23f, 30f, p)
        c.drawRect(10f, 17f, 30f, 23f, p)
        p.style = Paint.Style.STROKE
        p.strokeWidth = 2f
        p.color = 0xFF282E2C.toInt()
        c.drawRoundRect(RectF(2f, 2f, s - 2f, s - 2f), 6f, 6f, p)
        return bmp.asImageBitmap()
    }

    private fun createBarrelSprite(): ImageBitmap {
        val s = 40
        val bmp = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.color = 0xFF8C2520.toInt()
        c.drawCircle(20f, 20f, 16f, p)
        p.color = 0xFFAB7E2E.toInt()
        c.drawCircle(20f, 20f, 9f, p)
        p.color = 0xFF242424.toInt()
        c.drawCircle(20f, 20f, 4f, p)
        p.style = Paint.Style.STROKE
        p.strokeWidth = 2.2f
        p.color = 0xFF1A1414.toInt()
        c.drawCircle(20f, 20f, 16f, p)
        return bmp.asImageBitmap()
    }
}
