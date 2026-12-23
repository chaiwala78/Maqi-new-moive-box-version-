package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.repository.SearchHistoryRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SearchHistoryRepositoryTest {

    private lateinit var context: Context
    private lateinit var repository: SearchHistoryRepository

    @Before
    fun setup() {
        runBlocking {
            context = ApplicationProvider.getApplicationContext()
            repository = SearchHistoryRepository(context)
            repository.clearHistory()
        }
    }

    @Test
    fun emptySearchHistoryInitially() {
        runBlocking {
            val history = repository.searchHistoryFlow.first()
            assertTrue(history.isEmpty())
        }
    }

    @Test
    fun ignoreEmptyOrBlankQueries() {
        runBlocking {
            repository.addSearchQuery("")
            repository.addSearchQuery("   ")
            val history = repository.searchHistoryFlow.first()
            assertTrue(history.isEmpty())
        }
    }

    @Test
    fun addSearchesPreservesOrderWithNewestFirst() {
        runBlocking {
            repository.addSearchQuery("Naruto")
            repository.addSearchQuery("One Piece")

            val history = repository.searchHistoryFlow.first()
            assertEquals(listOf("One Piece", "Naruto"), history)
        }
    }

    @Test
    fun duplicateSearchMovesExistingQueryToTopInsteadOfDuplicating() {
        runBlocking {
            repository.addSearchQuery("Naruto")
            repository.addSearchQuery("One Piece")
            repository.addSearchQuery("Bleach")

            // Currently: Bleach, One Piece, Naruto
            // Re-searching "Naruto":
            repository.addSearchQuery("Naruto")

            val history = repository.searchHistoryFlow.first()
            assertEquals(listOf("Naruto", "Bleach", "One Piece"), history)
            assertEquals(3, history.size)
        }
    }

    @Test
    fun caseInsensitiveDuplicateMovesQueryToTop() {
        runBlocking {
            repository.addSearchQuery("Naruto")
            repository.addSearchQuery("One Piece")
            repository.addSearchQuery("naruto")

            val history = repository.searchHistoryFlow.first()
            assertEquals(listOf("naruto", "One Piece"), history)
            assertEquals(2, history.size)
        }
    }

    @Test
    fun removeSingleQueryDoesNotAffectOthers() {
        runBlocking {
            repository.addSearchQuery("Naruto")
            repository.addSearchQuery("One Piece")
            repository.addSearchQuery("Bleach")

            repository.removeSearchQuery("One Piece")

            val history = repository.searchHistoryFlow.first()
            assertEquals(listOf("Bleach", "Naruto"), history)
        }
    }

    @Test
    fun clearHistoryEmptiesAllEntries() {
        runBlocking {
            repository.addSearchQuery("Naruto")
            repository.addSearchQuery("One Piece")

            repository.clearHistory()

            val history = repository.searchHistoryFlow.first()
            assertTrue(history.isEmpty())
        }
    }

    @Test
    fun maximumHistorySizeIsCappedAt20Entries() {
        runBlocking {
            for (i in 1..25) {
                repository.addSearchQuery("Anime $i")
            }

            val history = repository.searchHistoryFlow.first()
            assertEquals(20, history.size)
            // Most recent should be "Anime 25", oldest should be "Anime 6"
            assertEquals("Anime 25", history.first())
            assertEquals("Anime 6", history.last())
        }
    }
}
