package com.shinku.reader.domain.category.interactor

import com.shinku.reader.domain.category.model.Category
import com.shinku.reader.domain.library.model.LibraryManga
import com.shinku.reader.domain.manga.interactor.GetLibraryManga
import com.shinku.reader.domain.source.interactor.AuthorizeAiContext
import com.shinku.reader.domain.source.interactor.GeminiVibeSearch
import com.shinku.reader.domain.source.interactor.RemoteAiContext
import com.shinku.reader.domain.source.interactor.RemoteAiPrompt
import com.shinku.reader.domain.source.interactor.sanitizeReaderTranslationText
import com.shinku.reader.domain.source.interactor.sendApprovedAiContext
import com.shinku.reader.domain.source.service.SourceManager
import com.shinku.reader.exh.source.ShinKuPreferences
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull

class AiCustomCategorizer(
    private val getLibraryManga: GetLibraryManga,
    private val getCategories: GetCategories,
    private val setMangaCategories: SetMangaCategories,
    private val geminiVibeSearch: GeminiVibeSearch,
    private val shinkuPreferences: ShinKuPreferences,
    private val sourceManager: SourceManager,
) {
    enum class Scope {
        OUTSIDE_SELECTED,
        ALL_LIBRARY,
    }

    enum class ApplyMode {
        ADD_TO_EXISTING,
        REPLACE_SELECTED,
    }

    data class ProposedAssignment(
        val mangaId: Long,
        val title: String,
        val categoryIds: List<Long>,
    )

    data class PreviewResult(
        val targetCategories: List<Category>,
        val assignments: List<ProposedAssignment>,
        val unmatchedCount: Int,
        val totalEvaluated: Int,
    )

    data class UndoSnapshot(
        val previousCategoriesByMangaId: Map<Long, List<Long>>,
    )

    fun isAiConfigured(): Boolean {
        return geminiVibeSearch.readerTranslationProvider(
            apiKey = shinkuPreferences.geminiApiKey().get(),
            model = shinkuPreferences.geminiModel().get(),
        ) != null
    }

    internal suspend fun preview(
        selectedCategoryIds: Set<Long>,
        scope: Scope,
        authorize: AuthorizeAiContext,
        onBatchProgress: (Int, Int) -> Unit = { _, _ -> },
    ): PreviewResult {
        val provider = geminiVibeSearch.readerTranslationProvider(
            apiKey = shinkuPreferences.geminiApiKey().get(),
            model = shinkuPreferences.geminiModel().get(),
        ) ?: error("No cloud AI provider is configured")

        val allCategories = getCategories.await()
        val targetCategories = allCategories.filter {
            !it.isSystemCategory && !it.isSmartCategory && it.id in selectedCategoryIds
        }
        if (targetCategories.isEmpty()) {
            return PreviewResult(
                targetCategories = emptyList(),
                assignments = emptyList(),
                unmatchedCount = 0,
                totalEvaluated = 0,
            )
        }

        val validCategoryIds = targetCategories.map { it.id }.toSet()
        val categoryNameToId = targetCategories.associate { it.name.trim().lowercase() to it.id }

        val libraryManga = getLibraryManga.await()
        val candidates = selectCandidateManga(libraryManga, validCategoryIds, scope)
        if (candidates.isEmpty()) {
            return PreviewResult(
                targetCategories = targetCategories,
                assignments = emptyList(),
                unmatchedCount = 0,
                totalEvaluated = 0,
            )
        }

        val batches = candidates.chunked(BATCH_SIZE)
        val matchedByMangaId = linkedMapOf<Long, List<Long>>()
        val candidateById = candidates.associateBy { it.id }

        batches.forEachIndexed { index, batch ->
            currentCoroutineContext().ensureActive()
            onBatchProgress(index + 1, batches.size)
            val prompt = buildPrompt(
                targetCategories = targetCategories,
                batch = batch,
                sourceNameOf = { sourceId -> sourceManager.getOrStub(sourceId).name },
                batchIndex = index + 1,
                totalBatches = batches.size,
            )
            val rawResponse = sendApprovedAiContext(
                destination = provider.destination,
                prompt = prompt,
                authorize = authorize,
                send = provider.send,
            )
            val validBatchIds = batch.map { it.id }.toSet()
            val parsed = parseResponse(
                rawText = rawResponse,
                validMangaIds = validBatchIds,
                validCategoryIds = validCategoryIds,
                categoryNameToId = categoryNameToId,
            )
            matchedByMangaId.putAll(parsed)
        }

        val assignments = matchedByMangaId.entries
            .mapNotNull { (mangaId, catIds) ->
                val item = candidateById[mangaId] ?: return@mapNotNull null
                if (catIds.isEmpty()) return@mapNotNull null
                ProposedAssignment(
                    mangaId = mangaId,
                    title = item.manga.title,
                    categoryIds = catIds,
                )
            }
            .sortedBy { it.title.lowercase() }

        return PreviewResult(
            targetCategories = targetCategories,
            assignments = assignments,
            unmatchedCount = (candidates.size - assignments.size).coerceAtLeast(0),
            totalEvaluated = candidates.size,
        )
    }

    suspend fun apply(
        approvedAssignments: Map<Long, List<Long>>,
        selectedCategoryIds: Set<Long>,
        applyMode: ApplyMode,
    ): UndoSnapshot {
        val currentByMangaId = getLibraryManga.await().associateBy { it.id }
        val previousByMangaId = linkedMapOf<Long, List<Long>>()

        approvedAssignments.forEach { (mangaId, matchedIds) ->
            val currentItem = currentByMangaId[mangaId] ?: return@forEach
            val existing = currentItem.categories
            val updated = computeTargetCategories(
                existingCategoryIds = existing,
                selectedCategoryIds = selectedCategoryIds,
                matchedCategoryIds = matchedIds,
                applyMode = applyMode,
            )
            val normalizedExisting = existing.filter { it != Category.UNCATEGORIZED_ID }.distinct()
            if (updated != normalizedExisting) {
                previousByMangaId[mangaId] = existing
                setMangaCategories.await(mangaId, updated)
            }
        }

        return UndoSnapshot(previousCategoriesByMangaId = previousByMangaId)
    }

    suspend fun undo(snapshot: UndoSnapshot) {
        snapshot.previousCategoriesByMangaId.forEach { (mangaId, previousIds) ->
            val restored = previousIds.filter { it != Category.UNCATEGORIZED_ID }.distinct()
            setMangaCategories.await(mangaId, restored)
        }
    }

    internal fun selectCandidateManga(
        libraryManga: List<LibraryManga>,
        selectedCategoryIds: Set<Long>,
        scope: Scope,
    ): List<LibraryManga> {
        return when (scope) {
            Scope.OUTSIDE_SELECTED -> libraryManga.filter { item ->
                item.categories.none { it in selectedCategoryIds }
            }
            Scope.ALL_LIBRARY -> libraryManga
        }
    }

    internal fun buildPrompt(
        targetCategories: List<Category>,
        batch: List<LibraryManga>,
        sourceNameOf: (Long) -> String,
        batchIndex: Int,
        totalBatches: Int,
    ): RemoteAiPrompt {
        val instructions = """
            You are a manga, manhwa, manhua, and comic library organizer.
            Classify each series into zero or more of the listed target categories using ONLY the provided category IDs.
            Return ONLY a valid JSON array of objects in this exact format (no markdown fences, no commentary):
            [{"id": <mangaId>, "categories": [<categoryId>, ...]}]
            If a series does not clearly belong to any listed category, return an empty array for "categories".
        """.trimIndent()

        val categoriesBlock = targetCategories.joinToString("\n") { category ->
            "- ${category.id}: ${sanitizeReaderTranslationText(category.name).take(MAX_CATEGORY_NAME_CHARS)}"
        }

        val seriesBlock = batch.joinToString("\n") { item ->
            val title = sanitizeReaderTranslationText(item.manga.title).take(MAX_TITLE_CHARS)
            val genres = item.manga.genre.orEmpty()
                .take(8)
                .joinToString(", ") { sanitizeReaderTranslationText(it) }
                .take(MAX_GENRES_CHARS)
                .ifBlank { "-" }
            val author = item.manga.author.orEmpty()
                .let(::sanitizeReaderTranslationText)
                .take(MAX_AUTHOR_CHARS)
                .ifBlank { "-" }
            val source = sanitizeReaderTranslationText(sourceNameOf(item.manga.source))
                .take(MAX_SOURCE_CHARS)
                .ifBlank { "-" }
            "${item.id} | $title | genres: $genres | author: $author | source: $source"
        }

        val details = buildString {
            appendLine("Batch $batchIndex of $totalBatches")
            appendLine("Target categories (id: name):")
            appendLine(categoriesBlock)
            appendLine()
            appendLine("Series (id | title | genres | author | source):")
            append(seriesBlock)
        }

        return RemoteAiPrompt(
            instructions = instructions,
            sections = mapOf(RemoteAiContext.SERIES_DETAILS to details),
            required = setOf(RemoteAiContext.SERIES_DETAILS),
        )
    }

    internal fun parseResponse(
        rawText: String,
        validMangaIds: Set<Long>,
        validCategoryIds: Set<Long>,
        categoryNameToId: Map<String, Long>,
    ): Map<Long, List<Long>> {
        val cleaned = rawText.trim()
            .removePrefix("```json")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()

        val start = cleaned.indexOf('[')
        val end = cleaned.lastIndexOf(']') + 1
        if (start < 0 || end <= start) return emptyMap()

        return try {
            val array = json.parseToJsonElement(cleaned.substring(start, end)).jsonArray
            val result = linkedMapOf<Long, List<Long>>()
            for (element in array) {
                val obj = element as? JsonObject ?: continue
                val mangaId = parseLongId(obj["id"]) ?: continue
                if (mangaId !in validMangaIds) continue

                val rawCats = obj["categories"]?.jsonArray ?: continue
                val mappedCats = rawCats.mapNotNull { catEl ->
                    parseCategoryId(catEl, validCategoryIds, categoryNameToId)
                }.distinct()

                if (mappedCats.isNotEmpty()) {
                    result[mangaId] = mappedCats
                }
            }
            result
        } catch (_: Exception) {
            emptyMap()
        }
    }

    internal fun computeTargetCategories(
        existingCategoryIds: List<Long>,
        selectedCategoryIds: Set<Long>,
        matchedCategoryIds: List<Long>,
        applyMode: ApplyMode,
    ): List<Long> {
        val existingNonUncategorized = existingCategoryIds
            .filter { it != Category.UNCATEGORIZED_ID }
            .distinct()
        return when (applyMode) {
            ApplyMode.ADD_TO_EXISTING -> (existingNonUncategorized + matchedCategoryIds).distinct()
            ApplyMode.REPLACE_SELECTED -> (existingNonUncategorized.filterNot { it in selectedCategoryIds } + matchedCategoryIds).distinct()
        }
    }

    private fun parseLongId(element: JsonElement?): Long? {
        val primitive = element as? JsonPrimitive ?: return null
        return primitive.longOrNull ?: primitive.content.trim().toLongOrNull()
    }

    private fun parseCategoryId(
        element: JsonElement,
        validCategoryIds: Set<Long>,
        categoryNameToId: Map<String, Long>,
    ): Long? {
        val primitive = element as? JsonPrimitive ?: return null
        val numericId = primitive.longOrNull ?: primitive.content.trim().toLongOrNull()
        if (numericId != null) {
            return numericId.takeIf { it in validCategoryIds }
        }
        return categoryNameToId[primitive.content.trim().lowercase()]?.takeIf { it in validCategoryIds }
    }

    companion object {
        private const val BATCH_SIZE = 60
        private const val MAX_CATEGORY_NAME_CHARS = 80
        private const val MAX_TITLE_CHARS = 120
        private const val MAX_GENRES_CHARS = 140
        private const val MAX_AUTHOR_CHARS = 60
        private const val MAX_SOURCE_CHARS = 50

        private val json = Json {
            ignoreUnknownKeys = true
            isLenient = true
        }
    }
}
