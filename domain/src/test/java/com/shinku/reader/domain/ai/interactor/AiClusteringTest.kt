package com.shinku.reader.domain.ai.interactor

import com.shinku.reader.domain.ai.model.MangaEmbedding
import com.shinku.reader.domain.library.service.LibraryPreferences
import com.shinku.reader.domain.manga.model.Manga
import com.shinku.reader.domain.manga.repository.MangaRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class AiClusteringTest {
    private val mangaRepository = mockk<MangaRepository>(relaxUnitFun = true)
    private val preferences = mockk<LibraryPreferences>(relaxed = true)
    private val getEmbeddings = mockk<GetMangaEmbeddings>()
    private val clustering = AiClustering(mangaRepository, preferences, getEmbeddings)

    @Test
    fun `preview is deterministic and excludes stale and removed entries without writing`() = runTest {
        val embeddings = (1L..14L).map { id ->
            MangaEmbedding(id, FloatArray(3) { if (it == (id % 3).toInt()) 1f else 0f }, 0)
        }
        coEvery { getEmbeddings.all() } returnsMany listOf(embeddings, embeddings.reversed())
        coEvery { mangaRepository.getFavorites() } returns (1L..13L).map { id ->
            Manga.create().copy(
                id = id,
                ogTitle = "Title $id",
                ogGenre = listOf("Genre ${id % 3}"),
                lastMetadataUpdate = if (id == 13L) 1 else 0,
            )
        }

        val preview = clustering.preview()
        assertEquals((1L..12L).toList(), preview.flatMap { it.members }.map { it.id }.sorted())
        assertEquals(preview, clustering.preview())
        coVerify(exactly = 0) { mangaRepository.replaceGeneratedCategories(any(), any()) }
        coVerify(exactly = 0) { mangaRepository.setMangaCategories(any(), any()) }

        clustering.undo()
        coVerify(exactly = 1) { mangaRepository.undoGeneratedCategories() }
    }

    @Test
    fun `measure preview over several thousand embeddings`() = runTest {
        for (size in listOf(1_000, 4_000)) {
            val embeddings = List(size) { index ->
                val id = index.toLong() + 1
                MangaEmbedding(id, FloatArray(100) { if (it == index % 4) 1f else 0f }, 0)
            }
            coEvery { getEmbeddings.all() } returns embeddings
            coEvery { mangaRepository.getFavorites() } returns embeddings.map {
                Manga.create().copy(id = it.mangaId, ogTitle = "Synthetic title ${it.mangaId}")
            }
            val runtime = Runtime.getRuntime()
            val before = runtime.totalMemory() - runtime.freeMemory()
            val start = System.nanoTime()
            val groups = clustering.preview()
            val elapsed = (System.nanoTime() - start) / 1_000_000
            val heapChange = runtime.totalMemory() - runtime.freeMemory() - before
            assertEquals(size, groups.sumOf { it.members.size })
            println("AI groups preview: entries=$size vectorBytes=${size * 100 * Float.SIZE_BYTES} ms=$elapsed heapChangeBytes=$heapChange")
        }
    }
}
