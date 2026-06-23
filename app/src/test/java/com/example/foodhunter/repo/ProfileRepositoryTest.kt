package com.example.foodhunter.repo

import app.cash.turbine.test
import com.example.foodhunter.testutil.FakeProfileDao
import com.example.foodhunter.testutil.MutableClock
import com.example.foodhunter.testutil.createSettingsRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class ProfileRepositoryTest {

    private val dao = FakeProfileDao()
    private val settings = createSettingsRepository()
    private val clock = MutableClock(1_000L)
    private val repo = ProfileRepository(dao, settings, clock)

    @Test
    fun createProfile_trimsAndCapsName() = runTest {
        val profile = repo.createProfile("   Иван   ", "#FFB74D")
        assertEquals("Иван", profile.name)

        val very = "x".repeat(50)
        val capped = repo.createProfile(very, "#FFB74D")
        assertEquals(ProfileRepository.MAX_NAME_LENGTH, capped.name.length)
    }

    @Test
    fun activate_setsActiveProfileInSettings() = runTest {
        val profile = repo.createProfile("Анна", "#FFB74D")

        repo.activate(profile.id)

        repo.activeProfile.test {
            assertEquals(profile, awaitItem())
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun activate_unknownId_isIgnored() = runTest {
        repo.activate("does-not-exist")

        settings.preferences.test {
            assertNull(awaitItem().activeProfileId)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun rename_keepsExistingProfileWhenBlank() = runTest {
        val profile = repo.createProfile("Старое имя", "#FFB74D")

        repo.renameProfile(profile.id, "   ")

        assertEquals("Старое имя", dao.getById(profile.id)?.name)
    }

    @Test
    fun rename_appliesNewNameAndDoesNotTouchOtherProfiles() = runTest {
        val a = repo.createProfile("A", "#FFB74D")
        val b = repo.createProfile("B", "#81C784")

        repo.renameProfile(a.id, "Anna")

        assertEquals("Anna", dao.getById(a.id)?.name)
        assertEquals("B", dao.getById(b.id)?.name)
    }

    @Test
    fun deleteProfile_returnsWasLast_whenOnlyOneProfileExists() = runTest {
        val only = repo.createProfile("Solo", "#FFB74D")

        val result = repo.deleteProfile(only.id)

        assertEquals(DeleteProfileResult.WasLast, result)
        assertNotNull("Профиль должен остаться в БД", dao.getById(only.id))
    }

    @Test
    fun deleteProfile_returnsNotFound_forUnknownId() = runTest {
        repo.createProfile("Solo", "#FFB74D")

        val result = repo.deleteProfile("does-not-exist")

        assertEquals(DeleteProfileResult.NotFound, result)
    }

    @Test
    fun deleteProfile_deletesAndClearsActiveId_whenDeletingActiveProfile() = runTest {
        val a = repo.createProfile("A", "#FFB74D")
        clock.advance(10)
        val b = repo.createProfile("B", "#81C784")
        repo.activate(a.id)

        val result = repo.deleteProfile(a.id)

        assertEquals(DeleteProfileResult.Deleted, result)
        assertNull(dao.getById(a.id))
        assertEquals(b.id, settings.preferences.first().activeProfileId)
    }

    @Test
    fun deleteProfile_doesNotTouchActiveId_whenDeletingInactiveProfile() = runTest {
        val a = repo.createProfile("A", "#FFB74D")
        clock.advance(10)
        val b = repo.createProfile("B", "#81C784")
        repo.activate(a.id)

        val result = repo.deleteProfile(b.id)

        assertEquals(DeleteProfileResult.Deleted, result)
        assertEquals(a.id, settings.preferences.first().activeProfileId)
    }
}
