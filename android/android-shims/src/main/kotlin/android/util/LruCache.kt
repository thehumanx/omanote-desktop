package android.util

/** Desktop stand-in for Android's LruCache, counting entries (sizeOf is 1 each unless overridden). */
open class LruCache<K : Any, V : Any>(private val maxSize: Int) {
    private val map = object : LinkedHashMap<K, V>(16, 0.75f, true) {}
    private var size = 0

    protected open fun sizeOf(key: K, value: V): Int = 1

    @Synchronized fun get(key: K): V? = map[key]

    @Synchronized fun put(key: K, value: V): V? {
        val old = map.put(key, value)
        size += sizeOf(key, value) - (old?.let { sizeOf(key, it) } ?: 0)
        while (size > maxSize && map.isNotEmpty()) {
            val eldest = map.entries.first()
            map.remove(eldest.key)
            size -= sizeOf(eldest.key, eldest.value)
        }
        return old
    }

    @Synchronized fun remove(key: K): V? = map.remove(key)?.also { size -= sizeOf(key, it) }

    @Synchronized fun evictAll() { map.clear(); size = 0 }
}
