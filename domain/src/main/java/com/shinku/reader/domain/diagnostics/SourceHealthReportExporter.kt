package com.shinku.reader.domain.diagnostics

import com.shinku.reader.domain.source.model.SourceHealth
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.time.Instant

@Serializable
data class SourceHealthHistoryEntry(
    val timestampMs: Long,
    val isSuccess: Boolean,
    val category: String,
    val statusCode: Int? = null,
    val latencyMs: Long = 0L,
)

@Serializable
data class SourceHealthRepoExportEntry(
    val repoName: String,
    val repoHost: String,
    val status: String,
    val category: String,
    val statusCode: Int? = null,
    val latencyMs: Long = 0L,
    val checkedAtMs: Long,
    val summary: String,
)

@Serializable
data class SourceHealthExportEntry(
    val sourceId: Long,
    val sourceName: String,
    val status: String,
    val performanceScore: Int?,
    val avgLatencyMs: Long?,
    val consecutiveFailures: Int,
    val lastCheckedAtMs: Long?,
    val lastError: String? = null,
    val history: List<SourceHealthHistoryEntry> = emptyList(),
)

@Serializable
data class SourceHealthExportReport(
    val schemaVersion: Int = 1,
    val generatedAtIso: String,
    val appVersion: String,
    val repositories: List<SourceHealthRepoExportEntry>,
    val sources: List<SourceHealthExportEntry>,
)

object SourceHealthReportExporter {

    private val json = Json {
        prettyPrint = true
        encodeDefaults = true
    }

    fun buildJsonReport(
        appVersion: String,
        sources: List<Pair<String, SourceHealth?>>,
        sourceIds: List<Long>,
        historyBySource: Map<Long, List<SourceHealthHistoryEntry>>,
        repoChecks: List<RepositoryHealthCheck>,
        nowMs: Long = System.currentTimeMillis(),
    ): String {
        val repoEntries = repoChecks.map { repo ->
            SourceHealthRepoExportEntry(
                repoName = repo.repoName,
                repoHost = DiagnosticRedactor.redact(repo.repoHost),
                status = repo.status.name,
                category = repo.category.name,
                statusCode = repo.statusCode,
                latencyMs = repo.latencyMs,
                checkedAtMs = repo.checkedAt,
                summary = DiagnosticRedactor.redact(repo.summary),
            )
        }

        val sourceEntries = sources.mapIndexed { index, (name, health) ->
            val id = health?.sourceId ?: sourceIds.getOrElse(index) { 0L }
            SourceHealthExportEntry(
                sourceId = id,
                sourceName = name,
                status = health?.effectiveStatus(nowMs)?.name ?: "UNKNOWN",
                performanceScore = health?.takeIf { it.hasCheck }?.performanceScore,
                avgLatencyMs = health?.takeIf { it.hasCheck }?.avgLatency,
                consecutiveFailures = health?.effectiveConsecutiveFailures ?: 0,
                lastCheckedAtMs = health?.takeIf { it.hasCheck }?.effectiveLastChecked,
                lastError = health?.lastError?.let { DiagnosticRedactor.redact(it) },
                history = historyBySource[id].orEmpty(),
            )
        }

        val report = SourceHealthExportReport(
            generatedAtIso = Instant.ofEpochMilli(nowMs).toString(),
            appVersion = appVersion,
            repositories = repoEntries,
            sources = sourceEntries,
        )
        return json.encodeToString(report)
    }
}
