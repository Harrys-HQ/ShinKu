package com.shinku.reader.data.backup

import com.shinku.reader.data.backup.models.BackupCategory
import com.shinku.reader.data.backup.models.backupCategoryMapper
import com.shinku.reader.domain.category.model.Category
import com.shinku.reader.domain.category.model.CategoryUpdateCadence
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.protobuf.ProtoBuf
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

@OptIn(ExperimentalSerializationApi::class)
class CategoryUpdateCadenceTest {
    @Test
    fun `cadence respects short and long intervals and the automatic update switch`() {
        val now = 1_800_000_000_000
        val day = 86_400_000L
        assertTrue(CategoryUpdateCadence.GLOBAL.isDue(now, now - day, 12))
        assertFalse(CategoryUpdateCadence.WEEKLY.isDue(now, now - day, 12))
        assertTrue(CategoryUpdateCadence.WEEKLY.isDue(now, now - 7 * day, 12))
        assertTrue(CategoryUpdateCadence.DAILY.isDue(now, now - day, 168))
        assertFalse(CategoryUpdateCadence.PAUSED.isDue(now, 0, 12))
        assertFalse(CategoryUpdateCadence.DAILY.isDue(now, 0, 0))
    }

    @Test
    fun `protobuf retains cadence and leaves worker timestamps local`() {
        val category = Category(15, "Weekly", 3, 0, CategoryUpdateCadence.WEEKLY, 12345)
        val format = ProtoBuf
        val encoded = backupCategoryMapper(category).apply { parentCategoryName = "Parent" }
        val bytes = format.encodeToByteArray(BackupCategory.serializer(), encoded)
        val decoded = format.decodeFromByteArray(BackupCategory.serializer(), bytes)
        assertEquals("Parent", decoded.parentCategoryName)
        val restored = decoded.toCategory(20)
        assertEquals(category.copy(id = 20, lastScheduledCheck = 0), restored)

        val original = BackupCategory(name = "Legacy")
        val legacyBytes = format.encodeToByteArray(BackupCategory.serializer(), original)
        val legacy = format.decodeFromByteArray(BackupCategory.serializer(), legacyBytes)
        assertNull(legacy.updateCadence)
        assertNull(legacy.parentCategoryName)
        assertEquals(CategoryUpdateCadence.GLOBAL, legacy.toCategory(21).updateCadence)
    }
}
