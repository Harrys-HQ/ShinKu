package com.shinku.reader.data.sync

import com.shinku.reader.data.backup.models.Backup
import com.shinku.reader.data.backup.models.BackupCategory
import com.shinku.reader.data.backup.models.BackupManga
import com.shinku.reader.data.backup.models.BackupPreference
import com.shinku.reader.data.backup.models.StringPreferenceValue
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SyncSafetyHelperTest {

    @Test
    fun `stripSensitivePreferences removes credentials and preserves safe preferences`() {
        val prefs = listOf(
            BackupPreference("theme_mode", StringPreferenceValue("dark")),
            BackupPreference("webdav_password", StringPreferenceValue("hunter2")),
            BackupPreference("discord_webhook_url", StringPreferenceValue("https://discord.com/api/webhooks/123")),
            BackupPreference("sync_e2e_passphrase", StringPreferenceValue("secret-phrase")),
            BackupPreference("reader_scale_type", StringPreferenceValue("1")),
        )
        val (kept, strippedCount) = SyncSafetyHelper.stripSensitivePreferences(prefs)
        assertEquals(3, strippedCount)
        assertEquals(listOf("theme_mode", "reader_scale_type"), kept.map { it.key })
        assertTrue(SyncSafetyHelper.isSensitivePreferenceKey("api_key_gemini"))
        assertFalse(SyncSafetyHelper.isSensitivePreferenceKey("pref_blue_light_filter"))
    }

    @Test
    fun `computeMergeDiff counts local-only, remote-only, and shared entries`() {
        val shared = BackupManga(source = 1L, url = "/a", title = "A")
        val localOnly = BackupManga(source = 1L, url = "/b", title = "B")
        val remoteOnly = BackupManga(source = 2L, url = "/c", title = "C")

        val local = Backup(
            backupManga = listOf(shared, localOnly),
            backupCategories = listOf(BackupCategory(name = "Action", order = 0L)),
        )
        val remote = Backup(
            backupManga = listOf(shared, remoteOnly),
            backupCategories = listOf(BackupCategory(name = "Action", order = 0L), BackupCategory(name = "Sci-Fi", order = 1L)),
        )

        val diff = SyncSafetyHelper.computeMergeDiff(local, remote, credentialKeysStripped = 2)
        assertEquals(1, diff.localOnlyManga)
        assertEquals(1, diff.remoteOnlyManga)
        assertEquals(1, diff.sharedManga)
        assertEquals(0, diff.localOnlyCategories)
        assertEquals(1, diff.remoteOnlyCategories)
        assertEquals(2, diff.credentialKeysStripped)
    }
}
