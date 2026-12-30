package com.shinku.reader.domain.diagnostics

import com.shinku.reader.domain.source.model.SourceHealth
import com.shinku.reader.domain.source.model.SourceHealthCategory
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SourceHealthReportExporterTest {

    @Test
    fun `buildJsonReport serializes sources, repositories, history, and redacts sensitive tokens`() {
        val now = 1_700_000_000_000L
        val health = SourceHealth(
            sourceId = 42L,
            lastSuccess = now - 10_000L,
            lastFailure = now - 1_000L,
            failureCount = 1,
            successCount = 3,
            avgLatency = 320L,
            lastError = "Failed for https://user:secret@example.com/api?token=abc123",
            consecutiveFailures = 1,
            lastCategory = SourceHealthCategory.HTTP_SERVER_ERROR,
            lastStatusCode = 502,
            lastChecked = now - 1_000L,
        )
        val history = mapOf(
            42L to listOf(
                SourceHealthHistoryEntry(
                    timestampMs = now - 1_000L,
                    isSuccess = false,
                    category = "HTTP_SERVER_ERROR",
                    statusCode = 502,
                    latencyMs = 450L,
                ),
            ),
        )
        val repoCheck = RepositoryHealthCheck(
            repoName = "Main Repo",
            repoHost = "example.org",
            status = DiagnosticCheckStatus.OK,
            category = SourceHealthCategory.HEALTHY,
            statusCode = 200,
            latencyMs = 120L,
            checkedAt = now - 5_000L,
            summary = "OK",
        )

        val jsonText = SourceHealthReportExporter.buildJsonReport(
            appVersion = "2.8.16-preview.2",
            sources = listOf("SampleSource" to health),
            sourceIds = listOf(42L),
            historyBySource = history,
            repoChecks = listOf(repoCheck),
            nowMs = now,
        )

        val decoded = Json.decodeFromString<SourceHealthExportReport>(jsonText)
        assertEquals(1, decoded.schemaVersion)
        assertEquals("2.8.16-preview.2", decoded.appVersion)
        assertEquals(1, decoded.repositories.size)
        assertEquals(1, decoded.sources.size)
        assertEquals(1, decoded.sources.first().history.size)
        assertFalse(jsonText.contains("secret"))
        assertTrue(decoded.sources.first().lastError != null)
    }
}
