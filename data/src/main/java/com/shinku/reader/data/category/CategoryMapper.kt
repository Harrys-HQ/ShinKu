package com.shinku.reader.data.category

import com.shinku.reader.domain.category.model.Category
import com.shinku.reader.domain.category.model.CategoryUpdateCadence

object CategoryMapper {
    fun mapCategory(
        id: Long,
        name: String,
        order: Long,
        flags: Long,
        updateCadence: Long,
        lastScheduledCheck: Long,
        parentId: Long?,
    ): Category {
        return Category(
            id = id,
            name = name,
            order = order,
            flags = flags,
            updateCadence = CategoryUpdateCadence.fromStoredValue(updateCadence),
            lastScheduledCheck = lastScheduledCheck,
            parentId = parentId,
        )
    }
}
