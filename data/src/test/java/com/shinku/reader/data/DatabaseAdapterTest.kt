package com.shinku.reader.data

import eu.kanade.tachiyomi.source.model.UpdateStrategy
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import java.util.Date

class DatabaseAdapterTest {

    @Test
    fun `DateColumnAdapter round-trips epoch and timestamps`() {
        DateColumnAdapter.decode(0L) shouldBe Date(0L)
        DateColumnAdapter.encode(Date(0L)) shouldBe 0L

        val timestamp = 1_765_754_400_000L
        val decoded = DateColumnAdapter.decode(timestamp)
        decoded shouldBe Date(timestamp)
        DateColumnAdapter.encode(decoded) shouldBe timestamp
    }

    @Test
    fun `StringListColumnAdapter round-trips empty, single, and multi-item lists`() {
        StringListColumnAdapter.decode("") shouldBe emptyList()
        StringListColumnAdapter.encode(emptyList()) shouldBe ""

        StringListColumnAdapter.decode("Action") shouldBe listOf("Action")
        StringListColumnAdapter.encode(listOf("Action")) shouldBe "Action"

        val genres = listOf("Action", "Fantasy", "Sci-Fi")
        StringListColumnAdapter.decode("Action, Fantasy, Sci-Fi") shouldBe genres
        StringListColumnAdapter.encode(genres) shouldBe "Action, Fantasy, Sci-Fi"
    }

    @Test
    fun `UpdateStrategyColumnAdapter round-trips entries and falls back safely`() {
        for (strategy in UpdateStrategy.entries) {
            val encoded = UpdateStrategyColumnAdapter.encode(strategy)
            UpdateStrategyColumnAdapter.decode(encoded) shouldBe strategy
        }
        UpdateStrategyColumnAdapter.decode(-1L) shouldBe UpdateStrategy.ALWAYS_UPDATE
        UpdateStrategyColumnAdapter.decode(999L) shouldBe UpdateStrategy.ALWAYS_UPDATE
    }
}
