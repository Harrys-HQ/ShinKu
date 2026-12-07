package com.shinku.reader.data.manga

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.cash.sqldelight.driver.android.AndroidSqliteDriver
import com.shinku.reader.data.AndroidDatabaseHandler
import com.shinku.reader.data.Database
import com.shinku.reader.data.DateColumnAdapter
import com.shinku.reader.data.History
import com.shinku.reader.data.Mangas
import com.shinku.reader.data.StringListColumnAdapter
import com.shinku.reader.data.UpdateStrategyColumnAdapter
import com.shinku.reader.domain.manga.model.MergeGroupDisplay
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MergeGroupRepositoryTest {
    @Test
    fun groupDisplayPersistsAndRejectsCoversOutsideTheGroup() = runBlocking {
        withDatabase { _, _, repository ->
            repository.groupManga(1, 2)
            val groupId = requireNotNull(repository.getGroupId(1))
            repository.setDisplay(groupId, MergeGroupDisplay("  Shared title  ", 2))
            assertEquals(MergeGroupDisplay("Shared title", 2), repository.subscribeDisplays().first()[groupId])

            repository.setDisplay(groupId, MergeGroupDisplay("   ", 4))
            assertTrue(repository.subscribeDisplays().first().isEmpty())
        }
    }

    @Test
    fun repeatedAndOverlappingGroupingPreservesTheFirstGroupOrder() = runBlocking {
        withDatabase { _, db, repository ->
            repository.groupManga(2, 1)
            awaitAll(
                async { repository.groupManga(2, 1) },
                async { repository.groupManga(3, 1) },
                async { repository.groupManga(1, 3) },
            )
            repository.groupManga(5, 4)
            val first = requireNotNull(repository.getGroupId(2))
            val second = requireNotNull(repository.getGroupId(5))
            repository.groupManga(1, 4)

            assertEquals(listOf(2L, 1L, 3L, 5L, 4L), db.merge_groupQueries.getMembers(first).executeAsList())
            assertTrue(db.merge_groupQueries.getMembers(second).executeAsList().isEmpty())
            assertEquals((1L..5L).associateWith { first }, repository.getMemberships())
        }
    }

    @Test
    fun failedMergeRollsBackEarlierMoves() = runBlocking {
        withDatabase { driver, _, repository ->
            repository.groupManga(1, 2)
            repository.groupManga(3, 4)
            val original = repository.getMemberships()
            driver.execute(
                null,
                """
                CREATE TRIGGER reject_last_move BEFORE UPDATE OF group_id ON merge_group_manga
                WHEN OLD.manga_id = 4 BEGIN SELECT RAISE(ABORT, 'test failure'); END
                """.trimIndent(),
                0,
            )

            assertTrue(runCatching { repository.groupManga(1, 3) }.isFailure)
            assertEquals(original, repository.getMemberships())
            repository.removeMember(2)
            assertNull(repository.getGroupId(1))
            assertEquals(original.filterKeys { it >= 3 }, repository.getMemberships())
        }
    }

    private suspend fun withDatabase(
        test: suspend (AndroidSqliteDriver, Database, MergeGroupRepositoryImpl) -> Unit,
    ) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        AndroidSqliteDriver(Database.Schema, context, name = null).use { driver ->
            driver.execute(null, "PRAGMA foreign_keys = ON", 0)
            val db = Database(
                driver = driver,
                historyAdapter = History.Adapter(last_readAdapter = DateColumnAdapter),
                mangasAdapter = Mangas.Adapter(genreAdapter = StringListColumnAdapter, update_strategyAdapter = UpdateStrategyColumnAdapter),
            )
            for (id in 1..5) {
                driver.execute(
                    null,
                    """
                    INSERT INTO mangas(_id, source, url, title, status, favorite, initialized, viewer, chapter_flags, cover_last_modified, date_added)
                    VALUES ($id, 0, '/fixture/$id', 'Title $id', 0, 1, 1, 0, 0, 0, 0)
                    """.trimIndent(),
                    0,
                )
            }
            test(driver, db, MergeGroupRepositoryImpl(AndroidDatabaseHandler(db, driver)))
        }
    }
}
