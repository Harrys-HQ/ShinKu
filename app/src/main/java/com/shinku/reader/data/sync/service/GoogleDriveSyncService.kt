package com.shinku.reader.data.sync.service

import android.content.Context
import android.net.Uri
import com.hippo.unifile.UniFile
import com.shinku.reader.core.common.util.system.logcat
import com.shinku.reader.data.backup.models.Backup
import com.shinku.reader.domain.sync.SyncPreferences
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.protobuf.ProtoBuf
import logcat.LogPriority
import java.io.InputStream
import java.io.OutputStream
import java.io.PushbackInputStream
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

class GoogleDriveSyncService(
    context: Context,
    json: Json,
    syncPreferences: SyncPreferences,
) : SyncService(context, json, syncPreferences) {

    val isConfigured: Boolean
        get() = syncPreferences.googleDriveSyncUri().get().isNotBlank()

    override suspend fun doSync(syncData: SyncData): Backup? {
        val uriString = syncPreferences.googleDriveSyncUri().get()
        if (uriString.isBlank()) {
            logcat(LogPriority.WARN) { "Google Drive sync URI not configured" }
            return null
        }

        val rootDir = try {
            UniFile.fromUri(context, Uri.parse(uriString))
        } catch (e: Exception) {
            logcat(LogPriority.ERROR, e) { "Failed to resolve Google Drive folder URI" }
            return null
        }

        if (rootDir == null || !rootDir.exists()) {
            logcat(LogPriority.ERROR) { "Google Drive folder does not exist or access was revoked" }
            return null
        }

        return try {
            when (val remoteResult = readRemoteData(rootDir)) {
                is RemoteReadResult.Loaded -> {
                    val remoteBackup = remoteResult.backup
                    val mergedSyncData = mergeSyncData(syncData, SyncData(deviceId = "", backup = remoteBackup))
                    val mergedBackup = mergedSyncData.backup ?: syncData.backup

                    if (mergedBackup != null && mergedBackup != remoteBackup) {
                        writeRemoteData(rootDir, mergedBackup)
                    }
                    mergedBackup
                }
                RemoteReadResult.NotFound -> {
                    syncData.backup?.let { writeRemoteData(rootDir, it) }
                    syncData.backup
                }
                is RemoteReadResult.Failed -> {
                    logcat(LogPriority.ERROR, remoteResult.error) {
                        "Aborting Google Drive sync to avoid overwriting remote backup after read failure"
                    }
                    null
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logcat(LogPriority.ERROR, e) { "Google Drive sync failed" }
            null
        }
    }

    private sealed interface RemoteReadResult {
        data object NotFound : RemoteReadResult
        data class Loaded(val backup: Backup) : RemoteReadResult
        data class Failed(val error: Throwable) : RemoteReadResult
    }

    override suspend fun fetchRemoteBackup(): Backup? {
        val uriString = syncPreferences.googleDriveSyncUri().get()
        if (uriString.isBlank()) return null
        val rootDir = runCatching { UniFile.fromUri(context, Uri.parse(uriString)) }.getOrNull() ?: return null
        if (!rootDir.exists()) return null
        return when (val result = readRemoteData(rootDir)) {
            is RemoteReadResult.Loaded -> result.backup
            else -> null
        }
    }

    private fun readRemoteData(rootDir: UniFile): RemoteReadResult {
        val file = rootDir.findFile(SYNC_FILE_NAME) ?: return RemoteReadResult.NotFound
        val passphrase = if (syncPreferences.syncEncryptionEnabled().get()) {
            syncPreferences.syncEncryptionPassphrase().get()
        } else {
            null
        }
        return try {
            val backup = file.openInputStream().use { decodeBackupStream(it, passphrase) }
            if (backup != null) {
                RemoteReadResult.Loaded(backup)
            } else {
                RemoteReadResult.Failed(IllegalStateException("Empty or unreadable remote Google Drive backup"))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logcat(LogPriority.ERROR, e) { "Failed to decode remote Google Drive backup" }
            RemoteReadResult.Failed(e)
        }
    }

    private fun writeRemoteData(rootDir: UniFile, backup: Backup) {
        val file = rootDir.findFile(SYNC_FILE_NAME) ?: rootDir.createFile(SYNC_FILE_NAME)
            ?: throw IllegalStateException("Failed to create $SYNC_FILE_NAME in Google Drive folder")
        val passphrase = if (syncPreferences.syncEncryptionEnabled().get()) {
            syncPreferences.syncEncryptionPassphrase().get().takeIf { it.isNotBlank() }
        } else {
            null
        }

        file.openOutputStream().use { outputStream ->
            encodeBackupToStream(backup, outputStream, passphrase)
        }
        logcat(LogPriority.DEBUG) { "Saved sync data to Google Drive folder" }
    }

    suspend fun deleteSyncData(): DeleteSyncDataStatus {
        val uriString = syncPreferences.googleDriveSyncUri().get()
        if (uriString.isBlank()) return DeleteSyncDataStatus.NOT_INITIALIZED

        return try {
            val rootDir = UniFile.fromUri(context, Uri.parse(uriString))
                ?: return DeleteSyncDataStatus.NOT_INITIALIZED
            val file = rootDir.findFile(SYNC_FILE_NAME)
                ?: return DeleteSyncDataStatus.NO_FILES

            if (file.delete()) {
                DeleteSyncDataStatus.SUCCESS
            } else {
                DeleteSyncDataStatus.ERROR
            }
        } catch (e: Exception) {
            logcat(LogPriority.ERROR, e) { "Failed to delete Google Drive sync data" }
            DeleteSyncDataStatus.ERROR
        }
    }

    enum class DeleteSyncDataStatus {
        SUCCESS,
        NO_FILES,
        NOT_INITIALIZED,
        ERROR,
    }

    companion object {
        const val SYNC_FILE_NAME = "sync_data.proto.gz"

        internal fun decodeBackupStream(inputStream: InputStream, passphrase: String? = null): Backup? {
            val rawBytes = inputStream.use { it.readBytes() }
            if (rawBytes.isEmpty()) return null
            val payloadBytes = if (com.shinku.reader.data.sync.SyncPayloadCipher.isEncryptedEnvelope(rawBytes)) {
                val key = passphrase?.takeIf { it.isNotEmpty() }
                    ?: throw IllegalStateException("Encrypted sync payload requires a passphrase")
                com.shinku.reader.data.sync.SyncPayloadCipher.decrypt(rawBytes, key)
            } else {
                rawBytes
            }
            val pushback = PushbackInputStream(payloadBytes.inputStream(), 2)
            val header = ByteArray(2)
            val read = pushback.read(header)
            if (read <= 0) return null
            pushback.unread(header, 0, read)

            val stream: InputStream = if (read == 2 && header[0] == 0x1f.toByte() && header[1] == 0x8b.toByte()) {
                GZIPInputStream(pushback)
            } else {
                pushback
            }
            val bytes = stream.use { it.readBytes() }
            return if (bytes.isEmpty()) null else ProtoBuf.decodeFromByteArray(Backup.serializer(), bytes)
        }

        internal fun encodeBackupToStream(backup: Backup, outputStream: OutputStream, passphrase: String? = null) {
            val rawBytes = ProtoBuf.encodeToByteArray(Backup.serializer(), backup)
            val baos = java.io.ByteArrayOutputStream()
            GZIPOutputStream(baos).use { gzipOut ->
                gzipOut.write(rawBytes)
            }
            val payload = baos.toByteArray()
            val finalBytes = if (!passphrase.isNullOrBlank()) {
                com.shinku.reader.data.sync.SyncPayloadCipher.encrypt(payload, passphrase)
            } else {
                payload
            }
            outputStream.buffered().use { it.write(finalBytes) }
        }
    }
}
