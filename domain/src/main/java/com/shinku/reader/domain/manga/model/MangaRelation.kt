package com.shinku.reader.domain.manga.model

enum class MangaRelationType(val label: String) {
    SEQUEL("Sequel"),
    PREQUEL("Prequel"),
    SIDE_STORY("Side Story"),
    SPIN_OFF("Spin-Off"),
    ALTERNATIVE("Alternative"),
    ADAPTATION("Adaptation"),
    OTHER("Related"),
    ;

    companion object {
        fun fromApiName(raw: String?): MangaRelationType {
            return when (raw?.uppercase()?.trim()) {
                "SEQUEL" -> SEQUEL
                "PREQUEL" -> PREQUEL
                "SIDE_STORY" -> SIDE_STORY
                "SPIN_OFF" -> SPIN_OFF
                "ALTERNATIVE" -> ALTERNATIVE
                "ADAPTATION" -> ADAPTATION
                else -> OTHER
            }
        }
    }
}

data class MangaRelation(
    val title: String,
    val relationType: MangaRelationType,
    val coverUrl: String? = null,
    val sourceLabel: String,
)
