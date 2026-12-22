package com.shinku.reader.ui.reader.viewer

import okio.Buffer
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class ReaderTransformCacheTest {

    @Test
    fun `put and get return exact bytes as independent readable sources`() {
        val cache = ReaderTransformCache(maxBytes = 1024, maxEntryBytes = 512)
        val payload = ByteArray(128) { it.toByte() }
        val key = ReaderTransformCache.buildKey(10L, 3, null, "splitHalf:LEFT:0")

        val returned = cache.put(key, Buffer().write(payload))
        assertArrayEquals(payload, returned.readByteArray())

        val hit1 = cache.get(key)
        val hit2 = cache.get(key)
        assertNotNull(hit1)
        assertNotNull(hit2)
        assertArrayEquals(payload, hit1!!.readByteArray())
        assertArrayEquals(payload, hit2!!.readByteArray())
        assertEquals(128, cache.sizeBytes)
        assertEquals(1, cache.entryCount)
    }

    @Test
    fun `evicts least recently used entry when maxBytes is exceeded`() {
        val cache = ReaderTransformCache(maxBytes = 250, maxEntryBytes = 150)
        val a = ByteArray(100) { 1 }
        val b = ByteArray(100) { 2 }
        val c = ByteArray(100) { 3 }

        cache.put("a", Buffer().write(a))
        cache.put("b", Buffer().write(b))
        // Touch "a" so "b" becomes least recently used
        assertNotNull(cache.get("a"))

        cache.put("c", Buffer().write(c))

        assertNotNull(cache.get("a"))
        assertNull(cache.get("b"))
        assertNotNull(cache.get("c"))
        assertEquals(200, cache.sizeBytes)
        assertEquals(2, cache.entryCount)
    }

    @Test
    fun `skips caching entries larger than maxEntryBytes without evicting existing entries`() {
        val cache = ReaderTransformCache(maxBytes = 200, maxEntryBytes = 100)
        val small = ByteArray(80) { 7 }
        val oversized = ByteArray(150) { 9 }

        cache.put("small", Buffer().write(small))
        val returnedOversized = cache.put("oversized", Buffer().write(oversized))

        assertArrayEquals(oversized, returnedOversized.readByteArray())
        assertNull(cache.get("oversized"))
        assertNotNull(cache.get("small"))
        assertEquals(80, cache.sizeBytes)
    }

    @Test
    fun `clear resets sizeBytes and entryCount`() {
        val cache = ReaderTransformCache(maxBytes = 512, maxEntryBytes = 256)
        cache.put("k1", Buffer().write(ByteArray(64) { 1 }))
        cache.put("k2", Buffer().write(ByteArray(64) { 2 }))
        assertEquals(128, cache.sizeBytes)
        assertEquals(2, cache.entryCount)

        cache.clear()
        assertEquals(0, cache.sizeBytes)
        assertEquals(0, cache.entryCount)
        assertNull(cache.get("k1"))
    }

    @Test
    fun `buildKey differentiates chapter, page, extraPage, and transformTag`() {
        val k1 = ReaderTransformCache.buildKey(1L, 0, null, "rotate:90.0")
        val k2 = ReaderTransformCache.buildKey(2L, 0, null, "rotate:90.0")
        val k3 = ReaderTransformCache.buildKey(1L, 1, null, "rotate:90.0")
        val k4 = ReaderTransformCache.buildKey(1L, 0, 1, "merge:true:0:0")
        val k5 = ReaderTransformCache.buildKey(1L, 0, 2, "merge:true:0:0")

        assertNotEquals(k1, k2)
        assertNotEquals(k1, k3)
        assertNotEquals(k4, k5)
    }
}
