package com.shinku.reader.domain.chapter.model

enum class BookmarkColor(val id: Int, val label: String) {
    DEFAULT(0, "Default"),
    RED(1, "Red"),
    ORANGE(2, "Orange"),
    YELLOW(3, "Yellow"),
    GREEN(4, "Green"),
    BLUE(5, "Blue"),
    PURPLE(6, "Purple"),
    ;

    companion object {
        fun fromId(id: Int): BookmarkColor = entries.firstOrNull { it.id == id } ?: DEFAULT
    }
}
