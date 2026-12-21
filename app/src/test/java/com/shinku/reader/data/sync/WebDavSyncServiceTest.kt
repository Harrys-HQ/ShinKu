package com.shinku.reader.data.sync

import android.content.Context
import com.shinku.reader.core.common.preference.InMemoryPreferenceStore
import com.shinku.reader.core.common.preference.Preference
import com.shinku.reader.core.common.preference.PreferenceStore
import com.shinku.reader.data.backup.models.Backup
import com.shinku.reader.data.backup.models.BackupHistory
import com.shinku.reader.data.backup.models.BackupManga
import com.shinku.reader.data.sync.models.SyncTriggerOptions
import com.shinku.reader.data.sync.service.SyncData
import com.shinku.reader.data.sync.service.WebDavSyncService
import com.shinku.reader.domain.sync.SyncPreferences
import com.shinku.reader.domain.sync.models.SyncSettings
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.mockk.mockk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.protobuf.ProtoBuf
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.jupiter.api.Test
import java.io.IOException

class WebDavSyncServiceTest {

    private val context: Context = mockk(relaxed = true)
    private val json = Json {
        encodeDefaults = true
        ignoreUnknownKeys = true
    }

    private fun configuredPreferences(): SyncPreferences {
        val store = MutablePreferenceStore()
        return SyncPreferences(store).apply {
            webdavUrl().set("https://dav.example.com/shinku/")
            webdavUsername().set("user")
            webdavPassword().set("pass")
        }
    }

    private fun sampleBackup(title: String, lastRead: Long): Backup {
        return Backup(
            backupManga = listOf(
                BackupManga(
                    source = 1L,
                    url = "/manga/1",
                    title = title,
                    history = listOf(BackupHistory(url = "/ch/1", lastRead = lastRead, readDuration = 10L)),
                ),
            ),
        )
    }

    @Test
    fun `doSync uploads local backup when server returns 404`() = runTest {
        val prefs = configuredPreferences()
        val methods = mutableListOf<String>()
        val client = OkHttpClient.Builder()
            .addInterceptor(
                Interceptor { chain ->
                    val req = chain.request()
                    methods.add(req.method)
                    val code = if (req.method == "GET") 404 else 201
                    Response.Builder()
                        .request(req)
                        .protocol(Protocol.HTTP_1_1)
                        .code(code)
                        .message("OK")
                        .body(ByteArray(0).toResponseBody("application/octet-stream".toMediaType()))
                        .build()
                },
            )
            .build()

        val local = sampleBackup("Local Series", lastRead = 100L)
        val result = WebDavSyncService(context, json, prefs, client)
            .doSync(SyncData(deviceId = "dev-1", backup = local))

        result shouldBe local
        methods shouldBe listOf("GET", "PUT")
    }

    @Test
    fun `doSync does not overwrite remote when offline IOException occurs`() = runTest {
        val prefs = configuredPreferences()
        val methods = mutableListOf<String>()
        val client = OkHttpClient.Builder()
            .addInterceptor(
                Interceptor { chain ->
                    methods.add(chain.request().method)
                    throw IOException("Network unreachable")
                },
            )
            .build()

        val local = sampleBackup("Local Series", lastRead = 100L)
        val result = WebDavSyncService(context, json, prefs, client)
            .doSync(SyncData(deviceId = "dev-1", backup = local))

        result shouldBe null
        methods shouldBe listOf("GET")
    }

    @Test
    fun `doSync does not overwrite remote when server returns 500`() = runTest {
        val prefs = configuredPreferences()
        val methods = mutableListOf<String>()
        val client = OkHttpClient.Builder()
            .addInterceptor(
                Interceptor { chain ->
                    val req = chain.request()
                    methods.add(req.method)
                    Response.Builder()
                        .request(req)
                        .protocol(Protocol.HTTP_1_1)
                        .code(500)
                        .message("Server Error")
                        .body(ByteArray(0).toResponseBody("application/octet-stream".toMediaType()))
                        .build()
                },
            )
            .build()

        val local = sampleBackup("Local Series", lastRead = 100L)
        val result = WebDavSyncService(context, json, prefs, client)
            .doSync(SyncData(deviceId = "dev-1", backup = local))

        result shouldBe null
        methods shouldBe listOf("GET")
    }

    @Test
    fun `doSync merges remote and local backups on 200 and uploads merged result`() = runTest {
        val prefs = configuredPreferences()
        val remote = sampleBackup("Series A", lastRead = 500L)
        val remoteBytes = ProtoBuf.encodeToByteArray(Backup.serializer(), remote)
        val methods = mutableListOf<String>()
        var uploadedBytes: ByteArray? = null

        val client = OkHttpClient.Builder()
            .addInterceptor(
                Interceptor { chain ->
                    val req = chain.request()
                    methods.add(req.method)
                    if (req.method == "GET") {
                        Response.Builder()
                            .request(req)
                            .protocol(Protocol.HTTP_1_1)
                            .code(200)
                            .message("OK")
                            .body(remoteBytes.toResponseBody("application/octet-stream".toMediaType()))
                            .build()
                    } else {
                        val sink = okio.Buffer()
                        req.body!!.writeTo(sink)
                        uploadedBytes = sink.readByteArray()
                        Response.Builder()
                            .request(req)
                            .protocol(Protocol.HTTP_1_1)
                            .code(204)
                            .message("No Content")
                            .body(ByteArray(0).toResponseBody(null))
                            .build()
                    }
                },
            )
            .build()

        val local = Backup(
            backupManga = listOf(
                BackupManga(
                    source = 2L,
                    url = "/manga/2",
                    title = "Series B",
                    history = listOf(BackupHistory(url = "/ch/2", lastRead = 900L, readDuration = 20L)),
                ),
            ),
        )
        val result = WebDavSyncService(context, json, prefs, client)
            .doSync(SyncData(deviceId = "dev-1", backup = local))

        methods shouldBe listOf("GET", "PUT")
        result!!.backupManga shouldHaveSize 2
        val uploaded = ProtoBuf.decodeFromByteArray(Backup.serializer(), uploadedBytes!!)
        uploaded.backupManga shouldHaveSize 2
    }

    @Test
    fun `SyncTriggerOptions and SyncPreferences round-trip syncOnAppStop and pendingBackgroundSync`() {
        val options = SyncTriggerOptions(syncOnAppStart = true, syncOnAppStop = true)
        options.anyEnabled() shouldBe true
        SyncTriggerOptions.fromBooleanArray(options.asBooleanArray()) shouldBe options
        // Legacy 4-element boolean array defaults syncOnAppStop to false
        SyncTriggerOptions.fromBooleanArray(booleanArrayOf(true, false, true, false)) shouldBe
            SyncTriggerOptions(syncOnChapterRead = true, syncOnAppStart = true, syncOnAppStop = false)

        val prefs = SyncPreferences(MutablePreferenceStore())
        prefs.pendingBackgroundSync().get() shouldBe false
        prefs.pendingBackgroundSync().set(true)
        prefs.pendingBackgroundSync().get() shouldBe true

        prefs.setSyncTriggerOptions(options)
        prefs.getSyncTriggerOptions() shouldBe options
    }

    private class MutablePreferenceStore : PreferenceStore {
        private val values = mutableMapOf<String, Any?>()

        @Suppress("UNCHECKED_CAST")
        private fun <T> pref(key: String, defaultValue: T): Preference<T> = object : Preference<T> {
            override fun key(): String = key
            override fun get(): T = (values[key] as? T) ?: defaultValue
            override fun isSet(): Boolean = values.containsKey(key)
            override fun delete() {
                values.remove(key)
            }
            override fun defaultValue(): T = defaultValue
            override fun changes(): Flow<T> = MutableStateFlow(get()).map { get() }
            override fun stateIn(scope: CoroutineScope): StateFlow<T> =
                changes().stateIn(scope, SharingStarted.Eagerly, get())
            override fun set(value: T) {
                values[key] = value
            }
        }

        override fun getString(key: String, defaultValue: String): Preference<String> = pref(key, defaultValue)
        override fun getLong(key: String, defaultValue: Long): Preference<Long> = pref(key, defaultValue)
        override fun getInt(key: String, defaultValue: Int): Preference<Int> = pref(key, defaultValue)
        override fun getFloat(key: String, defaultValue: Float): Preference<Float> = pref(key, defaultValue)
        override fun getBoolean(key: String, defaultValue: Boolean): Preference<Boolean> = pref(key, defaultValue)
        override fun getStringSet(key: String, defaultValue: Set<String>): Preference<Set<String>> =
            pref(key, defaultValue)
        override fun <T> getObjectFromString(
            key: String,
            defaultValue: T,
            serializer: (T) -> String,
            deserializer: (String) -> T,
        ): Preference<T> = pref(key, defaultValue)
        override fun <T> getObjectFromInt(
            key: String,
            defaultValue: T,
            serializer: (T) -> Int,
            deserializer: (Int) -> T,
        ): Preference<T> = pref(key, defaultValue)
        override fun getAll(): Map<String, *> = values.toMap()
    }

    @Test
    fun `SyncManager toRestoreOptions respects Library and History only sync settings`() {
        val libraryAndHistoryOnly = SyncSettings(
            libraryEntries = true,
            categories = false,
            chapters = true,
            tracking = false,
            history = true,
            appSettings = false,
            extensionRepoSettings = false,
            sourceSettings = false,
            privateSettings = false,
            customInfo = false,
            readEntries = false,
            savedSearches = false,
        )

        val restore = SyncManager.toRestoreOptions(libraryAndHistoryOnly)
        restore.libraryEntries shouldBe true
        restore.categories shouldBe false
        restore.appSettings shouldBe false
        restore.extensionRepoSettings shouldBe false
        restore.sourceSettings shouldBe false
        restore.savedSearches shouldBe false
    }

    @Test
    fun `doSync decodes gzipped remote backup and merges with local backup`() = runTest {
        val prefs = configuredPreferences()
        val remote = sampleBackup("Gzipped Series", lastRead = 500L)
        val rawBytes = ProtoBuf.encodeToByteArray(Backup.serializer(), remote)
        val gzippedBytes = java.io.ByteArrayOutputStream().use { out ->
            java.util.zip.GZIPOutputStream(out).use { gzip -> gzip.write(rawBytes) }
            out.toByteArray()
        }

        val client = OkHttpClient.Builder()
            .addInterceptor(
                Interceptor { chain ->
                    val req = chain.request()
                    if (req.method == "GET") {
                        Response.Builder()
                            .request(req)
                            .protocol(Protocol.HTTP_1_1)
                            .code(200)
                            .message("OK")
                            .body(gzippedBytes.toResponseBody("application/octet-stream".toMediaType()))
                            .build()
                    } else {
                        Response.Builder()
                            .request(req)
                            .protocol(Protocol.HTTP_1_1)
                            .code(204)
                            .message("No Content")
                            .body(ByteArray(0).toResponseBody(null))
                            .build()
                    }
                },
            )
            .build()

        val local = Backup(
            backupManga = listOf(
                BackupManga(
                    source = 2L,
                    url = "/manga/2",
                    title = "Local Series",
                    history = listOf(BackupHistory(url = "/ch/2", lastRead = 900L, readDuration = 20L)),
                ),
            ),
        )
        val result = WebDavSyncService(context, json, prefs, client)
            .doSync(SyncData(deviceId = "dev-1", backup = local))

        result!!.backupManga shouldHaveSize 2
    }
}
