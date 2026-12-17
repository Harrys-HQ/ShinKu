package com.shinku.reader.data.sync

import com.shinku.reader.data.backup.models.Backup
import com.shinku.reader.data.backup.models.BackupHistory
import com.shinku.reader.data.backup.models.BackupManga
import com.shinku.reader.data.sync.service.GoogleDriveSyncService
import io.kotest.matchers.shouldBe
import kotlinx.serialization.protobuf.ProtoBuf
import org.junit.jupiter.api.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

class GoogleDriveSyncServiceTest {

    private fun sampleBackup(title: String = "Test Manga"): Backup {
        return Backup(
            backupManga = listOf(
                BackupManga(
                    source = 1L,
                    url = "/manga/1",
                    title = title,
                    history = listOf(
                        BackupHistory(
                            url = "/manga/1/ch1",
                            lastRead = 1000L,
                        ),
                    ),
                ),
            ),
        )
    }

    @Test
    fun `encodeBackupToStream writes gzip header and decodeBackupStream round-trips it`() {
        val original = sampleBackup("Gzipped Series")
        val output = ByteArrayOutputStream()

        GoogleDriveSyncService.encodeBackupToStream(original, output)
        val encoded = output.toByteArray()

        (encoded.size >= 2) shouldBe true
        encoded[0] shouldBe 0x1f.toByte()
        encoded[1] shouldBe 0x8b.toByte()

        val decoded = GoogleDriveSyncService.decodeBackupStream(ByteArrayInputStream(encoded))
        decoded shouldBe original
    }

    @Test
    fun `decodeBackupStream decodes uncompressed protobuf stream`() {
        val original = sampleBackup("Raw Protobuf Series")
        val rawBytes = ProtoBuf.encodeToByteArray(Backup.serializer(), original)

        val decoded = GoogleDriveSyncService.decodeBackupStream(ByteArrayInputStream(rawBytes))
        decoded shouldBe original
    }

    @Test
    fun `decodeBackupStream returns null for empty stream`() {
        val decoded = GoogleDriveSyncService.decodeBackupStream(ByteArrayInputStream(ByteArray(0)))
        decoded shouldBe null
    }
}
