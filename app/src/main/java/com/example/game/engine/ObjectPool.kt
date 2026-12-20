package com.example.game.engine

/**
 * Пул объектов с нулевыми аллокациями в горячем цикле (60 FPS).
 * Предотвращает фризы GC на бюджетных Android-устройствах при стрельбе,
 * спавне гильз, частиц крови, цифр урона и зомби.
 */
class ObjectPool<T : Any>(
    capacity: Int,
    factory: () -> T,
    private val isActive: (T) -> Boolean,
    private val setActive: (T, Boolean) -> Unit
) {
    private val items: MutableList<T> = ArrayList(capacity)

    init {
        repeat(capacity) {
            val item = factory()
            setActive(item, false)
            items.add(item)
        }
    }

    fun acquire(): T? {
        for (i in 0 until items.size) {
            val item = items[i]
            if (!isActive(item)) {
                setActive(item, true)
                return item
            }
        }
        return null
    }

    fun release(item: T) {
        setActive(item, false)
    }

    fun releaseAll() {
        for (i in 0 until items.size) {
            setActive(items[i], false)
        }
    }

    fun forEachActive(block: (T) -> Unit) {
        for (i in 0 until items.size) {
            val item = items[i]
            if (isActive(item)) {
                block(item)
            }
        }
    }

    fun countActive(): Int {
        var c = 0
        for (i in 0 until items.size) {
            if (isActive(items[i])) c++
        }
        return c
    }
}
