package com.example.foodhunter.repo

import app.cash.turbine.test
import com.example.foodhunter.model.Dish
import com.example.foodhunter.testutil.FakeDishCacheDao
import com.example.foodhunter.testutil.FakeNoteDao
import com.example.foodhunter.testutil.MutableClock
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class NoteRepositoryTest {

    private val cache = FakeDishCacheDao()
    private val dao = FakeNoteDao(cache)
    private val clock = MutableClock(2_000L)
    private val repo = NoteRepository(dao, cache, clock)

    private val dish = Dish(id = "1", name = "Tom Yum", thumb = "", category = "Soup", area = "Thai")

    @Test
    fun saveNote_cachesDishIfMissingAndUpdatesText() = runTest {
        repo.saveNote("p1", dish, " первый раз готовил, очень вкусно ")

        repo.observeNote("p1", dish.id).test {
            val note = awaitItem()
            assertEquals("первый раз готовил, очень вкусно", note?.text)
            cancelAndIgnoreRemainingEvents()
        }
        assertNotNull(cache.getById(dish.id))
    }

    @Test
    fun saveNote_withBlankText_deletesExistingNote() = runTest {
        repo.saveNote("p1", dish, "hello")
        repo.saveNote("p1", dish, "   ")

        repo.observeNote("p1", dish.id).test {
            assertNull(awaitItem())
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun notes_areScopedPerProfile() = runTest {
        repo.saveNote("p1", dish, "private to p1")
        repo.saveNote("p2", dish, "private to p2")

        repo.observeNote("p1", dish.id).test {
            assertEquals("private to p1", awaitItem()?.text)
            cancelAndIgnoreRemainingEvents()
        }
        repo.observeNote("p2", dish.id).test {
            assertEquals("private to p2", awaitItem()?.text)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun observeAllForProfile_returnsOnlyOwnNotesSortedByRecency() = runTest {
        clock.current = 1_000L
        repo.saveNote("p1", dish, "old")
        clock.current = 2_000L
        repo.saveNote("p1", dish.copy(id = "2", name = "Bowl"), "newer")
        clock.current = 3_000L
        repo.saveNote("p2", dish.copy(id = "3", name = "Other"), "p2 note")

        repo.observeAllForProfile("p1").test {
            val notes = awaitItem()
            assertEquals(listOf("2", "1"), notes.map { it.note.dishId })
            cancelAndIgnoreRemainingEvents()
        }
    }
}
