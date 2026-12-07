package com.shinku.reader.extension.api

import kotlinx.coroutines.test.runTest
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import okio.GzipSink
import okio.buffer
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test

class ExtensionIndexLimitTest {
    @Test
    fun `plain and gzip index payloads return the same bytes`() {
        val payload = byteArrayOf(0x0a, 0x03, 0x61, 0x62, 0x63)
        val compressed = Buffer()
        GzipSink(compressed).buffer().use { it.write(payload) }

        assertArrayEquals(payload, response(payload).readProtobufIndexBytes())
        assertArrayEquals(payload, response(compressed.readByteArray()).readProtobufIndexBytes())
    }

    @Test
    fun `a good JSON fallback recovers an unreadable protobuf index`() = runTest {
        assertEquals(
            listOf("extension"),
            loadExtensionIndex(
                protobuf = { throw ExtensionIndexFormatException("Unreadable index") },
                json = { listOf("extension") },
            ),
        )
    }

    @Test
    fun `index errors remain distinct when the fallback is unavailable`() = runTest {
        val formatFailure = ExtensionIndexFormatException("Unreadable index")
        val networkFailure = java.io.IOException("Connection unavailable")
        val invalid = runCatching {
            loadExtensionIndex<String>(protobuf = { throw formatFailure }, json = { throw networkFailure })
        }
        val unavailable = runCatching {
            loadExtensionIndex<String>(protobuf = { throw networkFailure }, json = { throw networkFailure })
        }
        assertSame(formatFailure, invalid.exceptionOrNull())
        assertSame(networkFailure, unavailable.exceptionOrNull())
    }

    @Test
    fun `index size is enforced for raw and decoded payloads`() {
        val bytes = ByteArray(MAX_EXTENSION_INDEX_BYTES.toInt() + 1)
        val compressed = Buffer()
        GzipSink(compressed).buffer().use { it.write(bytes) }

        assertThrows(ExtensionIndexTooLargeException::class.java) { response(bytes).readProtobufIndexBytes() }
        assertThrows(ExtensionIndexTooLargeException::class.java) {
            response(compressed.readByteArray()).readProtobufIndexBytes()
        }
    }

    private fun response(bytes: ByteArray) = Response.Builder()
        .request(Request.Builder().url("https://example.test/index.pb").build())
        .protocol(Protocol.HTTP_1_1)
        .code(200)
        .message("OK")
        .body(bytes.toResponseBody())
        .build()
}
