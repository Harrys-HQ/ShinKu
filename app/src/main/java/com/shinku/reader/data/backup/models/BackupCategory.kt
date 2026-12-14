package com.shinku.reader.data.backup.models

import com.shinku.reader.domain.category.model.Category
import com.shinku.reader.domain.category.model.CategoryUpdateCadence
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.protobuf.ProtoNumber

@Serializable
@SerialName("eu.kanade.tachiyomi.data.backup.models.BackupCategory")
class BackupCategory(
    @ProtoNumber(1) var name: String,
    @ProtoNumber(2) var order: Long = 0,
    @ProtoNumber(3) var id: Long = 0,
    // @ProtoNumber(3) val updateInterval: Int = 0, 1.x value not used in 0.x
    @ProtoNumber(100) var flags: Long = 0,
    // SY specific values
    /*@ProtoNumber(600) var mangaOrder: List<Long> = emptyList(),*/
    // SY reserves 601..603 for version, uid, and lastModifiedAt; legacy ShinKu 2.8.6-2.8.9
    // backups that wrote 601/602 are handled in BackupProtoStream.decodeCategory.
    @ProtoNumber(12001) var updateCadence: Long? = null,
    @ProtoNumber(12002) var parentCategoryName: String? = null,
) {
    fun toCategory(id: Long) = Category(
        id = id,
        name = this@BackupCategory.name,
        flags = this@BackupCategory.flags,
        order = this@BackupCategory.order,
        updateCadence = CategoryUpdateCadence.fromStoredValue(updateCadence ?: 0),
        /*mangaOrder = this@BackupCategory.mangaOrder*/
    )
}

val backupCategoryMapper = { category: Category ->
    BackupCategory(
        id = category.id,
        name = category.name,
        order = category.order,
        flags = category.flags,
        updateCadence = category.updateCadence.storedValue,
    )
}
