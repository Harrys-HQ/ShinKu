package com.shinku.reader.data.sync

import com.shinku.reader.data.backup.models.Backup
import com.shinku.reader.data.backup.models.BackupManga
import com.shinku.reader.data.backup.models.BackupPreference

data class SyncMergeDiff(
    val localOnlyManga: Int,
    val remoteOnlyManga: Int,
    val sharedManga: Int,
    val localOnlyCategories: Int,
    val remoteOnlyCategories: Int,
    val credentialKeysStripped: Int,
)

object SyncSafetyHelper {

    private val sensitiveKeyFragments = listOf(
        "password",
        "token",
        "secret",
        "api_key",
        "apikey",
        "cookie",
        "auth",
        "webhook",
        "credential",
        "passphrase",
        "encryption_key",
        "webdav_",
        "gdrive_",
        "__private_",
    )

    fun isSensitivePreferenceKey(key: String): Boolean {
        val lower = key.lowercase()
        return sensitiveKeyFragments.any { fragment -> lower.contains(fragment) }
    }

    fun stripSensitivePreferences(prefs: List<BackupPreference>): Pair<List<BackupPreference>, Int> {
        val kept = prefs.filterNot { isSensitivePreferenceKey(it.key) }
        return kept to (prefs.size - kept.size)
    }

    fun computeMergeDiff(
        local: Backup,
        remote: Backup,
        credentialKeysStripped: Int = 0,
    ): SyncMergeDiff {
        fun mangaKey(m: BackupManga): String = "${m.source}|${m.url}"

        val localMangaKeys = local.backupManga.map(::mangaKey).toHashSet()
        val remoteMangaKeys = remote.backupManga.map(::mangaKey).toHashSet()
        val sharedManga = localMangaKeys.intersect(remoteMangaKeys).size

        val localCatNames = local.backupCategories.map { it.name.lowercase().trim() }.toHashSet()
        val remoteCatNames = remote.backupCategories.map { it.name.lowercase().trim() }.toHashSet()

        return SyncMergeDiff(
            localOnlyManga = localMangaKeys.size - sharedManga,
            remoteOnlyManga = remoteMangaKeys.size - sharedManga,
            sharedManga = sharedManga,
            localOnlyCategories = (localCatNames - remoteCatNames).size,
            remoteOnlyCategories = (remoteCatNames - localCatNames).size,
            credentialKeysStripped = credentialKeysStripped,
        )
    }
}
