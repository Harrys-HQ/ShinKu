package com.shinku.reader.ui.reader.viewer

import okio.Buffer
import okio.BufferedSource

/**
 * Memory-bounded, thread-safe LRU cache for transformed reader page byte buffers.
 * Avoids redundant decode/re-encode passes when navigating back and forth between pages.
 */
class ReaderTransformCache(
    private val maxBytes: Int = defaultMaxBytes(),
    private val maxEntryBytes: Int = maxBytes / 2,
) {
    private val entries = LinkedHashMap<String, ByteArray>(16, 0.75f, true)
    private var currentBytes: Int = 0

    val sizeBytes: Int
        @Synchronized get() = currentBytes

    val entryCount: Int
        @Synchronized get() = entries.size

    @Synchronized
    fun get(key: String): BufferedSource? {
        val bytes = entries[key] ?: return null
        return Buffer().write(bytes)
    }

    @Synchronized
    fun put(key: String, source: BufferedSource): BufferedSource {
        val bytes = source.readByteArray()
        if (bytes.size in 1..maxEntryBytes) {
            entries.remove(key)?.let { currentBytes -= it.size }
            entries[key] = bytes
            currentBytes += bytes.size
            evictToLimit()
        }
        return Buffer().write(bytes)
    }

    @Synchronized
    fun clear() {
        entries.clear()
        currentBytes = 0
    }

    private fun evictToLimit() {
        val iterator = entries.entries.iterator()
        while (currentBytes > maxBytes && iterator.hasNext()) {
            val oldest = iterator.next()
            currentBytes -= oldest.value.size
            iterator.remove()
        }
    }

    companion object {
        fun defaultMaxBytes(): Int {
            return (Runtime.getRuntime().maxMemory() / 16L)
                .coerceIn(4L * 1024 * 1024, 24L * 1024 * 1024)
                .toInt()
        }

        fun buildKey(
            chapterId: Long?,
            pageIndex: Int,
            extraPageIndex: Int? = null,
            transformTag: String,
        ): String {
            return "$chapterId:$pageIndex:${extraPageIndex ?: -1}:$transformTag"
        }
    }
}
