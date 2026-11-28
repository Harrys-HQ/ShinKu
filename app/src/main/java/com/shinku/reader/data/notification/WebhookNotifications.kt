package com.shinku.reader.data.notification

import android.content.Context
import com.shinku.reader.domain.source.interactor.sanitizeReaderTranslationText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.TimeUnit

internal enum class WebhookEvent(val wireName: String) {
    TEST("test"),
    CHAPTER_READ("chapter_read"),
    SERIES_FINISHED("series_finished"),
    LIBRARY_UPDATE("library_update"),
    BACKUP_SUCCEEDED("backup_succeeded"),
    BACKUP_FAILED("backup_failed"),
}

internal class WebhookNotifications(context: Context) {
    private val preferences = context.getSharedPreferences("outbound_webhooks", Context.MODE_PRIVATE)

    val url get() = preferences.getString("url", "").orEmpty()
    val enabled get() = preferences.getBoolean("enabled", false)

    fun configure(url: String, enabled: Boolean): Boolean {
        val endpoint = url.trim()
        if (endpoint.isNotEmpty() && !validEndpoint(endpoint)) return false
        if (enabled && endpoint.isEmpty()) return false
        preferences.edit().putString("url", endpoint).putBoolean("enabled", enabled).apply()
        return true
    }

    fun notify(event: WebhookEvent, title: String? = null, count: Int? = null) {
        if (!enabled) return
        val request = request(url, event, title, count) ?: return
        if (client.dispatcher.queuedCallsCount() >= 24) return
        client.newCall(request).enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) = Unit
            override fun onResponse(call: Call, response: Response) = response.close()
        })
    }

    suspend fun test(url: String): Boolean = withContext(Dispatchers.IO) {
        val request = request(url.trim(), WebhookEvent.TEST, null, null) ?: return@withContext false
        try {
            client.newCall(request).execute().use { it.isSuccessful }
        } catch (_: IOException) {
            false
        }
    }

    companion object {
        private val client = OkHttpClient.Builder()
            .followRedirects(false)
            .followSslRedirects(false)
            .retryOnConnectionFailure(false)
            .callTimeout(8, TimeUnit.SECONDS)
            .build()

        fun validEndpoint(value: String): Boolean {
            val url = value.toHttpUrlOrNull() ?: return false
            return url.isHttps && url.username.isEmpty() && url.password.isEmpty() && url.fragment == null
        }

        private fun request(endpoint: String, event: WebhookEvent, title: String?, count: Int?): Request? {
            if (!validEndpoint(endpoint)) return null
            val url = endpoint.toHttpUrlOrNull() ?: return null
            val discord = url.host in setOf("discord.com", "canary.discord.com", "ptb.discord.com", "discordapp.com") &&
                url.encodedPath.startsWith("/api/webhooks/")
            return Request.Builder()
                .url(url)
                .post(encodeWebhookEvent(event, title, count, discord).toRequestBody("application/json".toMediaType()))
                .build()
        }
    }
}

@Serializable
private data class GenericWebhook(val event: String, val title: String? = null, val count: Int? = null)

@Serializable
private data class DiscordWebhook(val content: String, val allowed_mentions: DiscordMentions)

@Serializable
private data class DiscordMentions(val parse: List<String>)

internal fun encodeWebhookEvent(event: WebhookEvent, title: String?, count: Int?, discord: Boolean): String {
    val safeTitle = title?.let(::sanitizeReaderTranslationText)?.replace(Regex("[\\p{Cntrl}]+"), " ")?.take(160)
    if (!discord) return Json.encodeToString(GenericWebhook(event.wireName, safeTitle, count))
    val description = buildString {
        append("ShinKu · ")
        append(event.wireName.replace('_', ' '))
        if (safeTitle != null) append(" · ").append(safeTitle)
        if (count != null) append(" · ").append(count)
    }
    return Json.encodeToString(DiscordWebhook(description, DiscordMentions(emptyList())))
}
