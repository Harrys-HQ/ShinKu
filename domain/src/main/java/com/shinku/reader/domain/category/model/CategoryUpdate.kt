package com.shinku.reader.domain.category.model

data class CategoryUpdate(
    val id: Long,
    val name: String? = null,
    val order: Long? = null,
    val flags: Long? = null,
    val updateCadence: CategoryUpdateCadence? = null,
)
