package eu.kanade.tachiyomi.source.local.metadata

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import java.time.LocalDate
import java.time.ZoneOffset

class EpubDateParseTest {

    @Test
    fun `parses Z, ISO offset, four-digit offset, and date-only EPUB dates`() {
        assertEquals(
            1556668800000L,
            parseEpubDate("2019-05-01T00:00:00Z", ZoneOffset.UTC),
        )
        assertEquals(
            1556706600000L,
            parseEpubDate("2019-05-01T12:30:00+02:00", ZoneOffset.UTC),
        )
        assertEquals(
            1556706600000L,
            parseEpubDate("2019-05-01T12:30:00+0200", ZoneOffset.UTC),
        )
        val expectedDayStart = LocalDate.of(2019, 5, 1)
            .atStartOfDay(ZoneOffset.UTC)
            .toInstant()
            .toEpochMilli()
        assertEquals(expectedDayStart, parseEpubDate("2019-05-01", ZoneOffset.UTC))
    }

    @Test
    fun `returns null for blank or invalid dates`() {
        assertNull(parseEpubDate("", ZoneOffset.UTC))
        assertNull(parseEpubDate("not-a-date", ZoneOffset.UTC))
    }
}
