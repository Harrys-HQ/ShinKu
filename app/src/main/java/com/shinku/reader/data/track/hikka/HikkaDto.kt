package com.shinku.reader.data.track.hikka

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class HikkaSearchResponse(
    val list: List<HikkaSearchItem> = emptyList(),
)

@Serializable
data class HikkaSearchItem(
    val slug: String,
    @SerialName("title_en") val titleEn: String? = null,
    @SerialName("title_ja") val titleJa: String? = null,
    @SerialName("title_ua") val titleUa: String? = null,
    val image: String? = null,
    val chapters: Long? = null,
    @SerialName("media_type") val mediaType: String? = null,
    val synopsis: String? = null,
    @SerialName("start_date") val startDate: String? = null,
) {
    val displayTitle: String
        get() = titleEn?.takeIf { it.isNotBlank() }
            ?: titleJa?.takeIf { it.isNotBlank() }
            ?: titleUa?.takeIf { it.isNotBlank() }
            ?: slug
}

@Serializable
data class HikkaWatchEntry(
    val status: String = "planned",
    val chapters: Int = 0,
    val score: Int = 0,
)

@Serializable
data class HikkaUser(
    val username: String = "",
)
