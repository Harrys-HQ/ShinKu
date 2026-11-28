package com.shinku.reader.data.category

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.cash.sqldelight.Query
import app.cash.sqldelight.driver.android.AndroidSqliteDriver
import com.shinku.reader.data.CategoriesQueries
import com.shinku.reader.data.Ai_library_groupsQueries
import com.shinku.reader.data.Database
import com.shinku.reader.data.Mangas_categoriesQueries
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.atomic.AtomicInteger

/** Isolated in-memory database: never opens or mutates the installed app's library. */
@RunWith(AndroidJUnit4::class)
class CategoryCountsTest {
    @Test
    fun generatedUndoAndParentChangesPreserveManualCategorization() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        check(context.packageName.endsWith(".debug"))
        AndroidSqliteDriver(Database.Schema, context, name = null).use { driver ->
            val categories = CategoriesQueries(driver)
            val memberships = Mangas_categoriesQueries(driver)
            val generated = Ai_library_groupsQueries(driver)
            fun createCategory(name: String): Long {
                categories.insert(name, 0, 0)
                return categories.selectLastInsertedRowId().executeAsOne()
            }

            val parent = createCategory("Parent")
            val child = createCategory("Child")
            val auto = createCategory("AI: Titles")
            categories.setParent(parentId = parent, categoryId = child)
            assertEquals(parent, categories.getCategory(child).executeAsOne().parent_id)
            categories.setParent(parentId = child, categoryId = parent)
            categories.setParent(parentId = child, categoryId = auto)
            assertNull(categories.getCategory(parent).executeAsOne().parent_id)
            assertNull(categories.getCategory(auto).executeAsOne().parent_id)
            categories.delete(parent)
            assertNull(categories.getCategory(child).executeAsOne().parent_id)

            for (id in 1..2) {
                driver.execute(
                    null,
                    "INSERT INTO mangas(_id, source, url, title, status, favorite, initialized, viewer, chapter_flags, cover_last_modified, date_added) " +
                        "VALUES ($id, 0, '/fixture/$id', 'Synthetic title $id', 0, 1, 1, 0, 0, 0, 0)",
                    0,
                )
            }
            memberships.insert(1, child)
            generated.recordCategory(auto, "AI: Titles")
            memberships.insertMissing(listOf(1L), auto)
            generated.recordMemberships(auto)
            memberships.insert(2, auto) // A later user move takes no AI ownership.

            assertTrue(generated.hasGeneratedGroups().executeAsOne())
            generated.bumpAffectedVersions()
            generated.deleteGeneratedMemberships()
            generated.clearTrackedMemberships()
            generated.deleteUneditedEmptyCategories()
            generated.clearTrackedCategories()
            assertFalse(generated.hasGeneratedGroups().executeAsOne())
            assertEquals(listOf(child), categories.getCategoriesByMangaId(1).executeAsList().map { it.id })
            assertEquals(listOf(auto), categories.getCategoriesByMangaId(2).executeAsList().map { it.id })
        }
    }

    @Test
    fun countsIncludeOnlyDistinctLibraryTitlesAndInvalidateOnMembershipChanges() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        check(context.packageName.endsWith(".debug"))
        val driver = AndroidSqliteDriver(Database.Schema, context, name = null)
        try {
            val categories = CategoriesQueries(driver)
            val memberships = Mangas_categoriesQueries(driver)
            categories.insert("Reading", 0, 0)
            val readingId = categories.selectLastInsertedRowId().executeAsOne()
            categories.insert("Empty", 1, 0)
            val emptyId = categories.selectLastInsertedRowId().executeAsOne()
            for (id in 1..3) {
                driver.execute(
                    null,
                    """INSERT INTO mangas(_id, source, url, title, status, favorite, initialized, viewer, chapter_flags, cover_last_modified, date_added)
                       VALUES ($id, 0, '/fixture/$id', 'Synthetic title $id', 0, ${if (id == 3) 0 else 1}, 1, 0, 0, 0, 0)""",
                    0,
                )
            }
            val query = categories.getLibraryCounts { id, count -> id to count }
            val changes = AtomicInteger(0)
            val listener = Query.Listener { changes.incrementAndGet() }
            query.addListener(listener)
            try {
                assertEquals(0L, query.executeAsList().toMap()[emptyId])
                memberships.insert(1, readingId)
                memberships.insert(1, readingId) // Legacy duplicate memberships must not inflate the count.
                memberships.insert(2, readingId)
                memberships.insert(3, readingId) // Not in library.
                assertEquals(2L, query.executeAsList().toMap()[readingId])
                assertTrue(changes.get() > 0)
                val beforeRemove = changes.get()
                memberships.deleteMangaCategoryByMangaId(2)
                assertEquals(1L, query.executeAsList().toMap()[readingId])
                assertTrue(changes.get() > beforeRemove)
                assertEquals(0L, query.executeAsList().toMap()[emptyId])
            } finally {
                query.removeListener(listener)
            }
        } finally {
            driver.close()
        }
    }
}
