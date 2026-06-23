package com.example.foodhunter.settings

import app.cash.turbine.test
import com.example.foodhunter.testutil.createSettingsRepository
import com.example.foodhunter.vm.SortOrder
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsRepositoryTest {

    private val repo = createSettingsRepository()

    @Test
    fun defaultPreferences_areReturnedForFreshStore() = runTest {
        repo.preferences.test {
            val prefs = awaitItem()
            assertEquals(AppPreferences.DEFAULT.cacheTtlHours, prefs.cacheTtlHours)
            assertEquals(AppPreferences.DEFAULT.themeMode, prefs.themeMode)
            assertEquals(AppPreferences.DEFAULT.defaultSortOrder, prefs.defaultSortOrder)
            assertTrue(prefs.backgroundSyncEnabled)
            assertFalse(prefs.hasBootstrapped)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun setCacheTtl_coercesIntoAllowedRange() = runTest {
        repo.setCacheTtlHours(0)
        repo.preferences.test {
            assertEquals(SettingsRepository.MIN_TTL_HOURS, awaitItem().cacheTtlHours)
            cancelAndIgnoreRemainingEvents()
        }
        repo.setCacheTtlHours(10_000)
        repo.preferences.test {
            assertEquals(SettingsRepository.MAX_TTL_HOURS, awaitItem().cacheTtlHours)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun setTheme_andDefaultSort_andBackgroundSync_arePersistedAndStreamed() = runTest {
        repo.setTheme(ThemeMode.DARK)
        repo.setDefaultSort(SortOrder.NAME_DESC)
        repo.setBackgroundSync(false)

        repo.preferences.test {
            val prefs = awaitItem()
            assertEquals(ThemeMode.DARK, prefs.themeMode)
            assertEquals(SortOrder.NAME_DESC, prefs.defaultSortOrder)
            assertFalse(prefs.backgroundSyncEnabled)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun setActiveProfile_canBeClearedWithNull() = runTest {
        repo.setActiveProfile("abc")
        repo.preferences.test {
            assertEquals("abc", awaitItem().activeProfileId)
            cancelAndIgnoreRemainingEvents()
        }
        repo.setActiveProfile(null)
        repo.preferences.test {
            assertEquals(null, awaitItem().activeProfileId)
            cancelAndIgnoreRemainingEvents()
        }
    }
}
