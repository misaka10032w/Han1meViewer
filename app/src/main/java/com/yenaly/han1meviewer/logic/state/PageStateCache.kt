package com.yenaly.han1meviewer.logic.state

/**
 * 带上限的页结果缓存（LRU），key 为 videoCode / 日期等。仅在 ViewModel 协程内访问，不做同步。
 */
class PageStateCache<K, V>(private val maxSize: Int = DEFAULT_MAX_SIZE) {

    private val map = object : LinkedHashMap<K, V>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<K, V>?): Boolean = size > maxSize
    }

    fun get(key: K): V? = map[key]

    fun put(key: K, value: V) {
        map[key] = value
    }

    fun remove(key: K) {
        map.remove(key)
    }

    fun clear() = map.clear()

    companion object {
        const val DEFAULT_MAX_SIZE = 32
    }
}
