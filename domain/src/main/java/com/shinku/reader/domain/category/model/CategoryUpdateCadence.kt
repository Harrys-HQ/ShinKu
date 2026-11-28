package com.shinku.reader.domain.category.model

enum class CategoryUpdateCadence(val storedValue: Long) {
    GLOBAL(0),
    DAILY(24),
    WEEKLY(168),
    PAUSED(-1),
    ;

    fun isDue(now: Long, lastCheck: Long, globalHours: Int): Boolean {
        if (globalHours <= 0 || this == PAUSED) return false
        val hours = if (this == GLOBAL) globalHours.toLong() else storedValue
        return lastCheck <= 0L || lastCheck > now || now - lastCheck >= hours * 3_600_000L
    }

    companion object {
        fun fromStoredValue(value: Long) = entries.firstOrNull { it.storedValue == value } ?: GLOBAL
    }
}
