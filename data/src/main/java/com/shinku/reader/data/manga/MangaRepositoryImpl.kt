package com.shinku.reader.data.manga

import com.shinku.reader.core.common.util.system.logcat
import com.shinku.reader.data.AndroidDatabaseHandler
import com.shinku.reader.data.Database
import com.shinku.reader.data.DatabaseHandler
import com.shinku.reader.data.StringListColumnAdapter
import com.shinku.reader.data.UpdateStrategyColumnAdapter
import com.shinku.reader.domain.library.model.LibraryManga
import com.shinku.reader.domain.manga.model.DuplicateTitles
import com.shinku.reader.domain.manga.model.Manga
import com.shinku.reader.domain.manga.model.MangaUpdate
import com.shinku.reader.domain.manga.model.MangaWithChapterCount
import com.shinku.reader.domain.manga.repository.MangaRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import logcat.LogPriority
import java.time.LocalDate
import java.time.ZoneId

class MangaRepositoryImpl(
    private val handler: DatabaseHandler,
) : MangaRepository {

    override suspend fun getMangaByIds(ids: List<Long>): List<Manga> =
        ids.distinct().chunked(900).flatMap { chunk -> handler.awaitList { mangasQueries.getMangaByIds(chunk, MangaMapper::mapManga) } }

    override suspend fun getMangaById(id: Long): Manga {
        return handler.awaitOne { mangasQueries.getMangaById(id, MangaMapper::mapManga) }
    }

    override suspend fun getMangaByIdAsFlow(id: Long): Flow<Manga> {
        return handler.subscribeToOne { mangasQueries.getMangaById(id, MangaMapper::mapManga) }
    }

    override suspend fun getMangaByUrlAndSourceId(url: String, sourceId: Long): Manga? {
        return handler.awaitOneOrNull {
            mangasQueries.getMangaByUrlAndSource(
                url,
                sourceId,
                MangaMapper::mapManga,
            )
        }
    }

    override fun getMangaByUrlAndSourceIdAsFlow(url: String, sourceId: Long): Flow<Manga?> {
        return handler.subscribeToOneOrNull {
            mangasQueries.getMangaByUrlAndSource(
                url,
                sourceId,
                MangaMapper::mapManga,
            )
        }
    }

    override suspend fun getFavorites(): List<Manga> {
        return handler.awaitList { mangasQueries.getFavorites(MangaMapper::mapManga) }
    }

    override suspend fun getReadMangaNotInLibrary(): List<Manga> {
        return handler.awaitList { mangasQueries.getReadMangaNotInLibrary(MangaMapper::mapManga) }
    }

    override suspend fun getLibraryManga(): List<LibraryManga> {
        return handler.awaitListExecutable {
            (handler as AndroidDatabaseHandler).getLibraryQuery()
        }.map(MangaMapper::mapLibraryView)
        // return handler.awaitList { libraryViewQueries.library(MangaMapper::mapLibraryManga) }
    }

    override fun getLibraryMangaAsFlow(): Flow<List<LibraryManga>> {
        return handler.subscribeToList { libraryViewQueries.library(MangaMapper::mapLibraryManga) }
            // SY -->
            .map { getLibraryManga() }
        // SY <--
    }

    override fun getFavoritesBySourceId(sourceId: Long): Flow<List<Manga>> {
        return handler.subscribeToList { mangasQueries.getFavoriteBySourceId(sourceId, MangaMapper::mapManga) }
    }

    override suspend fun getDuplicateLibraryManga(
        id: Long,
        title: String,
        author: String?,
    ): List<MangaWithChapterCount> {
        val targetKey = DuplicateTitles.keyOf(title, author)
        if (targetKey.isEmpty) return emptyList()

        val candidates = handler.awaitList { mangasQueries.getFavoriteTitleCandidates(id) }
        val matchedIds = candidates.mapNotNull { candidate ->
            if (DuplicateTitles.matches(targetKey, candidate.title, candidate.author)) {
                candidate._id
            } else {
                null
            }
        }
        if (matchedIds.isEmpty()) return emptyList()

        return matchedIds.chunked(900).flatMap { chunk ->
            handler.awaitList {
                mangasQueries.getMangaWithChapterCountByIds(chunk, MangaMapper::mapMangaWithChapterCount)
            }
        }
    }

    override suspend fun getUpcomingManga(statuses: Set<Long>): Flow<List<Manga>> {
        val epochMillis = LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toEpochSecond() * 1000
        return handler.subscribeToList {
            mangasQueries.getUpcomingManga(epochMillis, statuses, MangaMapper::mapManga)
        }
    }

    override suspend fun resetViewerFlags(): Boolean {
        return try {
            handler.await { mangasQueries.resetViewerFlags() }
            true
        } catch (e: Exception) {
            logcat(LogPriority.ERROR, e)
            false
        }
    }

    override suspend fun setMangaCategories(mangaId: Long, categoryIds: List<Long>) {
        handler.await(inTransaction = true) {
            mangas_categoriesQueries.deleteMangaCategoryByMangaId(mangaId)
            categoryIds.map { categoryId ->
                mangas_categoriesQueries.insert(mangaId, categoryId)
            }
        }
    }

    override suspend fun addMangaToCategory(mangaIds: List<Long>, categoryId: Long) {
        val chunks = mangaIds.chunked(900)
        handler.await(inTransaction = true) {
            for (chunk in chunks) {
                mangas_categoriesQueries.insertMissing(chunk, categoryId)
            }
        }
    }

    override suspend fun replaceGeneratedCategories(groups: Map<String, List<Long>>, flags: Long) {
        handler.await(inTransaction = true) {
            clearGeneratedCategories()
            val favorites = ai_library_groupsQueries.getFavoriteIds().executeAsList().toHashSet()
            val categories = categoriesQueries.getCategories().executeAsList()
            val occupiedNames = categories.mapTo(hashSetOf()) { it.name.lowercase() }
            var nextOrder = (categories.maxOfOrNull { it.order } ?: -1) + 1
            groups.forEach { (baseName, ids) ->
                val members = ids.filter { it in favorites }
                if (members.isEmpty()) return@forEach
                var name = baseName
                var suffix = 2
                while (!occupiedNames.add(name.lowercase())) {
                    name = "$baseName (${suffix++})"
                }
                categoriesQueries.insert(name = name, order = nextOrder++, flags = flags)
                val categoryId = categoriesQueries.selectLastInsertedRowId().executeAsOne()
                ai_library_groupsQueries.recordCategory(categoryId, name)
                members.chunked(900).forEach { mangas_categoriesQueries.insertMissing(it, categoryId) }
                ai_library_groupsQueries.recordMemberships(categoryId)
            }
        }
    }

    override suspend fun undoGeneratedCategories() {
        handler.await(inTransaction = true) { clearGeneratedCategories() }
    }

    override fun hasGeneratedCategories(): Flow<Boolean> =
        handler.subscribeToOne { ai_library_groupsQueries.hasGeneratedGroups() }

    private fun Database.clearGeneratedCategories() {
        ai_library_groupsQueries.bumpAffectedVersions()
        ai_library_groupsQueries.deleteGeneratedMemberships()
        ai_library_groupsQueries.clearTrackedMemberships()
        ai_library_groupsQueries.deleteUneditedEmptyCategories()
        ai_library_groupsQueries.clearTrackedCategories()
    }

    override suspend fun update(update: MangaUpdate): Boolean {
        return try {
            partialUpdate(update)
            true
        } catch (e: Exception) {
            logcat(LogPriority.ERROR, e)
            false
        }
    }

    override suspend fun updateAll(mangaUpdates: List<MangaUpdate>): Boolean {
        return try {
            partialUpdate(*mangaUpdates.toTypedArray())
            true
        } catch (e: Exception) {
            logcat(LogPriority.ERROR, e)
            false
        }
    }

    override suspend fun insertNetworkManga(manga: List<Manga>): List<Manga> {
        return handler.await(inTransaction = true) {
            manga.map {
                mangasQueries.insertNetworkManga(
                    source = it.source,
                    url = it.url,
                    // SY -->
                    artist = it.ogArtist,
                    author = it.ogAuthor,
                    description = it.ogDescription,
                    genre = it.ogGenre,
                    title = it.ogTitle,
                    status = it.ogStatus,
                    thumbnailUrl = it.ogThumbnailUrl,
                    // SY <--
                    favorite = it.favorite,
                    lastUpdate = it.lastUpdate,
                    nextUpdate = it.nextUpdate,
                    calculateInterval = it.fetchInterval.toLong(),
                    initialized = it.initialized,
                    viewerFlags = it.viewerFlags,
                    chapterFlags = it.chapterFlags,
                    coverLastModified = it.coverLastModified,
                    dateAdded = it.dateAdded,
                    updateStrategy = it.updateStrategy,
                    lastMetadataUpdate = it.lastMetadataUpdate,
                    version = it.version,
                    // SY -->
                    updateTitle = it.ogTitle.isNotBlank(),
                    updateCover = !it.ogThumbnailUrl.isNullOrBlank(),
                    // SY <--
                    updateDetails = it.initialized,
                    mapper = MangaMapper::mapManga,
                )
                    .executeAsOne()
            }
        }
    }

    private suspend fun partialUpdate(vararg mangaUpdates: MangaUpdate) {
        handler.await(inTransaction = true) {
            mangaUpdates.forEach { value ->
                mangasQueries.update(
                    source = value.source,
                    url = value.url,
                    artist = value.artist,
                    author = value.author,
                    description = value.description,
                    genre = value.genre?.let(StringListColumnAdapter::encode),
                    title = value.title,
                    status = value.status,
                    thumbnailUrl = value.thumbnailUrl,
                    favorite = value.favorite,
                    lastUpdate = value.lastUpdate,
                    nextUpdate = value.nextUpdate,
                    calculateInterval = value.fetchInterval?.toLong(),
                    initialized = value.initialized,
                    viewer = value.viewerFlags,
                    chapterFlags = value.chapterFlags,
                    coverLastModified = value.coverLastModified,
                    dateAdded = value.dateAdded,
                    mangaId = value.id,
                    updateStrategy = value.updateStrategy?.let(UpdateStrategyColumnAdapter::encode),
                    lastMetadataUpdate = value.lastMetadataUpdate,
                    version = value.version,
                    isSyncing = 0,
                    lastUpdateError = value.lastUpdateError,
                    notes = value.notes,
                )
            }
        }
    }

    // SY -->
    override suspend fun getMangaBySourceId(sourceId: Long): List<Manga> {
        return handler.awaitList { mangasQueries.getBySource(sourceId, MangaMapper::mapManga) }
    }

    override suspend fun getAll(): List<Manga> {
        return handler.awaitList { mangasQueries.getAll(MangaMapper::mapManga) }
    }

    override suspend fun deleteManga(mangaId: Long) {
        handler.await { mangasQueries.deleteById(mangaId) }
    }

    override suspend fun getReadMangaNotInLibraryView(): List<LibraryManga> {
        return handler.awaitListExecutable {
            (handler as AndroidDatabaseHandler).getLibraryQuery("M.favorite = 0 AND C.readCount != 0")
        }.map(MangaMapper::mapLibraryView)
    }
    // SY <--
}
