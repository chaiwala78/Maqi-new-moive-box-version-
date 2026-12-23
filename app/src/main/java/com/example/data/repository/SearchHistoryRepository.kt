package com.example.data.repository

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.IOException

private val Context.searchHistoryDataStore: DataStore<Preferences> by preferencesDataStore(name = "search_history_preferences")

/**
 * Repository responsible exclusively for managing local search history persistence
 * using AndroidX DataStore Preferences.
 *
 * Keeps queries ordered newest-first, eliminates duplicates by promoting re-searched terms,
 * and maintains a maximum history capacity of 20 items.
 */
class SearchHistoryRepository(context: Context) {

    companion object {
        private val SEARCH_HISTORY_KEY = stringPreferencesKey("local_search_history_queries")
        const val MAX_HISTORY_SIZE = 20
    }

    private val appContext = context.applicationContext

    private val moshi: Moshi = Moshi.Builder()
        .build()
    private val listType = Types.newParameterizedType(List::class.java, String::class.java)
    private val jsonAdapter = moshi.adapter<List<String>>(listType)

    val searchHistoryFlow: Flow<List<String>> = appContext.searchHistoryDataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }
        .map { preferences ->
            val json = preferences[SEARCH_HISTORY_KEY]
            if (!json.isNullOrBlank()) {
                try {
                    jsonAdapter.fromJson(json) ?: emptyList()
                } catch (e: Exception) {
                    emptyList()
                }
            } else {
                emptyList()
            }
        }
        .flowOn(Dispatchers.IO)

    /**
     * Saves a search query to local history.
     * - Blanks/empty strings are ignored.
     * - Case-insensitive duplicates are eliminated and promoted to the top.
     * - Ordered newest first, capped at MAX_HISTORY_SIZE (20).
     */
    suspend fun addSearchQuery(query: String) = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return@withContext

        appContext.searchHistoryDataStore.edit { preferences ->
            val json = preferences[SEARCH_HISTORY_KEY]
            val currentList: MutableList<String> = if (!json.isNullOrBlank()) {
                try {
                    jsonAdapter.fromJson(json)?.toMutableList() ?: mutableListOf()
                } catch (e: Exception) {
                    mutableListOf()
                }
            } else {
                mutableListOf()
            }

            // Remove any existing duplicate (case-insensitive)
            currentList.removeAll { it.equals(trimmed, ignoreCase = true) }

            // Place latest query at the beginning (index 0)
            currentList.add(0, trimmed)

            // Limit to max 20 items
            val trimmedList = if (currentList.size > MAX_HISTORY_SIZE) {
                currentList.take(MAX_HISTORY_SIZE)
            } else {
                currentList
            }

            preferences[SEARCH_HISTORY_KEY] = jsonAdapter.toJson(trimmedList)
        }
    }

    /**
     * Removes an individual search query from history.
     */
    suspend fun removeSearchQuery(query: String) = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return@withContext

        appContext.searchHistoryDataStore.edit { preferences ->
            val json = preferences[SEARCH_HISTORY_KEY] ?: return@edit
            val currentList: MutableList<String> = try {
                jsonAdapter.fromJson(json)?.toMutableList() ?: mutableListOf()
            } catch (e: Exception) {
                mutableListOf()
            }

            val removed = currentList.removeAll { it.equals(trimmed, ignoreCase = true) }
            if (removed) {
                preferences[SEARCH_HISTORY_KEY] = jsonAdapter.toJson(currentList)
            }
        }
    }

    /**
     * Clears all local search history.
     */
    suspend fun clearHistory() = withContext(Dispatchers.IO) {
        appContext.searchHistoryDataStore.edit { preferences ->
            preferences.remove(SEARCH_HISTORY_KEY)
        }
    }
}
