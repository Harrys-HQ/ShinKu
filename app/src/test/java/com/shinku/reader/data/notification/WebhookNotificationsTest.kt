package com.shinku.reader.data.notification

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class WebhookNotificationsTest {
    @Test
    fun `generic events carry only the event and the limited event data`() {
        val payload = Json.parseToJsonElement(encodeWebhookEvent(WebhookEvent.LIBRARY_UPDATE, null, 13, discord = false)).jsonObject
        assertEquals(setOf("event", "count"), payload.keys)
        assertEquals("library_update", payload.getValue("event").jsonPrimitive.content)
        assertEquals("13", payload.getValue("count").jsonPrimitive.content)
    }

    @Test
    fun `Discord delivery redacts recognizable credentials and suppresses mentions`() {
        val body = encodeWebhookEvent(WebhookEvent.CHAPTER_READ, "@everyone\nAuthorization: Bearer example-secret", null, discord = true)
        val payload = Json.parseToJsonElement(body).jsonObject
        assertFalse(body.contains("example-secret"))
        assertTrue(payload.getValue("allowed_mentions").jsonObject.getValue("parse").jsonArray.isEmpty())
    }

    @Test
    fun `destinations require HTTPS and reject inline credentials`() {
        assertTrue(WebhookNotifications.validEndpoint("https://example.test/hooks"))
        assertFalse(WebhookNotifications.validEndpoint("http://example.test/hooks"))
        assertFalse(WebhookNotifications.validEndpoint("https://name:password@example.test/hooks"))
    }
}
