package com.shinku.reader.data.sync.service

import android.content.Context
import com.shinku.reader.core.common.util.system.logcat
import com.shinku.reader.data.backup.models.Backup
import com.shinku.reader.domain.sync.SyncPreferences
import kotlinx.serialization.json.Json
import kotlinx.serialization.protobuf.ProtoBuf
import logcat.LogPriority
import okhttp3.Credentials
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException

open class WebDavSyncService(
    context: Context,
    json: Json,
    syncPreferences: SyncPreferences,
    private val client: OkHttpClient = OkHttpClient(),
) : SyncService(context, json, syncPreferences) {

    private sealed interface DownloadResult {
        data class Found(val backup: Backup) : DownloadResult
        data object NotFound : DownloadResult
    }

    override suspend fun doSync(syncData: SyncData): Backup? {
        val url = syncPreferences.webdavUrl().get()
        val username = syncPreferences.webdavUsername().get()
        val password = syncPreferences.webdavPassword().get()

        if (url.isBlank() || username.isBlank() || password.isBlank()) {
            return null
        }

        val auth = Credentials.basic(username, password)
        val fullUrl = if (url.endsWith("/")) "${url}sync_data.proto.gz" else "$url/sync_data.proto.gz"

        return try {
            // 1. Download remote data
            when (val downloadResult = downloadRemoteData(fullUrl, auth)) {
                is DownloadResult.Found -> {
                    val remoteBackup = downloadResult.backup
                    // 2. Merge local and remote
                    val mergedSyncData = mergeSyncData(syncData, SyncData(deviceId = "", backup = remoteBackup))
                    val mergedBackup = mergedSyncData.backup ?: syncData.backup

                    // 3. Upload merged data if changed
                    if (mergedBackup != null && mergedBackup != remoteBackup) {
                        uploadData(fullUrl, auth, mergedBackup)
                    }
                    mergedBackup
                }
                DownloadResult.NotFound -> {
                    // Confirmed 404: no remote file exists yet, upload local data
                    syncData.backup?.let { uploadData(fullUrl, auth, it) }
                    syncData.backup
                }
            }
        } catch (e: Exception) {
            logcat(LogPriority.ERROR, e) { "WebDAV sync failed" }
            null
        }
    }

    override suspend fun fetchRemoteBackup(): Backup? {
        val url = syncPreferences.webdavUrl().get()
        val username = syncPreferences.webdavUsername().get()
        val password = syncPreferences.webdavPassword().get()
        if (url.isBlank() || username.isBlank() || password.isBlank()) return null

        val auth = Credentials.basic(username, password)
        val fullUrl = if (url.endsWith("/")) "${url}sync_data.proto.gz" else "$url/sync_data.proto.gz"
        return runCatching {
            when (val result = downloadRemoteData(fullUrl, auth)) {
                is DownloadResult.Found -> result.backup
                DownloadResult.NotFound -> null
            }
        }.getOrNull()
    }

    private fun downloadRemoteData(url: String, auth: String): DownloadResult {
        val request = Request.Builder()
            .url(url)
            .header("Authorization", auth)
            .get()
            .build()

        val passphrase = if (syncPreferences.syncEncryptionEnabled().get()) {
            syncPreferences.syncEncryptionPassphrase().get()
        } else {
            null
        }

        client.newCall(request).execute().use { response ->
            return when {
                response.isSuccessful -> {
                    val backup = GoogleDriveSyncService.decodeBackupStream(response.body.byteStream(), passphrase)
                        ?: throw IOException("Empty remote sync payload")
                    DownloadResult.Found(backup)
                }
                response.code == 404 -> {
                    logcat(LogPriority.DEBUG) { "Remote sync file not found (404)" }
                    DownloadResult.NotFound
                }
                else -> throw IOException("Unexpected code ${response.code}")
            }
        }
    }

    private fun uploadData(url: String, auth: String, backup: Backup) {
        val passphrase = if (syncPreferences.syncEncryptionEnabled().get()) {
            syncPreferences.syncEncryptionPassphrase().get().takeIf { it.isNotBlank() }
        } else {
            null
        }
        val baos = java.io.ByteArrayOutputStream()
        GoogleDriveSyncService.encodeBackupToStream(backup, baos, passphrase)
        val requestBody = baos.toByteArray().toRequestBody("application/octet-stream".toMediaType())

        val request = Request.Builder()
            .url(url)
            .header("Authorization", auth)
            .put(requestBody)
            .build()

        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException("Unexpected code $response")
            }
        }
        logcat(LogPriority.DEBUG) { "Uploaded sync data to WebDAV" }
    }
}
